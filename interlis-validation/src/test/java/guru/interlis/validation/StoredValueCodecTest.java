package guru.interlis.validation;

import guru.interlis.model.CollectionKind;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.SnapshotId;
import guru.interlis.model.SymbolId;
import guru.interlis.model.SymbolRef;
import guru.interlis.source.SourceId;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferGeometry.*;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferIdentity.*;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.*;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class StoredValueCodecTest {
    @Test
    void retainsThePathsAndTypedComponentsOfDamagedGeometry() {
        var broken = new InvalidGeometry(List.of(
                new InvalidGeometry.Part(List.of(new InvalidGeometry.Step(InvalidGeometry.Kind.AXIS, 1)),
                        new Invalid("abc", "Invalid ordinate", 7, 16)),
                new InvalidGeometry.Part(List.of(new InvalidGeometry.Step(InvalidGeometry.Kind.AXIS, 2)),
                        new NumberValue("1.0", new BigDecimal("1.0")))));
        var codec = new StoredValueCodec(new SnapshotId("test"), 10_000);
        assertEquals(broken, codec.decode(codec.encode(broken)));
    }

    @Test
    void preservesEveryUtf16CodeUnitAndRejectsTruncatedText() {
        var codec = new StoredValueCodec(new SnapshotId("test"), 20_000);
        for (var text : List.of("", "A\0Z", "café ÿ", "漢字€", "\uD83D\uDE80", "\uD800x", "x\uDC00")) {
            var value = new Text(text);
            assertEquals(value, codec.decode(codec.encode(value)));
        }

        byte[] encoded = {1, 0, 0, 0, 2, 0, (byte) 0xe9, 0x6f, 0x22};
        assertArrayEquals(encoded, codec.encode(new Text("é漢")));
        assertEquals(new Text("é漢"), codec.decode(encoded));
        var failure = assertThrows(UncheckedIOException.class,
                () -> codec.decode(Arrays.copyOf(encoded, encoded.length - 1)));
        assertEquals("Truncated stored text", failure.getCause().getMessage());
    }

    @Test
    void preservesSignedDecimalsAtStoredIntegerBoundaries() {
        var codec = new StoredValueCodec(new SnapshotId("test"), 20_000);
        for (var unscaled : List.of("-9223372036854775809", "-9223372036854775808", "-129", "-128", "-1",
                "0", "127", "128", "255", "9223372036854775807", "9223372036854775808")) {
            for (int scale : new int[]{-2, 0, 4}) {
                var decimal = new BigDecimal(new BigInteger(unscaled), scale);
                var value = new NumberValue(decimal.toString(), decimal);
                assertEquals(value, codec.decode(codec.encode(value)));
            }
        }
    }

    @Test
    void readsTheObjectHeaderIndependentlyOfItsValues() {
        var snapshot = new SnapshotId("test");
        var codec = new StoredValueCodec(snapshot, 20_000);
        var type = new SymbolRef(snapshot, new SymbolId("structure"));
        var slot = new SymbolRef(snapshot, new SymbolId("location"));
        var number = new NumberValue("1.000E+2", new BigDecimal("100.0"));
        var data = new Structured(type, Map.of(slot, new Coordinate(List.of(number, number))));
        var identity = new TransferIdentity(new BasketId("current", IdOrigin.SOURCE),
                Optional.of(new BasketId("original", IdOrigin.SOURCE)),
                Optional.of(new TransferId("tid", IdOrigin.SYNTHETIC)),
                Optional.of(new ObjectOid("space:ABC")), Optional.of(new SourceId("file:///transfer.xtf")));
        var operation = Optional.of(TransferEvent.Operation.UPDATE);
        var consistency = TransferEvent.Consistency.INCOMPLETE;
        var stored = new StoredValueCodec.StoredObject(2, 7,
                new TransferEvent.ObjectEvent(new TransferObject(identity, data), operation, consistency));
        byte[] encoded = codec.encodeObject(stored);

        assertEquals(stored, codec.decodeObject(encoded));
        var header = new StoredValueCodec.StoredObjectHeader(2, 7, identity, operation, consistency, type, false);
        assertEquals(header, codec.decodeObjectHeader(encoded));

        byte[] truncatedValues = Arrays.copyOf(encoded, encoded.length - 1);
        assertEquals(header, codec.decodeObjectHeader(truncatedValues));
        assertThrows(UncheckedIOException.class, () -> codec.decodeObject(truncatedValues));
        assertThrows(UncheckedIOException.class, () -> codec.decodeObject(Arrays.copyOf(encoded, encoded.length + 1)));

        byte[] wrongRoot = encoded.clone();
        wrongRoot[encoded.length - codec.encode(data).length] = 0;
        assertThrows(UncheckedIOException.class, () -> codec.decodeObjectHeader(wrongRoot));
        assertThrows(ValidationLimitException.class,
                () -> new StoredValueCodec(snapshot, encoded.length - 1).decodeObjectHeader(encoded));
    }

    @Test
    void retainsMalformedOccurrencesInProjectedObjectsAndLinkEndpoints() {
        var snapshot = new SnapshotId("test");
        var codec = new StoredValueCodec(snapshot, 20_000);
        var type = new SymbolRef(snapshot, new SymbolId("object"));
        var measures = new SymbolRef(snapshot, new SymbolId("measures"));
        var role = new SymbolRef(snapshot, new SymbolId("role"));
        var invalid = new Invalid("aßc", "Expected decimal", 23, 5);
        var number = new NumberValue("1.25", new BigDecimal("1.25"));
        var values = new Repeated(CollectionKind.LIST, List.of(number, invalid, number));
        var invalidOrder = new Invalid("-0", "Expected positive position", 35, 16);
        var reference = new Reference(new TransferId("target", IdOrigin.SOURCE), Optional.empty(),
                false, Optional.empty(), Optional.of(invalidOrder));
        var data = new Structured(type, Map.of(measures, values, role, reference));
        var identity = new TransferIdentity(new BasketId("b", IdOrigin.SOURCE), Optional.empty(),
                Optional.of(new TransferId("source", IdOrigin.SOURCE)), Optional.empty(), Optional.empty());
        var event = new TransferEvent.ObjectEvent(new TransferObject(identity, data), Optional.empty(),
                TransferEvent.Consistency.COMPLETE);
        var stored = new StoredValueCodec.StoredObject(1, 2, event);
        assertEquals(stored, codec.decodeObject(codec.encodeObject(stored)));
        var projected = codec.decodeRetainedObject(codec.encodeProjection(stored, java.util.Set.of(measures, role)));
        assertTrue(projected.projected());
        assertEquals(event, projected.event());

        var components = new LinkedHashMap<String, Invalid>();
        components.put("REF", new Invalid("bad/id", "Invalid reference target", 35, 16));
        components.put("ORDER_POS", invalidOrder);
        var invalidReference = new InvalidReference(components);
        for (var endpoint : List.<TransferValue>of(invalidReference, reference)) {
            var link = new RelationProjector.Link(new ObjectHandle(3), type, Optional.empty(),
                    List.of(new RelationProjector.Endpoint(role, Optional.of(endpoint), Optional.empty())));
            assertEquals(link, codec.decodeLink(codec.encodeLink(link)));
        }
        var decodedReference = assertInstanceOf(InvalidReference.class, codec.decode(codec.encode(invalidReference)));
        assertEquals(List.of("REF", "ORDER_POS"), List.copyOf(decodedReference.components().keySet()));
    }

    @Test
    void retainsExactValuesAndInvalidButDecodableGeometry() {
        var snapshot = new SnapshotId("test");
        var codec = new StoredValueCodec(snapshot, 20_000);
        var type = new SymbolRef(snapshot, new SymbolId("structure"));
        var slot = new SymbolRef(snapshot, new SymbolId("slot"));
        var undefined = new Structured(type, Map.of(slot, Undefined.INSTANCE));
        var missing = new Structured(type, Map.of());
        var number = new NumberValue("1.000E+2", new BigDecimal("100.0"));
        var point = new Coordinate(List.of(number, number));
        var curve = new Polyline(List.of(new CurvePart(point, List.of(new Straight(point),
                new Arc(point, point, Optional.of(new ArcRadius(number, RadiusConvention.POSITIVE_SELECTED_BY_SUPPORT)))))), Optional.of(undefined));
        var surface = new Surface(new Ring(List.of(curve)), List.of(new Ring(List.of(curve))));
        var fields = new LinkedHashMap<SymbolRef, TransferValue>();
        fields.put(slot, Undefined.INSTANCE);
        fields.put(new SymbolRef(snapshot, new SymbolId("duplicate")), new Repeated(CollectionKind.BAG,
                List.of(number, number, new XmlFragment("<p:x/>", Map.of("p", "urn:test")), missing)));
        var values = List.<TransferValue>of(
                Undefined.INSTANCE, new Text(""), new BooleanValue(false), number, new Enumeration(List.of("a", "b")),
                new Binary(new byte[]{1, 0, -1}), new Oid("space:ABC"), new ClassName(QualifiedName.of("A", "B")),
                new AttributePath(QualifiedName.of("A", "B", "c")), new Structured(type, fields),
                new Reference(new TransferId("id", IdOrigin.SYNTHETIC),
                        Optional.of(new BasketId("other", IdOrigin.SOURCE)), true, Optional.of(BigInteger.TEN)),
                new Reference(new ObjectOid("space:ABC"), Optional.empty(), false, Optional.empty()),
                point, new MultiCoordinate(List.of(point)), curve, new MultiPolyline(List.of(curve)),
                surface, new MultiSurface(List.of(surface)));
        for (var value : values) {
            byte[] encoded = codec.encode(value);
            var decoded = codec.decode(encoded);
            assertEquals(value, decoded);
            assertArrayEquals(encoded, codec.encode(decoded));
            assertThrows(UncheckedIOException.class, () -> codec.decode(Arrays.copyOf(encoded, encoded.length - 1)));
        }
        assertNotEquals(codec.decode(codec.encode(undefined)), codec.decode(codec.encode(missing)));
        assertThrows(ValidationLimitException.class, () -> new StoredValueCodec(snapshot, 8).encode(number));
    }
}
