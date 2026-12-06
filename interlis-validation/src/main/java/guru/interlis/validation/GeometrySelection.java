package guru.interlis.validation;

import guru.interlis.model.FunctionCallExpression;
import guru.interlis.model.GeometryType;
import guru.interlis.model.PathStep;
import guru.interlis.model.SymbolId;
import guru.interlis.model.SymbolValueExpression;
import guru.interlis.model.UndefinedExpression;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferValue;
import guru.interlis.validation.ValidationSession.ValuePath;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static guru.interlis.validation.GeometryEngine.Check.*;

record GeometrySelection(List<SymbolId> holders, List<SymbolId> values) {
    static Optional<GeometrySelection> bind(FunctionCallExpression call, ValidationPlan plan) {
        var holders = path(call, 1, plan);
        return holders.flatMap(prefix -> path(call, 2, plan).filter(path -> !path.isEmpty())
                .map(path -> new GeometrySelection(prefix, path)));
    }

    private static Optional<List<SymbolId>> path(FunctionCallExpression call, int argument, ValidationPlan plan) {
        var parsed = call.argumentPaths().get(argument);
        if (parsed != null) {
            return parsed.binding().flatMap(plan::boundPath).flatMap(path -> {
                var steps = path.path().steps();
                if (steps.stream().anyMatch(step -> !(step instanceof PathStep.AttributeStep
                        || step instanceof PathStep.ThisStep))) {
                    return Optional.empty();
                }
                return Optional.of(steps.stream().filter(PathStep.AttributeStep.class::isInstance)
                        .map(PathStep.AttributeStep.class::cast).map(PathStep.AttributeStep::target).toList());
            });
        }
        return plan.expressionNode(call.children().get(argument)).flatMap(node -> {
            if (node instanceof SymbolValueExpression symbol && plan.symbol(symbol.target())
                    .filter(guru.interlis.model.AttributeSymbol.class::isInstance).isPresent()) {
                return Optional.of(List.of(symbol.target()));
            }
            if (argument == 1 && (node instanceof UndefinedExpression
                    || node instanceof guru.interlis.model.LiteralExpression literal
                    && literal.textValue().filter(String::isEmpty).isPresent())) {
                return Optional.of(List.of());
            }
            return Optional.empty();
        });
    }

    static final class Availability {
        boolean missing;
        DataLocation malformed;

        void omit(DataLocation location) {
            missing = true;
            if (malformed == null) {
                malformed = location;
            }
        }
    }

    List<GeometryEngine.Input> from(DatasetRuleContext dataset, DatasetRuleContext.Occurrence origin, Availability availability) {
        var frame = frame(dataset, origin);
        var output = new ArrayList<GeometryEngine.Input>();
        walk(0, frame.current(), null, frame, availability, output::add, null);
        return output;
    }

    GeometryEngine.Check check(DatasetRuleContext dataset, DatasetRuleContext.Occurrence origin,
                               GeometryEngine engine, GeometryEngine.Control control, Availability availability) {
        return check(frame(dataset, origin), engine, control, GeometryEngine.CoveragePurpose.AREA, true, availability);
    }

    private static EvaluationFrame frame(DatasetRuleContext dataset, DatasetRuleContext.Occurrence origin) {
        return new EvaluationFrame(dataset.plan, origin.object().data(), origin.partial(), dataset::visit,
                java.util.OptionalLong.empty(), dataset.cancellation()).withDataset(new DatasetPathContext(dataset, origin));
    }

    GeometryEngine.Check check(EvaluationFrame frame, GeometryEngine engine, GeometryEngine.Control control,
                               GeometryEngine.CoveragePurpose purpose, boolean groupByHolder,
                               Availability availability) {
        availability.missing |= frame.partial();
        if (!groupByHolder || holders.isEmpty()) {
            var inputs = new ArrayList<GeometryEngine.Input>();
            walk(0, frame.current(), null, frame, availability, inputs::add, null);
            return check(engine, control, inputs, !availability.missing, purpose);
        }
        var result = new GeometryEngine.Check[] {VALID};
        walk(0, frame.current(), null, frame, availability, null,
                (inputs, group) -> {
                    result[0] = combine(result[0], check(engine, control, inputs, !group.missing, purpose));
                    if (group.malformed != null) {
                        availability.omit(group.malformed);
                    }
                });
        return combine(result[0], availability.missing ? MISSING_PARAMETERS : VALID);
    }

    private static GeometryEngine.Check check(GeometryEngine engine, GeometryEngine.Control control,
                                              List<GeometryEngine.Input> inputs, boolean complete,
                                              GeometryEngine.CoveragePurpose purpose) {
        return engine.checkCoverage(new GeometryEngine.Source() {
            @Override public boolean complete() {
                return complete;
            }

            @Override public boolean reportLocalFindings() {
                return true;
            }

            @Override public GeometryEngine.Cursor open() {
                var iterator = inputs.iterator();
                return new GeometryEngine.Cursor() {
                    @Override public Optional<GeometryEngine.Input> next() {
                        return iterator.hasNext() ? Optional.of(iterator.next()) : Optional.empty();
                    }

                    @Override public void close() { }
                };
            }
        }, purpose, control);
    }

    static GeometryEngine.Check combine(GeometryEngine.Check left, GeometryEngine.Check right) {
        if (left == INVALID || right == INVALID) return INVALID;
        if (left == NUMERICALLY_UNDETERMINED || right == NUMERICALLY_UNDETERMINED) return NUMERICALLY_UNDETERMINED;
        if (left == UNSUPPORTED || right == UNSUPPORTED) return UNSUPPORTED;
        if (left == MISSING_PARAMETERS || right == MISSING_PARAMETERS) return MISSING_PARAMETERS;
        return VALID;
    }

    @FunctionalInterface
    private interface GroupSelection {
        void accept(List<GeometryEngine.Input> inputs, Availability availability);
    }

    private void walk(int index, TransferValue value, ValuePath path, EvaluationFrame frame,
                      Availability availability, Consumer<GeometryEngine.Input> output, GroupSelection groups) {
        frame.visit().run();
        int total = holders.size() + values.size();
        if (index >= total) {
            return;
        }
        if (value instanceof TransferValue.Repeated repeated) {
            for (int i = 0; i < repeated.values().size(); i++) {
                walk(index, repeated.values().get(i), new ValuePath(path, new DataLocation.Index(i + 1)),
                        frame, availability, output, groups);
            }
            return;
        }
        if (!(value instanceof TransferValue.Structured owner)) {
            availability.missing = true;
            if (value instanceof TransferValue.Malformed) {
                availability.omit(frame.geometryLocation(ValuePath.steps(path)));
            }
            return;
        }
        if (groups != null && index == holders.size()) {
            var inputs = new ArrayList<GeometryEngine.Input>();
            var group = new Availability();
            group.missing = frame.partial();
            walk(index, owner, path, frame, group, inputs::add, null);
            groups.accept(inputs, group);
            return;
        }
        var target = index < holders.size() ? holders.get(index) : values.get(index - holders.size());
        var object = frame.plan().object(owner.type());
        var field = object == null ? null : frame.plan().field(object, target);
        if (field == null) {
            availability.missing = true;
            return;
        }
        var at = new ValuePath(path, new DataLocation.Slot(field.slot().symbol()));
        var evaluated = ExpressionEvaluator.attribute(frame, owner, target);
        if (evaluated instanceof EvaluationResult.UndefinedByData) {
            return;
        }
        if (!(evaluated instanceof EvaluationResult.Known known)) {
            availability.missing = true;
            if (evaluated instanceof EvaluationResult.BlockedByViolation blocked) {
                availability.omit(blocked.cause());
                if (index + 1 == total
                        && blocked.geometry().isPresent()
                        && frame.effectiveType(field.values().getFirst()) instanceof GeometryType type
                        && GeometryRules.standardForms(GeometryRules.forms(frame.plan(), type))) {
                    for (var part : blocked.geometry().orElseThrow().parts()) {
                        frame.visit().run();
                        if (part.value() instanceof TransferGeometry.Surface surface) {
                            output.accept(input(frame, field, GeometryRules.path(at, part.path()), type, surface));
                        }
                    }
                }
            }
            return;
        }
        if (index + 1 == total) {
            if (!(known.value() instanceof TransferGeometry geometry)
                    || !(frame.effectiveType(field.values().getFirst()) instanceof GeometryType type)
                    || !GeometryRules.standardForms(GeometryRules.forms(frame.plan(), type))) {
                availability.missing = true;
                return;
            }
            output.accept(input(frame, field, at, type, geometry));
            return;
        }
        walk(index + 1, known.value(), at, frame.descend(owner, known.value()), availability, output, groups);
    }

    private static GeometryEngine.Input input(EvaluationFrame frame, ObjectValidationPlan.FieldRule field,
                                               ValuePath path, GeometryType type, TransferGeometry geometry) {
        var domains = frame.domains();
        return GeometryParameters.input(geometry, type, frame.geometryLocation(ValuePath.steps(path)),
                field.slot().attribute().languageVersion(), id -> GeometryParameters.coordinate(frame.plan(), domains, id),
                frame.partial());
    }
}
