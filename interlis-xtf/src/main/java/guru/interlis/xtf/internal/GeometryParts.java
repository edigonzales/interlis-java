package guru.interlis.xtf.internal;

import guru.interlis.transfer.TransferGeometry.*;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.InvalidGeometry;
import guru.interlis.transfer.TransferValue.InvalidGeometry.Part;
import guru.interlis.transfer.TransferValue.InvalidGeometry.Step;
import guru.interlis.transfer.TransferValue.NumberValue;
import guru.interlis.transfer.TransferValue.Structured;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static guru.interlis.transfer.TransferValue.InvalidGeometry.Kind.*;

/** Assembles exact geometry where possible and records original positions of damaged parts. */
public final class GeometryParts {
    private GeometryParts() {}

    public static TransferValue coordinate(List<TransferValue> ordinates) {
        var numbers = complete(ordinates, NumberValue.class);
        if (numbers != null) {
            return new Coordinate(numbers);
        }
        var parts = new ArrayList<Part>(ordinates.size());
        for (int i = 0; i < ordinates.size(); i++) {
            add(parts, ordinates.get(i), new Step(AXIS, i + 1));
        }
        return new InvalidGeometry(parts);
    }

    /** Returns an exact `Straight` or the unavailable endpoint. */
    public static Object straight(TransferValue end) {
        if (end instanceof Coordinate point) {
            return new Straight(point);
        }
        var parts = new ArrayList<Part>();
        add(parts, end, new Step(END, 1));
        return new InvalidGeometry(parts);
    }

    public static Object arc(TransferValue end, TransferValue support, TransferValue radius, RadiusConvention convention) {
        return arc(end, support, radius, convention, false);
    }

    /** Returns an exact `Arc` or ordered parts of a structurally readable arc. */
    public static Object arc(TransferValue end, TransferValue support, TransferValue radius, RadiusConvention convention,
                             boolean supportFirst) {
        if (end instanceof Coordinate point && support instanceof Coordinate intermediate
                && (radius == null || radius instanceof NumberValue)) {
            return new Arc(intermediate, point, radius == null ? Optional.empty()
                    : Optional.of(new ArcRadius((NumberValue) radius, convention)));
        }
        var parts = new ArrayList<Part>();
        if (supportFirst) {
            add(parts, support, new Step(SUPPORT, 1));
        }
        add(parts, end, new Step(END, 1));
        if (!supportFirst) {
            add(parts, support, new Step(SUPPORT, 1));
        }
        if (radius != null) {
            add(parts, radius, new Step(RADIUS, 1));
        }
        return new InvalidGeometry(parts);
    }

    public static TransferValue line(TransferValue start, List<Object> segments, Optional<Structured> lineAttributes) {
        if (start instanceof Coordinate point) {
            var complete = complete(segments, Segment.class);
            if (complete != null) {
                return new Polyline(List.of(new CurvePart(point, complete)), lineAttributes);
            }
        }
        var parts = new ArrayList<Part>();
        lineAttributes.ifPresent(attributes -> add(parts, attributes));
        var curve = new Step(PART, 1);
        add(parts, start, curve, new Step(START, 1));
        TransferValue precedingEnd = start;
        for (int i = 0; i < segments.size(); i++) {
            var path = new Step(SEGMENT, i + 1);
            switch (segments.get(i)) {
                case Segment segment -> {
                    if (precedingEnd instanceof Coordinate from) {
                        var intact = new Polyline(List.of(new CurvePart(from, List.of(segment))));
                        add(parts, intact, curve, path);
                    } else {
                        add(parts, segment.end(), curve, path, new Step(END, 1));
                        if (segment instanceof Arc arc) {
                            add(parts, arc.support(), curve, path, new Step(SUPPORT, 1));
                            arc.radius().ifPresent(radius ->
                                    add(parts, radius.sourceValue(), curve, path, new Step(RADIUS, 1)));
                        }
                    }
                    precedingEnd = segment.end();
                }
                case InvalidGeometry damage -> {
                    add(parts, damage, curve, path);
                    precedingEnd = null;
                    for (var part : damage.parts()) {
                        if (part.value() instanceof Coordinate end && part.path().size() == 1
                                && part.path().getFirst().kind() == END) {
                            precedingEnd = end;
                            break;
                        }
                    }
                }
                default -> throw new IllegalStateException("Expected an XTF line segment");
            }
        }
        return new InvalidGeometry(parts);
    }

    /** Returns an exact `Ring` or its original line parts. */
    public static Object ring(List<TransferValue> lines) {
        var complete = complete(lines, Polyline.class);
        if (complete != null) {
            return new Ring(complete);
        }
        var parts = new ArrayList<Part>();
        for (int i = 0; i < lines.size(); i++) {
            add(parts, lines.get(i), new Step(LINE, i + 1));
        }
        return new InvalidGeometry(parts);
    }

    public static TransferValue surface(Object shell, List<Object> holes) {
        if (shell instanceof Ring ring) {
            var complete = complete(holes, Ring.class);
            if (complete != null) {
                return new Surface(ring, complete);
            }
        }
        var parts = new ArrayList<Part>();
        addRing(parts, shell, 1);
        for (int i = 0; i < holes.size(); i++) {
            addRing(parts, holes.get(i), i + 2);
        }
        return new InvalidGeometry(parts);
    }

    private static void addRing(List<Part> output, Object boundary, int position) {
        var path = new Step(RING, position);
        if (boundary instanceof Ring ring) {
            for (int i = 0; i < ring.lines().size(); i++) {
                add(output, ring.lines().get(i), path, new Step(LINE, i + 1));
            }
        } else {
            add(output, (InvalidGeometry) boundary, path);
        }
    }

    public static void add(List<Part> output, TransferValue value, Step... prefix) {
        if (value instanceof InvalidGeometry damage) {
            for (var part : damage.parts()) {
                var path = new ArrayList<>(List.of(prefix));
                path.addAll(part.path());
                output.add(new Part(path, part.value()));
            }
        } else {
            output.add(new Part(List.of(prefix), value));
        }
    }

    /** Returns the same list narrowed to its checked component type, or null if a part is damaged. */
    @SuppressWarnings("unchecked")
    public static <T> List<T> complete(List<?> values, Class<T> type) {
        for (int index = 0; index < values.size(); index++) {
            if (!type.isInstance(values.get(index))) {
                return null;
            }
        }
        return (List<T>) values;
    }
}
