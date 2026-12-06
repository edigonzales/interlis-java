package guru.interlis.validation.jts.internal;

import static guru.interlis.validation.jts.internal.CurveSegment.Point;
import static guru.interlis.validation.jts.internal.CurveSegment.Straight;

/** Shadow-class counters for a single-threaded, untimed SDK replay. */
public final class P6PairCounts {
    private static long visits;
    private static long eligible;
    private static long skipped;
    private static long kernel;

    private P6PairCounts() {}

    static Point visit(CurveSegment a, CurveSegment b, boolean consecutive, boolean wrap) {
        visits++;
        if (!(a instanceof Straight) || !(b instanceof Straight)
                || !a.start().isExact() || !a.end().isExact() || !b.start().isExact() || !b.end().isExact()) {
            return null;
        }
        if (consecutive && a.end().equals(b.start()) && hasCertifiedSide(a, b.end())) {
            eligible++;
            return a.end();
        }
        if (wrap && a.start().equals(b.end()) && hasCertifiedSide(a, b.start())) {
            eligible++;
            return a.start();
        }
        return null;
    }

    private static boolean hasCertifiedSide(CurveSegment a, Point opposite) {
        int sign = Point.filteredOrientation(a.start(), a.end(), opposite);
        return sign == -1 || sign == 1;
    }

    static void skipped(Point joint) {
        if (joint == null) {
            throw new AssertionError("The candidate skipped a pair outside the certified subset");
        }
        skipped++;
    }

    static void kernel(Point joint, CurveIntersections.Result result, boolean candidate) {
        kernel++;
        if (joint == null) {
            return;
        }
        if (candidate) {
            throw new AssertionError("The candidate classified an eligible pair");
        }
        if (result.undetermined() || result.hits().size() != 1) {
            throw new AssertionError("An eligible baseline pair did not have exactly one determined hit");
        }
        var hit = result.hits().getFirst();
        if (hit.kind() != CurveIntersections.Kind.CONTACT || !hit.point().isExact() || !joint.equals(hit.point())) {
            throw new AssertionError("An eligible baseline pair did not meet at its expected joint");
        }
    }

    public static void report(String phase) {
        if (visits != skipped + kernel || eligible < skipped) {
            throw new AssertionError("Inconsistent pair accounting");
        }
        System.out.printf("pairs\t%s\t%d\t%d\t%d\t%d%n", phase, visits, eligible, skipped, kernel);
        visits = eligible = skipped = kernel = 0;
    }
}
