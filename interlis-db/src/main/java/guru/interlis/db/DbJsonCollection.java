package guru.interlis.db;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import guru.interlis.db.DbMapping.Kind;
import guru.interlis.model.CardinalityUpper;
import guru.interlis.model.CollectionKind;
import guru.interlis.model.CollectionType;
import guru.interlis.model.ReferenceType;
import guru.interlis.model.SymbolRef;
import guru.interlis.model.TypeDescriptor;
import guru.interlis.transfer.AttributeSlot;
import guru.interlis.transfer.TransferIdentity.BasketId;
import guru.interlis.transfer.TransferIdentity.IdOrigin;
import guru.interlis.transfer.TransferIdentity.ObjectKey;
import guru.interlis.transfer.TransferIdentity.ObjectOid;
import guru.interlis.transfer.TransferIdentity.TransferId;
import guru.interlis.transfer.TransferPlan;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.BooleanValue;
import guru.interlis.transfer.TransferValue.NumberValue;
import guru.interlis.transfer.TransferValue.Reference;
import guru.interlis.transfer.TransferValue.Repeated;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Optional;

import static guru.interlis.db.DbJsonValue.requireToken;

/** A direct XTF collection stored as a JSON array of scalar or reference values. */
record DbJsonCollection(Kind kind, TypeDescriptor element, CollectionKind collection,
                        boolean single, boolean referenceOid, String path)
        implements DbJsonValue {
    static DbJsonCollection describe(TransferPlan plan, AttributeSlot field, CollectionType collection, TypeDescriptor element) {
        boolean referenceOid = false;
        var kind = DbMapping.scalarKind(element);
        if (element instanceof ReferenceType reference) {
            var target = reference.target().map(id -> new SymbolRef(plan.snapshotId(), id)).flatMap(plan::object)
                    .orElseThrow(() -> DbMapping.unsupported("JSON reference target at " + field.name().declared()));
            referenceOid = DbMapping.oidDomain(plan, target).isPresent();
            kind = Kind.REFERENCE;
        }
        if (kind == null || kind == Kind.XML) {
            throw DbMapping.unsupported("direct JSON collection element at " + field.name().declared());
        }
        return new DbJsonCollection(kind, element, collection.collectionKind(),
                CardinalityUpper.finite(1).equals(collection.cardinality().upper()), referenceOid, field.name().declared().toString());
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
                case REFERENCE -> writeReference(writer, (Reference) item);
                default -> writer.value(DbScalarText.write(item));
            }
        }
        writer.endArray();
    }

    private TransferValue readElement(JsonReader reader) throws IOException {
        if (kind == Kind.REFERENCE) return readReference(reader);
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

    private Reference readReference(JsonReader reader) throws IOException {
        requireToken(reader, JsonToken.BEGIN_OBJECT);
        reader.beginObject();
        String tid = null;
        String basket = null;
        String type = null;
        var seen = new HashSet<String>();
        while (reader.hasNext()) {
            String field = reader.nextName();
            if (!seen.add(field)) throw new DbException("Duplicate JSON reference member " + field + " at " + path);
            requireToken(reader, JsonToken.STRING);
            switch (field) {
                case "@type" -> type = reader.nextString();
                case "@ref" -> tid = reader.nextString();
                case "@refbid" -> basket = reader.nextString();
                default -> throw new DbException("Unknown JSON reference member " + field + " at " + path);
            }
        }
        reader.endObject();
        if (!"REF".equals(type) || tid == null || tid.isEmpty() || "".equals(basket)) {
            throw new DbException("Invalid JSON reference at " + path);
        }
        ObjectKey target = referenceOid ? new ObjectOid(tid) : new TransferId(tid, IdOrigin.SOURCE);
        return new Reference(target, Optional.ofNullable(basket).map(bid -> new BasketId(bid, IdOrigin.SOURCE)),
                ((ReferenceType) element).external(), Optional.empty());
    }

    private void writeReference(JsonWriter writer, Reference reference) throws IOException {
        if (reference.external() != ((ReferenceType) element).external() || reference.orderPosition().isPresent()
                || (reference.target() instanceof ObjectOid) != referenceOid) {
            throw new DbException("Unsupported JSON reference at " + path);
        }
        writer.beginObject();
        writer.name("@type").value("REF");
        if (reference.targetBasket().isPresent()) writer.name("@refbid").value(reference.targetBasket().orElseThrow().value());
        writer.name("@ref").value(reference.target().value());
        writer.endObject();
    }

    private void checkCount(int count) {
        if (single && count > 1) throw new DbException("Expected at most one JSON collection element at " + path);
        DbArray.checkCount(count, path);
    }
}
