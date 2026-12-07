package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.CollectionKind;
import guru.interlis.model.CompiledSchema;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferGeometry.*;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferIdentity.BasketId;
import guru.interlis.transfer.TransferIdentity.ObjectOid;
import guru.interlis.transfer.TransferIdentity.TransferId;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferValue;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static guru.interlis.validation.ValidationCode.*;
import static guru.interlis.validation.ValidationPlannerTest.compile;
import static guru.interlis.validation.ValidationPlannerTest.transfer;
import static org.junit.jupiter.api.Assertions.*;

class GeometryAndIdentityTest {
    private static final CancellationToken RUN = CancellationToken.none();
    private static final String HEADER = """
            INTERLIS 2.4;
            MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
            """;
    private static final String GENERICS = HEADER + """
            DOMAIN G (GENERIC) = COORD NUMERIC, NUMERIC;
                   A = COORD 0.00..100.00, 0.00..100.00;
                   B = COORD 200.00..300.00, 200.00..300.00;
            CONTEXT Default = G = A OR B;
            TOPIC T =
              DEFERRED GENERICS G;
              STRUCTURE Detail = firstPoint : G; END Detail;
              CLASS Base (ABSTRACT) = details : Detail; secondPoint : G; END Base;
              CLASS Item EXTENDS Base = END Item;
            END T;
            END Checks.
            """;

    @Test
    void preparationReusesUnchangedTreesAndCopiesOnlyTheChangedGeometryPath() {
        var fixture = new Fixture(HEADER + """
                DOMAIN Point = COORD -10.00..10.00, -10.00..10.00;
                TOPIC T =
                  STRUCTURE Detail = amount : -10.00..10.00; END Detail;
                  CLASS Item =
                    point : Point;
                    position : COORD -10.00..10.00, -10.0..10.0, -10.000..10.000;
                    points : MULTICOORD -10.00..10.00, -10.00..10.00;
                    line : POLYLINE WITH (STRAIGHTS, ARCS) VERTEX Point;
                    lines : MULTIPOLYLINE WITH (STRAIGHTS, ARCS) VERTEX Point;
                    face : SURFACE WITH (STRAIGHTS, ARCS) VERTEX Point WITHOUT OVERLAPS > 0.01;
                    faces : MULTISURFACE WITH (STRAIGHTS, ARCS) VERTEX Point WITHOUT OVERLAPS > 0.01;
                    damaged : POLYLINE WITH (STRAIGHTS, ARCS) VERTEX Point;
                    details : LIST OF Detail;
                  END Item;
                END T;
                END Checks.
                """);
        var basket = fixture.basket("basket", List.of(), Optional.empty(), TransferEvent.Consistency.COMPLETE);
        var context = ValidationSession.BasketContext.of(basket, fixture.plan);
        var item = fixture.ref("Checks", "T", "Item");
        var point = coord("1.2300", "2.4500");
        var straight = new Straight(coord("1", "2"));
        var support = coord("4.12345", "5.12345");
        var radius = new ArcRadius(number("3.00025"), RadiusConvention.SIGNED_CLOCKWISE);
        var arc = new Arc(support, coord("3.240", "-1.230"), Optional.of(radius));
        var part = new CurvePart(point, List.of(straight, arc));
        var line = new Polyline(List.of(part));
        var ring = new Ring(List.of(line));
        var face = new Surface(ring, List.of(ring));
        var invalid = new TransferValue.Invalid("abc", "Invalid ordinate", 7, 3);
        var invalidPart = new TransferValue.InvalidGeometry.Part(List.of(), invalid);
        var intactPart = new TransferValue.InvalidGeometry.Part(List.of(), line);
        var damage = new TransferValue.InvalidGeometry(List.of(intactPart, invalidPart));
        var detail = new TransferValue.Structured(fixture.ref("Checks", "T", "Detail"),
                Map.of(fixture.ref("Checks", "T", "Detail", "amount"), number("1.240")));
        var details = new TransferValue.Repeated(CollectionKind.LIST, List.of(detail));
        var fields = new java.util.LinkedHashMap<SymbolRef, TransferValue>();
        fields.put(fixture.field("point"), point);
        fields.put(fixture.field("position"), coord("1.2300", "2.400", "3.451000"));
        fields.put(fixture.field("points"), new MultiCoordinate(List.of(point, point)));
        fields.put(fixture.field("line"), line);
        fields.put(fixture.field("lines"), new MultiPolyline(List.of(line)));
        fields.put(fixture.field("face"), face);
        fields.put(fixture.field("faces"), new MultiSurface(List.of(face, face)));
        fields.put(fixture.field("damaged"), damage);
        fields.put(fixture.field("details"), details);

        var options = ValidationOptions.defaults();
        var unchanged = object(basket, item, fields, Optional.empty(), Optional.empty());
        assertSame(unchanged, NumericRounding.prepare(unchanged, fixture.plan, context, options, RUN));
        var prepared = NumericRounding.prepareLocal(unchanged, fixture.plan, context, RUN);
        assertSame(unchanged, prepared.event());
        assertTrue(prepared.malformed());

        var changedArc = new Arc(support, coord("1.235", "-1.235"), Optional.of(radius));
        var changedPart = new CurvePart(point, List.of(straight, changedArc));
        var changedLine = new Polyline(List.of(changedPart, part));
        var changedFace = new Surface(new Ring(List.of(changedLine, line)), List.of(ring));
        var changedFaces = new MultiSurface(List.of(face, changedFace));
        fields.put(fixture.field("faces"), changedFaces);
        var original = object(basket, item, fields, Optional.empty(), Optional.empty());
        var rounded = NumericRounding.prepare(original, fixture.plan, context, options, RUN);
        assertNotSame(original, rounded);
        assertNotSame(original.object(), rounded.object());
        for (var field : fields.entrySet()) {
            if (!field.getKey().equals(fixture.field("faces"))) {
                assertSame(field.getValue(), rounded.object().value(field.getKey()).orElseThrow());
            }
        }
        var newFaces = assertInstanceOf(MultiSurface.class, rounded.object().value(fixture.field("faces")).orElseThrow());
        assertSame(face, newFaces.surfaces().getFirst());
        var newFace = newFaces.surfaces().getLast();
        assertSame(ring, newFace.holes().getFirst());
        assertSame(line, newFace.shell().lines().getLast());
        var newLine = newFace.shell().lines().getFirst();
        assertSame(part, newLine.parts().getLast());
        var newPart = newLine.parts().getFirst();
        assertSame(point, newPart.start());
        assertSame(straight, newPart.segments().getFirst());
        var newArc = assertInstanceOf(Arc.class, newPart.segments().getLast());
        assertSame(support, newArc.support());
        assertSame(radius, newArc.radius().orElseThrow());
        assertEquals(coord("1.24", "-1.23"), newArc.end());
        assertEquals(coord("1.235", "-1.235"), changedArc.end());
        assertSame(rounded, NumericRounding.prepare(rounded, fixture.plan, context, options, RUN));
        assertSame(original, NumericRounding.prepare(original, fixture.plan, context, options.withNumericRounding(false), RUN));

        var changedDamage = new TransferValue.InvalidGeometry(List.of(
                new TransferValue.InvalidGeometry.Part(List.of(), changedLine), invalidPart, intactPart));
        fields.put(fixture.field("damaged"), changedDamage);
        var position = coord("1.235", "2.400", "-3.4515");
        fields.put(fixture.field("position"), position);
        var amounts = fixture.ref("Checks", "T", "Detail", "amount");
        var positive = new TransferValue.Structured(detail.type(), Map.of(amounts, number("1.235")));
        var negative = new TransferValue.Structured(detail.type(), Map.of(amounts, number("-1.235")));
        fields.put(fixture.field("details"), new TransferValue.Repeated(CollectionKind.LIST, List.of(detail, positive, negative)));
        var changed = object(basket, item, fields, Optional.empty(), Optional.empty());
        var cooked = NumericRounding.prepareLocal(changed, fixture.plan, context, RUN);
        assertTrue(cooked.malformed());
        var newPosition = assertInstanceOf(Coordinate.class,
                cooked.event().object().value(fixture.field("position")).orElseThrow());
        assertEquals(coord("1.24", "2.400", "-3.451"), newPosition);
        assertSame(position.ordinates().get(1), newPosition.ordinates().get(1));
        var newDamage = assertInstanceOf(TransferValue.InvalidGeometry.class,
                cooked.event().object().value(fixture.field("damaged")).orElseThrow());
        assertEquals(newLine, newDamage.parts().getFirst().value());
        assertSame(invalidPart, newDamage.parts().get(1));
        assertSame(intactPart, newDamage.parts().getLast());
        var newDetails = assertInstanceOf(TransferValue.Repeated.class,
                cooked.event().object().value(fixture.field("details")).orElseThrow());
        assertSame(detail, newDetails.values().getFirst());
        assertEquals(number("1.24"), ((TransferValue.Structured) newDetails.values().get(1)).value(amounts).orElseThrow());
        assertEquals(number("-1.23"), ((TransferValue.Structured) newDetails.values().getLast()).value(amounts).orElseThrow());
        assertEquals(number("1.235"), positive.value(amounts).orElseThrow());
        assertEquals(number("-1.235"), negative.value(amounts).orElseThrow());
    }

    @Test
    void scaledNumericPreparationKeepsExactValuesAndRoundsHalfValuesUp() {
        var fixture = new Fixture(HEADER + """
                TOPIC T =
                  CLASS Item =
                    coarse : -0.9e2..0.9e2;
                    fine : -0.9e-1..0.9e-1;
                    plain : -1.0..1.0;
                  END Item;
                END T;
                END Checks.
                """);
        var basket = fixture.basket("basket", List.of(), Optional.empty(), TransferEvent.Consistency.COMPLETE);
        var context = ValidationSession.BasketContext.of(basket, fixture.plan);
        var item = fixture.ref("Checks", "T", "Item");
        var coarse = fixture.field("coarse");
        var fine = fixture.field("fine");
        var plain = fixture.field("plain");
        var exact = object(basket, item, Map.of(coarse, number("-90.0"), fine, number("0.2e-1"),
                plain, number("0.50")), Optional.empty(), Optional.empty());
        var options = ValidationOptions.defaults();
        assertSame(exact, NumericRounding.prepare(exact, fixture.plan, context, options, RUN));

        var positive = object(basket, item, Map.of(coarse, number("15"), fine, number("0.025"),
                plain, number("0.55")), Optional.empty(), Optional.empty());
        var negative = object(basket, item, Map.of(coarse, number("-15"), fine, number("-0.025"),
                plain, number("-0.55")), Optional.empty(), Optional.empty());
        var roundedPositive = NumericRounding.prepare(positive, fixture.plan, context, options, RUN);
        var roundedNegative = NumericRounding.prepare(negative, fixture.plan, context, options, RUN);
        assertEquals(Map.of(coarse, number("2E+1"), fine, number("0.03"), plain, number("0.6")),
                roundedPositive.object().data().values());
        assertEquals(Map.of(coarse, number("-1E+1"), fine, number("-0.02"), plain, number("-0.5")),
                roundedNegative.object().data().values());
        assertEquals(number("-15"), negative.object().value(coarse).orElseThrow());
        assertEquals(number("0.025"), positive.object().value(fine).orElseThrow());
        assertSame(negative, NumericRounding.prepare(negative, fixture.plan, context,
                options.withNumericRounding(false), RUN));
        assertSame(roundedNegative, NumericRounding.prepare(roundedNegative, fixture.plan, context, options, RUN));
    }

    @Test
    void preparesSharedValuesWithEachBasketsGenericPrecision() {
        var fixture = new Fixture(GENERICS.replace("200.00..300.00", "200.0..300.0"));
        var a = fixture.basket("basket", List.of(fixture.binding("A")), Optional.empty(), TransferEvent.Consistency.COMPLETE);
        var b = fixture.basket("basket", List.of(fixture.binding("B")), Optional.empty(), TransferEvent.Consistency.COMPLETE);
        var point = coord("20.125", "21.150");
        var field = fixture.ref("Checks", "T", "Base", "secondPoint");
        var input = object(a, fixture.ref("Checks", "T", "Item"), Map.of(field, point), Optional.empty(), Optional.empty());
        var options = ValidationOptions.defaults();
        var roundedA = NumericRounding.prepare(input, fixture.plan,
                ValidationSession.BasketContext.of(a, fixture.plan), options, RUN);
        var roundedB = NumericRounding.prepare(input, fixture.plan,
                ValidationSession.BasketContext.of(b, fixture.plan), options, RUN);
        assertEquals(coord("20.13", "21.150"), roundedA.object().value(field).orElseThrow());
        assertEquals(coord("20.1", "21.2"), roundedB.object().value(field).orElseThrow());
        assertSame(point, input.object().value(field).orElseThrow());
    }

    @Test
    void countsLocalProviderFindingsBeyondTheExampleLimitAndContinues() {
        var tested = new java.util.concurrent.atomic.AtomicInteger();
        var fixture = geometryFixture((input, control) -> {
            tested.incrementAndGet();
            control.findings().accept(new GeometryEngine.Finding(input.location(), List.of(),
                    GEOMETRY_SELF_INTERSECTION, "Segments cross"));
            return GeometryEngine.Check.INVALID;
        });
        var item = fixture.ref("Checks", "T", "Item");
        var number = fixture.field("number");
        var shape = fixture.field("shape");
        for (int limit : List.of(1, 3)) {
            tested.set(0);
            try (var reader = DatasetRuleTestSupport.neutralReader(fixture.plan, "basket",
                    new TransferValue.Structured(item, Map.of(number, number("11"))),
                    new TransferValue.Structured(item, Map.of(shape, crossedSurface())),
                    new TransferValue.Structured(item, Map.of(number, number("12"))))) {
                var report = LocalValidator.validate(fixture.plan, reader, new ValidationOptions(limit, true), RUN);
                assertEquals(1, tested.get());
                assertEquals(3, report.inspectedObjects());
                assertEquals(3, report.detectedViolations());
                assertEquals(ValidationReport.Result.FAILED_CHECKED_SCOPE, report.result());
                assertEquals(limit == 1 ? List.of(VALUE_OUT_OF_RANGE)
                        : List.of(VALUE_OUT_OF_RANGE, GEOMETRY_SELF_INTERSECTION, VALUE_OUT_OF_RANGE), codes(report));
                assertTrue(reader.readNext(RUN).isEmpty());
            }
        }
    }

    @Test
    void requiresAFindingFromEachInvalidLocalProviderCall() {
        for (boolean previousFinding : List.of(false, true)) {
            var calls = new java.util.concurrent.atomic.AtomicInteger();
            var fixture = geometryFixture((input, control) -> {
                if (calls.getAndIncrement() == 0 && previousFinding) {
                    control.findings().accept(new GeometryEngine.Finding(input.location(), List.of(),
                            GEOMETRY_SELF_INTERSECTION, "Segments cross"));
                }
                return GeometryEngine.Check.INVALID;
            });
            var row = new TransferValue.Structured(fixture.ref("Checks", "T", "Item"),
                    Map.of(fixture.field("shape"), crossedSurface()));
            try (var reader = DatasetRuleTestSupport.neutralReader(fixture.plan, "basket",
                    previousFinding ? new TransferValue.Structured[]{row, row} : new TransferValue.Structured[]{row});
                 var session = LocalValidator.session(fixture.plan, new ValidationOptions(1, true))) {
                var failure = assertThrows(ValidationStreamException.class, () -> {
                    for (var event = reader.readNext(RUN); event.isPresent(); event = reader.readNext(RUN)) {
                        session.accept(event.orElseThrow(), RUN);
                    }
                });
                assertEquals("Geometry provider returned INVALID without a finding", failure.getMessage());
                assertEquals(previousFinding ? 2 : 1, calls.get());
                assertEquals("Session is FAILED", assertThrows(ValidationStreamException.class, session::finish).getMessage());
                session.close();
                assertEquals("Session is CLOSED", assertThrows(ValidationStreamException.class, session::finish).getMessage());
            }
        }
    }

    private static Fixture geometryFixture(
            java.util.function.BiFunction<GeometryEngine.Input, GeometryEngine.Control, GeometryEngine.Check> localCheck) {
        var schema = compile(HEADER + """
                DOMAIN Point = COORD 0.00..10.00, 0.00..10.00;
                TOPIC T =
                  CLASS Item =
                    number : 0..10;
                    shape : SURFACE WITH (STRAIGHTS) VERTEX Point WITHOUT OVERLAPS > 0.01;
                  END Item;
                END T;
                END Checks.
                """);
        var engine = new GeometryEngine() {
            @Override public Check checkValue(Input input, Control control) {
                return localCheck.apply(input, control);
            }

            @Override public Measurement measure(Measure operation, Input input, Control control) {
                throw new AssertionError("Unexpected measurement");
            }

            @Override public Check checkCoverage(Source source, CoveragePurpose purpose, Control control) {
                throw new AssertionError("Unexpected dataset coverage");
            }
        };
        return new Fixture(schema, RuntimeBindings.empty().withGeometry(engine));
    }

    private static Surface crossedSurface() {
        var start = coord("0", "0");
        var part = new CurvePart(start, List.of(new Straight(coord("4", "4")), new Straight(coord("0", "4")),
                new Straight(coord("4", "0")), new Straight(start)));
        return new Surface(new Ring(List.of(new Polyline(List.of(part)))), List.of());
    }

    @Test
    void checksNestedGeometryOnceAfterLocalValuesPass() {
        var calls = new java.util.ArrayList<GeometryEngine.Input>();
        var engine = new GeometryEngine() {
            public Check checkValue(Input input, Control control) {
                calls.add(input);
                var segment = new DataLocation.GeometryComponent(DataLocation.GeometryComponent.Kind.SEGMENT, 1);
                control.findings().accept(new Finding(input.location(), List.of(segment), GEOMETRY_INVALID_ARC, "probe"));
                return Check.INVALID;
            }
            public Measurement measure(Measure measure, Input input, Control control) {
                throw new AssertionError();
            }
            public Check checkCoverage(Source source, CoveragePurpose purpose, Control control) {
                throw new AssertionError();
            }
        };
        var schema = compile(HEADER + """
                DOMAIN Point = COORD 0.00..10.00, 0.00..10.00;
                TOPIC T =
                  STRUCTURE Detail =
                    trace: POLYLINE WITH (STRAIGHTS, ARCS) VERTEX Point;
                  END Detail;
                  CLASS Item = detail: Detail; END Item;
                END T;
                END Checks.
                """);
        var fixture = new Fixture(schema, RuntimeBindings.empty().withGeometry(engine));
        var item = fixture.ref("Checks", "T", "Item");
        var detail = fixture.ref("Checks", "T", "Detail");
        var trace = fixture.ref("Checks", "T", "Detail", "trace");
        var slot = fixture.field("detail");
        var line = new TransferGeometry.Polyline(List.of(new TransferGeometry.CurvePart(coord("0", "0"),
                List.of(new TransferGeometry.Straight(coord("1", "1"))))));
        var report = fixture.validate(item, Map.of(slot, new TransferValue.Structured(detail, Map.of(trace, line))));
        assertEquals(List.of(GEOMETRY_INVALID_ARC), codes(report));
        assertEquals(1, calls.size());
        assertEquals(List.of(new DataLocation.Slot(slot), new DataLocation.Slot(trace)),
                calls.getFirst().location().path());
        assertEquals(new BigDecimal("0.01"), calls.getFirst().quantum().orElseThrow());
        var bad = new TransferGeometry.Polyline(List.of(new TransferGeometry.CurvePart(coord("0", "0"),
                List.of(new TransferGeometry.Straight(coord("11", "1"))))));
        assertEquals(List.of(VALUE_OUT_OF_RANGE), codes(fixture.validate(item,
                Map.of(slot, new TransferValue.Structured(detail, Map.of(trace, bad))))));
        assertEquals(1, calls.size());
    }

    @Test
    void suppliesTheSameImplicitTrackWidthForDirectFixedAndDeferredVertices() {
        var calls = new java.util.ArrayList<GeometryEngine.Input>();
        var engine = new GeometryEngine() {
            public Check checkValue(Input input, Control control) {
                calls.add(input);
                return Check.VALID;
            }
            public Measurement measure(Measure measure, Input input, Control control) {
                throw new AssertionError();
            }
            public Check checkCoverage(Source source, CoveragePurpose purpose, Control control) {
                throw new AssertionError();
            }
        };
        var start = coord("1.000", "1.000");
        var part = new CurvePart(start, List.of(new Straight(coord("2.000", "1.000")),
                new Straight(coord("1.000", "2.000")), new Straight(start)));
        var surface = new Surface(new Ring(List.of(new Polyline(List.of(part)))), List.of());
        var quantum = new BigDecimal("0.001");
        var trackWidth = new BigDecimal("0.0007071067811865475244008443621048491");
        for (String mode : List.of("direct", "fixed", "deferred", "alias", "explicit")) {
            boolean deferred = mode.equals("deferred");
            boolean explicit = mode.equals("explicit");
            var schema = compile(HEADER + """
                    DOMAIN F = COORD 0.000..10.000, 0.000..10.000;
                           B = COORD 0.00..10.00, 0.00..10.00;
                    %s
                    TOPIC T =
                      %s
                      CLASS Item = face : SURFACE WITH (STRAIGHTS) VERTEX %s%s; END Item;
                    END T;
                    END Checks.
                    """.formatted(mode.equals("direct") ? "" : "DOMAIN G (GENERIC) = COORD NUMERIC, NUMERIC; "
                            + "CONTEXT Ctx = G = F" + (deferred ? " OR B;" : ";")
                            + (mode.equals("alias") ? " DOMAIN Alias EXTENDS G = MANDATORY;" : ""),
                    deferred ? "DEFERRED GENERICS G;" : "",
                    mode.equals("direct") ? "F" : mode.equals("alias") ? "Alias" : "G",
                    explicit ? " WITHOUT OVERLAPS > 0.001" : ""));
            var fixture = new Fixture(schema, RuntimeBindings.empty().withGeometry(engine));
            var basket = fixture.basket("b", deferred ? List.of(fixture.binding("F")) : List.of(),
                    Optional.empty(), TransferEvent.Consistency.COMPLETE);
            try (var session = fixture.session()) {
                session.accept(basket, RUN);
                session.accept(object(basket, fixture.ref("Checks", "T", "Item"),
                        Map.of(fixture.field("face"), surface), Optional.empty(), Optional.empty()), RUN);
                session.accept(new TransferEvent.EndBasket(basket.id()), RUN);
                assertEquals(List.of(), codes(finish(session)), mode);
            }
            var vertex = assertInstanceOf(guru.interlis.model.DomainSymbol.class,
                    schema.semanticGraph().symbol(fixture.ref("Checks", "F").symbol()).orElseThrow());
            assertEquals(1, calls.size(), mode);
            var input = calls.removeFirst();
            assertEquals(Optional.of(vertex.typeId()), input.coordinateDomain(), mode);
            assertEquals(Optional.of(quantum), input.quantum(), mode);
            assertEquals(explicit ? Optional.empty() : Optional.of(quantum), input.overlapTrackQuantum(), mode);
            assertEquals(Optional.of(explicit ? quantum : trackWidth), input.overlap(), mode);
            assertEquals(surface, input.value(), mode);
        }
    }

    @Test
    void resolvesInheritedGenericDomainsPerBasketAndSession() {
        var fixture = new Fixture(GENERICS);
        var item = fixture.ref("Checks", "T", "Item");
        var detail = fixture.ref("Checks", "T", "Detail");
        var firstPoint = fixture.ref("Checks", "T", "Detail", "firstPoint");
        var secondPoint = fixture.ref("Checks", "T", "Base", "secondPoint");
        var details = fixture.ref("Checks", "T", "Base", "details");
        var point = coord("10", "20");
        var values = Map.<SymbolRef, TransferValue>of(
                details, new TransferValue.Structured(detail, Map.of(firstPoint, point)), secondPoint, point);
        var a = fixture.basket("a", List.of(fixture.binding("A")), Optional.empty(), TransferEvent.Consistency.COMPLETE);
        var b = fixture.basket("b", List.of(fixture.binding("B")), Optional.empty(), TransferEvent.Consistency.COMPLETE);
        try (var first = fixture.session(); var second = fixture.session()) {
            first.accept(a, RUN);
            second.accept(b, RUN);
            first.accept(object(a, item, values, Optional.empty(), Optional.empty()), RUN);
            second.accept(object(b, item, values, Optional.empty(), Optional.empty()), RUN);
            first.accept(new TransferEvent.EndBasket(a.id()), RUN);
            second.accept(new TransferEvent.EndBasket(b.id()), RUN);
            first.accept(b, RUN);
            first.accept(object(b, item, values, Optional.empty(), Optional.empty()), RUN);
            first.accept(new TransferEvent.EndBasket(b.id()), RUN);
            var report = finish(first);
            assertEquals(4, report.detectedViolations());
            assertTrue(report.examples().stream().allMatch(d -> d.code() == VALUE_OUT_OF_RANGE && d.data().basket().orElseThrow().equals(b.id())));
            assertEquals(List.of(new DataLocation.Slot(details), new DataLocation.Slot(firstPoint),
                            new DataLocation.GeometryComponent(DataLocation.GeometryComponent.Kind.AXIS, 1)),
                    report.examples().getFirst().data().path());
            assertEquals(4, finish(second).detectedViolations());
        }
        var missing = fixture.basket("m", List.of(), Optional.empty(), TransferEvent.Consistency.COMPLETE);
        try (var session = fixture.session()) {
            session.accept(missing, RUN);
            session.accept(object(missing, item, values, Optional.empty(), Optional.empty()), RUN);
            session.accept(new TransferEvent.EndBasket(missing.id()), RUN);
            var report = finish(session);
            assertTrue(report.examples().isEmpty());
            assertEquals(2, report.coverage().missingRuntimeContext().size());
        }
        var wrong = fixture.basket("bad", List.of(new TransferEvent.DomainBinding(fixture.ref("Checks", "G"),
                fixture.ref("Checks", "G"))), Optional.empty(), TransferEvent.Consistency.COMPLETE);
        try (var session = fixture.session()) {
            assertThrows(ValidationStreamException.class, () -> session.accept(wrong, RUN));
        }
    }

    @Test
    void appliesNeutralBasketBindingsDeclaredOnlyByAnAdditionalTopic() {
        var f = new Fixture(HEADER + """
                DOMAIN G (GENERIC) = COORD NUMERIC, NUMERIC;
                       A = COORD 0.00..100.00, 0.00..100.00;
                       B = COORD 200.00..300.00, 200.00..300.00
                         CONSTRAINTS OnlyUndefined: NOT (DEFINED(THIS));
                CONTEXT Default = G = A OR B;
                TOPIC Base = END Base;
                TOPIC Extended EXTENDS Base =
                  DEFERRED GENERICS G;
                  CLASS Item = point : G; END Item;
                END Extended;
                END Checks.
                """);
        var base = f.ref("Checks", "Base");
        var extended = f.ref("Checks", "Extended");
        var item = f.ref("Checks", "Extended", "Item");
        var point = f.ref("Checks", "Extended", "Item", "point");
        try (var session = f.session()) {
            for (var domain : List.of("A", "B")) {
                var basket = new TransferEvent.StartBasket(new BasketId(domain, TransferIdentity.IdOrigin.SOURCE),
                        base, List.of(extended), TransferEvent.BasketKind.FULL, TransferEvent.Consistency.COMPLETE,
                        Optional.empty(), Optional.empty(), Optional.empty(), List.of(f.binding(domain)));
                session.accept(basket, RUN);
                session.accept(object(basket, item, Map.of(point, coord("250", "250")), Optional.empty(), Optional.empty()), RUN);
                session.accept(new TransferEvent.EndBasket(basket.id()), RUN);
            }
            var report = finish(session);
            assertEquals(List.of(VALUE_OUT_OF_RANGE, VALUE_OUT_OF_RANGE, DOMAIN_CONSTRAINT_FALSE), codes(report));
            assertTrue(report.examples().subList(0, 2).stream().allMatch(d -> d.data().basket().orElseThrow().value().equals("A")));
            assertEquals("B", report.examples().getLast().data().basket().orElseThrow().value());
            assertEquals(List.of(new DataLocation.Slot(point),
                    new DataLocation.GeometryComponent(DataLocation.GeometryComponent.Kind.AXIS, 1)),
                    report.examples().getFirst().data().path());
            var applied = report.coverage().constraints().getFirst();
            assertEquals(1, report.coverage().constraints().size());
            assertEquals(report.examples().getLast().rule().declaration(), applied.constraint());
            assertEquals(ValidationCoverage.ConstraintStatus.CHECKED, applied.status());
            assertEquals(1, applied.occurrences());
            assertEquals(Optional.of(point), applied.slot());
            assertTrue(report.coverage().missingRuntimeContext().isEmpty());
        }
    }

    @Test
    void aConcreteExtensionOfGenericDomainKeepsItsOwnAxes() {
        var fixture = new Fixture(HEADER + """
                DOMAIN G (GENERIC) = COORD NUMERIC, NUMERIC;
                       A EXTENDS G = COORD 0.00..10.00, 0.00..10.00;
                       B EXTENDS G = COORD 100.00..110.00, 100.00..110.00;
                CONTEXT Default = G = A OR B;
                TOPIC T =
                  DEFERRED GENERICS G;
                  CLASS Item = fixed : A; generic : G; END Item;
                END T;
                END Checks.
                """);
        var item = fixture.ref("Checks", "T", "Item");
        var b = fixture.basket("b", List.of(fixture.binding("B")), Optional.empty(), TransferEvent.Consistency.COMPLETE);
        try (var session = fixture.session()) {
            session.accept(b, RUN);
            session.accept(object(b, item, Map.of(fixture.field("fixed"), coord("5", "5"),
                    fixture.field("generic"), coord("105", "105")), Optional.empty(), Optional.empty()), RUN);
            session.accept(new TransferEvent.EndBasket(b.id()), RUN);
            var report = finish(session);
            assertTrue(report.examples().isEmpty());
            assertTrue(report.coverage().missingRuntimeContext().isEmpty());
        }
        var missing = fixture.validate(item, Map.of(fixture.field("fixed"), coord("11", "0"),
                fixture.field("generic"), coord("105", "105")));
        assertEquals(List.of(VALUE_OUT_OF_RANGE), codes(missing));
        assertEquals(List.of(fixture.field("generic")),
                missing.coverage().missingRuntimeContext().stream().map(ValidationCoverage.RuleCount::slot).toList());
    }

    @Test
    void checksCoordinateAxesAndSegmentFormsWithoutCheckingTopology() {
        var fixture = new Fixture(HEADER + """
                DOMAIN Point = COORD 0.00..10.00, 0.00..10.00;
                TOPIC T =
                  CLASS Item =
                    point : Point;
                    many : MULTICOORD 0.00..10.00, 0.00..10.00, 0.00..10.00;
                    trace : POLYLINE WITH (STRAIGHTS) VERTEX Point;
                    curve : POLYLINE WITH (ARCS) VERTEX Point;
                    area : SURFACE WITH (STRAIGHTS) VERTEX Point WITHOUT OVERLAPS > 0.01;
                  END Item;
                END T;
                END Checks.
                """);
        var item = fixture.ref("Checks", "T", "Item");
        var from = coord("0", "0");
        var open = new TransferGeometry.Polyline(List.of(new TransferGeometry.CurvePart(from,
                List.of(new TransferGeometry.Straight(coord("11", "1"))))));
        var arc = new TransferGeometry.Polyline(List.of(new TransferGeometry.CurvePart(from, List.of(
                new TransferGeometry.Arc(coord("0.0001", "0.98765"), coord("1", "1"),
                        Optional.of(new TransferGeometry.ArcRadius(number("-3.50"), TransferGeometry.RadiusConvention.SIGNED_CLOCKWISE)))))));
        var values = Map.<SymbolRef, TransferValue>of(
                fixture.field("point"), coord("0", "0", "0"),
                fixture.field("many"), new TransferGeometry.MultiCoordinate(List.of(
                        coord("0", "10", "1"), coord("1", "2", "-0.01"))),
                fixture.field("trace"), arc,
                fixture.field("curve"), arc,
                fixture.field("area"), new TransferGeometry.Surface(new TransferGeometry.Ring(List.of(open)), List.of()));
        var report = fixture.validate(item, values);
        assertEquals(List.of(COORDINATE_DIMENSION_MISMATCH, VALUE_OUT_OF_RANGE, SEGMENT_FORM_NOT_ALLOWED, VALUE_OUT_OF_RANGE),
                codes(report));
        assertTrue(report.coverage().unavailableFamilies().contains(ValidationCoverage.RuleFamily.TOPOLOGY));
        assertTrue(report.coverage().unsupportedValues().stream().anyMatch(rule ->
                rule.slot().equals(fixture.field("curve")) && rule.family() == ValidationCoverage.RuleFamily.GEOMETRY_VALUES));
        var sliced = Map.<SymbolRef, TransferValue>of(fixture.field("trace"),
                new TransferGeometry.MultiPolyline(List.of(open)));
        assertEquals(List.of(TYPE_MISMATCH), codes(fixture.validate(item, sliced)));
        var basket = fixture.basket("slice", List.of(), Optional.empty(), TransferEvent.Consistency.INCOMPLETE);
        try (var session = fixture.session()) {
            session.accept(basket, RUN);
            session.accept(object(basket, item, sliced, Optional.empty(), Optional.empty()), RUN);
            session.accept(new TransferEvent.EndBasket(basket.id()), RUN);
            assertEquals(List.of(VALUE_OUT_OF_RANGE), codes(finish(session)));
        }
    }

    @Test
    void checksObjectBasketAndAttributeOidDomainsWithoutGlobalUniqueness() {
        var fixture = new Fixture(HEADER + """
                DOMAIN NumberId = OID 1..20;
                       TextId = OID TEXT*3;
                TOPIC T =
                  BASKET OID AS TextId;
                  CLASS Item =
                    OID AS NumberId;
                    explicitId : TextId;
                    uuid : INTERLIS.UUIDOID;
                  END Item;
                  ASSOCIATION Link =
                    left -- {0..*} Item;
                    right -- {0..*} Item;
                  END Link;
                END T;
                END Checks.
                """);
        var item = fixture.ref("Checks", "T", "Item");
        var link = fixture.ref("Checks", "T", "Link");
        var a = fixture.basket("a", List.of(), Optional.of("too-long"), TransferEvent.Consistency.COMPLETE);
        var b = fixture.basket("b", List.of(), Optional.of("B02"), TransferEvent.Consistency.COMPLETE);
        var validObject = object(a, item, Map.of(), Optional.of("t1"), Optional.of("20"));
        var objectReport = LocalValidator.validateObject(fixture.plan, a, validObject, ValidationOptions.defaults(), RUN);
        assertEquals(ValidationReport.Result.PASSED_CHECKED_SCOPE, objectReport.result());
        assertEquals(0, objectReport.inspectedBaskets());
        assertThrows(ValidationStreamException.class,
                () -> LocalValidator.validateObject(fixture.plan, b, validObject, ValidationOptions.defaults(), RUN));
        var values = Map.<SymbolRef, TransferValue>of(fixture.field("explicitId"), new TransferValue.Oid("abcd"),
                fixture.field("uuid"), new TransferValue.Oid("not-a-uuid"));
        try (var session = fixture.session()) {
            session.accept(a, RUN);
            session.accept(object(a, item, values, Optional.of("t1"), Optional.of("21")), RUN);
            session.accept(object(a, link, Map.of(), Optional.empty(), Optional.empty()), RUN);
            session.accept(new TransferEvent.EndBasket(a.id()), RUN);
            session.accept(b, RUN);
            session.accept(object(b, item, Map.of(), Optional.of("t2"), Optional.of("20")), RUN);
            session.accept(object(b, item, Map.of(), Optional.of("t3"), Optional.of("20")), RUN);
            session.accept(object(b, item, Map.of(), Optional.empty(), Optional.of("20")), RUN);
            session.accept(object(b, item, Map.of(), Optional.empty(), Optional.empty()), RUN);
            session.accept(new TransferEvent.EndBasket(b.id()), RUN);
            var report = finish(session);
            assertEquals(List.of(INVALID_OID, VALUE_OUT_OF_RANGE, INVALID_OID, INVALID_OID,
                    REQUIRED_VALUE_MISSING, REQUIRED_VALUE_MISSING, REQUIRED_TID_MISSING, REQUIRED_OID_MISSING),
                    codes(report));
            assertEquals(List.of(new DataLocation.Slot(fixture.ref("Checks", "T", "Link", "left"))),
                    report.examples().get(4).data().path());
            assertEquals(List.of(new DataLocation.Slot(fixture.ref("Checks", "T", "Link", "right"))),
                    report.examples().get(5).data().path());
            assertTrue(report.examples().getFirst().data().objectType().isEmpty());
        }
    }

    @Test
    void checksEffectiveStructureSlotsAndLeavesReferenceTargetExistenceOutsideScope() {
        var fixture = new Fixture(HEADER + """
                TOPIC T =
                  CLASS Target = END Target;
                  STRUCTURE Base = note : MANDATORY TEXT*20; END Base;
                  STRUCTURE Narrow EXTENDS Base =
                    note (EXTENDED) : MANDATORY TEXT*2;
                    ref : REFERENCE TO Target;
                  END Narrow;
                  STRUCTURE Further EXTENDS Narrow = END Further;
                  STRUCTURE Sibling EXTENDS Base = END Sibling;
                  CLASS Item =
                    detail : Base RESTRICTION (Narrow);
                    names : CLASS RESTRICTION (Target);
                  END Item;
                END T;
                END Checks.
                """);
        var item = fixture.ref("Checks", "T", "Item");
        var further = fixture.ref("Checks", "T", "Further");
        var sibling = fixture.ref("Checks", "T", "Sibling");
        var note = fixture.ref("Checks", "T", "Narrow", "note");
        var ref = fixture.ref("Checks", "T", "Narrow", "ref");
        var reference = new TransferValue.Reference(new TransferId("absent", TransferIdentity.IdOrigin.SOURCE),
                Optional.empty(), false, Optional.empty());
        var good = new TransferValue.Structured(further, Map.of(note, new TransferValue.Text("ok"), ref, reference));
        var name = new TransferValue.ClassName(QualifiedName.of("Checks", "T", "Target"));
        var report = fixture.validate(item, Map.of(fixture.field("detail"), good, fixture.field("names"), name));
        assertEquals(List.of(), codes(report));
        assertTrue(report.coverage().unavailableFamilies().contains(ValidationCoverage.RuleFamily.REFERENTIAL_INTEGRITY));
        var invalid = new TransferValue.Structured(further, Map.of(note, new TransferValue.Text("long"), ref, reference));
        assertEquals(List.of(TEXT_TOO_LONG), codes(fixture.validate(item, Map.of(fixture.field("detail"), invalid))));
        assertEquals(List.of(STRUCTURE_TYPE_MISMATCH), codes(fixture.validate(item,
                Map.of(fixture.field("detail"), new TransferValue.Structured(sibling, Map.of())))));
        assertEquals(List.of(MODEL_VALUE_NOT_ALLOWED), codes(fixture.validate(item, Map.of(fixture.field("names"),
                new TransferValue.ClassName(QualifiedName.of("Checks", "T", "Item"))))));
    }

    @Test
    void appliesImportedInheritedMandatoryDomainOnceInExtendedTopic() {
        var fixture = new Fixture(ValidationPlannerTest.compileWithOriginImport("""
                INTERLIS 2.4;
                MODEL Origin (en) AT "https://example.org/origin" VERSION "1" =
                  DOMAIN Required = MANDATORY TEXT*20;
                  TOPIC BaseTopic (ABSTRACT) = CLASS Base (ABSTRACT) = label : Required; END Base; END BaseTopic;
                END Origin.
                MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
                  IMPORTS Origin;
                  DOMAIN Narrow EXTENDS Origin.Required = TEXT*3;
                  TOPIC T EXTENDS Origin.BaseTopic =
                    CLASS Item EXTENDS Origin.BaseTopic.Base =
                      label (EXTENDED) : Narrow;
                    END Item;
                  END T;
                END Checks.
                """));
        var item = fixture.ref("Checks", "T", "Item");
        var missing = fixture.validate(item, Map.of());
        assertEquals(List.of(REQUIRED_VALUE_MISSING), codes(missing));
        assertEquals(fixture.ref("Checks", "Narrow"), missing.examples().getFirst().rule().declaration());
        assertEquals(List.of(TEXT_TOO_LONG), codes(fixture.validate(item,
                Map.of(fixture.field("label"), new TransferValue.Text("long")))));
    }

    private static List<ValidationCode> codes(ValidationReport report) {
        return report.examples().stream().map(ValidationDiagnostic::code).toList();
    }

    private static TransferValue.NumberValue number(String value) {
        return new TransferValue.NumberValue(value, new BigDecimal(value));
    }

    private static TransferGeometry.Coordinate coord(String... ordinates) {
        return new TransferGeometry.Coordinate(java.util.Arrays.stream(ordinates).map(GeometryAndIdentityTest::number).toList());
    }

    private static TransferEvent.ObjectEvent object(TransferEvent.StartBasket basket, SymbolRef type,
                                                     Map<SymbolRef, TransferValue> values,
                                                     Optional<String> tid, Optional<String> oid) {
        var identity = new TransferIdentity(basket.id(), Optional.empty(),
                tid.map(value -> new TransferId(value, TransferIdentity.IdOrigin.SOURCE)), oid.map(ObjectOid::new), Optional.empty());
        return new TransferEvent.ObjectEvent(new TransferObject(identity, new TransferValue.Structured(type, values)),
                Optional.empty(), TransferEvent.Consistency.COMPLETE);
    }

    private static ValidationReport finish(ValidationSession session) {
        session.accept(new TransferEvent.EndTransfer(), RUN);
        return session.finish();
    }

    private static final class Fixture {
        private final CompiledSchema schema;
        private final ValidationPlan plan;

        Fixture(String model) {
            this(compile(model));
        }

        Fixture(CompiledSchema schema) {
            this(schema, RuntimeBindings.empty());
        }

        Fixture(CompiledSchema schema, RuntimeBindings bindings) {
            this.schema = schema;
            plan = assertInstanceOf(ValidationPlanningResult.Ready.class,
                    ValidationPlanner.plan(transfer(schema), ValidationProfile.LOCAL_ONLY, bindings)).plan();
        }

        SymbolRef ref(String... name) {
            return schema.queries().findQualifiedName(QualifiedName.of(name)).getFirst();
        }

        SymbolRef field(String name) {
            return ref("Checks", "T", "Item", name);
        }

        TransferEvent.DomainBinding binding(String concrete) {
            return new TransferEvent.DomainBinding(ref("Checks", "G"), ref("Checks", concrete));
        }

        TransferEvent.StartBasket basket(String id, List<TransferEvent.DomainBinding> domains,
                                         Optional<String> oid, TransferEvent.Consistency consistency) {
            return new TransferEvent.StartBasket(new BasketId(id, TransferIdentity.IdOrigin.SOURCE), ref("Checks", "T"),
                    List.of(), TransferEvent.BasketKind.FULL, consistency, Optional.empty(), Optional.empty(), oid, domains);
        }

        ValidationSession session() {
            var session = LocalValidator.session(plan, ValidationOptions.defaults());
            session.accept(new TransferEvent.StartTransfer(Optional.empty(), Optional.empty(), Optional.empty(), List.of()), RUN);
            return session;
        }

        ValidationReport validate(SymbolRef type, Map<SymbolRef, TransferValue> fields) {
            var basket = basket("b", List.of(), Optional.empty(), TransferEvent.Consistency.COMPLETE);
            try (var session = session()) {
                session.accept(basket, RUN);
                session.accept(object(basket, type, fields, Optional.empty(), Optional.empty()), RUN);
                session.accept(new TransferEvent.EndBasket(basket.id()), RUN);
                return finish(session);
            }
        }
    }
}
