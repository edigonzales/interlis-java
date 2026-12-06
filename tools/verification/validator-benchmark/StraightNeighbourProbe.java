import com.sun.management.ThreadMXBean;
import guru.interlis.model.GeometryKind;
import guru.interlis.model.GeometryType;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.Origin;
import guru.interlis.model.TypeId;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferGeometry.Coordinate;
import guru.interlis.transfer.TransferGeometry.CurvePart;
import guru.interlis.transfer.TransferGeometry.Polyline;
import guru.interlis.transfer.TransferGeometry.Ring;
import guru.interlis.transfer.TransferGeometry.Segment;
import guru.interlis.transfer.TransferGeometry.Straight;
import guru.interlis.transfer.TransferGeometry.Surface;
import guru.interlis.transfer.TransferValue.NumberValue;
import guru.interlis.validation.DataLocation;
import guru.interlis.validation.GeometryEngine;
import guru.interlis.validation.jts.JtsGeometryEngine;

import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Whole local topology operations on prebuilt, deterministically valid rings. */
class StraightNeighbourProbe {
    private static final JtsGeometryEngine ENGINE = JtsGeometryEngine.standard();
    private static final GeometryEngine.Check VALID = GeometryEngine.Check.VALID;
    private static final int OUTLINE_SIDE = 128;
    private static final GeometryEngine.Control CONTROL = new GeometryEngine.Control(() -> {}, finding -> {
        throw new AssertionError(finding);
    });
    private static volatile GeometryEngine.Check result;

    public static void main(String[] args) {
        if (args.length != 3) throw new IllegalArgumentException("Expected footprint|outline WARMUPS OPERATIONS");
        String shape = args[0];
        int warmups = Integer.parseInt(args[1]);
        int operations = Integer.parseInt(args[2]);
        if (warmups < 0 || operations < 1) throw new IllegalArgumentException("Invalid iteration counts");
        var points = switch (shape) {
            case "footprint" -> List.of(point(0, 0), point(3, 0), point(6, 0), point(8, 1), point(8, 3),
                    point(6, 3), point(6, 5), point(2, 5), point(1, 4), point(0, 4));
            case "outline" -> outline();
            default -> throw new IllegalArgumentException("Unknown shape: " + shape);
        };
        var language = shape.equals("footprint") ? LanguageVersion.ILI23 : LanguageVersion.ILI24;
        var input = fixture(points, language);
        long visits = checkVisits(input);
        checkCancellation(input, visits / 2);
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemorySupported()) throw new IllegalStateException("Thread allocation unavailable");
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);

        run(input, warmups);
        long before = bean.getCurrentThreadAllocatedBytes();
        long start = System.nanoTime();
        run(input, operations);
        long elapsed = System.nanoTime() - start;
        long allocated = bean.getCurrentThreadAllocatedBytes() - before;

        if (result != VALID || elapsed <= 0 || allocated <= 0 || checkVisits(input) != visits) {
            throw new AssertionError("Invalid result or counters");
        }
        System.out.printf("%s\t%d\t%d\t%d\t%d\t%d\t%d\t%s%n",
                shape, points.size(), warmups, operations, elapsed, allocated, visits, result);
    }

    private static void run(GeometryEngine.Input input, int count) {
        for (int i = 0; i < count; i++) {
            result = ENGINE.checkValue(input, CONTROL);
            if (result != VALID) throw new AssertionError(result);
        }
    }

    private static long checkVisits(GeometryEngine.Input input) {
        long[] visits = {0};
        var control = new GeometryEngine.Control(() -> visits[0]++, CONTROL.findings());
        if (ENGINE.checkValue(input, control) != VALID || visits[0] == 0) throw new AssertionError("Invalid fixture");
        return visits[0];
    }

    private static void checkCancellation(GeometryEngine.Input input, long limit) {
        long[] visits = {0};
        var stop = new IllegalStateException("cancelled probe");
        var control = new GeometryEngine.Control(() -> {
            if (++visits[0] == limit) throw stop;
        }, CONTROL.findings());
        try {
            ENGINE.checkValue(input, control);
        } catch (IllegalStateException caught) {
            if (caught == stop && visits[0] == limit) return;
            throw caught;
        }
        throw new AssertionError("Cancellation swallowed");
    }

    private static List<Coordinate> outline() {
        var points = new ArrayList<Coordinate>(2 * OUTLINE_SIDE);
        // The monotone chains have disjoint Y ranges and share only their two closing sides.
        for (int x = 0; x < OUTLINE_SIDE; x++) points.add(point(x, x * x % 23));
        for (int x = OUTLINE_SIDE - 1; x >= 0; x--) points.add(point(x, 50 + (x * x + 3 * x) % 23));
        return points;
    }

    private static GeometryEngine.Input fixture(List<Coordinate> points, LanguageVersion language) {
        var start = points.getFirst();
        List<Segment> segments = new ArrayList<>(points.size());
        for (int i = 1; i < points.size(); i++) segments.add(new Straight(points.get(i)));
        segments.add(new Straight(start));
        TransferGeometry value = new Surface(new Ring(List.of(new Polyline(List.of(new CurvePart(start, segments))))), List.of());
        var type = new GeometryType(new TypeId("local-probe"), new Origin.PredefinedOrigin(language, "local-probe"),
                GeometryKind.SURFACE, List.of(), Optional.empty(), Optional.empty(), false, true, Optional.empty());
        var location = new DataLocation(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), List.of());
        var quantum = Optional.of(new BigDecimal("0.001"));
        return new GeometryEngine.Input(value, type, location, language, quantum, quantum, false);
    }

    private static Coordinate point(int x, int y) {
        return new Coordinate(List.of(number(x), number(y)));
    }

    private static NumberValue number(int value) {
        return new NumberValue(Integer.toString(value), BigDecimal.valueOf(value));
    }
}
