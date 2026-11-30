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
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Builds the validator's numeric value view before local and dataset rules run. */
final class NumericRounding {
    private final ValidationPlan plan;
    private final ValidationSession.BasketContext basket;
    private final CancellationToken cancellation;
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private final boolean findMalformed;
    private boolean malformed;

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
        var result = new ArrayList<TransferValue>(1);
        value(object.data(), null, 0, result::add);
        while (!pending.isEmpty()) {
            pending.pop().run();
        }
        var data = (TransferValue.Structured) result.getFirst();
        return data == object.data() ? event
                : new ObjectEvent(new TransferObject(object.identity(), data), event.operation(), event.consistency());
    }

    private void value(TransferValue value, ObjectValidationPlan.FieldRule field, int level,
                       Consumer<TransferValue> accept) {
        checkCancellation();
        if (findMalformed && !malformed) {
            malformed = ValidationSession.hasMalformedValue(value);
        }
        switch (value) {
            case TransferValue.Structured structure -> {
                var type = plan.object(structure.type());
                var replacements = new ArrayList<java.util.Map.Entry<SymbolRef, TransferValue>>();
                children(structure.values().entrySet().iterator(), (entry, next) -> {
                    var rule = type == null ? null : plan.field(type, entry.getKey().symbol());
                    value(entry.getValue(), rule, 0, item -> {
                        if (item != entry.getValue()) {
                            replacements.add(java.util.Map.entry(entry.getKey(), item));
                        }
                        next.run();
                    });
                }, () -> {
                    if (replacements.isEmpty()) {
                        accept.accept(structure);
                    } else {
                        var fields = new LinkedHashMap<>(structure.values());
                        replacements.forEach(entry -> fields.put(entry.getKey(), entry.getValue()));
                        accept.accept(new TransferValue.Structured(structure.type(), fields));
                    }
                });
            }
            case TransferValue.Repeated repeated -> {
                var items = new ArrayList<TransferValue>();
                var changed = new boolean[1];
                children(repeated.values().iterator(), (original, next) ->
                    value(original, field, level + 1, item -> {
                        items.add(item);
                        changed[0] |= item != original;
                        next.run();
                    }), () -> accept.accept(changed[0] ? new TransferValue.Repeated(repeated.kind(), items) : repeated));
            }
            case TransferGeometry _, InvalidGeometry _ -> {
                var type = effectiveType(field, level);
                var axes = switch (type) {
                    case CoordinateType coordinate -> coordinate;
                    case GeometryType curve -> curve.vertexDomain()
                            .map(id -> GeometryParameters.coordinate(plan, basket, id)).orElse(null);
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

    private <T> void children(Iterator<T> entries, BiConsumer<T, Runnable> transform, Runnable finish) {
        // Schedule one child at a time so nested transfer values do not grow the Java call stack.
        pending.push(() -> {
            if (entries.hasNext()) {
                transform.accept(entries.next(), () -> children(entries, transform, finish));
            } else {
                pending.push(finish);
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

    private void geometry(TransferGeometry value, CoordinateType axes, Consumer<TransferValue> accept) {
        switch (value) {
            case Coordinate point -> accept.accept(coordinate(point, axes));
            case MultiCoordinate multi -> accept.accept(new MultiCoordinate(multi.coordinates().stream()
                    .map(point -> coordinate(point, axes)).toList()));
            case Polyline line -> line(line, axes, accept::accept);
            case MultiPolyline multi -> mapChildren(multi.lines(),
                    (line, result) -> line(line, axes, result),
                    lines -> accept.accept(new MultiPolyline(lines)));
            case Surface surface -> surface(surface, axes, accept::accept);
            case MultiSurface multi -> mapChildren(multi.surfaces(),
                    (surface, result) -> surface(surface, axes, result),
                    surfaces -> accept.accept(new MultiSurface(surfaces)));
        }
    }

    private void damagedGeometry(InvalidGeometry damage, CoordinateType axes, Consumer<TransferValue> accept) {
        mapChildren(damage.parts(), (part, result) -> {
            checkCancellation();
            var path = part.path();
            boolean support = path.stream().anyMatch(step -> step.kind() == InvalidGeometry.Kind.SUPPORT);
            Consumer<TransferValue> replace = item -> result.accept(new InvalidGeometry.Part(path, item));
            switch (part.value()) {
                case TransferGeometry geometry when !support -> geometry(geometry, axes, replace);
                case TransferValue.Structured attributes -> value(attributes, null, 0, replace);
                case NumberValue number when !support && axes != null && !path.isEmpty()
                        && path.getLast().kind() == InvalidGeometry.Kind.AXIS
                        && path.getLast().position() <= axes.dimensions() ->
                        replace.accept(number(number, axes.axes().get(path.getLast().position() - 1)));
                default -> result.accept(part);
            }
        }, parts -> accept.accept(new InvalidGeometry(parts)));
    }

    private void surface(Surface surface, CoordinateType axes, Consumer<Surface> accept) {
        checkCancellation();
        ring(surface.shell(), axes, shell ->
                mapChildren(surface.holes(), (hole, result) -> ring(hole, axes, result),
                        holes -> accept.accept(new Surface(shell, holes))));
    }

    private void ring(Ring ring, CoordinateType axes, Consumer<Ring> accept) {
        checkCancellation();
        mapChildren(ring.lines(), (line, result) -> line(line, axes, result),
                lines -> accept.accept(new Ring(lines)));
    }

    private void line(Polyline line, CoordinateType axes, Consumer<Polyline> accept) {
        checkCancellation();
        var parts = axes == null ? line.parts() : line.parts().stream()
                .map(part -> new CurvePart(coordinate(part.start(), axes), part.segments().stream().map(segment ->
                        switch (segment) {
                            case Straight straight -> (Segment) new Straight(coordinate(straight.end(), axes));
                            case Arc arc -> {
                                // The intermediate point determines the curve and retains its supplied precision.
                                checkCancellation();
                                yield new Arc(arc.support(), coordinate(arc.end(), axes), arc.radius());
                            }
                        }).toList())).toList();
        if (line.lineAttributes().isEmpty()) {
            accept.accept(new Polyline(parts));
        } else {
            value(line.lineAttributes().orElseThrow(), null, 0, rounded ->
                    accept.accept(new Polyline(parts, Optional.of((TransferValue.Structured) rounded))));
        }
    }

    private <T> void mapChildren(List<T> source, BiConsumer<T, Consumer<T>> transform, Consumer<List<T>> accept) {
        var values = new ArrayList<T>();
        children(source.iterator(), (original, next) -> transform.accept(original, item -> {
            values.add(item);
            next.run();
        }), () -> accept.accept(values));
    }

    private Coordinate coordinate(Coordinate coordinate, CoordinateType axes) {
        checkCancellation();
        if (axes == null) {
            return coordinate;
        }
        var ordinates = coordinate.ordinates();
        ArrayList<NumberValue> rounded = null;
        for (int i = 0; i < Math.min(axes.dimensions(), ordinates.size()); i++) {
            var original = ordinates.get(i);
            var value = number(original, axes.axes().get(i));
            if (value != original) {
                if (rounded == null) {
                    rounded = new ArrayList<>(ordinates);
                }
                rounded.set(i, value);
            }
        }
        return rounded == null ? coordinate : new Coordinate(rounded);
    }

    private static NumberValue number(NumberValue value, NumericRange range) {
        var lower = range.minimum().orElse(null);
        if (lower == null || range.maximum().isEmpty() || lower.precision().origin() != PrecisionOrigin.LEXICAL) {
            return value;
        }
        var exact = value.exactValue();
        ScalarRules.requireNumericBudget(exact);
        int places = lower.precision().fractionalDigits();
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
