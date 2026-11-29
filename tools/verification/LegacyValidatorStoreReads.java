package guru.interlis.validation;

import guru.interlis.transfer.TransferValue.NumberValue;
import guru.interlis.transfer.TransferValue.Text;
import guru.interlis.validation.mvstore.MvStoreValidationStorage;
import guru.interlis.validator.cli.ValidatorStoreProbe;

import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Optional;
import java.util.Set;

/** Measures the combined-row store. Compile only against P2 baseline B (SDK 0.13). */
public final class LegacyValidatorStoreReads implements ValidatorStoreProbe.StorageObservation {
    private static final byte[] FIRST_KEY = {};
    private static final int[] LEGACY_OPTIONAL_FIELDS = {2, 2, 1, 1, 1};
    private final String type = System.getProperty("validator.probe.type");
    private CountingStorage storage;

    private LegacyValidatorStoreReads() { }

    public static void main(String[] args) throws Exception {
        ValidatorStoreProbe.run("legacy", args, new LegacyValidatorStoreReads());
    }

    @Override public ValidationStorage wrap(ValidationStorage backend) {
        storage = new CountingStorage(backend);
        return storage;
    }

    @Override public void measure(String stage, Path temp) throws Exception {
        reportUsage(stage, storage, temp);
    }

    @Override public void inspect(ValidationPlan plan) {
        if (type != null) probe(storage, plan, type);
    }

    private static void probe(CountingStorage storage, ValidationPlan plan, String name) {
        var type = plan.transferPlan().objects().stream()
                .filter(object -> object.name().declared().toString().equals(name)).findFirst().orElseThrow().symbol();
        var codec = new StoredValueCodec(plan.snapshotId(), DatasetLimits.defaults().maxRecordBytes());
        var objects = new DatasetObjectStore(storage, codec);
        var fullHandles = new ArrayList<ObjectHandle>();
        var encodedSamples = new ArrayList<byte[]>();
        long headers = 0;
        long scanPayloadBytes = 0;
        long pointPayloadBytes = 0;
        long largestPointPayload = 0;
        byte[] first = null;
        try (var scan = objects.scan()) {
            for (var next = scan.next(); next.isPresent(); next = scan.next()) {
                var entry = next.orElseThrow();
                var header = objects.decodeHeader(entry);
                headers++;
                if (first == null) first = entry.value();
                long payload = entry.value().length - legacyHeaderLength(entry.value());
                scanPayloadBytes += payload;
                if (header.type().equals(type) && !header.projected()) {
                    fullHandles.add(DatasetObjectStore.handle(entry));
                    pointPayloadBytes += payload;
                    largestPointPayload = Math.max(largestPointPayload, payload);
                    if (encodedSamples.size() < 1024 && !Boolean.getBoolean("validator.probe.skip-allocation")) {
                        encodedSamples.add(entry.value());
                    }
                }
            }
        }
        storage.reportIo("header-scan");
        System.out.printf("decodes\theader-scan\t%d\t0\t%d%n", headers, scanPayloadBytes);
        verifyPrefix(codec, first);

        long payloadDecodes = 0;
        long excludedPayloadBytes = 0;
        var types = Set.of(type);
        try (var scan = objects.scan()) {
            for (var next = scan.next(); next.isPresent(); next = scan.next()) {
                var value = next.orElseThrow().value();
                long payload = value.length - legacyHeaderLength(value);
                if (codec.decodeCandidateObject(value, types, true).isEmpty()) excludedPayloadBytes += payload;
                else if (payload != 0) payloadDecodes++;
            }
        }
        storage.reportIo("candidate-scan");
        System.out.printf("decodes\tcandidate-scan\t%d\t%d\t%d%n", headers, payloadDecodes, excludedPayloadBytes);

        if (fullHandles.isEmpty()) return;
        for (var handle : fullHandles) {
            if (!objects.getHeader(handle).type().equals(type)) throw new IllegalStateException("Wrong target header");
        }
        storage.reportIo("header-get");
        System.out.printf("decodes\theader-get\t%d\t0\t%d\t%d%n", fullHandles.size(), pointPayloadBytes,
                largestPointPayload);
        for (var handle : fullHandles) {
            if (!objects.get(handle).event().object().type().equals(type)) throw new IllegalStateException("Wrong target");
        }
        storage.reportIo("full-get");
        System.out.printf("decodes\tfull-get\t%d\t%d\t%d%n", fullHandles.size(), fullHandles.size(), pointPayloadBytes);

        if (!encodedSamples.isEmpty()) {
            var undecorated = new DatasetObjectStore(storage.delegate, codec);
            ValidatorStoreProbe.allocation("header-get", fullHandles, undecorated::getHeader,
                    header -> header.identity().tid().orElseThrow().value().hashCode());
            ValidatorStoreProbe.allocation("full-get", fullHandles, undecorated::get, LegacyValidatorStoreReads::value);
            ValidatorStoreProbe.allocation("full-decode", encodedSamples, codec::decodeObject, LegacyValidatorStoreReads::value);
        }
    }

    private static void verifyPrefix(StoredValueCodec codec, byte[] record) {
        if (record == null) throw new IllegalStateException("Expected at least one object record");
        int prefix = legacyHeaderLength(record);
        if (!codec.decodeObjectHeader(record).equals(codec.decodeObjectHeader(Arrays.copyOf(record, prefix)))) {
            throw new IllegalStateException("Legacy prefix differs from codec header");
        }
        try {
            codec.decodeObjectHeader(Arrays.copyOf(record, prefix - 1));
            throw new IllegalStateException("Legacy prefix exceeds the codec header");
        } catch (UncheckedIOException truncatedAsExpected) {
            // The final byte is still part of the declared type in the header.
        }
    }

    private static long value(StoredValueCodec.StoredObject object) {
        var fields = object.event().object().data().values();
        return switch (fields.values().iterator().next()) {
            case NumberValue number -> number.lexeme().hashCode();
            case Text text -> text.value().hashCode();
            default -> fields.size();
        };
    }

    private static void reportUsage(String stage, CountingStorage storage, Path temp) throws Exception {
        storage.reportIo(stage);
        var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long diskBytes = 0;
        try (var files = Files.walk(temp)) {
            for (var file : files.filter(Files::isRegularFile).toList()) diskBytes += Files.size(file);
        }
        var usage = storage.usage();
        long peakDiskBytes = storage.delegate instanceof MvStoreValidationStorage mv ? mv.peakDiskBytes() : diskBytes;
        System.out.printf("usage\t%s\t%d\t%d\t%d\t%d\t%d\t%d%n", stage, usage.entries(), usage.bytes(),
                diskBytes, peakDiskBytes, heap.getUsed(), heap.getCommitted());
        long entries = 0;
        long bytes = 0;
        for (var table : storage.tables.entrySet()) {
            long count = 0;
            long keyBytes = 0;
            long valueBytes = 0;
            long legacyHeaderBytes = 0;
            long legacyPayloadBytes = 0;
            long legacyHeaderOnly = 0;
            long legacyHeaderOnlyBytes = 0;
            try (var cursor = table.getValue().scan(FIRST_KEY, Optional.empty())) {
                for (var next = cursor.next(); next.isPresent(); next = cursor.next()) {
                    var entry = next.orElseThrow();
                    count++;
                    keyBytes += entry.key().length;
                    valueBytes += entry.value().length;
                    if (table.getKey() == StorageArea.OBJECTS) {
                        int prefix = legacyHeaderLength(entry.value());
                        int headerBytes = prefix + entry.key().length;
                        legacyHeaderBytes += headerBytes;
                        legacyPayloadBytes += entry.value().length - prefix;
                        if (prefix == entry.value().length) {
                            legacyHeaderOnly++;
                            legacyHeaderOnlyBytes += headerBytes;
                        }
                    }
                }
            }
            System.out.printf("area\t%s\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d%n", stage, table.getKey(), count,
                    keyBytes, valueBytes, legacyHeaderBytes, legacyPayloadBytes, legacyHeaderOnly,
                    legacyHeaderOnlyBytes, legacyHeaderBytes - legacyHeaderOnlyBytes);
            entries += count;
            bytes += keyBytes + valueBytes;
        }
        if (entries != usage.entries() || bytes != usage.bytes()) {
            throw new IllegalStateException("Area totals differ from storage usage");
        }
    }

    /** Prefix consumed by B's readObjectHeader, including the root structure tag and declared type. */
    private static int legacyHeaderLength(byte[] value) {
        var bytes = ByteBuffer.wrap(value);
        bytes.position(2 * Long.BYTES);
        skipText(bytes, 2);
        for (int fields : LEGACY_OPTIONAL_FIELDS) {
            int present = bytes.get();
            if (present == 1) skipText(bytes, fields);
            else if (present != 0) throw new IllegalArgumentException("Invalid legacy optional flag");
        }
        skipText(bytes, 1);
        int tag = bytes.get();
        if (tag != 10 && tag != 19) throw new IllegalArgumentException("Invalid legacy object tag");
        skipText(bytes, 1);
        return bytes.position();
    }

    private static void skipText(ByteBuffer bytes, int fields) {
        for (int i = 0; i < fields; i++) {
            int units = bytes.getInt();
            if (units < 0 || units > bytes.remaining() / Character.BYTES) {
                throw new IllegalArgumentException("Invalid legacy text length");
            }
            bytes.position(bytes.position() + units * Character.BYTES);
        }
    }

    private static final class CountingStorage implements ValidationStorage {
        private final ValidationStorage delegate;
        private final EnumMap<StorageArea, ValidationTable> tables = new EnumMap<>(StorageArea.class);
        private final EnumMap<StorageArea, Counts> counts = new EnumMap<>(StorageArea.class);

        CountingStorage(ValidationStorage delegate) {
            this.delegate = delegate;
            for (var area : StorageArea.values()) counts.put(area, new Counts());
        }

        @Override public ValidationTable table(StorageArea area) {
            var table = tables.computeIfAbsent(area, delegate::table);
            var count = counts.get(area);
            return new ValidationTable() {
                @Override public Optional<byte[]> get(byte[] key) {
                    var value = table.get(key);
                    count.gets++;
                    if (value.isPresent()) {
                        count.getHits++;
                        count.getValueBytes += value.orElseThrow().length;
                    }
                    return value;
                }

                @Override public Optional<byte[]> putIfAbsent(byte[] key, byte[] value) {
                    var previous = table.putIfAbsent(key, value);
                    if (previous.isEmpty()) count.write(key, value);
                    return previous;
                }

                @Override public void put(byte[] key, byte[] value) {
                    table.put(key, value);
                    count.write(key, value);
                }

                @Override public EntryCursor scan(byte[] lower, Optional<byte[]> upper) {
                    var scan = table.scan(lower, upper);
                    count.scans++;
                    return new EntryCursor() {
                        @Override public Optional<Entry> next() {
                            var entry = scan.next();
                            if (entry.isPresent()) {
                                count.scanEntries++;
                                count.scanKeyBytes += entry.orElseThrow().key().length;
                                count.scanValueBytes += entry.orElseThrow().value().length;
                            }
                            return entry;
                        }

                        @Override public void close() { scan.close(); }
                    };
                }
            };
        }

        void reportIo(String stage) {
            counts.forEach((area, count) -> {
                System.out.printf("io\t%s\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d%n", stage, area,
                        count.gets, count.getHits, count.getValueBytes, count.scans, count.scanEntries,
                        count.scanKeyBytes, count.scanValueBytes, count.writes, count.writeBytes);
                count.clear();
            });
        }

        @Override public void checkpoint() { delegate.checkpoint(); }

        @Override public StorageUsage usage() { return delegate.usage(); }

        @Override public void close() { delegate.close(); }

        private static final class Counts {
            long gets, getHits, getValueBytes, scans, scanEntries, scanKeyBytes, scanValueBytes, writes, writeBytes;

            void write(byte[] key, byte[] value) {
                writes++;
                writeBytes += (long) key.length + value.length;
            }

            void clear() {
                gets = getHits = getValueBytes = scans = scanEntries = scanKeyBytes = scanValueBytes = writes
                        = writeBytes = 0;
            }
        }
    }
}
