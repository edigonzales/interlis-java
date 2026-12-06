package guru.interlis.validation;

import guru.interlis.model.SymbolRef;
import guru.interlis.source.SourceId;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferIdentity;

import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.Set;

/** Maps object handles to a header and, when retained, an independently readable payload. */
final class DatasetObjectStore {
    private final ValidationObjectTable table;
    private final StoredValueCodec codec;
    private final DatasetMetadata metadata;

    DatasetObjectStore(ValidationStorage storage, StoredValueCodec codec, DatasetMetadata metadata) {
        this.table = storage.objects();
        this.codec = codec;
        this.metadata = metadata;
    }

    void add(ObjectHandle handle, long basket, TransferEvent.ObjectEvent event,
             Optional<SourceId> inputSource, Set<SymbolRef> projection) {
        var encoded = codec.encodeObject(handle, basket, event, inputSource, projection);
        if (!table.putIfAbsent(key(handle), encoded.header(), encoded.payload())) {
            throw new ValidationStreamException("Dataset object handle was reused");
        }
    }

    StoredValueCodec.StoredObject get(ObjectHandle handle) {
        var key = key(handle);
        var header = readHeader(handle, key);
        if (header.projected()) {
            throw new ValidationStreamException("Full dataset object payload was not retained");
        }
        return readObject(header, key);
    }

    StoredValueCodec.StoredObjectHeader getHeader(ObjectHandle handle) {
        return readHeader(handle, key(handle));
    }

    private StoredValueCodec.StoredObjectHeader readHeader(ObjectHandle handle, byte[] key) {
        var bytes = table.getHeader(key).orElseThrow(() -> new ValidationStreamException("Unknown dataset object handle"));
        return codec.decodeObjectHeader(handle, bytes);
    }

    TransferIdentity identity(StoredValueCodec.StoredObjectHeader header) {
        return codec.decodeIdentity(header, metadata.basket(header.basket()));
    }

    StoredValueCodec.StoredObject getRetained(ObjectHandle handle) {
        var key = key(handle);
        return readObject(readHeader(handle, key), key);
    }

    StoredValueCodec.StoredObject getRetained(StoredValueCodec.StoredObjectHeader header) {
        return readObject(header, key(header.handle()));
    }

    EntryCursor scan() {
        return table.scanHeaders(new byte[0], Optional.empty());
    }

    EntryCursor scan(ObjectHandle first, long exclusiveUpper) {
        return table.scanHeaders(key(first), Optional.of(ByteBuffer.allocate(Long.BYTES).putLong(exclusiveUpper).array()));
    }

    StoredValueCodec.StoredObject decodeRetained(EntryCursor.Entry entry, StoredValueCodec.StoredObjectHeader header) {
        if (ordinal(entry.key()) != header.handle().ordinal()) {
            throw new ValidationStreamException("Dataset cursor header belongs to another object handle");
        }
        return readObject(header, entry.key());
    }

    private StoredValueCodec.StoredObject readObject(StoredValueCodec.StoredObjectHeader header, byte[] key) {
        var payload = header.hasPayload() ? table.getPayload(key) : Optional.<byte[]>empty();
        return codec.decodeObject(header, payload, metadata.basket(header.basket()));
    }

    StoredValueCodec.StoredObjectHeader decodeHeader(EntryCursor.Entry entry) {
        return codec.decodeObjectHeader(new ObjectHandle(ordinal(entry.key())), entry.value());
    }

    private static long ordinal(byte[] key) {
        if (key.length != Long.BYTES) throw new ValidationStreamException("Invalid dataset object key");
        long ordinal = ByteBuffer.wrap(key).getLong();
        if (ordinal < 1) throw new ValidationStreamException("Invalid dataset object ordinal");
        return ordinal;
    }

    private static byte[] key(ObjectHandle handle) {
        return ByteBuffer.allocate(Long.BYTES).putLong(handle.ordinal()).array();
    }
}
