package guru.interlis.validation;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Optional;

/** Retains every occurrence of an identity in the selected storage backend. */
final class IdentityIndex {
    private static final byte[] EMPTY_VALUE = {};
    private final ValidationTable table;

    IdentityIndex(ValidationStorage storage) {
        table = storage.table(StorageArea.IDENTITIES);
    }

    void addTemporary(long input, String tid, ObjectHandle handle) {
        table.putIfAbsent(temporary(input, tid, handle), EMPTY_VALUE);
    }

    void addStable(String namespace, String value, ObjectHandle handle) {
        var key = stable(namespace, value, Long.BYTES).putLong(handle.ordinal()).array();
        table.putIfAbsent(key, EMPTY_VALUE);
    }

    Lookup temporaryTarget(long input, String tid) {
        return lookup(temporary(input, tid, null));
    }

    Lookup stableTarget(String namespace, String value) {
        return lookup(stable(namespace, value, 0).array());
    }

    void checkStableCollisions(guru.interlis.execution.CancellationToken cancellation,
                               java.util.function.BiConsumer<ObjectHandle, ObjectHandle> collision) {
        byte[] firstKey = null;
        ObjectHandle firstHandle = null;
        try (var entries = table.scan(new byte[]{1}, Optional.of(new byte[]{2}))) {
            for (var next = entries.next(); next.isPresent(); next = entries.next()) {
                cancellation.throwIfCancellationRequested();
                var entry = next.orElseThrow();
                byte[] key = entry.key();
                int prefixLength = key.length - Long.BYTES;
                var handle = suffix(entry, prefixLength);
                if (firstKey != null && Arrays.equals(firstKey, 0, firstKey.length - Long.BYTES, key, 0, prefixLength)) {
                    collision.accept(firstHandle, handle);
                } else {
                    firstKey = key;
                    firstHandle = handle;
                }
            }
        }
    }

    private Lookup lookup(byte[] prefix) {
        try (var entries = table.scan(prefix, Optional.of(exclusiveUpper(prefix)))) {
            var first = entries.next();
            if (first.isEmpty()) {
                return Missing.INSTANCE;
            }
            var handle = suffix(first.orElseThrow(), prefix.length);
            return entries.next().<Lookup>map(second -> new Ambiguous(handle, suffix(second, prefix.length)))
                    .orElseGet(() -> new Found(handle));
        }
    }

    private static ObjectHandle suffix(EntryCursor.Entry entry, int offset) {
        return new ObjectHandle(ByteBuffer.wrap(entry.key(), offset, Long.BYTES).getLong());
    }

    private static byte[] exclusiveUpper(byte[] prefix) {
        byte[] next = prefix.clone();
        int last = next.length - 1;
        while (next[last] == (byte) 0xff) {
            last--;
        }
        next[last]++;
        return Arrays.copyOf(next, last + 1);
    }

    private static byte[] temporary(long input, String value, ObjectHandle handle) {
        int fixed = 1 + Long.BYTES + Integer.BYTES + (handle == null ? 0 : Long.BYTES);
        int largest = Math.addExact(fixed, Math.multiplyExact(Character.BYTES, value.length()));
        var key = new StoredValueCodec.RecordOutput(largest, fixed + value.length());
        key.writeByte(0);
        key.writeLong(input);
        // Temporary identities are addressed by exact prefix. Stable collision scans retain their legacy order.
        key.writeText(value);
        if (handle != null) {
            key.writeLong(handle.ordinal());
        }
        return key.toByteArray();
    }

    private static ByteBuffer stable(String namespace, String value, int suffixBytes) {
        var key = ByteBuffer.allocate(Math.addExact(1 + suffixBytes, Math.addExact(stringSize(namespace), stringSize(value))));
        key.put((byte) 1);
        writeString(key, namespace);
        writeString(key, value);
        return key;
    }

    private static int stringSize(String value) {
        return Math.addExact(Integer.BYTES, Math.multiplyExact(Character.BYTES, value.length()));
    }

    private static void writeString(ByteBuffer key, String value) {
        key.putInt(value.length());
        for (int i = 0; i < value.length(); i++) {
            key.putChar(value.charAt(i));
        }
    }

    sealed interface Lookup permits Found, Missing, Ambiguous { }

    record Found(ObjectHandle handle) implements Lookup { }

    enum Missing implements Lookup { INSTANCE }

    record Ambiguous(ObjectHandle first, ObjectHandle second) implements Lookup { }
}
