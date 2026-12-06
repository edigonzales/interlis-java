package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.CoordinateType;
import guru.interlis.model.GeometryType;
import guru.interlis.model.NumericRange;
import guru.interlis.model.NumericType;
import guru.interlis.model.PrecisionOrigin;
import guru.interlis.model.SymbolRef;
import guru.interlis.model.TypeDescriptor;
import guru.interlis.transfer.TransferEvent.ObjectEvent;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferGeometry.*;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.InvalidGeometry;
import guru.interlis.transfer.TransferValue.NumberValue;

import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/** Builds the validator's numeric value view before local and dataset rules run. */
final class NumericRounding {
    private static final int NO_ROUNDING = Integer.MIN_VALUE;

    private final ValidationPlan plan;
    private final ValidationSession.BasketContext basket;
    private final CancellationToken cancellation;
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private final boolean findMalformed;
    private boolean malformed;
    private TransferValue.Structured roundedRoot;

    private NumericRounding(ValidationPlan plan, ValidationSession.BasketContext basket,
                            boolean findMalformed, CancellationToken cancellation) {
        this.plan = plan;
        this.basket = basket;
        this.findMalformed = findMalformed;
        this.cancellation = cancellation;
    }

    static ObjectEvent prepare(ObjectEvent event, ValidationPlan plan, ValidationSession.BasketContext basket,
                               ValidationOptions options, CancellationToken cancellation) {
        if (!options.numericRounding()) {
            return event;
        }
        return new NumericRounding(plan, basket, false, cancellation).round(event);
    }

    static Preparation prepareLocal(ObjectEvent event, ValidationPlan plan, ValidationSession.BasketContext basket,
                                    CancellationToken cancellation) {
        var rounding = new NumericRounding(plan, basket, true, cancellation);
        return new Preparation(rounding.round(event), rounding.malformed);
    }

    record Preparation(ObjectEvent event, boolean malformed) { }

    private ObjectEvent round(ObjectEvent event) {
        var object = event.object();
        value(object.data(), null, 0, data -> roundedRoot = (TransferValue.Structured) data);
        while (!pending.isEmpty()) {
            pending.pop().run();
        }
        return roundedRoot == object.data() ? event : new ObjectEvent(
                new TransferObject(object.identity(), roundedRoot), event.operation(), event.consistency());
    }

    private void value(TransferValue value, ObjectValidationPlan.FieldRule field, int level,
                       Consumer<TransferValue> accept) {
        checkCancellation();
        if (findMalformed && !malformed) {
            malformed = ValidationSession.hasMalformedValue(value);
        }
        switch (value) {
            case TransferValue.Structured structure -> {
                if (structure.values().isEmpty()) {
                    accept.accept(structure);
                } else {
                    pending.push(new StructureFrame(structure, accept));
                }
            }
            case TransferValue.Repeated repeated -> mapChildren(repeated.values(),
                    (original, result) -> value(original, field, level + 1, result),
                    values -> accept.accept(values == repeated.values()
                            ? repeated : new TransferValue.Repeated(repeated.kind(), values)));
            case TransferGeometry _, InvalidGeometry _ -> {
                var type = effectiveType(field, level);
                var axes = switch (type) {
                    case CoordinateType coordinate -> AxisPrecisions.of(coordinate);
                    case GeometryType curve -> curve.vertexDomain()
                            .map(id -> GeometryParameters.coordinate(plan, basket, id)).map(AxisPrecisions::of).orElse(null);
                    case null, default -> null;
                };
                if (axes != null || type instanceof GeometryType curve && curve.lineAttributes().isPresent()) {
                    if (value instanceof TransferGeometry geometry) {
                        geometry(geometry, axes, accept);
                    } else {
                        damagedGeometry((InvalidGeometry) value, axes, accept);
                    }
                } else {
                    if (findMalformed && !malformed) {
                        malformed = ValidationSession.containsMalformed(value, cancellation);
                    }
                    accept.accept(value);
                }
            }
            case NumberValue number -> {
                var type = effectiveType(field, level);
                accept.accept(type instanceof NumericType numeric ? number(number, numeric.range()) : number);
            }
            default -> accept.accept(value);
        }
    }

    private <T> void children(Iterator<T> entries, Consumer<T> transform, Runnable finish) {
        // Child continuations run before this iterator resumes, without growing the Java stack.
        pending.push(new Runnable() {
            @Override public void run() {
                if (entries.hasNext()) {
                    pending.push(this);
                    transform.accept(entries.next());
                } else {
                    finish.run();
                }
            }
        });
    }

    private TypeDescriptor effectiveType(ObjectValidationPlan.FieldRule field, int level) {
        if (field == null || level >= field.values().size()) {
            return null;
        }
        var rule = field.values().get(level);
        return rule.genericDomain().isPresent()
                ? rule.genericDomain().map(basket.domains()::get).flatMap(plan::domainType).orElse(null)
                : rule.type();
    }

    private void geometry(TransferGeometry value, AxisPrecisions axes, Consumer<TransferValue> accept) {
        switch (value) {
            case Coordinate point -> accept.accept(coordinate(point, axes));
            case MultiCoordinate multi -> {
                var coordinates = map(multi.coordinates(), point -> coordinate(point, axes));
                accept.accept(coordinates == multi.coordinates() ? multi : new MultiCoordinate(coordinates));
            }
            case Polyline line -> line(line, axes, accept);
            case MultiPolyline multi -> mapChildren(multi.lines(),
                    (line, result) -> line(line, axes, result),
                    lines -> accept.accept(lines == multi.lines() ? multi : new MultiPolyline(lines)));
            case Surface surface -> surface(surface, axes, accept);
            case MultiSurface multi -> mapChildren(multi.surfaces(),
                    (surface, result) -> surface(surface, axes, result),
                    surfaces -> accept.accept(surfaces == multi.surfaces() ? multi : new MultiSurface(surfaces)));
        }
    }

    private void damagedGeometry(InvalidGeometry damage, AxisPrecisions axes, Consumer<TransferValue> accept) {
        mapChildren(damage.parts(), (part, result) -> {
            checkCancellation();
            var path = part.path();
            boolean support = path.stream().anyMatch(step -> step.kind() == InvalidGeometry.Kind.SUPPORT);
            Consumer<TransferValue> replace = item ->
                    result.accept(item == part.value() ? part : new InvalidGeometry.Part(path, item));
            switch (part.value()) {
                case TransferGeometry geometry when !support -> geometry(geometry, axes, replace);
                case TransferValue.Structured attributes -> value(attributes, null, 0, replace);
                case NumberValue number when !support && axes != null && !path.isEmpty()
                        && path.getLast().kind() == InvalidGeometry.Kind.AXIS
                        && path.getLast().position() <= axes.dimensions() ->
                        replace.accept(number(number, axes.places(path.getLast().position() - 1)));
                default -> result.accept(part);
            }
        }, parts -> accept.accept(parts == damage.parts() ? damage : new InvalidGeometry(parts)));
    }

    private void surface(Surface surface, AxisPrecisions axes, Consumer<? super Surface> accept) {
        checkCancellation();
        ring(surface.shell(), axes, shell ->
                mapChildren(surface.holes(), (hole, result) -> ring(hole, axes, result),
                        holes -> accept.accept(shell == surface.shell() && holes == surface.holes()
                                ? surface : new Surface(shell, holes))));
    }

    private void ring(Ring ring, AxisPrecisions axes, Consumer<Ring> accept) {
        checkCancellation();
        mapChildren(ring.lines(), (line, result) -> line(line, axes, result),
                lines -> accept.accept(lines == ring.lines() ? ring : new Ring(lines)));
    }

    private void line(Polyline line, AxisPrecisions axes, Consumer<? super Polyline> accept) {
        checkCancellation();
        var parts = axes == null ? line.parts() : map(line.parts(), part -> curvePart(part, axes));
        if (line.lineAttributes().isEmpty()) {
            accept.accept(parts == line.parts() ? line : new Polyline(parts));
        } else {
            var attributes = line.lineAttributes().orElseThrow();
            value(attributes, null, 0, rounded -> accept.accept(
                    parts == line.parts() && rounded == attributes ? line
                            : new Polyline(parts, rounded == attributes ? line.lineAttributes()
                                    : Optional.of((TransferValue.Structured) rounded))));
        }
    }

    private CurvePart curvePart(CurvePart part, AxisPrecisions axes) {
        var start = coordinate(part.start(), axes);
        var segments = segments(part.segments(), axes);
        return start == part.start() && segments == part.segments() ? part : new CurvePart(start, segments);
    }

    private List<Segment> segments(List<Segment> source, AxisPrecisions axes) {
        int size = source.size();
        for (int i = 0; i < size; i++) {
            var original = source.get(i);
            var value = segment(original, axes);
            if (value != original) {
                var changed = copyPrefix(source, i);
                changed.add(value);
                for (int rest = i + 1; rest < size; rest++) changed.add(segment(source.get(rest), axes));
                return changed;
            }
        }
        return source;
    }

    private Segment segment(Segment segment, AxisPrecisions axes) {
        return switch (segment) {
            case Straight straight -> {
                var end = coordinate(straight.end(), axes);
                yield end == straight.end() ? straight : new Straight(end);
            }
            case Arc arc -> {
                // The support position determines the arc and keeps its supplied precision.
                checkCancellation();
                var end = coordinate(arc.end(), axes);
                yield end == arc.end() ? arc : new Arc(arc.support(), end, arc.radius());
            }
        };
    }

    private <T> void mapChildren(List<T> source, BiConsumer<T, Consumer<T>> transform, Consumer<List<T>> accept) {
        if (source.isEmpty()) {
            accept.accept(source);
            return;
        }
        var patch = new ListPatch<>(source);
        Consumer<T> collect = patch::add;
        children(source.iterator(), original -> transform.accept(original, collect),
                () -> accept.accept(patch.result()));
    }

    private static <T> List<T> map(List<T> source, UnaryOperator<T> transform) {
        int size = source.size();
        for (int i = 0; i < size; i++) {
            T original = source.get(i);
            T value = transform.apply(original);
            if (value != original) {
                var changed = copyPrefix(source, i);
                changed.add(value);
                for (int rest = i + 1; rest < size; rest++) changed.add(transform.apply(source.get(rest)));
                return changed;
            }
        }
        return source;
    }

    private static <T> ArrayList<T> copyPrefix(List<T> source, int prefix) {
        var changed = new ArrayList<T>(source.size());
        for (int i = 0; i < prefix; i++) changed.add(source.get(i));
        return changed;
    }

    private static final class ListPatch<T> {
        private final List<T> source;
        private ArrayList<T> changed;
        private int index;

        ListPatch(List<T> source) {
            this.source = source;
        }

        void add(T value) {
            if (changed != null) {
                changed.add(value);
            } else if (value != source.get(index)) {
                changed = copyPrefix(source, index);
                changed.add(value);
            }
            index++;
        }

        List<T> result() {
            return changed == null ? source : changed;
        }
    }

    private final class StructureFrame implements Runnable, Consumer<TransferValue> {
        private final TransferValue.Structured structure;
        private final ObjectValidationPlan type;
        private final Iterator<Map.Entry<SymbolRef, TransferValue>> fields;
        private final Consumer<TransferValue> finish;
        private Map.Entry<SymbolRef, TransferValue> current;
        private LinkedHashMap<SymbolRef, TransferValue> changed;

        StructureFrame(TransferValue.Structured structure, Consumer<TransferValue> finish) {
            this.structure = structure;
            this.type = plan.object(structure.type());
            this.fields = structure.values().entrySet().iterator();
            this.finish = finish;
        }

        @Override public void run() {
            if (!fields.hasNext()) {
                finish.accept(changed == null ? structure : new TransferValue.Structured(structure.type(), changed));
                return;
            }
            current = fields.next();
            var rule = type == null ? null : plan.field(type, current.getKey().symbol());
            // The child completes before this frame advances to the next field.
            pending.push(this);
            value(current.getValue(), rule, 0, this);
        }

        @Override public void accept(TransferValue value) {
            if (value != current.getValue()) {
                if (changed == null) changed = new LinkedHashMap<>(structure.values());
                changed.put(current.getKey(), value);
            }
        }
    }

    private Coordinate coordinate(Coordinate coordinate, AxisPrecisions axes) {
        checkCancellation();
        if (axes == null) {
            return coordinate;
        }
        var ordinates = coordinate.ordinates();
        var sourceX = ordinates.getFirst();
        var sourceY = ordinates.get(1);
        var x = number(sourceX, axes.first());
        var y = number(sourceY, axes.second());
        boolean same = x == sourceX && y == sourceY;
        if (ordinates.size() == 2) {
            return same ? coordinate : new Coordinate(List.of(x, y));
        }
        var sourceZ = ordinates.get(2);
        var z = number(sourceZ, axes.third());
        return same && z == sourceZ ? coordinate : new Coordinate(List.of(x, y, z));
    }

    private record AxisPrecisions(int dimensions, int first, int second, int third) {
        static AxisPrecisions of(CoordinateType type) {
            var ranges = type.axes();
            return new AxisPrecisions(ranges.size(), roundingPlaces(ranges.getFirst()),
                    ranges.size() >= 2 ? roundingPlaces(ranges.get(1)) : NO_ROUNDING,
                    ranges.size() == 3 ? roundingPlaces(ranges.get(2)) : NO_ROUNDING);
        }

        int places(int index) {
            return switch (index) {
                case 0 -> first;
                case 1 -> second;
                case 2 -> third;
                default -> throw new IndexOutOfBoundsException(index);
            };
        }
    }

    private static int roundingPlaces(NumericRange range) {
        var lower = range.minimum().orElse(null);
        if (lower == null || range.maximum().isEmpty() || lower.precision().origin() != PrecisionOrigin.LEXICAL) {
            return NO_ROUNDING;
        }
        var precision = lower.precision();
        return precision.fractionalDigits() - precision.exponent();
    }

    private static NumberValue number(NumberValue value, NumericRange range) {
        return number(value, roundingPlaces(range));
    }

    private static NumberValue number(NumberValue value, int places) {
        if (places == NO_ROUNDING) {
            return value;
        }
        var exact = value.exactValue();
        ScalarRules.requireNumericBudget(exact);
        if (exact.scale() <= places) {
            return value;
        }
        var rounded = exact.setScale(places, exact.signum() < 0 ? RoundingMode.HALF_DOWN : RoundingMode.HALF_UP);
        return rounded.compareTo(exact) == 0 ? value : new NumberValue(rounded.toString(), rounded);
    }

    private void checkCancellation() {
        cancellation.throwIfCancellationRequested();
    }
}
