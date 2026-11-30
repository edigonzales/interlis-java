package guru.interlis.validation.mvstore;

import guru.interlis.validation.EntryCursor;
import guru.interlis.validation.StorageArea;
import guru.interlis.validation.StorageUsage;
import guru.interlis.validation.ValidationLimitException;
import guru.interlis.validation.ValidationObjectTable;
import guru.interlis.validation.ValidationStorage;
import guru.interlis.validation.ValidationTable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/** Disposable single-caller byte store with ordered heap keys and append-only file values. */
public final class FilePoolValidationStorage implements ValidationStorage {
    private static final Value EMPTY_VALUE = new Value(0, 0, -1);

    private final Path directory;
    private final Path file;
    private final Object directoryKey;
    private final Object fileKey;
    private final FileChannel channel;
    private final MvStoreOptions options;
    private final Map<StorageArea, Table> tables = new EnumMap<>(StorageArea.class);
    private final ObjectTable objects = new ObjectTable();
    private final Set<Scan> scans = new HashSet<>();
    private long entries;
    private long bytes;
    private long fileBytes;
    private boolean closed;
    private UncheckedIOException failure;

    /** Opens one private run directory beneath an existing host directory with the supplied storage quotas. */
    public static FilePoolValidationStorage open(Path tempRoot, MvStoreOptions options) {
        Objects.requireNonNull(options, "options");
        try {
            var root = tempRoot.toRealPath();
            var directory = Files.getFileStore(root).supportsFileAttributeView("posix")
                    ? Files.createTempDirectory(root, "interlis-validation-", PosixFilePermissions.asFileAttribute(
                            PosixFilePermissions.fromString("rwx------")))
                    : Files.createTempDirectory(root, "interlis-validation-");
            var directoryKey = attributes(directory).fileKey();
            var file = directory.resolve("validation.pool");
            BasicFileAttributes createdFile = null;
            FileChannel channel = null;
            try {
                Files.createFile(file);
                createdFile = attributes(file);
                channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE,
                        LinkOption.NOFOLLOW_LINKS);
                var result = new FilePoolValidationStorage(directory, file, directoryKey, createdFile.fileKey(),
                        channel, options);
                result.checkpoint();
                return result;
            } catch (IOException | RuntimeException failure) {
                try {
                    if (channel != null) {
                        channel.close();
                    }
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                try {
                    removeOwnedFiles(directory, directoryKey, file, createdFile == null ? null : createdFile.fileKey(),
                            createdFile != null);
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        } catch (IOException problem) {
            throw new UncheckedIOException("Cannot open the validation file pool", problem);
        }
    }

    private FilePoolValidationStorage(Path directory, Path file, Object directoryKey, Object fileKey,
                                      FileChannel channel, MvStoreOptions options) {
        this.directory = directory;
        this.file = file;
        this.directoryKey = directoryKey;
        this.fileKey = fileKey;
        this.channel = channel;
        this.options = options;
    }

    @Override
    public ValidationTable table(StorageArea area) {
        requireOpen();
        return tables.computeIfAbsent(Objects.requireNonNull(area, "area"), ignored -> new Table());
    }

    @Override
    public ValidationObjectTable objects() {
        requireOpen();
        return objects;
    }

    @Override
    public void checkpoint() {
        requireOpen();
        try {
            verifyDirectory(directory, directoryKey);
            verifyFile(file, fileKey);
            if (channel.size() != fileBytes) {
                throw new IOException("Validation file pool length changed");
            }
            channel.force(true);
        } catch (IOException problem) {
            throw fail(problem);
        }
    }

    @Override
    public StorageUsage usage() {
        requireOpen();
        return new StorageUsage(entries, bytes);
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("Validation storage is closed");
        }
        if (failure != null) {
            throw failure;
        }
    }

    private UncheckedIOException fail(IOException problem) {
        failure = new UncheckedIOException("Validation file pool failed", problem);
        return failure;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        Set.copyOf(scans).forEach(Scan::close);
        tables.values().forEach(table -> table.values.clear());
        tables.clear();
        objects.headers.values.clear();
        IOException failure = null;
        try {
            channel.close();
        } catch (IOException problem) {
            failure = problem;
        }
        try {
            removeOwnedFiles(directory, directoryKey, file, fileKey, true);
        } catch (IOException problem) {
            if (failure == null) {
                failure = problem;
            } else {
                failure.addSuppressed(problem);
            }
        }
        if (failure != null) {
            throw new UncheckedIOException("Cannot close the validation file pool", failure);
        }
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    private static void verifyDirectory(Path directory, Object key) throws IOException {
        var current = attributes(directory);
        if (!current.isDirectory() || !Objects.equals(current.fileKey(), key)) {
            throw new IOException("Validation file pool directory was replaced");
        }
    }

    private static void verifyFile(Path file, Object key) throws IOException {
        var current = attributes(file);
        if (!current.isRegularFile() || !Objects.equals(current.fileKey(), key)) {
            throw new IOException("Validation file pool was replaced");
        }
    }

    private static void removeOwnedFiles(Path directory, Object directoryKey, Path file, Object fileKey,
                                         boolean fileIdentified) throws IOException {
        verifyDirectory(directory, directoryKey);
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            if (!fileIdentified) {
                throw new IOException("Validation file pool ownership could not be determined");
            }
            verifyFile(file, fileKey);
            Files.delete(file);
        }
        Files.delete(directory);
    }

    private record Value(long offset, int length, int payloadLength) { }

    private byte[] read(long offset, int length) {
        var data = new byte[length];
        if (length == 0) {
            return data;
        }
        var buffer = ByteBuffer.wrap(data);
        try {
            while (buffer.hasRemaining()) {
                if (channel.read(buffer, offset + buffer.position()) <= 0) {
                    throw new IOException("Cannot read a complete validation file pool record");
                }
            }
            return data;
        } catch (IOException problem) {
            throw fail(problem);
        }
    }

    private void append(byte[] data, byte[] payload) {
        var buffer = ByteBuffer.wrap(data);
        try {
            // Reads are positional. Only appends advance the shared channel position.
            if (payload == null || payload.length == 0) {
                while (buffer.hasRemaining()) {
                    requireWriteProgress(channel.write(buffer));
                }
            } else {
                var tail = ByteBuffer.wrap(payload);
                var parts = new ByteBuffer[]{buffer, tail};
                while (buffer.hasRemaining() || tail.hasRemaining()) {
                    requireWriteProgress(channel.write(parts));
                }
            }
        } catch (IOException problem) {
            throw fail(problem);
        }
    }

    private static void requireWriteProgress(long written) throws IOException {
        if (written <= 0) {
            throw new IOException("Cannot append a complete validation file pool record");
        }
    }

    private final class Table implements ValidationTable {
        private final TreeMap<byte[], Value> values = new TreeMap<>(Arrays::compareUnsigned);
        private int openCursors;

        @Override
        public Optional<byte[]> get(byte[] key) {
            requireOpen();
            var value = values.get(key);
            return value == null ? Optional.empty() : Optional.of(read(value.offset(), value.length()));
        }

        @Override
        public Optional<byte[]> putIfAbsent(byte[] key, byte[] value) {
            requireOpen();
            Objects.requireNonNull(value, "value");
            var previous = values.get(key);
            if (previous != null) {
                return Optional.of(read(previous.offset(), previous.length()));
            }
            write(key, value, null, null);
            return Optional.empty();
        }

        @Override
        public void put(byte[] key, byte[] value) {
            requireOpen();
            Objects.requireNonNull(value, "value");
            write(key, value, null, values.get(key));
        }

        private void write(byte[] key, byte[] data, byte[] payload, Value previous) {
            Objects.requireNonNull(key, "key");
            if (openCursors != 0) {
                throw new IllegalStateException("Cannot mutate a table during a scan");
            }
            int payloadLength = payload == null ? -1 : payload.length;
            long size = (long) data.length + Math.max(0, payloadLength);
            long growth = previous == null ? key.length + size
                    : size - previous.length() - Math.max(0, previous.payloadLength());
            if (previous == null && entries == options.maxEntries() || growth > options.maxBytes() - bytes) {
                throw new ValidationLimitException("File pool logical validation storage budget exceeded");
            }
            if (size > options.maxDiskBytes() - fileBytes) {
                throw new ValidationLimitException("Validation file pool temporary file quota exceeded");
            }
            var reference = size == 0 && payload == null ? EMPTY_VALUE : new Value(fileBytes, data.length, payloadLength);
            if (size != 0) {
                append(data, payload);
            }
            if (previous == null) {
                values.put(key.clone(), reference);
                entries++;
            } else {
                values.replace(key, reference);
            }
            fileBytes += size;
            bytes += growth;
        }

        @Override
        public EntryCursor scan(byte[] inclusiveLower, Optional<byte[]> exclusiveUpper) {
            requireOpen();
            var lower = inclusiveLower.clone();
            var range = exclusiveUpper.map(upper -> values.subMap(lower, true, upper.clone(), false))
                    .orElseGet(() -> values.tailMap(lower, true));
            var cursor = new Scan(this, range.entrySet().iterator());
            openCursors++;
            scans.add(cursor);
            return cursor;
        }
    }

    private final class ObjectTable implements ValidationObjectTable {
        private final Table headers = new Table();

        @Override
        public boolean putIfAbsent(byte[] key, byte[] header, Optional<byte[]> payload) {
            requireOpen();
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(header, "header");
            var data = payload.orElse(null);
            if (headers.values.containsKey(key)) {
                return false;
            }
            headers.write(key, header, data, null);
            return true;
        }

        @Override
        public Optional<byte[]> getHeader(byte[] key) {
            return headers.get(key);
        }

        @Override
        public Optional<byte[]> getPayload(byte[] key) {
            requireOpen();
            var value = headers.values.get(key);
            if (value == null || value.payloadLength() < 0) {
                return Optional.empty();
            }
            return Optional.of(read(value.offset() + value.length(), value.payloadLength()));
        }

        @Override
        public EntryCursor scanHeaders(byte[] inclusiveLower, Optional<byte[]> exclusiveUpper) {
            return headers.scan(inclusiveLower, exclusiveUpper);
        }
    }

    private final class Scan implements EntryCursor {
        private final Table table;
        private Iterator<Map.Entry<byte[], Value>> iterator;

        private Scan(Table table, Iterator<Map.Entry<byte[], Value>> iterator) {
            this.table = table;
            this.iterator = iterator;
        }

        @Override
        public Optional<Entry> next() {
            requireOpen();
            if (iterator == null) {
                throw new IllegalStateException("Validation cursor is closed");
            }
            if (!iterator.hasNext()) {
                return Optional.empty();
            }
            var entry = iterator.next();
            var value = entry.getValue();
            return Optional.of(new Entry(entry.getKey().clone(), read(value.offset(), value.length())));
        }

        @Override
        public void close() {
            if (iterator != null) {
                iterator = null;
                scans.remove(this);
                table.openCursors--;
            }
        }
    }
}
