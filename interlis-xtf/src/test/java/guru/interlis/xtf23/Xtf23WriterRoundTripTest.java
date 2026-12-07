package guru.interlis.xtf23;

import guru.interlis.model.CollectionKind;
import guru.interlis.model.Cardinality;
import guru.interlis.model.EffectiveMemberOrigin;
import guru.interlis.model.ModelSymbol;
import guru.interlis.model.RoleAggregation;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.RoleSlot;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferPlan;
import guru.interlis.transfer.TransferValue;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static guru.interlis.transfer.TransferEvent.*;
import static guru.interlis.transfer.TransferIdentity.*;
import static guru.interlis.transfer.TransferValue.*;
import static guru.interlis.xtf23.Xtf23Exception.Reason.*;
import static guru.interlis.xtf23.Xtf23TestData.*;
import static org.junit.jupiter.api.Assertions.*;

final class Xtf23WriterRoundTripTest {
    private static TransferPlan plan;

    @BeforeAll
    static void compileModel() throws IOException {
        plan = referencePlan();
    }

    @Test
    void topicOidDoesNotChangeEmbeddingButOwnLinkOidDoes() {
        String model = """
                INTERLIS 2.3;
                MODEL Checks AT "https://example.org" VERSION "1" = TOPIC T =
                  OID AS INTERLIS.UUIDOID;
                  CLASS A = END A;
                  CLASS B = label: TEXT; END B;
                  ASSOCIATION = %s a (ORDERED) -- {0..1} A; b -- {0..1} B; END;
                END T; END Checks.
                """;
        var embedded = compileInline("Checks", model.formatted(""));
        var independent = compileInline("Checks", model.formatted("OID AS INTERLIS.UUIDOID;"));
        var placement = embedded.embeddedAssociation(embedded.objects().stream()
                .filter(object -> object.kind() == guru.interlis.model.SymbolKind.ASSOCIATION)
                .findFirst().orElseThrow().symbol()).orElseThrow();
        assertEquals("b", placement.owner().name().declared().last());
        assertEquals("a", placement.opposite().name().declared().last());
        assertEquals(placement.opposite(), placement.rootOpposite());
        assertEquals(1, placement.owner().member().position());
        assertTrue(independent.embeddedAssociation(independent.objects().stream()
                .filter(object -> object.kind() == guru.interlis.model.SymbolKind.ASSOCIATION)
                .findFirst().orElseThrow().symbol()).isEmpty());
        String objects = "<Checks.T.A TID='a'/>";
        String field = "<a REF='a' ORDER_POS='2'/>";
        String label = "<label>second</label>";
        String owner = "<Checks.T.B TID='b'>%s</Checks.T.B>";
        String link = "<Checks.T.ab TID='link'>%s</Checks.T.ab>";

        var embeddedEvents = associationRoundTrip(embedded, objects + owner.formatted(label + field));
        var b = assertInstanceOf(ObjectEvent.class, embeddedEvents.get(3)).object();
        assertEquals(List.of("label", "a"), b.data().values().keySet().stream()
                .map(ref -> embedded.symbol(ref).known().orElseThrow().name().value()).toList());
        var embeddedReference = assertInstanceOf(Reference.class, List.copyOf(b.data().values().values()).getLast());
        assertEquals("a", embeddedReference.target().value());
        assertEquals(BigInteger.TWO, embeddedReference.orderPosition().orElseThrow());
        assertInvalidAssociation(embedded, objects + owner.formatted(field + label), "out-of-order");
        assertInvalidAssociation(embedded, objects + owner.formatted(label) + link.formatted(field + "<b REF='b'/>"),
                "standalone");

        var independentEvents = associationRoundTrip(independent,
                objects + owner.formatted(label) + link.formatted(field + "<b REF='b'/>"));
        var relationship = assertInstanceOf(ObjectEvent.class, independentEvents.get(4)).object();
        assertEquals("link", relationship.identity().tid().orElseThrow().value());
        assertEquals(List.of("a", "b"), relationship.data().values().keySet().stream()
                .map(ref -> independent.symbol(ref).known().orElseThrow().name().value()).toList());
        assertInvalidAssociation(independent, objects + owner.formatted(label) + link.formatted("<b REF='b'/>" + field),
                "out-of-order");
        assertInvalidAssociation(independent, objects + owner.formatted(label + field), "Unknown XTF field");
    }

    @Test
    void transferPlanKeepsEffectiveCompositionAndRoleOrigins() {
        for (String version : List.of("2.3", "2.4")) {
            var plan = compileInline("Checks", """
                    INTERLIS %s;
                    MODEL Checks AT "https://example.org" VERSION "1" = TOPIC T =
                      CLASS A = END A;
                      CLASS B = END B;
                      ASSOCIATION Link = owner -- {*} A; part (ORDERED) -- {0..1} B; END Link;
                      ASSOCIATION Child EXTENDS Link = owner (EXTENDED) -<#> A; END Child;
                    END T; END Checks.
                    """.formatted(version));
            var link = plan.objects().stream().filter(object -> object.name().declared().last().equals("Link")).findFirst().orElseThrow();
            var child = plan.objects().stream().filter(object -> object.name().declared().last().equals("Child")).findFirst().orElseThrow();
            assertEquals(Optional.of(Cardinality.of(0, 1)), child.associationCardinality());
            var owner = assertInstanceOf(RoleSlot.class, child.slots().getFirst());
            var part = assertInstanceOf(RoleSlot.class, child.slots().getLast());
            assertEquals("owner", owner.name().declared().last());
            assertEquals("part", part.name().declared().last());
            assertEquals(Cardinality.of(0, 1), owner.role().cardinality());
            assertEquals(RoleAggregation.COMPOSITION, owner.role().aggregation());
            assertEquals(EffectiveMemberOrigin.OVERRIDDEN, owner.member().origin());
            assertEquals(EffectiveMemberOrigin.INHERITED, part.member().origin());
            assertEquals(link.slots().getLast().symbol(), part.symbol());
            assertTrue(part.role().ordered());
        }
    }

    private static String associationDocument(String objects) {
        return document("<MODELS><MODEL NAME='Checks' VERSION='1' URI='https://example.org'/></MODELS>",
                "<Checks.T BID='basket'>" + objects + "</Checks.T>");
    }

    private static List<TransferEvent> associationRoundTrip(TransferPlan plan, String objects) {
        List<TransferEvent> events;
        try (var reader = new Xtf23Reader(plan, input(associationDocument(objects)))) {
            events = readAll(reader);
        }
        var bytes = new ByteArrayOutputStream();
        try (var writer = new Xtf23Writer(plan, bytes)) {
            events.forEach(writer::write);
        }
        try (var reader = new Xtf23Reader(plan, new ByteArrayInputStream(bytes.toByteArray()))) {
            assertEquals(events, readAll(reader));
        }
        return events;
    }

    private static void assertInvalidAssociation(TransferPlan plan, String objects, String reason) {
        try (var reader = new Xtf23Reader(plan, input(associationDocument(objects)))) {
            var error = assertThrows(Xtf23Exception.class, () -> readAll(reader));
            assertEquals(INVALID_WIRE, error.reason());
            assertTrue(error.getMessage().contains(reason), error::getMessage);
        }
    }

    @Test
    void roundTripsClassWithPredefinedBaseOutsideTheTransferPlan() {
        var transfer = compileInline("Checks", """
                INTERLIS 2.3;
                REFSYSTEM MODEL Checks AT "https://example.org" VERSION "1" =
                  TOPIC T =
                    CLASS Datum EXTENDS INTERLIS.REFSYSTEM = label : TEXT; END Datum;
                  END T;
                END Checks.
                """);
        assertTrue(transfer.objects().stream().noneMatch(type -> type.name().declared().last().equals("REFSYSTEM")));
        var xml = document("<MODELS><MODEL NAME=\"Checks\" VERSION=\"1\" URI=\"https://example.org\"/></MODELS>", """
                <Checks.T BID="b">
                  <Checks.T.Datum TID="datum"><label>example</label></Checks.T.Datum>
                </Checks.T>
                """);
        List<TransferEvent> events;
        try (var reader = new Xtf23Reader(transfer, input(xml))) {
            events = readAll(reader);
        }
        var datum = assertInstanceOf(ObjectEvent.class, events.get(2)).object();
        assertEquals(List.of(new Text("example")), List.copyOf(datum.data().values().values()));
        var bytes = new ByteArrayOutputStream();
        try (var writer = new Xtf23Writer(transfer, bytes)) {
            events.forEach(writer::write);
        }
        try (var reader = new Xtf23Reader(transfer, new ByteArrayInputStream(bytes.toByteArray()))) {
            assertEquals(events, readAll(reader));
        }
    }

    @Test
    void writesNeutralEventsInModelOrderAndEscapesXml() {
        var item = type("Item");
        var detail = type("Detail");
        var basket = basket("basket", IdOrigin.SOURCE);
        var fields = new LinkedHashMap<SymbolRef, TransferValue>();
        fields.put(slot(item, "details"), new Repeated(CollectionKind.LIST, List.of(
                new Structured(detail, Map.of(slot(detail, "description"), new Text("zéro <& β"))),
                new Structured(detail, Map.of(slot(detail, "description"), new Text("]]> 🚀"))))));
        fields.put(slot(item, "code"), new Text(""));
        var data = object(basket.id(), "obj", IdOrigin.SOURCE, item, fields);
        var start = start(plan, "sender \" & < >");
        start = new StartTransfer(start.source(), start.sender(), Optional.of("line\r\nnext\tλ"), start.models());
        var expected = List.of(start, basket, data, new EndBasket(basket.id()), new EndTransfer());

        byte[] bytes = write(expected, List.of());
        String xml = new String(bytes, StandardCharsets.UTF_8);
        assertTrue(xml.indexOf("<code>") < xml.indexOf("<details>"));
        assertTrue(xml.contains("&amp;"));
        assertTrue(xml.contains("&lt;"));
        try (var reader = new Xtf23Reader(plan, new ByteArrayInputStream(bytes))) {
            var actual = readAll(reader);
            assertEquals(expected, actual);
            var decoded = assertInstanceOf(ObjectEvent.class, actual.get(2));
            assertEquals(List.of(slot(item, "code"), slot(item, "details")),
                    List.copyOf(decoded.object().data().values().keySet()));
        }
    }

    @Test
    void roundTripsOriginalObjectsAndAnAreaWithSignedArcAndPartitionedBoundary() throws IOException {
        String original = Files.readString(fixture("identity.xtf"));
        String surface = """
                <Reference23.Records.Parcel TID="parcel">
                  <shape><SURFACE><BOUNDARY>
                    <POLYLINE><COORD><C1>0.00</C1><C2>0.00</C2></COORD>
                      <ARC><C1>8.00</C1><C2>0.00</C2><A1>4.00</A1><A2>1.23400</A2><R>-5.234500</R></ARC>
                    </POLYLINE>
                    <POLYLINE><COORD><C1>8.00</C1><C2>0.00</C2></COORD><COORD><C1>0.00</C1><C2>0.00</C2></COORD></POLYLINE>
                  </BOUNDARY></SURFACE></shape>
                </Reference23.Records.Parcel>
                """;
        int end = original.lastIndexOf("</Reference23.Records>");
        var events = roundTrip(original.substring(0, end) + surface + original.substring(end));
        assertEquals(2, events.stream().filter(StartBasket.class::isInstance).count());
        assertEquals(4, events.stream().filter(ObjectEvent.class::isInstance).count());
        roundTrip(Files.readString(fixture("area-shared-edge.xtf")));
    }

    @Test
    void roundTripsStableIdsAndOriginalAndTargetBasketAttributes() {
        String stable = "u:123e4567-e89b-12d3-a456-426614174000";
        String xml = document(MODELS + "<OIDSPACES><OIDSPACE NAME=\"u\" OIDDOMAIN=\"INTERLIS.UUIDOID\"/></OIDSPACES>", """
                <Reference23.Records BID="origin"><Reference23.Records.Parent TID="%s"/></Reference23.Records>
                <Reference23.Records BID="current" CONSISTENCY="ADAPTED">
                  <Reference23.Records.Item TID="item" BID="origin" CONSISTENCY="INCOMPLETE">
                    <parent REF="%s" BID="origin"/>
                  </Reference23.Records.Item>
                </Reference23.Records>
                """.formatted(stable, stable));
        var events = roundTrip(xml);
        var item = (ObjectEvent) events.get(5);
        assertEquals("origin", item.object().identity().originalBasket().orElseThrow().value());
    }

    @Test
    void rejectsMalformedValuesAndMalformedReferencePositions() {
        var item = type("Item");
        var basket = basket("basket", IdOrigin.SOURCE);
        var malformed = new Invalid("abc", "Cannot interpret transfer value", 8, 4);
        var invalidPosition = new Reference(new TransferId("parent", IdOrigin.SOURCE), Optional.empty(), false,
                Optional.empty(), Optional.of(malformed));
        var parentRole = slot(type("ParentLink"), "parent");
        for (var fields : List.<Map<SymbolRef, TransferValue>>of(
                Map.of(slot(item, "code"), malformed), Map.of(parentRole, invalidPosition))) {
            try (var writer = new Xtf23Writer(plan, new ByteArrayOutputStream())) {
                writer.write(start(plan, "test"));
                writer.write(basket);
                var event = object(basket.id(), "item", IdOrigin.SOURCE, item, fields);
                var failure = assertThrows(Xtf23Exception.class, () -> writer.write(event));
                assertEquals(INVALID_WIRE, failure.reason());
                assertTrue(failure.getMessage().contains("Cannot write a malformed XTF"), failure::getMessage);
            }
        }
    }

    @Test
    void rejectsNeutralValuesWithoutAnEquivalentWireEncoding() {
        var item = type("Item");
        var basket = basket("basket", IdOrigin.SOURCE);
        for (var fields : List.<Map<SymbolRef, TransferValue>>of(
                Map.of(slot(item, "code"), Undefined.INSTANCE),
                Map.of(slot(item, "details"), new Repeated(CollectionKind.LIST, List.of())))) {
            try (var writer = new Xtf23Writer(plan, new ByteArrayOutputStream())) {
                writer.write(start(plan, "test"));
                writer.write(basket);
                var event = object(basket.id(), "item", IdOrigin.SOURCE, item, fields);
                assertEquals(UNSUPPORTED, assertThrows(Xtf23Exception.class, () -> writer.write(event)).reason());
            }
        }
    }

    @Test
    void checksBothBidTidOrdersEvenWithSyntheticIds() {
        var parent = type("Parent");
        for (boolean bidFirst : List.of(true, false)) {
            var first = basket("first", IdOrigin.SYNTHETIC);
            try (var writer = new Xtf23Writer(plan, new ByteArrayOutputStream())) {
                writer.write(start(plan, "test"));
                writer.write(first);
                var event = object(first.id(), bidFirst ? "first" : "second", IdOrigin.SOURCE, parent, Map.of());
                if (bidFirst) {
                    assertEquals(DUPLICATE_ID, assertThrows(Xtf23Exception.class, () -> writer.write(event)).reason());
                } else {
                    writer.write(event);
                    writer.write(new EndBasket(first.id()));
                    assertEquals(DUPLICATE_ID, assertThrows(Xtf23Exception.class,
                            () -> writer.write(basket("second", IdOrigin.SYNTHETIC))).reason());
                }
            }
        }
    }

    static StartTransfer start(TransferPlan plan, String sender) {
        var model = plan.models().getFirst();
        var symbol = (ModelSymbol) plan.symbol(model.symbol()).known().orElseThrow();
        return new StartTransfer(Optional.empty(), Optional.of(sender), Optional.empty(), List.of(
                new ModelDeclaration(model.symbol(), model.languageVersion(), Optional.of(model.modelVersion()),
                        Optional.of(symbol.issuer()))));
    }

    private static StartBasket basket(String id, IdOrigin origin) {
        return new StartBasket(new BasketId(id, origin), plan.topics().getFirst().symbol(), List.of(), BasketKind.FULL,
                Consistency.COMPLETE, Optional.empty(), Optional.empty(), Optional.empty(), List.of());
    }

    private static ObjectEvent object(BasketId basket, String tid, IdOrigin origin, SymbolRef type,
                                      Map<SymbolRef, TransferValue> fields) {
        return new ObjectEvent(new TransferObject(new guru.interlis.transfer.TransferIdentity(basket, Optional.empty(),
                Optional.of(new TransferId(tid, origin)), Optional.empty(), Optional.empty()),
                new Structured(type, fields)), Optional.empty(), Consistency.COMPLETE);
    }

    private static SymbolRef type(String name) {
        return plan.objects().stream().filter(candidate -> candidate.name().declared().last().equals(name))
                .findFirst().orElseThrow().symbol();
    }

    private static SymbolRef slot(SymbolRef type, String name) {
        return plan.object(type).orElseThrow().slots().stream()
                .filter(candidate -> candidate.name().declared().last().equals(name)).findFirst().orElseThrow().symbol();
    }

    private static List<TransferEvent> roundTrip(String original) {
        List<TransferEvent> before;
        List<Xtf23OidSpace> oidSpaces;
        try (var reader = new Xtf23Reader(plan, input(original))) {
            before = readAll(reader);
            oidSpaces = reader.oidSpaces();
        }
        byte[] result = write(before, oidSpaces);
        try (var reader = new Xtf23Reader(plan, new ByteArrayInputStream(result))) {
            assertEquals(before, readAll(reader));
            assertEquals(oidSpaces, reader.oidSpaces());
        }
        return before;
    }

    private static byte[] write(List<? extends TransferEvent> events, List<Xtf23OidSpace> oidSpaces) {
        var result = new ByteArrayOutputStream();
        try (var writer = new Xtf23Writer(plan, result, oidSpaces)) {
            events.forEach(writer::write);
        }
        return result.toByteArray();
    }
}
