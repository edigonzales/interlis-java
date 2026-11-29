package guru.interlis.validation;

import guru.interlis.transfer.TransferEvent;

import java.nio.ByteBuffer;
import java.util.Optional;

/** Reuses metadata after ingest has sealed the inputs and baskets. */
final class DatasetMetadata {
    private final ValidationTable records;
    private final ValidationTable temporary;
    private final StoredValueCodec codec;
    private final SubjectSelection subjects;
    private long lastInputOrdinal;
    private StoredValueCodec.StoredInput lastInput;
    private Basket lastBasket;
    private long lastClosedBasketOrdinal;
    private boolean lastBasketClosed;

    DatasetMetadata(ValidationStorage storage, StoredValueCodec codec, SubjectSelection subjects) {
        this.records = storage.table(StorageArea.METADATA);
        this.temporary = storage.table(StorageArea.TEMPORARY);
        this.codec = codec;
        this.subjects = subjects;
    }

    StoredValueCodec.StoredInput input(long ordinal) {
        if (lastInput == null || lastInputOrdinal != ordinal) {
            lastInput = codec.decodeInput(records.get(DatasetValidationSession.metadataKey((byte) 2, ordinal))
                    .orElseThrow(() -> new ValidationStreamException("Missing stored input metadata")));
            lastInputOrdinal = ordinal;
        }
        return lastInput;
    }

    Basket basket(long ordinal) {
        if (lastBasket == null || lastBasket.handle().ordinal() != ordinal) {
            return remember(ordinal, records.get(DatasetValidationSession.metadataKey((byte) 3, ordinal))
                    .orElseThrow(() -> new ValidationStreamException("Missing stored basket metadata")));
        }
        return lastBasket;
    }

    EntryCursor baskets() {
        return records.scan(new byte[]{3}, Optional.of(new byte[]{4}));
    }

    Basket basket(EntryCursor.Entry entry) {
        long ordinal = ByteBuffer.wrap(entry.key()).getLong(1);
        if (lastBasket == null || lastBasket.handle().ordinal() != ordinal) {
            return remember(ordinal, entry.value());
        }
        return lastBasket;
    }

    private Basket remember(long ordinal, byte[] record) {
        var stored = codec.decodeBasket(record);
        var input = input(stored.input());
        lastBasket = new Basket(new BasketHandle(stored.input(), ordinal), stored.event(), input,
                subjects.selects(input.descriptor().role(), stored.event()));
        return lastBasket;
    }

    boolean basketClosed(long ordinal) {
        if (lastClosedBasketOrdinal != ordinal) {
            lastBasketClosed = basket(ordinal).event().consistency() == TransferEvent.Consistency.COMPLETE
                    && temporary.get(DatasetValidationSession.metadataKey((byte) 9, ordinal)).isEmpty();
            lastClosedBasketOrdinal = ordinal;
        }
        return lastBasketClosed;
    }

    void clear() {
        lastBasket = null;
        lastInput = null;
        lastClosedBasketOrdinal = 0;
    }

    record Basket(BasketHandle handle, TransferEvent.StartBasket event, StoredValueCodec.StoredInput input,
                  boolean selected) { }
}
