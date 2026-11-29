package guru.interlis.validation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;

/** Heap storage bounded by logical entry count and total key and value bytes. */
public final class InMemoryValidationStorage implements ValidationStorage {
    private final Map<StorageArea, Table> tables = new EnumMap<>(StorageArea.class);
    private final ObjectTable objects = new ObjectTable();
    private final List<Scan<?>> scans = new ArrayList<>();
    private final long maxEntries;
    private final long maxBytes;
    private long entries;
    private long bytes;
    private boolean closed;

    public InMemoryValidationStorage(long maxEntries, long maxBytes) {
        if (maxEntries < 1 || maxBytes < 1) {
            throw new IllegalArgumentException("Storage limits must be positive");
        }
        this.maxEntries = maxEntries;
        this.maxBytes = maxBytes;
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
    }

    @Override
    public StorageUsage usage() {
        requireOpen();
        return new StorageUsage(entries, bytes);
    }

    @Override
    public void close() {
        closed = true;
        while (!scans.isEmpty()) {
            scans.getLast().close();
        }
        tables.values().forEach(table -> table.index.values.clear());
        tables.clear();
        objects.index.values.clear();
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("Validation storage is closed");
        }
    }

    private void requireCapacity(boolean newEntry, long growth) {
        if (newEntry && entries == maxEntries || growth > maxBytes - bytes) {
            throw new ValidationLimitException("In-memory validation storage budget exceeded");
        }
    }

    private static Optional<byte[]> copy(byte[] value) {
        return value == null ? Optional.empty() : Optional.of(value.clone());
    }

    private final class Table implements ValidationTable {
        private final Index<byte[]> index = new Index<>();

        @Override
        public Optional<byte[]> get(byte[] key) {
            requireOpen();
            return copy(index.values.get(key));
        }

        @Override
        public Optional<byte[]> putIfAbsent(byte[] key, byte[] value) {
            requireOpen();
            Objects.requireNonNull(value, "value");
            var previous = index.values.get(key);
            if (previous != null) {
                return copy(previous);
            }
            put(key, value);
            return Optional.empty();
        }

        @Override
        public void put(byte[] key, byte[] value) {
            requireOpen();
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
            index.requireWritable();
            var previous = index.values.get(key);
            long growth = previous == null ? (long) key.length + value.length : (long) value.length - previous.length;
            requireCapacity(previous == null, growth);
            index.values.put(key.clone(), value.clone());
            if (previous == null) {
                entries++;
            }
            bytes += growth;
        }

        @Override
        public EntryCursor scan(byte[] inclusiveLower, Optional<byte[]> exclusiveUpper) {
            return index.scan(inclusiveLower, exclusiveUpper, Function.identity());
        }
    }

    private record ObjectParts(byte[] header, byte[] payload) { }

    private final class ObjectTable implements ValidationObjectTable {
        private final Index<ObjectParts> index = new Index<>();

        @Override
        public boolean putIfAbsent(byte[] key, byte[] header, Optional<byte[]> payload) {
            requireOpen();
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(header, "header");
            var data = payload.orElse(null);
            if (index.values.containsKey(key)) {
                return false;
            }
            index.requireWritable();
            long growth = (long) key.length + header.length + (data == null ? 0 : data.length);
            requireCapacity(true, growth);
            index.values.put(key.clone(), new ObjectParts(header.clone(), data == null ? null : data.clone()));
            entries++;
            bytes += growth;
            return true;
        }

        @Override
        public Optional<byte[]> getHeader(byte[] key) {
            requireOpen();
            var parts = index.values.get(key);
            return parts == null ? Optional.empty() : copy(parts.header());
        }

        @Override
        public Optional<byte[]> getPayload(byte[] key) {
            requireOpen();
            var parts = index.values.get(key);
            return parts == null ? Optional.empty() : copy(parts.payload());
        }

        @Override
        public EntryCursor scanHeaders(byte[] inclusiveLower, Optional<byte[]> exclusiveUpper) {
            return index.scan(inclusiveLower, exclusiveUpper, ObjectParts::header);
        }
    }

    private final class Index<V> {
        private final TreeMap<byte[], V> values = new TreeMap<>(Arrays::compareUnsigned);
        private int openCursors;

        private void requireWritable() {
            if (openCursors != 0) {
                throw new IllegalStateException("Cannot mutate a table during a scan");
            }
        }

        private EntryCursor scan(byte[] inclusiveLower, Optional<byte[]> exclusiveUpper, Function<V, byte[]> value) {
            requireOpen();
            var lower = inclusiveLower.clone();
            var range = exclusiveUpper.map(upper -> values.subMap(lower, true, upper.clone(), false))
                    .orElseGet(() -> values.tailMap(lower, true));
            var scan = new Scan<>(this, range.entrySet().iterator(), value);
            openCursors++;
            scans.add(scan);
            return scan;
        }
    }

    private final class Scan<V> implements EntryCursor {
        private final Index<V> index;
        private final Function<V, byte[]> value;
        private Iterator<Map.Entry<byte[], V>> iterator;

        private Scan(Index<V> index, Iterator<Map.Entry<byte[], V>> iterator, Function<V, byte[]> value) {
            this.index = index;
            this.iterator = iterator;
            this.value = value;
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
            return Optional.of(new Entry(entry.getKey().clone(), value.apply(entry.getValue()).clone()));
        }

        @Override
        public void close() {
            if (iterator != null) {
                iterator = null;
                index.openCursors--;
                scans.remove(this);
            }
        }
    }
}
