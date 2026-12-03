package guru.interlis.db;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import guru.interlis.model.CollectionType;
import guru.interlis.model.StructureValueType;
import guru.interlis.transfer.AttributeSlot;
import guru.interlis.transfer.TransferPlan;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.Repeated;
import guru.interlis.transfer.TransferValue.Undefined;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;

/** Bounded ili2db JSON encoding for a stored attribute. */
sealed interface DbJsonValue permits DbJsonStructure, DbJsonCollection {
    int MAX_CODE_UNITS = 16_777_216;

    static DbJsonValue describe(TransferPlan plan, AttributeSlot field) {
        if (DbStructureShape.type(plan, field) instanceof CollectionType collection) {
            var element = DbMapping.directCollectionElement(plan, collection);
            if (!(element instanceof StructureValueType)) return DbJsonCollection.describe(plan, field, collection, element);
        }
        return DbJsonStructure.describe(plan, field);
    }

    TransferValue read(JsonReader reader) throws IOException;
    void write(JsonWriter writer, TransferValue value) throws IOException;

    default TransferValue decode(String json, String context) {
        if (json == null) return null;
        if (json.isEmpty() || json.length() > MAX_CODE_UNITS) {
            throw new DbException("Invalid or oversized ili2db JSON at " + context);
        }
        try (var reader = new JsonReader(new StringReader(json))) {
            reader.setStrictness(Strictness.STRICT);
            var value = read(reader);
            requireToken(reader, JsonToken.END_DOCUMENT);
            return value;
        } catch (IOException | IllegalStateException | DbException failure) {
            throw new DbException("Invalid ili2db JSON at " + context + ": " + failure.getMessage(), failure);
        }
    }

    default String encode(TransferValue value, String context) {
        if (value == null || value == Undefined.INSTANCE
                || (value instanceof Repeated repeated && repeated.values().isEmpty())) return null;
        var output = new StringWriter();
        try (var writer = new JsonWriter(output)) {
            writer.setStrictness(Strictness.STRICT);
            write(writer, value);
        } catch (IOException | IllegalStateException | DbException failure) {
            throw new DbException("Cannot encode ili2db JSON at " + context + ": " + failure.getMessage(), failure);
        }
        if (output.getBuffer().length() > MAX_CODE_UNITS) throw new DbException("Oversized ili2db JSON at " + context);
        return output.toString();
    }

    static void requireToken(JsonReader reader, JsonToken expected) throws IOException {
        if (reader.peek() != expected) throw new DbException("Expected " + expected + " at " + reader.getPath());
    }
}
