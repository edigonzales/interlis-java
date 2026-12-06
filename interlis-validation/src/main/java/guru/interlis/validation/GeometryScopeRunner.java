package guru.interlis.validation;

import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.GeometryType;
import guru.interlis.model.SymbolKind;
import guru.interlis.model.SymbolId;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferReader.XtfEncoding;
import guru.interlis.transfer.TransferValue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

final class GeometryScopeRunner {
    private final DatasetRuleContext dataset;

    GeometryScopeRunner(DatasetRuleContext dataset) {
        this.dataset = dataset;
    }

    List<DatasetRuleCoverage> check(ValidationSession report, Set<SymbolRef> selectedObjectTypes) {
        var rules = new LinkedHashMap<SymbolId, AttributeSymbol>();
        for (var object : dataset.plan.transferPlan().objects()) {
            dataset.visit();
            if (object.kind() != SymbolKind.STRUCTURE
                    && (!object.transferable() || object.topic().filter(dataset.plan.subjects()::selectsTopic).isEmpty())) {
                continue;
            }
            for (var field : dataset.plan.object(object.symbol()).fields()) {
                if (area(field.values().getFirst().type())) {
                    var attribute = declaration(field.slot().attribute());
                    rules.putIfAbsent(attribute.id(), attribute);
                }
            }
        }
        var results = new ArrayList<DatasetRuleCoverage>();
        for (var attribute : rules.values()) {
            var symbol = dataset.plan.ref(attribute.id());
            var key = new RuleKey(symbol, dataset.plan.ref(attribute.header().owner().orElseThrow()), Optional.of(symbol));
            long[] counts = {0, 0};
            long[] violations = {0};
            boolean[] missing = {false};
            var engine = dataset.plan.bindings().geometry();
            boolean scan = hasCandidates(attribute, selectedObjectTypes);
            var source = new GeometryEngine.Source() {
                @Override public GeometryEngine.Cursor open() {
                    counts[0] = 0;
                    counts[1] = 0;
                    if (!scan) {
                        return new GeometryEngine.Cursor() {
                            @Override public Optional<GeometryEngine.Input> next() { return Optional.empty(); }
                            @Override public void close() { }
                        };
                    }
                    return dataset.geometryCursor(header -> {
                        if (!dataset.basket(header).selected()) {
                            return false;
                        }
                        if (!structureAttribute(attribute)
                                && areaField(dataset.plan.object(header.type()), attribute.id()) == null) {
                            // Preserve the root visit that collect would have charged.
                            dataset.visit();
                            return false;
                        }
                        return true;
                    }, occurrence -> {
                        var inputs = new ArrayList<GeometryEngine.Input>();
                        collect(attribute, occurrence, occurrence.object().data(), null, missing, counts, inputs);
                        return inputs;
                    });
                }

                @Override public boolean complete() {
                    return dataset.geometryPopulationClosed() && !missing[0] && counts[1] == 0;
                }
            };
            var check = engine.map(value -> value.checkCoverage(source, GeometryEngine.CoveragePurpose.AREA,
                    new GeometryEngine.Control(dataset::visit, finding -> {
                        violations[0]++;
                        report.geometryFinding(attribute, finding);
                    }))).orElse(GeometryEngine.Check.UNSUPPORTED);
            var outcome = switch (check) {
                case VALID -> counts[1] == 0 ? DatasetRuleCoverage.Outcome.SATISFIED : DatasetRuleCoverage.Outcome.UNDETERMINED;
                case INVALID -> DatasetRuleCoverage.Outcome.VIOLATED;
                case MISSING_PARAMETERS -> counts[1] > 0 || source.complete() ? DatasetRuleCoverage.Outcome.UNDETERMINED
                        : DatasetRuleCoverage.Outcome.NO_VIOLATION_IN_AVAILABLE_SCOPE;
                case UNSUPPORTED -> DatasetRuleCoverage.Outcome.UNSUPPORTED;
                case NUMERICALLY_UNDETERMINED -> DatasetRuleCoverage.Outcome.UNDETERMINED;
            };
            long evaluated = check == GeometryEngine.Check.VALID || check == GeometryEngine.Check.INVALID
                    ? counts[0] - counts[1] : 0;
            results.add(new DatasetRuleCoverage(key, DatasetRuleCoverage.ScopeKind.DATASET, outcome, 1,
                    counts[0], evaluated, violations[0], counts[0] - evaluated));
        }
        return results;
    }

    private boolean hasCandidates(AttributeSymbol attribute, Set<SymbolRef> selectedObjectTypes) {
        // A structure's occurrences can be nested inside an unrelated delivered type.
        if (structureAttribute(attribute)) {
            return true;
        }
        for (var type : selectedObjectTypes) {
            dataset.visit();
            if (areaField(dataset.plan.object(type), attribute.id()) != null) {
                return true;
            }
        }
        return false;
    }

    private void collect(AttributeSymbol declaration, DatasetRuleContext.Occurrence occurrence,
                         TransferValue.Structured owner, ValidationSession.ValuePath path,
                         boolean[] missing, long[] counts, List<GeometryEngine.Input> inputs) {
        dataset.visit();
        var object = dataset.plan.object(owner.type());
        var target = areaField(object, declaration.id());
        if (target != null) {
            select(occurrence, owner, path, target, missing, counts, inputs);
        }
        if (!structureAttribute(declaration)) {
            return;
        }
        for (var entry : owner.values().entrySet()) {
            dataset.visit();
            var slotPath = new ValidationSession.ValuePath(path, new DataLocation.Slot(entry.getKey()));
            collectValue(declaration, occurrence, entry.getValue(), slotPath, missing, counts, inputs);
        }
    }

    private boolean structureAttribute(AttributeSymbol declaration) {
        return declaration.header().owner().flatMap(dataset.plan::symbol)
                .filter(symbol -> symbol.kind() == SymbolKind.STRUCTURE).isPresent();
    }

    private static ObjectValidationPlan.FieldRule areaField(ObjectValidationPlan object, SymbolId declaration) {
        var field = object.field(declaration);
        return field != null && area(field.values().getFirst().type()) ? field : null;
    }

    private void collectValue(AttributeSymbol declaration, DatasetRuleContext.Occurrence occurrence,
                              TransferValue value, ValidationSession.ValuePath path,
                              boolean[] missing, long[] counts, List<GeometryEngine.Input> inputs) {
        if (value instanceof TransferValue.Structured child) {
            collect(declaration, occurrence, child, path, missing, counts, inputs);
        } else if (value instanceof TransferValue.Repeated repeated) {
            for (int i = 0; i < repeated.values().size(); i++) {
                dataset.visit();
                collectValue(declaration, occurrence, repeated.values().get(i),
                        new ValidationSession.ValuePath(path, new DataLocation.Index(i + 1)), missing, counts, inputs);
            }
        }
    }

    private void select(DatasetRuleContext.Occurrence occurrence, TransferValue.Structured owner,
                        ValidationSession.ValuePath path, ObjectValidationPlan.FieldRule field,
                        boolean[] missing, long[] counts, List<GeometryEngine.Input> inputs) {
        var slot = field.slot();
        var type = (GeometryType) field.values().getFirst().type();
        var basket = ValidationSession.BasketContext.of(occurrence.basket(), dataset.plan);
        var value = owner.value(slot.symbol());
        var encoding = value.isPresent() ? occurrence.input().xtfEncoding() : Optional.<XtfEncoding>empty();
        if (value.isEmpty() && field.derived() && path != null) {
            missing[0] = true;
        } else if (value.isEmpty() && field.derived()) {
            var derived = dataset.geometryDerivation(occurrence, slot.attribute());
            if (derived instanceof EvaluationResult.Known known) {
                value = Optional.of(known.value());
            } else if (!(derived instanceof EvaluationResult.UndefinedByData)) {
                missing[0] = true;
            }
        }
        switch (value.orElse(null)) {
            case TransferGeometry geometry -> {
                counts[0]++;
                inputs.add(input(occurrence, slot, new ValidationSession.ValuePath(path, new DataLocation.Slot(slot.symbol())),
                        type, basket, encoding, geometry));
            }
            case TransferValue.InvalidGeometry invalid -> {
                counts[0]++;
                counts[1]++;
                var base = new ValidationSession.ValuePath(path, new DataLocation.Slot(slot.symbol()));
                for (var part : invalid.parts()) {
                    dataset.visit();
                    if (part.value() instanceof TransferGeometry.Surface surface) {
                        inputs.add(input(occurrence, slot, GeometryRules.path(base, part.path()), type, basket, encoding, surface));
                    }
                }
            }
            case TransferValue.Malformed ignored -> {
                counts[0]++;
                counts[1]++;
            }
            case null, default -> {
                if (value.filter(supplied -> supplied != TransferValue.Undefined.INSTANCE).isPresent()
                        || field.values().getFirst().required()) {
                    missing[0] = true;
                }
            }
        }
    }

    private GeometryEngine.Input input(DatasetRuleContext.Occurrence occurrence, guru.interlis.transfer.AttributeSlot slot,
                                       ValidationSession.ValuePath path, GeometryType type, ValidationSession.BasketContext basket,
                                       Optional<XtfEncoding> encoding, TransferGeometry geometry) {
        return GeometryParameters.input(geometry, type,
                occurrence.location(ValidationSession.ValuePath.steps(path)), slot.attribute().languageVersion(),
                id -> GeometryParameters.coordinate(dataset.plan, basket, id), occurrence.partial())
                .withXtfAreaEncoding(encoding);
    }

    private AttributeSymbol declaration(AttributeSymbol attribute) {
        while (attribute.overrides().isPresent()) {
            var inherited = (AttributeSymbol) dataset.plan.symbol(attribute.overrides().orElseThrow()).orElseThrow();
            if (!dataset.plan.effectiveType(inherited.declaredType()).filter(GeometryScopeRunner::area).isPresent()) {
                break;
            }
            attribute = inherited;
        }
        return attribute;
    }

    private static boolean area(guru.interlis.model.TypeDescriptor type) {
        return type instanceof GeometryType geometry && switch (geometry.geometryKind()) {
            case AREA, MULTIAREA -> true;
            default -> false;
        };
    }
}
