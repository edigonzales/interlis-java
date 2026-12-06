package guru.interlis.validation.jts.internal;

import guru.interlis.execution.CancellationReason;
import guru.interlis.execution.CancellationToken;
import guru.interlis.execution.OperationCancelledException;
import guru.interlis.model.GeometryKind;
import guru.interlis.model.GeometryType;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.Origin;
import guru.interlis.model.TypeId;
import guru.interlis.transfer.TransferGeometry.*;
import guru.interlis.transfer.TransferIdentity.BasketId;
import guru.interlis.transfer.TransferIdentity.IdOrigin;
import guru.interlis.transfer.TransferIdentity.TransferId;
import guru.interlis.validation.DataLocation;
import guru.interlis.validation.DataLocation.GeometryComponent;
import guru.interlis.validation.GeometryEngine;
import guru.interlis.validation.GeometryWitness;
import guru.interlis.validation.ValidationCode;
import guru.interlis.validation.jts.JtsGeometryEngine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static guru.interlis.validation.DataLocation.GeometryComponent.Kind.*;
import static guru.interlis.validation.jts.internal.TransferGeometryAdapterTest.point;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurveCoverageTest {
    @Test
    void testsTheProtrudingHoleArcAgainstTheNeighbour() {
        var start = point("20", "0");
        var hole = new Ring(List.of(new Polyline(List.of(new CurvePart(start, List.of(
                new Arc(point("24", "8"), point("14", "18"), Optional.empty()),
                new Straight(point("12", "8")), new Straight(start)))))));
        for (var language : List.of(LanguageVersion.ILI23, LanguageVersion.ILI24)) {
            var frame = input("frame", rectangle("0", "0", "20", "20"), language, "4", hole);
            var neighbour = input("neighbour", rectangle("21", "2", "26", "14"), language, "4");
            var findings = new ArrayList<GeometryEngine.Finding>();
            assertEquals(GeometryEngine.Check.INVALID, checkCoverage(List.of(frame, neighbour),
                    GeometryEngine.CoveragePurpose.AREA, findings));
            assertEquals(2, findings.size());
            for (int i = 0; i < findings.size(); i++) {
                var finding = findings.get(i);
                assertEquals(ValidationCode.GEOMETRY_AREA_OVERLAP, finding.code());
                assertEquals("neighbour", tid(finding.location()));
                assertEquals(path(1, 2 * i + 1), finding.path());
                var related = finding.relatedLocations().getFirst();
                assertEquals("frame", tid(related));
                assertEquals(path(2, 1), related.path());
                var witness = finding.witness().orElseThrow();
                assertEquals(GeometryWitness.Kind.INTERSECTION, witness.kind());
                assertEquals(0, new BigDecimal("22").compareTo(witness.x()));
                assertEquals(0, BigDecimal.valueOf(2 + 12L * i).compareTo(witness.y()));
            }
            var outsideArc = input("outsideArc", rectangle("23.8", "13", "25", "14"), language, "4");
            findings.clear();
            assertEquals(GeometryEngine.Check.VALID, checkCoverage(List.of(frame, outsideArc),
                    GeometryEngine.CoveragePurpose.AREA, findings));
            assertTrue(findings.isEmpty());
        }
    }

    @Test
    void comparesUnindexableFacesWithoutClaimingGapFreeCoverage() {
        var maximum = BigDecimal.valueOf(Double.MAX_VALUE).toPlainString();
        var wide = input("wide", rectangle("0", "0", maximum, "16"));
        var inside = input("inside", rectangle("2", "2", "4", "4"));
        var findings = new ArrayList<GeometryEngine.Finding>();
        assertEquals(GeometryEngine.Check.VALID,
                checkCoverage(List.of(wide), GeometryEngine.CoveragePurpose.AREA, findings));
        assertTrue(findings.isEmpty());
        assertEquals(GeometryEngine.Check.MISSING_PARAMETERS,
                checkCoverage(List.of(wide), GeometryEngine.CoveragePurpose.AREA_WITHOUT_GAPS, findings));
        assertTrue(findings.isEmpty());
        assertEquals(GeometryEngine.Check.INVALID,
                checkCoverage(List.of(wide, inside), GeometryEngine.CoveragePurpose.AREA_WITHOUT_GAPS, findings));
        assertEquals(List.of(ValidationCode.GEOMETRY_AREA_OVERLAP),
                findings.stream().map(GeometryEngine.Finding::code).toList());
    }

    @Test
    void keepsIndependentOverlapsAndSkipsGapsWhenAThirdRingIsOpen() {
        var outer = input("outer", rectangle("0", "0", "20", "20"));
        var inner = input("inner", rectangle("4", "4", "7", "7"));
        var open = new CurvePart(point("40", "40"), List.of(new Straight(point("48", "40")),
                new Straight(point("48", "48")), new Straight(point("40", "48"))));
        var broken = input("broken", new Ring(List.of(new Polyline(List.of(open)))));
        var findings = new ArrayList<GeometryEngine.Finding>();
        assertEquals(GeometryEngine.Check.INVALID, checkCoverage(List.of(outer, inner),
                GeometryEngine.CoveragePurpose.AREA, findings));
        assertEquals(List.of(ValidationCode.GEOMETRY_AREA_OVERLAP),
                findings.stream().map(GeometryEngine.Finding::code).toList());
        var independent = findings.getFirst();
        findings.clear();
        assertEquals(GeometryEngine.Check.INVALID, checkCoverage(List.of(outer, inner, broken),
                GeometryEngine.CoveragePurpose.AREA, findings));
        assertEquals(List.of(independent), findings);

        var frame = input("outer", rectangle("0", "0", "20", "20"), rectangle("4", "4", "7", "7"));
        findings.clear();
        assertEquals(GeometryEngine.Check.INVALID, checkCoverage(List.of(frame),
                GeometryEngine.CoveragePurpose.AREA_WITHOUT_GAPS, findings));
        assertEquals(List.of(ValidationCode.GEOMETRY_GAP), findings.stream().map(GeometryEngine.Finding::code).toList());
        findings.clear();
        assertEquals(GeometryEngine.Check.INVALID, checkCoverage(List.of(frame, broken),
                GeometryEngine.CoveragePurpose.AREA_WITHOUT_GAPS, findings));
        assertTrue(findings.isEmpty());
    }

    @Test
    void reportsTheInnerBoundariesOfEachGapWithoutIncludingOtherGaps() {
        // INTERLIS 2.4 section 3.14. Each bounded free face has a separate outer contour.
        var inputs = List.of(
                input("shell", rectangle("0", "0", "20", "20"), gapWithSplitTop(2, 18)),
                input("outerIsland", rectangle("4", "4", "16", "16"), gapWithSplitTop(6, 14)),
                input("innerIsland", rectangle("8", "8", "12", "12")),
                input("anotherInnerIsland", rectangle("6.5", "7", "7.5", "8")),
                input("secondIsland", rectangle("2.5", "3", "3.5", "4")),
                input("outside", rectangle("21", "21", "22", "22")));
        var findings = new ArrayList<GeometryEngine.Finding>();
        assertEquals(GeometryEngine.Check.INVALID, checkCoverage(inputs, GeometryEngine.CoveragePurpose.AREA_WITHOUT_GAPS,
                findings));
        assertEquals(2, findings.size());
        assertGap(findings.getFirst(), "shell", "18", "2", Set.of("outerIsland", "secondIsland"));
        assertGap(findings.getLast(), "outerIsland", "14", "6", Set.of("innerIsland", "anotherInnerIsland"));
    }

    @Test
    void reportsCrossingsWithTheNextNeighbourAfterMatchingASharedEdge() {
        var inputs = List.of(
                input("middle", rectangle("10", "10", "20", "20")),
                input("west", rectangle("5", "10", "10", "20")),
                input("east", rectangle("18", "16", "24", "18")));
        var findings = new ArrayList<GeometryEngine.Finding>();
        assertEquals(GeometryEngine.Check.INVALID, checkCoverage(inputs, GeometryEngine.CoveragePurpose.AREA, findings));
        assertEquals(2, findings.size());
        assertCrossing(findings.getFirst(), 1, "16");
        assertCrossing(findings.getLast(), 3, "18");
    }

    @Test
    void cancelsGapTracingAfterClosingBothSourceCursorsWithoutPublishingAGap() {
        var inputs = List.of(input("shell", rectangle("0", "0", "20", "20"), gapWithSplitTop(2, 18)));
        var findings = new ArrayList<GeometryEngine.Finding>();
        var closes = new AtomicInteger();
        var walker = StackWalker.getInstance();
        var cancelled = CancellationToken.requested(CancellationReason.USER_REQUESTED);
        var control = new GeometryEngine.Control(() -> {
            if (closes.get() == 2 && walker.walk(frames -> frames.anyMatch(frame ->
                    frame.getClassName().equals(CurveCoverage.class.getName()) && frame.getMethodName().equals("gaps")))) {
                cancelled.throwIfCancellationRequested();
            }
        }, findings::add);

        assertThrows(OperationCancelledException.class, () -> JtsGeometryEngine.standard().checkCoverage(
                source(inputs, closes::incrementAndGet), GeometryEngine.CoveragePurpose.AREA_WITHOUT_GAPS, control));
        assertEquals(2, closes.get());
        assertTrue(findings.isEmpty());
    }

    private static GeometryEngine.Check checkCoverage(List<GeometryEngine.Input> inputs, GeometryEngine.CoveragePurpose purpose,
                                                      List<GeometryEngine.Finding> findings) {
        return JtsGeometryEngine.standard().checkCoverage(source(inputs, () -> {}), purpose,
                new GeometryEngine.Control(() -> {}, findings::add));
    }

    private static GeometryEngine.Source source(List<GeometryEngine.Input> inputs, Runnable close) {
        return new GeometryEngine.Source() {
            @Override public boolean complete() {
                return true;
            }

            @Override public GeometryEngine.Cursor open() {
                var iterator = inputs.iterator();
                return new GeometryEngine.Cursor() {
                    @Override public Optional<GeometryEngine.Input> next() {
                        return iterator.hasNext() ? Optional.of(iterator.next()) : Optional.empty();
                    }

                    @Override public void close() {
                        close.run();
                    }
                };
            }
        };
    }

    private static void assertCrossing(GeometryEngine.Finding finding, int easternSegment, String y) {
        assertEquals(ValidationCode.GEOMETRY_AREA_OVERLAP, finding.code());
        assertEquals("east", tid(finding.location()));
        assertEquals(path(1, easternSegment), finding.path());
        var related = finding.relatedLocations();
        assertEquals(1, related.size());
        assertEquals("middle", tid(related.getFirst()));
        assertEquals(path(1, 2), related.getFirst().path());
        var witness = finding.witness().orElseThrow();
        assertEquals(GeometryWitness.Kind.INTERSECTION, witness.kind());
        assertEquals(0, new BigDecimal("20").compareTo(witness.x()));
        assertEquals(0, new BigDecimal(y).compareTo(witness.y()));
    }

    private static void assertGap(GeometryEngine.Finding finding, String source, String x, String y, Set<String> islands) {
        assertEquals(ValidationCode.GEOMETRY_GAP, finding.code());
        assertEquals(source, tid(finding.location()));
        assertEquals(0, new BigDecimal(x).compareTo(finding.witness().orElseThrow().x()));
        assertEquals(0, new BigDecimal(y).compareTo(finding.witness().orElseThrow().y()));
        assertEquals(GeometryWitness.Kind.GAP_BOUNDARY, finding.witness().orElseThrow().kind());
        assertEquals(path(2, 1), finding.path());
        assertEquals(islands, finding.relatedLocations().stream().map(CurveCoverageTest::tid).collect(Collectors.toSet()));
        finding.relatedLocations().forEach(location -> assertEquals(path(1, 1), location.path()));
    }

    private static List<GeometryComponent> path(int ring, int segment) {
        return List.of(new GeometryComponent(RING, ring), new GeometryComponent(LINE, 1),
                new GeometryComponent(PART, 1), new GeometryComponent(SEGMENT, segment));
    }

    private static String tid(DataLocation location) {
        return location.tid().orElseThrow().value();
    }

    private static GeometryEngine.Input input(String tid, Ring shell, Ring... holes) {
        return input(tid, shell, LanguageVersion.ILI24, "0.001", holes);
    }

    private static GeometryEngine.Input input(String tid, Ring shell, LanguageVersion language,
                                               String overlap, Ring... holes) {
        var type = new GeometryType(new TypeId("surface"), new Origin.PredefinedOrigin(language, "surface"),
                GeometryKind.SURFACE, List.of(), Optional.empty(), Optional.empty(), false, true, Optional.empty());
        var location = new DataLocation(Optional.empty(), new BasketId("basket", IdOrigin.SOURCE),
                Optional.of(new TransferId(tid, IdOrigin.SOURCE)), Optional.empty(), Optional.empty(), List.of());
        return new GeometryEngine.Input(new Surface(shell, List.of(holes)), type, location, language,
                Optional.of(new BigDecimal("0.001")), Optional.of(new BigDecimal(overlap)), false);
    }

    private static Ring rectangle(String lowX, String lowY, String highX, String highY) {
        var start = point(lowX, lowY);
        var part = new CurvePart(start, List.of(new Straight(point(highX, lowY)), new Straight(point(highX, highY)),
                new Straight(point(lowX, highY)), new Straight(start)));
        return new Ring(List.of(new Polyline(List.of(part))));
    }

    private static Ring gapWithSplitTop(int lower, int upper) {
        var low = Integer.toString(lower);
        var high = Integer.toString(upper);
        var start = point(low, low);
        var segments = new ArrayList<Segment>();
        segments.add(new Straight(point(high, low)));
        segments.add(new Straight(point(high, high)));
        // Keep the original first edge and witness, but make the repeated island queries index the gap.
        var x = BigDecimal.valueOf(upper);
        var step = BigDecimal.valueOf(upper - lower).divide(BigDecimal.valueOf(32));
        for (int i = 1; i <= 32; i++) {
            x = x.subtract(step);
            segments.add(new Straight(point(x.toPlainString(), high)));
        }
        segments.add(new Straight(start));
        return new Ring(List.of(new Polyline(List.of(new CurvePart(start, segments)))));
    }
}
