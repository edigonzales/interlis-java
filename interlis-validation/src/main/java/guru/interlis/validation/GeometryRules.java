package guru.interlis.validation;

import guru.interlis.model.CoordinateType;
import guru.interlis.model.GeometryType;
import guru.interlis.model.Origin;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.InvalidGeometry;
import guru.interlis.validation.ValidationSession.ValuePath;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static guru.interlis.validation.DataLocation.GeometryComponent.Kind.*;
import static guru.interlis.validation.ValidationCode.*;

final class GeometryRules {
    @FunctionalInterface
    interface Findings {
        void report(ValidationCode code, List<DataLocation.GeometryComponent> path, List<String> arguments);
    }

    private final CoordinateType vertices;
    private final List<String> forms;
    private final Runnable visit;
    private final Findings findings;
    private final BiConsumer<TransferGeometry.Coordinate, List<DataLocation.GeometryComponent>> verticesFound;
    private boolean fullyChecked;
    private final boolean checkRadiusSeparately;

    GeometryRules(CoordinateType vertices, List<String> forms, Runnable visit, Findings findings) {
        this(vertices, forms, visit, findings, (coordinate, path) -> { }, false);
    }

    GeometryRules(CoordinateType vertices, List<String> forms, Runnable visit, Findings findings,
                  boolean checkRadiusSeparately) {
        this(vertices, forms, visit, findings, (coordinate, path) -> { }, checkRadiusSeparately);
    }

    private GeometryRules(CoordinateType vertices, List<String> forms, Runnable visit, Findings findings,
                          BiConsumer<TransferGeometry.Coordinate, List<DataLocation.GeometryComponent>> verticesFound,
                          boolean checkRadiusSeparately) {
        this.vertices = vertices;
        this.forms = forms;
        this.visit = visit;
        this.findings = findings;
        this.verticesFound = verticesFound;
        this.checkRadiusSeparately = checkRadiusSeparately;
        fullyChecked = vertices != null;
    }

    static List<String> forms(ValidationPlan plan, GeometryType type) {
        return type.lineForms().stream().map(id -> plan.symbol(id).orElseThrow().origin())
                .map(origin -> origin instanceof Origin.PredefinedOrigin predefined ? predefined.key() : "custom")
                .toList();
    }

    static boolean standardForms(List<String> forms) {
        return !forms.isEmpty() && forms.stream().allMatch(
                form -> form.equals("INTERLIS.STRAIGHTS") || form.equals("INTERLIS.ARCS"));
    }

    static void vertices(TransferGeometry geometry, List<String> forms, Runnable visit,
                         BiConsumer<TransferGeometry.Coordinate, List<DataLocation.GeometryComponent>> consumer) {
        new GeometryRules(null, forms, visit, (code, path, arguments) -> { }, consumer, false).check(geometry);
    }

    static void vertices(InvalidGeometry geometry, List<String> forms, Runnable visit,
                         BiConsumer<TransferGeometry.Coordinate, List<DataLocation.GeometryComponent>> consumer) {
        new GeometryRules(null, forms, visit, (code, path, arguments) -> { }, consumer, false).check(geometry);
    }

    static List<DataLocation.GeometryComponent> path(List<InvalidGeometry.Step> steps) {
        return steps.stream().map(step -> new DataLocation.GeometryComponent(
                DataLocation.GeometryComponent.Kind.valueOf(step.kind().name()), step.position())).toList();
    }

    static ValuePath path(ValuePath parent, List<InvalidGeometry.Step> steps) {
        for (var component : path(steps)) {
            parent = new ValuePath(parent, component);
        }
        return parent;
    }

    static boolean accepts(GeometryType type, TransferGeometry value, boolean incomplete) {
        return switch (type.geometryKind()) {
            case POLYLINE -> value instanceof TransferGeometry.Polyline
                    || incomplete && value instanceof TransferGeometry.MultiPolyline;
            case MULTIPOLYLINE -> value instanceof TransferGeometry.MultiPolyline;
            case SURFACE, AREA -> value instanceof TransferGeometry.Surface
                    || incomplete && value instanceof TransferGeometry.MultiSurface;
            case MULTISURFACE, MULTIAREA -> value instanceof TransferGeometry.MultiSurface;
        };
    }

    record LineAttributes(TransferValue.Structured value, ValuePath path) { }

    static Stream<LineAttributes> lineAttributes(TransferValue value, ValuePath path, Runnable visit) {
        visit.run();
        return switch (value) {
            case TransferGeometry.Polyline line -> line.lineAttributes().stream()
                    .map(attributes -> new LineAttributes(attributes, path));
            case TransferGeometry.MultiPolyline multi -> lineAttributes(multi.lines(), path, visit);
            case TransferGeometry.Surface surface -> IntStream.rangeClosed(0, surface.holes().size())
                    .mapToObj(index -> {
                        visit.run();
                        var ring = index == 0 ? surface.shell() : surface.holes().get(index - 1);
                        return lineAttributes(ring.lines(), component(path, RING, index), visit);
                    }).flatMap(lines -> lines);
            case TransferGeometry.MultiSurface multi -> IntStream.range(0, multi.surfaces().size())
                    .mapToObj(index -> lineAttributes(multi.surfaces().get(index),
                            component(path, SURFACE, index), visit)).flatMap(lines -> lines);
            case InvalidGeometry geometry -> geometry.parts().stream().flatMap(part -> {
                visit.run();
                return switch (part.value()) {
                    case TransferValue.Structured attrs -> Stream.of(new LineAttributes(attrs, path(path, part.path())));
                    case TransferGeometry intact -> lineAttributes(intact, path(path, part.path()), visit);
                    default -> Stream.empty();
                };
            });
            default -> Stream.empty();
        };
    }

    private static Stream<LineAttributes> lineAttributes(List<TransferGeometry.Polyline> lines,
                                                         ValuePath path, Runnable visit) {
        return IntStream.range(0, lines.size()).mapToObj(index ->
                lineAttributes(lines.get(index), component(path, LINE, index), visit)).flatMap(line -> line);
    }

    private static ValuePath component(ValuePath path, DataLocation.GeometryComponent.Kind kind, int index) {
        return new ValuePath(path, new DataLocation.GeometryComponent(kind, index + 1));
    }

    boolean check(TransferGeometry geometry) {
        switch (geometry) {
            case TransferGeometry.Coordinate coordinate -> coordinate(coordinate, List.of());
            case TransferGeometry.MultiCoordinate multi -> {
                for (int i = 0; i < multi.coordinates().size(); i++) {
                    coordinate(multi.coordinates().get(i), at(List.of(), COORDINATE, i));
                }
            }
            case TransferGeometry.Polyline line -> line(line, List.of());
            case TransferGeometry.MultiPolyline multi -> {
                for (int i = 0; i < multi.lines().size(); i++) {
                    line(multi.lines().get(i), at(List.of(), LINE, i));
                }
            }
            case TransferGeometry.Surface surface -> surface(surface, List.of());
            case TransferGeometry.MultiSurface multi -> {
                for (int i = 0; i < multi.surfaces().size(); i++) {
                    surface(multi.surfaces().get(i), at(List.of(), SURFACE, i));
                }
            }
        }
        return fullyChecked;
    }

    boolean check(InvalidGeometry geometry) {
        var dimensions = new LinkedHashMap<List<DataLocation.GeometryComponent>, Integer>();
        var arcs = new LinkedHashMap<List<DataLocation.GeometryComponent>, Boolean>();
        for (var part : geometry.parts()) {
            visit.run();
            var steps = path(part.path());
            switch (part.value()) {
                case TransferGeometry.Coordinate point -> {
                    if (!steps.isEmpty() && steps.getLast().kind() == SUPPORT) {
                        coordinate(point, steps, 2);
                    } else {
                        vertex(point, steps);
                    }
                }
                case TransferGeometry.Polyline line when !steps.isEmpty() && steps.getLast().kind() == SEGMENT ->
                        segment(line.parts().getFirst().segments().getFirst(), steps);
                case TransferGeometry.Polyline line -> line(line, steps);
                case TransferGeometry.Surface surface -> surface(surface, steps);
                case TransferValue.NumberValue number when !steps.isEmpty() && steps.getLast().kind() == RADIUS -> {
                    if (number.exactValue().signum() == 0) {
                        findings.report(GEOMETRY_INVALID_ARC, steps, List.of("Arc radius must be nonzero"));
                    }
                }
                default -> { }
            }
            if (!steps.isEmpty() && steps.getLast().kind() == AXIS) {
                int axis = steps.getLast().position();
                var coordinate = steps.subList(0, steps.size() - 1);
                dimensions.merge(coordinate, axis, Math::max);
                if (part.value() instanceof TransferValue.NumberValue number && vertices != null
                        && axis <= vertices.dimensions()) {
                    ScalarRules.checkNumber(vertices.axes().get(axis - 1), number.exactValue(),
                            (code, arguments) -> findings.report(code, steps, arguments));
                }
            }
            for (int i = 0; i + 1 < steps.size(); i++) {
                if (steps.get(i).kind() == SEGMENT) {
                    var kind = steps.get(i + 1).kind();
                    arcs.merge(steps.subList(0, i + 1), kind == SUPPORT || kind == RADIUS, (a, b) -> a || b);
                    break;
                }
            }
        }
        if (vertices != null) {
            dimensions.forEach((steps, supplied) -> {
                int expected = !steps.isEmpty() && steps.getLast().kind() == SUPPORT ? 2 : vertices.dimensions();
                if (supplied != expected || expected > vertices.dimensions()) {
                    findings.report(COORDINATE_DIMENSION_MISMATCH, steps,
                            List.of(Integer.toString(supplied), Integer.toString(expected)));
                }
            });
        }
        arcs.forEach(this::checkForm);
        return false;
    }

    private void surface(TransferGeometry.Surface surface, List<DataLocation.GeometryComponent> path) {
        visit.run();
        ring(surface.shell(), at(path, RING, 0));
        for (int i = 0; i < surface.holes().size(); i++) {
            ring(surface.holes().get(i), at(path, RING, i + 1));
        }
    }

    private void ring(TransferGeometry.Ring ring, List<DataLocation.GeometryComponent> path) {
        visit.run();
        for (int i = 0; i < ring.lines().size(); i++) {
            line(ring.lines().get(i), at(path, LINE, i));
        }
    }

    private void line(TransferGeometry.Polyline line, List<DataLocation.GeometryComponent> path) {
        visit.run();
        if (!standardForms(forms)) {
            fullyChecked = false;
        }
        for (int partIndex = 0; partIndex < line.parts().size(); partIndex++) {
            visit.run();
            var part = line.parts().get(partIndex);
            var partPath = at(path, PART, partIndex);
            vertex(part.start(), at(partPath, START, 0));
            for (int i = 0; i < part.segments().size(); i++) {
                visit.run();
                segment(part.segments().get(i), at(partPath, SEGMENT, i));
            }
        }
    }

    private void segment(TransferGeometry.Segment segment, List<DataLocation.GeometryComponent> path) {
        checkForm(path, segment instanceof TransferGeometry.Arc);
        if (segment instanceof TransferGeometry.Arc arc) {
            coordinate(arc.support(), at(path, SUPPORT, 0), 2);
            if (!checkRadiusSeparately && arc.radius().isPresent()) {
                visit.run();
                fullyChecked = false;
            }
        }
        vertex(segment.end(), at(path, END, 0));
    }

    private void checkForm(List<DataLocation.GeometryComponent> path, boolean arc) {
        String form = arc ? "ARCS" : "STRAIGHTS";
        if (!forms.isEmpty() && !forms.contains("INTERLIS." + form)) {
            findings.report(SEGMENT_FORM_NOT_ALLOWED, path, List.of(form));
        }
    }

    private void vertex(TransferGeometry.Coordinate value, List<DataLocation.GeometryComponent> path) {
        verticesFound.accept(value, path);
        coordinate(value, path);
    }

    private void coordinate(TransferGeometry.Coordinate value, List<DataLocation.GeometryComponent> path) {
        coordinate(value, path, vertices == null ? 0 : vertices.dimensions());
    }

    private void coordinate(TransferGeometry.Coordinate value, List<DataLocation.GeometryComponent> path, int dimensions) {
        visit.run();
        if (vertices == null) {
            return;
        }
        if (value.ordinates().size() != dimensions || dimensions > vertices.dimensions()) {
            findings.report(COORDINATE_DIMENSION_MISMATCH, path,
                    List.of(Integer.toString(value.ordinates().size()), Integer.toString(dimensions)));
            return;
        }
        for (int i = 0; i < dimensions; i++) {
            visit.run();
            var range = vertices.axes().get(i);
            if (range.minimum().isEmpty() || range.maximum().isEmpty()) {
                fullyChecked = false;
            }
            var axisPath = at(path, AXIS, i);
            ScalarRules.checkNumber(range, value.ordinates().get(i).exactValue(),
                    (code, arguments) -> findings.report(code, axisPath, arguments));
        }
    }

    private static List<DataLocation.GeometryComponent> at(List<DataLocation.GeometryComponent> path,
                                                           DataLocation.GeometryComponent.Kind kind, int index) {
        var result = new ArrayList<>(path);
        result.add(new DataLocation.GeometryComponent(kind, index + 1));
        return result;
    }
}
