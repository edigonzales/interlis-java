import com.sun.management.ThreadMXBean;
import guru.interlis.model.GeometryKind;
import guru.interlis.model.GeometryType;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.Origin;
import guru.interlis.model.TypeId;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferGeometry.Arc;
import guru.interlis.transfer.TransferGeometry.Coordinate;
import guru.interlis.transfer.TransferGeometry.CurvePart;
import guru.interlis.transfer.TransferGeometry.MultiSurface;
import guru.interlis.transfer.TransferGeometry.Polyline;
import guru.interlis.transfer.TransferGeometry.Ring;
import guru.interlis.transfer.TransferGeometry.Segment;
import guru.interlis.transfer.TransferGeometry.Straight;
import guru.interlis.transfer.TransferGeometry.Surface;
import guru.interlis.transfer.TransferIdentity.BasketId;
import guru.interlis.transfer.TransferIdentity.IdOrigin;
import guru.interlis.transfer.TransferIdentity.TransferId;
import guru.interlis.transfer.TransferValue.NumberValue;
import guru.interlis.validation.DataLocation;
import guru.interlis.validation.GeometryEngine;
import guru.interlis.validation.GeometryWitness;
import guru.interlis.validation.ValidationCode;
import guru.interlis.validation.jts.JtsGeometryEngine;

import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static guru.interlis.validation.GeometryEngine.Check.*;
import static guru.interlis.validation.GeometryEngine.CoveragePurpose.*;

/** Runs complete direct geometry operations on deterministic, independently known shapes. */
class ValidatorAreaProbe {
    private static final JtsGeometryEngine ENGINE = JtsGeometryEngine.standard();
    private static final BigDecimal QUANTUM = new BigDecimal("0.001");
    private static volatile GeometryEngine.Check result;

    public static void main(String[] args) {
        if (args.length != 4) throw new IllegalArgumentException("Expected CASE SIZE WARMUPS OPERATIONS");
        int size = Integer.parseInt(args[1]);
        int warmups = Integer.parseInt(args[2]);
        int operations = Integer.parseInt(args[3]);
        if (warmups < 0 || operations < 1) throw new IllegalArgumentException("Invalid iteration counts");
        var fixture = fixture(args[0], size);
        for (int i = 0; i < warmups; i++) fixture.run();
        fixture.clearCounters();
        var memory = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!memory.isThreadAllocatedMemoryEnabled()) memory.setThreadAllocatedMemoryEnabled(true);
        var allocated = memory.getCurrentThreadAllocatedBytes();
        long start = System.nanoTime();
        for (int i = 0; i < operations; i++) fixture.run();
        long elapsed = System.nanoTime() - start;
        allocated = memory.getCurrentThreadAllocatedBytes() - allocated;
        fixture.verifyWitnesses();
        System.out.printf("%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%s%n", args[0], size, operations,
                elapsed, allocated, fixture.opens, fixture.delivered, fixture.visits, result);
    }

    private static Fixture fixture(String name, int size) {
        return switch (name) {
            case "strips" -> coverage(List.of(stripe(size, 0), stripe(size, 9)), AREA, true, VALID, null, 0);
            case "combs" -> coverage(List.of(comb(size, false, false), comb(size, true, false)), AREA, true, VALID, null, 0);
            case "comb-contact" -> coverage(List.of(comb(size, false, false), comb(size, true, true)), AREA, true, VALID, null, 0);
            case "comb-contained" -> coverage(List.of(comb(size, false, false), rectangle(1, 1, 2, 2)), AREA, true,
                    INVALID, ValidationCode.GEOMETRY_AREA_OVERLAP, 1);
            case "neighbours" -> coverage(neighbours(size), AREA, true, VALID, null, 0);
            case "disjoint-multi" -> new Fixture(List.of(input(new MultiSurface(islands(size, false)),
                    GeometryKind.MULTISURFACE, 0)), null, true, VALID, null, 0);
            case "gap" -> coverage(gap(size, false), AREA_WITHOUT_GAPS, true, INVALID,
                    ValidationCode.GEOMETRY_GAP, size);
            case "gap-filled" -> coverage(gap(size, true), AREA_WITHOUT_GAPS, true, VALID, null, 0);
            case "gap-incomplete" -> coverage(gap(size, false), AREA_WITHOUT_GAPS, false, MISSING_PARAMETERS, null, 0);
            default -> throw new IllegalArgumentException("Unknown case " + name);
        };
    }

    private static Fixture coverage(List<Surface> faces, GeometryEngine.CoveragePurpose purpose, boolean complete,
                                    GeometryEngine.Check expected, ValidationCode finding, int related) {
        var inputs = new ArrayList<GeometryEngine.Input>();
        for (int i = 0; i < faces.size(); i++) inputs.add(input(faces.get(i), GeometryKind.AREA, i));
        return new Fixture(inputs, purpose, complete, expected, finding, related);
    }

    private static Surface stripe(int size, int offset) {
        int length = (size - 2) / 2;
        var points = new ArrayList<Coordinate>();
        for (int i = 0; i <= length; i++) points.add(point(i, i + offset));
        for (int i = length; i >= 0; i--) points.add(point(i, i + offset + 4));
        points.add(points.getFirst());
        return new Surface(ring(points), List.of());
    }

    private static Surface comb(int teeth, boolean upper, boolean contact) {
        int width = 4 * teeth + 1;
        var points = new ArrayList<Coordinate>();
        if (upper) {
            points.addAll(List.of(point(0, 100), point(0, 96)));
            for (int i = 0; i < teeth; i++) {
                int left = 4 * i + 3;
                if (contact && i == 0) {
                    points.addAll(List.of(point(2, 96), point(2, 80), point(4, 79), point(4, 96)));
                } else {
                    points.addAll(List.of(point(left, 96), point(left, 20), point(left + 1, 20), point(left + 1, 96)));
                }
            }
            points.addAll(List.of(point(width, 96), point(width, 100), points.getFirst()));
        } else {
            points.addAll(List.of(point(0, 0), point(width, 0), point(width, 4)));
            for (int i = teeth - 1; i >= 0; i--) {
                int right = 4 * i + 2;
                points.addAll(List.of(point(right, 4), point(right, 80), point(right - 1, 80), point(right - 1, 4)));
            }
            points.addAll(List.of(point(0, 4), points.getFirst()));
        }
        return new Surface(ring(points), List.of());
    }

    private static List<Surface> neighbours(int count) {
        var surfaces = new ArrayList<Surface>();
        var start = point(0, 0);
        var segments = new ArrayList<Segment>();
        segments.add(new Arc(point(64, -6), point(128, 0), Optional.empty()));
        for (int y = 16; y <= 1024; y += 16) segments.add(new Straight(point(128, y)));
        segments.add(new Arc(point(64, 1030), point(0, 1024), Optional.empty()));
        segments.add(new Straight(start));
        var shell = new Ring(List.of(new Polyline(List.of(new CurvePart(start, segments)))));
        surfaces.add(new Surface(shell, List.of(rectangle(20, 20, 40, 40).shell(), rectangle(50, 50, 70, 70).shell())));
        for (int i = 0; i < count; i++) {
            int y = i * 64;
            var points = new ArrayList<>(List.of(point(128, y), point(160, y), point(160, y + 64), point(128, y + 64)));
            for (int dy = 48; dy >= 0; dy -= 16) points.add(point(128, y + dy));
            surfaces.add(new Surface(ring(points), List.of()));
        }
        return surfaces;
    }

    private static List<Surface> gap(int count, boolean filled) {
        var start = point(64, 64);
        var segments = new ArrayList<Segment>();
        for (int i = 1; i <= 64; i++) {
            int x = 64 + i * 64;
            var end = point(x, 64);
            segments.add(i % 16 == 0 ? new Arc(point(x - 32, 62), end, Optional.empty()) : new Straight(end));
        }
        for (int i = 1; i <= 64; i++) segments.add(new Straight(point(4160, 64 + i * 64)));
        for (int i = 1; i <= 64; i++) segments.add(new Straight(point(4160 - i * 64, 4160)));
        for (int i = 1; i <= 64; i++) segments.add(new Straight(point(64, 4160 - i * 64)));
        var inner = new Ring(List.of(new Polyline(List.of(new CurvePart(start, segments)))));
        var frame = new Surface(rectangle(0, 0, 4224, 4224).shell(), List.of(inner));
        if (filled) return List.of(frame, new Surface(inner, List.of()));
        var faces = new ArrayList<>(List.of(frame));
        faces.addAll(islands(count, true));
        return faces;
    }

    private static List<Surface> islands(int count, boolean contact) {
        var surfaces = new ArrayList<Surface>();
        for (int i = 0; i < count; i++) {
            int x = 128 + 64 * (i % 16);
            int y = 128 + 64 * (i / 16);
            if (contact && i == 1) {
                x = 148;
                y = 148;
            }
            surfaces.add(rectangle(x, y, x + 20, y + 20));
        }
        return surfaces;
    }

    private static Surface rectangle(int x1, int y1, int x2, int y2) {
        return new Surface(ring(List.of(point(x1, y1), point(x2, y1), point(x2, y2), point(x1, y2), point(x1, y1))), List.of());
    }

    private static Ring ring(List<Coordinate> points) {
        List<Segment> segments = points.stream().skip(1).<Segment>map(Straight::new).toList();
        return new Ring(List.of(new Polyline(List.of(new CurvePart(points.getFirst(), segments)))));
    }

    private static Coordinate point(int... xy) {
        return new Coordinate(Arrays.stream(xy).mapToObj(n -> new NumberValue(Integer.toString(n), BigDecimal.valueOf(n))).toList());
    }

    private static GeometryEngine.Input input(TransferGeometry shape, GeometryKind kind, int ordinal) {
        var language = LanguageVersion.ILI24;
        var type = new GeometryType(new TypeId("area-probe"), new Origin.PredefinedOrigin(language, "area-probe"),
                kind, List.of(), Optional.empty(), Optional.empty(), false, true, Optional.empty());
        var location = new DataLocation(Optional.empty(), new BasketId("probe", IdOrigin.SOURCE),
                Optional.of(new TransferId("p" + ordinal, IdOrigin.SOURCE)), Optional.empty(), Optional.empty(), List.of());
        return new GeometryEngine.Input(shape, type, location, language, Optional.of(QUANTUM), Optional.of(QUANTUM), false);
    }

    private static final class Fixture implements GeometryEngine.Source {
        private final List<GeometryEngine.Input> shapes;
        private final GeometryEngine.CoveragePurpose purpose;
        private final boolean complete;
        private final GeometryEngine.Check expected;
        private final ValidationCode finding;
        private final int related;
        private final List<GeometryEngine.Finding> findings = new ArrayList<>();
        private long visits, opens, delivered, closes;
        private final GeometryEngine.Control control = new GeometryEngine.Control(() -> visits++, findings::add);

        Fixture(List<GeometryEngine.Input> shapes, GeometryEngine.CoveragePurpose purpose, boolean complete,
                GeometryEngine.Check expected, ValidationCode finding, int related) {
            this.shapes = shapes;
            this.purpose = purpose;
            this.complete = complete;
            this.expected = expected;
            this.finding = finding;
            this.related = related;
        }

        void run() {
            findings.clear();
            long opensBefore = opens;
            result = purpose == null ? ENGINE.checkValue(shapes.getFirst(), control) : ENGINE.checkCoverage(this, purpose, control);
            if (result != expected || purpose != null && opens == opensBefore
                    || closes != opens || delivered != opens * shapes.size()) {
                throw new AssertionError("Unexpected result or cursor state: " + result + " / " + findings);
            }
            if (finding == null) {
                if (!findings.isEmpty()) throw new AssertionError(findings);
            } else if (findings.isEmpty() || findings.stream().anyMatch(f -> f.code() != finding
                    || f.relatedLocations().size() != related || f.witness().isEmpty()
                    || finding == ValidationCode.GEOMETRY_GAP && f.witness().orElseThrow().kind() != GeometryWitness.Kind.GAP_BOUNDARY)
                    || finding == ValidationCode.GEOMETRY_GAP && findings.size() != 1) {
                throw new AssertionError(findings);
            }
        }

        void clearCounters() {
            visits = opens = delivered = closes = 0;
        }

        void verifyWitnesses() {
            if (finding == null) return;
            int x = finding == ValidationCode.GEOMETRY_GAP ? 128 : 1;
            int y = finding == ValidationCode.GEOMETRY_GAP ? 64 : 1;
            for (var evidence : findings) {
                var witness = evidence.witness().orElseThrow();
                if (witness.x().compareTo(BigDecimal.valueOf(x)) != 0 || witness.y().compareTo(BigDecimal.valueOf(y)) != 0) {
                    throw new AssertionError("Unexpected witness: " + witness);
                }
                if (finding == ValidationCode.GEOMETRY_GAP) {
                    var participants = evidence.relatedLocations().stream().map(DataLocation::tid).collect(Collectors.toSet());
                    var expected = shapes.stream().skip(1).map(shape -> shape.location().tid()).collect(Collectors.toSet());
                    if (!evidence.location().tid().equals(shapes.getFirst().location().tid()) || !participants.equals(expected)) {
                        throw new AssertionError("Unexpected gap participants: " + evidence);
                    }
                }
            }
        }

        @Override public boolean complete() { return complete; }

        @Override public GeometryEngine.Cursor open() {
            opens++;
            var iterator = shapes.iterator();
            return new GeometryEngine.Cursor() {
                @Override public Optional<GeometryEngine.Input> next() {
                    if (!iterator.hasNext()) return Optional.empty();
                    delivered++;
                    return Optional.of(iterator.next());
                }

                @Override public void close() { closes++; }
            };
        }
    }
}
