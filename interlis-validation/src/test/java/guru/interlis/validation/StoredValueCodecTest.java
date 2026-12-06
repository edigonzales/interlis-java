package guru.interlis.validation;

import guru.interlis.execution.OperationCancelledException;
import guru.interlis.model.CollectionKind;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.SnapshotId;
import guru.interlis.model.SymbolId;
import guru.interlis.model.SymbolRef;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceRevision;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferGeometry.*;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferIdentity.*;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferReader.XtfEncoding;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.*;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static guru.interlis.validation.DatasetRuleTestSupport.plan;
import static guru.interlis.validation.DatasetRuleTestSupport.type;
import static guru.interlis.validation.ValidationPlannerTest.compile;
import static guru.interlis.validation.ValidationPlannerTest.transfer;
import static org.junit.jupiter.api.Assertions.*;

class StoredValueCodecTest {
    @Test
    void roundTripsARecordPastTheFormerRecordByteQuota() {
        var field = new TransferValue.Text("a".repeat(1_048_576));
        var values = new TransferValue.Repeated(CollectionKind.LIST, java.util.Collections.nCopies(17, field));
        var codec = new StoredValueCodec(PLAN);
        byte[] bytes = codec.encode(values);
        assertTrue(bytes.length > 16 * 1_048_576);
        assertEquals(values, codec.decode(bytes));
    }

    @Test
    void resumesScalarFieldsInStoredOrderAfterANestedCollection() {
        var plan = plan("""
                STRUCTURE Child = note : TEXT; END Child;
                STRUCTURE Parent =
                  firstText : TEXT;
                  children : LIST {0..*} OF Child;
                  lastText : TEXT;
                END Parent;
                CLASS Item = data : Parent; END Item;
                """);
        var parent = type(plan, "Parent");
        var child = type(plan, "Child");
        var note = slot(plan, child, "note");
        var fields = new LinkedHashMap<SymbolRef, TransferValue>();
        fields.put(slot(plan, parent, "firstText"), new Text("before"));
        fields.put(slot(plan, parent, "children"), new Repeated(CollectionKind.LIST, List.of(
                new Structured(child, Map.of(note, new Text("first child"))),
                new Structured(child, Map.of(note, new Text("second child"))))));
        fields.put(slot(plan, parent, "lastText"), new Text("after"));
        var value = new Structured(parent, fields);
        var codec = new StoredValueCodec(plan);

        var decoded = assertInstanceOf(Structured.class, codec.decode(codec.encode(value)));
        assertEquals(value, decoded);
        assertEquals(List.copyOf(fields.keySet()), List.copyOf(decoded.values().keySet()));
    }

    @Test
    void cancelsBeforeCompletingAnEmptyStoredStructure() {
        var codec = new StoredValueCodec(PLAN);
        byte[] bytes = codec.encode(new Structured(type(PLAN, "Detail"), Map.of()));
        codec.cancellation(() -> true);
        assertThrows(OperationCancelledException.class, () -> codec.decode(bytes));
    }

    private static final ValidationPlan PLAN = plan("""
            STRUCTURE Detail = note : TEXT*80; END Detail;
            CLASS Shape =
              location : COORD 0..1000, 0..1000;
              details : BAG {0..*} OF Detail;
            END Shape;
            CLASS Target = END Target;
            CLASS Item = END Item;
            ASSOCIATION Link =
              parent -- {0..*} Target;
              items (ORDERED) -- {0..*} Item;
              measures : LIST {0..*} OF 0.00..1000.00;
            END Link;
            """);

    @Test
    void retainsThePathsAndTypedComponentsOfDamagedGeometry() {
        var broken = new InvalidGeometry(List.of(
                new InvalidGeometry.Part(List.of(new InvalidGeometry.Step(InvalidGeometry.Kind.AXIS, 1)),
                        new Invalid("abc", "Invalid ordinate", 7, 16)),
                new InvalidGeometry.Part(List.of(new InvalidGeometry.Step(InvalidGeometry.Kind.AXIS, 2)),
                        new NumberValue("1.0", new BigDecimal("1.0")))));
        var codec = new StoredValueCodec(PLAN);
        assertEquals(broken, codec.decode(codec.encode(broken)));
    }

    @Test
    void preservesEveryUtf16CodeUnitAndRejectsTruncatedText() {
        var codec = new StoredValueCodec(PLAN);
        for (var text : List.of("", "A\0Z", "café ÿ", "漢字€", "e\u0301", "\uD83D\uDE80", "\uD800x", "x\uDC00",
                "é".repeat(65_537), "漢".repeat(65_537))) {
            var value = new Text(text);
            assertEquals(value, codec.decode(codec.encode(value)));
        }

        assertNotEquals(codec.decode(codec.encode(new Text("e\u0301"))), codec.decode(codec.encode(new Text("é"))));
        var latin = codec.encode(new Text("éÿ"));
        var utf16 = codec.encode(new Text("é漢"));
        assertEquals(2, utf16.length - latin.length);
        for (var encoded : List.of(latin, utf16)) {
            var failure = assertThrows(UncheckedIOException.class,
                    () -> codec.decode(Arrays.copyOf(encoded, encoded.length - 1)));
            assertEquals("Truncated stored text", failure.getCause().getMessage());
        }
    }

    @Test
    void preservesSignedDecimalsAtStoredIntegerBoundaries() {
        var codec = new StoredValueCodec(PLAN);
        for (var unscaled : List.of("-9223372036854775809", "-9223372036854775808", "-129", "-128", "-1",
                "0", "127", "128", "255", "9223372036854775807", "9223372036854775808",
                "-2147483649", "-2147483648", "-32769", "-32768", "32767", "32768", "2147483647", "2147483648")) {
            for (int scale : new int[]{Integer.MIN_VALUE, -2, 0, 4, Integer.MAX_VALUE}) {
                var decimal = new BigDecimal(new BigInteger(unscaled), scale);
                var value = new NumberValue(decimal.toString(), decimal);
                assertEquals(value, codec.decode(codec.encode(value)));
            }
        }
        for (var lexeme : List.of("+01.200", "1.200", "12.00E-1")) {
            var value = new NumberValue(lexeme, new BigDecimal("1.200"));
            assertEquals(value, codec.decode(codec.encode(value)));
        }
    }

    @Test
    void readsTheObjectHeaderIndependentlyOfItsValues() {
        var codec = new StoredValueCodec(PLAN);
        var handle = new ObjectHandle(3);
        var type = type(PLAN, "Shape");
        var slot = slot(PLAN, type, "location");
        var number = new NumberValue("1.000E+2", new BigDecimal("100.0"));
        var detail = type(PLAN, "Detail");
        var note = new Structured(detail, Map.of(slot(PLAN, detail, "note"),
                new Text("Survey marker visible from the field road near the eastern fence.")));
        var data = new Structured(type, Map.of(slot, new Coordinate(List.of(number, number)),
                slot(PLAN, type, "details"), new Repeated(CollectionKind.BAG, java.util.Collections.nCopies(1_000, note))));
        var identity = new TransferIdentity(new BasketId("current", IdOrigin.SOURCE),
                Optional.of(new BasketId("original", IdOrigin.SOURCE)),
                Optional.of(new TransferId("tid", IdOrigin.SYNTHETIC)),
                Optional.of(new ObjectOid("space:ABC")), Optional.of(new SourceId("file:///transfer.xtf")));
        var consistency = TransferEvent.Consistency.INCOMPLETE;
        var event = new TransferEvent.ObjectEvent(new TransferObject(identity, data), Optional.empty(), consistency);
        var context = basket(2, 7, identity.currentBasket(), identity.source());
        var encoded = codec.encodeObject(handle, 7, event, identity.source(), null);
        var header = codec.decodeObjectHeader(handle, encoded.header());
        var payload = encoded.payload().orElseThrow();
        assertTrue(payload.length > 64 * 1024);

        assertEquals(handle, header.handle());
        assertEquals(7, header.basket());
        assertEquals(type, header.type());
        assertEquals(consistency, header.consistency());
        assertFalse(header.projected());
        assertTrue(header.hasPayload());
        assertEquals(identity, codec.decodeIdentity(header, context));
        assertEquals(new StoredValueCodec.StoredObject(context, event, false),
                codec.decodeObject(header, encoded.payload(), context));

        var truncatedValues = Optional.of(Arrays.copyOf(payload, payload.length - 1));
        assertThrows(UncheckedIOException.class, () -> codec.decodeObject(header, truncatedValues, context));
        assertThrows(UncheckedIOException.class, () -> codec.decodeObject(header,
                Optional.of(Arrays.copyOf(payload, payload.length + 1)), context));
        assertThrows(ValidationStreamException.class, () -> codec.decodeObject(header, Optional.empty(), context));
        assertThrows(UncheckedIOException.class, () -> codec.decodeObjectHeader(new ObjectHandle(4), encoded.header()));
        var foreignPayload = payload.clone();
        ByteBuffer.wrap(foreignPayload).putLong(1, 4);
        assertThrows(UncheckedIOException.class, () -> codec.decodeObject(header, Optional.of(foreignPayload), context));
        assertThrows(ValidationStreamException.class,
                () -> codec.decodeIdentity(header, basket(2, 8, identity.currentBasket(), identity.source())));

        int flagsOffset = 1 + 2 * Long.BYTES + Integer.BYTES;
        for (int reservedBit : new int[]{0x0400, 0x8000}) {
            var invalidFlags = encoded.header().clone();
            var bytes = ByteBuffer.wrap(invalidFlags);
            bytes.putShort(flagsOffset, (short) (bytes.getShort(flagsOffset) | reservedBit));
            assertThrows(UncheckedIOException.class, () -> codec.decodeObjectHeader(handle, invalidFlags));
        }
        assertThrows(UncheckedIOException.class, () -> codec.decodeObjectHeader(handle, payload));
        assertThrows(UncheckedIOException.class, () -> codec.decodeObject(header, Optional.of(encoded.header()), context));

    }

    @Test
    void distinguishesAnEmptyFullObjectFromEmptyAndNonemptyProjections() {
        var codec = new StoredValueCodec(PLAN);
        var handle = new ObjectHandle(1);
        var context = basket(1, 1, new BasketId("b", IdOrigin.SOURCE), Optional.empty());
        var data = new Structured(type(PLAN, "Shape"), Map.of());
        var id = new TransferIdentity(context.event().id(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty());
        var event = new TransferEvent.ObjectEvent(new TransferObject(id, data), Optional.empty(),
                TransferEvent.Consistency.COMPLETE);

        var full = codec.encodeObject(handle, 1, event, Optional.empty(), null);
        var fullHeader = codec.decodeObjectHeader(handle, full.header());
        assertFalse(fullHeader.projected());
        assertTrue(fullHeader.hasPayload());
        assertTrue(full.payload().isPresent());
        assertEquals(new StoredValueCodec.StoredObject(context, event, false),
                codec.decodeObject(fullHeader, full.payload(), context));

        var projection = codec.encodeObject(handle, 1, event, Optional.empty(), Set.of());
        var projectionHeader = codec.decodeObjectHeader(handle, projection.header());
        assertTrue(projectionHeader.projected());
        assertFalse(projectionHeader.hasPayload());
        assertTrue(projection.payload().isEmpty());
        assertEquals(new StoredValueCodec.StoredObject(context, event, true),
                codec.decodeObject(projectionHeader, projection.payload(), context));
        assertThrows(ValidationStreamException.class, () -> codec.decodeObject(projectionHeader, full.payload(), context));

        var location = slot(PLAN, data.type(), "location");
        var populated = new TransferEvent.ObjectEvent(new TransferObject(id,
                new Structured(data.type(), Map.of(location, Undefined.INSTANCE))), Optional.empty(), event.consistency());
        var nonempty = codec.encodeObject(handle, 1, populated, Optional.empty(), Set.of(location));
        var nonemptyHeader = codec.decodeObjectHeader(handle, nonempty.header());
        assertTrue(nonemptyHeader.projected());
        assertTrue(nonemptyHeader.hasPayload());
        assertThrows(UncheckedIOException.class, () -> codec.decodeObject(nonemptyHeader, full.payload(), context));
    }

    @Test
    void retainsMalformedOccurrencesInProjectedObjectsAndLinkEndpoints() {
        var codec = new StoredValueCodec(PLAN);
        var association = type(PLAN, "Link");
        var measures = slot(PLAN, association, "measures");
        var role = slot(PLAN, association, "items");
        var invalid = new Invalid("aßc", "Expected decimal", 23, 5);
        var number = new NumberValue("1.25", new BigDecimal("1.25"));
        var values = new Repeated(CollectionKind.LIST, List.of(number, invalid, number));
        var invalidOrder = new Invalid("-0", "Expected positive position", 35, 16);
        var reference = new Reference(new TransferId("target", IdOrigin.SOURCE), Optional.empty(),
                false, Optional.empty(), Optional.of(invalidOrder));
        var data = new Structured(association, Map.of(measures, values, role, reference));
        var identity = new TransferIdentity(new BasketId("b", IdOrigin.SOURCE), Optional.empty(),
                Optional.of(new TransferId("source", IdOrigin.SOURCE)), Optional.empty(), Optional.empty());
        var event = new TransferEvent.ObjectEvent(new TransferObject(identity, data), Optional.empty(),
                TransferEvent.Consistency.COMPLETE);
        var context = basket(1, 2, identity.currentBasket(), identity.source());
        var handle = new ObjectHandle(1);
        var full = codec.encodeObject(handle, 2, event, identity.source(), null);
        assertEquals(new StoredValueCodec.StoredObject(context, event, false),
                codec.decodeObject(codec.decodeObjectHeader(handle, full.header()), full.payload(), context));
        var projection = codec.encodeObject(handle, 2, event, identity.source(), Set.of(measures, role));
        var projected = codec.decodeObject(codec.decodeObjectHeader(handle, projection.header()), projection.payload(), context);
        assertTrue(projected.projected());
        assertEquals(event, projected.event());

        var components = new LinkedHashMap<String, Invalid>();
        components.put("REF", new Invalid("bad/id", "Invalid reference target", 35, 16));
        components.put("ORDER_POS", invalidOrder);
        var invalidReference = new InvalidReference(components);
        for (var endpoint : List.<TransferValue>of(invalidReference, reference)) {
            var link = new RelationProjector.Link(new ObjectHandle(3), association, Optional.empty(),
                    List.of(new RelationProjector.Endpoint(role, Optional.of(endpoint), Optional.empty())));
            assertEquals(link, codec.decodeLink(codec.encodeLink(link)));
        }
        var decodedReference = assertInstanceOf(InvalidReference.class, codec.decode(codec.encode(invalidReference)));
        assertEquals(List.of("REF", "ORDER_POS"), List.copyOf(decodedReference.components().keySet()));
    }

    @Test
    void retainsExactValuesAndInvalidButDecodableGeometry() {
        var codec = new StoredValueCodec(PLAN);
        var type = type(PLAN, "Shape");
        var slot = slot(PLAN, type, "location");
        var undefined = new Structured(type, Map.of(slot, Undefined.INSTANCE));
        var missing = new Structured(type, Map.of());
        var number = new NumberValue("1.000E+2", new BigDecimal("100.0"));
        var point = new Coordinate(List.of(number, number));
        var signedRadius = new ArcRadius(new NumberValue("-2.00", new BigDecimal("-2.00")),
                RadiusConvention.SIGNED_CLOCKWISE);
        var detail = type(PLAN, "Detail");
        var lineAttributes = new Structured(detail, Map.of(slot(PLAN, detail, "note"), new Text("field survey")));
        var curve = new Polyline(List.of(
                new CurvePart(point, List.of(new Straight(point), new Arc(point, point,
                        Optional.of(new ArcRadius(number, RadiusConvention.POSITIVE_SELECTED_BY_SUPPORT))))),
                new CurvePart(point, List.of(new Arc(point, point, Optional.of(signedRadius)),
                        new Arc(point, point, Optional.empty())))), Optional.of(lineAttributes));
        var surface = new Surface(new Ring(List.of(curve)), List.of(new Ring(List.of(curve))));
        var fields = new LinkedHashMap<SymbolRef, TransferValue>();
        fields.put(slot, Undefined.INSTANCE);
        fields.put(slot(PLAN, type, "details"), new Repeated(CollectionKind.BAG,
                List.of(number, number, new XmlFragment("<p:x q:id=\"1\"/>", Map.of("p", "urn:test", "q", "urn:id")),
                        missing)));
        var values = List.<TransferValue>of(
                Undefined.INSTANCE, new Text(""), new BooleanValue(false), new BooleanValue(true), number,
                new Enumeration(List.of("a", "b")),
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
    }

    @Test
    void preservesDeclaredTranslatedAndInheritedSymbolsAcrossRecordKinds() {
        var schema = compile("""
                INTERLIS 2.4;
                MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
                  DOMAIN GenericPoint (GENERIC) = COORD NUMERIC, NUMERIC;
                         ConcretePoint = COORD 0..100, 0..100;
                  CONTEXT Standard = GenericPoint = ConcretePoint;
                  TOPIC Data =
                    CLASS Base = note : TEXT; position : GenericPoint; END Base;
                    CLASS Item EXTENDS Base = label : TEXT; END Item;
                  END Data;
                END Checks.
                MODEL French (fr) AT "https://example.org/checks" VERSION "1" TRANSLATION OF Checks["1"] =
                  DOMAIN PointGenerique (GENERIC) = COORD NUMERIC, NUMERIC;
                         PointConcret = COORD 0..100, 0..100;
                  CONTEXT Defaut = PointGenerique = PointConcret;
                  TOPIC Donnees =
                    CLASS Base = texte : TEXT; lieu : PointGenerique; END Base;
                    CLASS Objet EXTENDS Base = etiquette : TEXT; END Objet;
                  END Donnees;
                END French.
                """, new SourceRevision(1), "Checks", "French");
        var plan = assertInstanceOf(ValidationPlanningResult.Ready.class,
                ValidationPlanner.plan(transfer(schema), ValidationProfile.DATASET)).plan();
        var codec = new StoredValueCodec(plan);
        var original = declared(plan, "Checks", "Data", "Item");
        var translated = declared(plan, "French", "Donnees", "Objet");
        var originalNote = slot(plan, original, "note");
        var translatedNote = slot(plan, translated, "texte");
        assertEquals(declared(plan, "Checks", "Data", "Base", "note"), originalNote);
        assertEquals(declared(plan, "French", "Donnees", "Base", "texte"), translatedNote);
        assertNotEquals(original, translated);
        assertNotEquals(originalNote, translatedNote);

        for (var objectType : List.of(original, translated)) {
            var fields = new LinkedHashMap<SymbolRef, TransferValue>();
            for (var field : plan.transferPlan().object(objectType).orElseThrow().slots()) {
                fields.put(field.symbol(), Undefined.INSTANCE);
            }
            var value = new Structured(objectType, fields);
            var encoded = codec.encode(value);
            var decoded = assertInstanceOf(Structured.class, codec.decode(encoded));
            var decodedAgain = assertInstanceOf(Structured.class, codec.decode(encoded));
            assertEquals(value, decoded);
            assertEquals(List.copyOf(fields.keySet()), List.copyOf(decoded.values().keySet()));
            assertSame(decoded.type(), decodedAgain.type());
            assertSame(decoded.values().keySet().iterator().next(), decodedAgain.values().keySet().iterator().next());
        }

        var models = List.of(new TransferEvent.ModelDeclaration(declared(plan, "French"), LanguageVersion.ILI24,
                        Optional.of("1"), Optional.of("https://example.org/checks")),
                new TransferEvent.ModelDeclaration(declared(plan, "Checks"), LanguageVersion.ILI24,
                        Optional.empty(), Optional.empty()));
        var header = new TransferEvent.StartTransfer(Optional.of(new SourceId("file:///transfer.xtf")),
                Optional.of("sender"), Optional.of("comment"), models);
        var descriptor = new InputDescriptor(new InputId("input"), InputRole.REFERENCE);
        var namespaces = Map.of("space", QualifiedName.of("Checks", "ConcretePoint"));
        var encoding = Optional.of(XtfEncoding.XTF24);
        var input = codec.encodeInput(descriptor, header, namespaces, encoding);
        var decodedInput = codec.decodeInput(input);
        assertEquals(new StoredValueCodec.StoredInput(descriptor, header, namespaces, encoding), decodedInput);
        assertSame(decodedInput.header().models().getFirst().model(),
                codec.decodeInput(input).header().models().getFirst().model());

        var bindings = List.of(new TransferEvent.DomainBinding(declared(plan, "French", "PointGenerique"),
                declared(plan, "French", "PointConcret")));
        var basket = new TransferEvent.StartBasket(new BasketId("basket", IdOrigin.SYNTHETIC),
                declared(plan, "French", "Donnees"), List.of(), TransferEvent.BasketKind.UPDATE,
                TransferEvent.Consistency.ADAPTED, Optional.of("before"), Optional.of("after"),
                Optional.of("space:oid"), bindings);
        var encodedBasket = codec.encodeBasket(3, basket);
        var decodedBasket = codec.decodeBasket(encodedBasket);
        assertEquals(new StoredValueCodec.StoredBasket(3, basket), decodedBasket);
        var decodedAgain = codec.decodeBasket(encodedBasket).event();
        assertSame(decodedBasket.event().topic(), decodedAgain.topic());
        assertSame(decodedBasket.event().domainBindings().getFirst().generic(),
                decodedAgain.domainBindings().getFirst().generic());
        assertSame(decodedBasket.event().domainBindings().getFirst().concrete(),
                decodedAgain.domainBindings().getFirst().concrete());
    }

    @Test
    void rejectsUnknownAndForeignSymbolsAndReusesTheDeclaredReference() {
        var codec = new StoredValueCodec(PLAN);
        var shape = type(PLAN, "Shape");
        var data = new Structured(shape, Map.of());
        var encoded = codec.encode(data);
        assertEquals(2 + Integer.BYTES + Integer.BYTES, encoded.length);
        for (int id : new int[]{-1, Integer.MAX_VALUE}) {
            var invalid = encoded.clone();
            ByteBuffer.wrap(invalid).putInt(2, id);
            assertThrows(UncheckedIOException.class, () -> codec.decode(invalid));
        }
        var unknown = new SymbolRef(PLAN.snapshotId(), new SymbolId("absent"));
        var foreign = new SymbolRef(new SnapshotId("foreign"), shape.symbol());
        assertThrows(IllegalArgumentException.class, () -> codec.encode(new Structured(unknown, Map.of())));
        assertThrows(IllegalArgumentException.class, () -> codec.encode(new Structured(foreign, Map.of())));

        var identity = new TransferIdentity(new BasketId("basket", IdOrigin.SOURCE), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty());
        var event = new TransferEvent.ObjectEvent(new TransferObject(identity, data), Optional.empty(),
                TransferEvent.Consistency.COMPLETE);
        var handle = new ObjectHandle(1);
        var object = codec.encodeObject(handle, 1, event, identity.source(), null);
        var header = codec.decodeObjectHeader(handle, object.header());
        var type = assertInstanceOf(Structured.class, codec.decode(encoded)).type();
        assertSame(type, header.type());
        assertSame(type, codec.decodeObject(header, object.payload(), basket(1, 1, identity.currentBasket(), identity.source()))
                .event().object().type());
    }

    @Test
    void rejectsWrongRecordKindsMalformedFlagsAndImpossibleLengths() {
        var codec = new StoredValueCodec(PLAN);
        var encoded = codec.encode(new BooleanValue(true));
        assertThrows(UncheckedIOException.class, () -> codec.decodeLink(encoded));
        assertThrows(UncheckedIOException.class, () -> codec.decodeInput(encoded));
        assertThrows(UncheckedIOException.class, () -> codec.decodeBasket(encoded));
        assertThrows(UncheckedIOException.class, () -> codec.decodeObjectHeader(new ObjectHandle(1), encoded));
        assertThrows(UncheckedIOException.class, () -> codec.decode(Arrays.copyOf(encoded, encoded.length + 1)));

        var unknownKind = encoded.clone();
        unknownKind[0] = -1;
        assertThrows(UncheckedIOException.class, () -> codec.decode(unknownKind));
        var unknownTag = encoded.clone();
        unknownTag[1] = -1;
        assertThrows(UncheckedIOException.class, () -> codec.decode(unknownTag));
        var invalidBoolean = encoded.clone();
        invalidBoolean[2] = 2;
        assertThrows(UncheckedIOException.class, () -> codec.decode(invalidBoolean));

        var link = codec.encodeLink(new RelationProjector.Link(new ObjectHandle(1), type(PLAN, "Link"),
                Optional.empty(), List.of()));
        link[1 + Long.BYTES + Integer.BYTES] = 2;
        assertThrows(UncheckedIOException.class, () -> codec.decodeLink(link));

        for (int length : new int[]{Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            var invalidText = codec.encode(new Text("x"));
            ByteBuffer.wrap(invalidText).putInt(2, length);
            assertThrows(UncheckedIOException.class, () -> codec.decode(invalidText));
        }
        for (int length : new int[]{Integer.MAX_VALUE, -1}) {
            var invalidBinary = codec.encode(new Binary(new byte[]{1}));
            ByteBuffer.wrap(invalidBinary).putInt(2, length);
            assertThrows(UncheckedIOException.class, () -> codec.decode(invalidBinary));
        }
    }

    private static DatasetMetadata.Basket basket(long input, long ordinal, BasketId id, Optional<SourceId> source) {
        var start = new TransferEvent.StartBasket(id, declared(PLAN, "Checks", "Data"), List.of(),
                TransferEvent.BasketKind.FULL, TransferEvent.Consistency.COMPLETE,
                Optional.empty(), Optional.empty(), Optional.empty(), List.of());
        var inputHeader = new TransferEvent.StartTransfer(source, Optional.empty(), Optional.empty(), List.of());
        var descriptor = new InputDescriptor(new InputId("input"), InputRole.PRIMARY);
        var stored = new StoredValueCodec.StoredInput(descriptor, inputHeader, Map.of(), Optional.empty());
        return new DatasetMetadata.Basket(new BasketHandle(input, ordinal), start, stored, true);
    }

    private static SymbolRef slot(ValidationPlan plan, SymbolRef type, String name) {
        return plan.transferPlan().object(type).orElseThrow().slots().stream()
                .filter(slot -> slot.name().declared().last().equals(name)).findFirst().orElseThrow().symbol();
    }

    private static SymbolRef declared(ValidationPlan plan, String... name) {
        return plan.transferPlan().schema().queries().findQualifiedName(QualifiedName.of(name)).getFirst();
    }
}
