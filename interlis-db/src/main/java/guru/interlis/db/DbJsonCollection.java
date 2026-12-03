package guru.interlis.db;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import guru.interlis.db.DbMapping.Kind;
import guru.interlis.model.CardinalityUpper;
import guru.interlis.model.CollectionKind;
import guru.interlis.model.CollectionType;
import guru.interlis.model.TypeDescriptor;
import guru.interlis.transfer.AttributeSlot;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.BooleanValue;
import guru.interlis.transfer.TransferValue.NumberValue;
import guru.interlis.transfer.TransferValue.Repeated;

import java.io.IOException;
import java.util.ArrayList;

import static guru.interlis.db.DbJsonValue.requireToken;

/** A direct XTF collection stored as a JSON array of scalar values. */
record DbJsonCollection(Kind kind, TypeDescriptor element, CollectionKind collection, boolean single, String path)
        implements DbJsonValue {
    static DbJsonCollection describe(AttributeSlot field, CollectionType collection, TypeDescriptor element) {
        var kind = DbMapping.scalarKind(element);
        if (kind == null || kind == Kind.XML) {
            throw DbMapping.unsupported("direct JSON collection element at " + field.name().declared());
        }
        return new DbJsonCollection(kind, element, collection.collectionKind(),
                CardinalityUpper.finite(1).equals(collection.cardinality().upper()), field.name().declared().toString());
    }

    @Override
    public TransferValue read(JsonReader reader) throws IOException {
        requireToken(reader, JsonToken.BEGIN_ARRAY);
        reader.beginArray();
        var items = new ArrayList<TransferValue>();
        while (reader.hasNext()) {
            checkCount(items.size() + 1);
            items.add(readElement(reader));
        }
        reader.endArray();
        return items.isEmpty() ? null : new Repeated(collection, items);
    }

    @Override
    public void write(JsonWriter writer, TransferValue value) throws IOException {
        if (!(value instanceof Repeated repeated) || repeated.kind() != collection) {
            throw new DbException("Expected JSON collection at " + path);
        }
        checkCount(repeated.values().size());
        writer.beginArray();
        for (var item : repeated.values()) {
            switch (kind) {
                case BOOLEAN -> writer.value(((BooleanValue) item).value());
                case INTEGER -> writer.value(DbTransfer.integerValue((NumberValue) item, path));
                case BIGINT -> writer.value(DbTransfer.bigIntValue((NumberValue) item, path));
                case DECIMAL -> writer.value(((NumberValue) item).exactValue());
                default -> writer.value(DbScalarText.write(item));
            }
        }
        writer.endArray();
    }

    private TransferValue readElement(JsonReader reader) throws IOException {
        var token = switch (kind) {
            case BOOLEAN -> JsonToken.BOOLEAN;
            case INTEGER, BIGINT, DECIMAL -> JsonToken.NUMBER;
            default -> JsonToken.STRING;
        };
        requireToken(reader, token);
        return switch (kind) {
            case BOOLEAN -> new BooleanValue(reader.nextBoolean());
            case INTEGER -> DbTransfer.readInteger(reader.nextString(), path);
            case BIGINT -> DbTransfer.readBigInt(reader.nextString(), path);
            default -> DbScalarText.read(kind, reader.nextString(), path);
        };
    }

    private void checkCount(int count) {
        if (single && count > 1) throw new DbException("Expected at most one JSON collection element at " + path);
        DbArray.checkCount(count, path);
    }
}
