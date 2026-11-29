package guru.interlis.validation;

import guru.interlis.diagnostics.Severity;
import guru.interlis.execution.CancellationToken;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.CardinalityUpper;
import guru.interlis.model.CollectionType;
import guru.interlis.model.CoordinateType;
import guru.interlis.model.ConstraintSymbol;
import guru.interlis.model.DomainConstraint;
import guru.interlis.model.ExpressionId;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.MandatoryConstraint;
import guru.interlis.model.GeometryType;
import guru.interlis.model.Modifier;
import guru.interlis.model.OidKind;
import guru.interlis.model.OidRule;
import guru.interlis.model.RoleSymbol;
import guru.interlis.model.TopicSymbol;
import guru.interlis.model.OidType;
import guru.interlis.model.Origin;
import guru.interlis.model.StructureValueType;
import guru.interlis.model.Symbol;
import guru.interlis.model.SymbolId;
import guru.interlis.model.SymbolKind;
import guru.interlis.model.TypeDescriptor;
import guru.interlis.validation.ValidationCoverage.ConstraintStatus;
import guru.interlis.model.TypeKind;
import guru.interlis.model.UniquenessConstraint;
import guru.interlis.model.SymbolRef;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceRange;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferIdentity.IdOrigin;
import guru.interlis.transfer.TransferIdentity.TransferId;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TopicDescriptor;
import guru.interlis.transfer.RoleSlot;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.InvalidGeometry;

import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static guru.interlis.validation.ValidationCode.*;
import static guru.interlis.validation.ValidationCoverage.RuleFamily.*;
import static guru.interlis.validation.ValidationReport.Result.FAILED_CHECKED_SCOPE;
import static guru.interlis.validation.ValidationReport.Result.PASSED_CHECKED_SCOPE;

/** One single-caller validation run. A session retains only the active basket and bounded report state. */
public final class ValidationSession implements AutoCloseable {
    private enum State { BEFORE_TRANSFER, BETWEEN_BASKETS, IN_BASKET, AFTER_END, FINISHED, FAILED, CLOSED }

    private final ValidationPlan plan;
    private final ValidationOptions options;
    private final List<ValidationDiagnostic> examples = new ArrayList<>();
    private final Map<SlotKey, Long> checked = new LinkedHashMap<>();
    private final Map<SlotKey, Long> incomplete = new LinkedHashMap<>();
    private final Map<SlotKey, Long> missingRuntime = new LinkedHashMap<>();
    private final Map<ConstraintKey, Long> constraints = new LinkedHashMap<>();
    private final Map<SlotKey, Long> unsupported = new LinkedHashMap<>();
    private final Map<RuleKey, Long> uncheckedDerivedLineRules = new LinkedHashMap<>();
    private State state = State.BEFORE_TRANSFER;
    private Optional<SourceId> source = Optional.empty();
    private BasketContext basket;
    private long baskets;
    private long objects;
    private long violations;

    ValidationSession(ValidationPlan plan, ValidationOptions options) {
        this.plan = plan;
        this.options = options;
    }

    /**
     * Validates one non-null event synchronously using the non-null cancellation
     * token. The caller supplies structurally decoded events for the plan's schema
     * revision. The session does not retain an object after the call returns.
     * Hosts that obtain events from a reader must confirm EOF before publishing
     * the report. Failure makes this session terminal; close remains available.
     *
     * @throws ValidationStreamException if the validation context or event order is invalid
     * @throws ValidationLimitException if a validation budget is exceeded
     * @throws guru.interlis.execution.OperationCancelledException on cancellation
     */
    public void accept(TransferEvent event, CancellationToken cancellation) {
        accept(event, cancellation, false);
    }

    /** Accepts dataset events whose supplied numbers already use the selected validation policy. */
    void acceptPrepared(TransferEvent event, CancellationToken cancellation) {
        accept(event, cancellation, true);
    }

    private void accept(TransferEvent event, CancellationToken cancellation, boolean prepared) {
        requireActive();
        try {
            Objects.requireNonNull(cancellation, "cancellation").throwIfCancellationRequested();
            switch (Objects.requireNonNull(event, "event")) {
                case TransferEvent.StartTransfer start -> {
                    require(State.BEFORE_TRANSFER);
                    source = start.source();
                    state = State.BETWEEN_BASKETS;
                }
                case TransferEvent.StartBasket start -> {
                    require(State.BETWEEN_BASKETS);
                    basket = BasketContext.of(start, plan);
                    checkBasketIdentity();
                    baskets = Math.incrementExact(baskets);
                    state = State.IN_BASKET;
                }
                case TransferEvent.ObjectEvent object -> {
                    require(State.IN_BASKET);
                    inspectObject(object, cancellation, prepared);
                }
                case TransferEvent.EndBasket end -> {
                    require(State.IN_BASKET);
                    if (!basket.start().id().equals(end.id())) {
                        throw new ValidationStreamException("EndBasket does not match the active basket");
                    }
                    basket = null;
                    state = State.BETWEEN_BASKETS;
                }
                case TransferEvent.EndTransfer ignored -> {
                    require(State.BETWEEN_BASKETS);
                    state = State.AFTER_END;
                }
            }
        } catch (RuntimeException failure) {
            clearContext();
            // The dataset owner snapshots bounded findings before closing this session.
            if (!prepared) examples.clear();
            state = State.FAILED;
            throw failure;
        }
    }

    /** Uses a fresh session to inspect the object without running basket rules. */
    ValidationReport validateObject(TransferEvent.StartBasket start, TransferEvent.ObjectEvent object,
                                    CancellationToken cancellation) {
        require(State.BEFORE_TRANSFER);
        cancellation.throwIfCancellationRequested();
        basket = BasketContext.of(start, plan);
        inspectObject(object, cancellation, false);
        cancellation.throwIfCancellationRequested();
        return completedReport(List.of(), Optional.empty());
    }

    /** Returns the completed report once, after EndTransfer. Early finish makes the session terminal. */
    public ValidationReport finish() {
        requireActive();
        try {
            require(State.AFTER_END);
            return completedReport(List.of(), Optional.empty());
        } catch (RuntimeException failure) {
            clear();
            state = State.FAILED;
            throw failure;
        }
    }

    void finishDatasetInput() {
        require(State.AFTER_END);
        source = Optional.empty();
        state = State.BEFORE_TRANSFER;
    }

    ValidationReport finishDataset(List<DatasetRuleCoverage> datasetCoverage, DatasetScope scope) {
        require(State.BEFORE_TRANSFER);
        var coverage = new ArrayList<>(datasetCoverage);
        uncheckedDerivedLineRules.forEach((rule, occurrences) -> coverage.add(new DatasetRuleCoverage(
                rule, DatasetRuleCoverage.ScopeKind.DATASET, DatasetRuleCoverage.Outcome.UNSUPPORTED,
                1, occurrences, 0, 0, occurrences)));
        return completedReport(coverage, Optional.of(scope));
    }

    /** Evaluates the location synchronously, only for a violation. */
    void relationCardinality(SymbolRef type, Symbol declaration, Supplier<DataLocation> location, long targets,
                             guru.interlis.model.Cardinality bounds, boolean complete) {
        var actual = BigInteger.valueOf(targets);
        var upper = bounds.upper();
        boolean over = upper instanceof CardinalityUpper.Finite maximum && actual.compareTo(maximum.value()) > 0;
        var key = new SlotKey(type, plan.ref(declaration.id()), CARDINALITY);
        if (!complete && !over) {
            missingRuntime.merge(key, 1L, Math::addExact);
            return;
        }
        checked.merge(key, 1L, Math::addExact);
        if (over || actual.compareTo(bounds.lower()) < 0) {
            diagnostic(CARDINALITY_VIOLATION, location.get(), ruleLocation(plan.ref(declaration.id()), declaration.origin()),
                    List.of(actual.toString(), bounds.lower().toString(),
                            upper instanceof CardinalityUpper.Finite maximum ? maximum.value().toString() : "*"));
        }
    }

    void relationFinding(SymbolRef type, Symbol declaration, Supplier<DataLocation> location,
                         Optional<ValidationCode> violation, boolean complete, List<String> arguments) {
        var key = new SlotKey(type, plan.ref(declaration.id()), CARDINALITY);
        if (violation.isPresent()) {
            diagnostic(violation.orElseThrow(), location.get(),
                    ruleLocation(plan.ref(declaration.id()), declaration.origin()), arguments);
        }
        (complete || violation.isPresent() ? checked : missingRuntime).merge(key, 1L, Math::addExact);
    }

    void datasetViolation(Symbol declaration, ValidationCode code, DataLocation data, List<String> arguments) {
        diagnostic(code, data, ruleLocation(plan.ref(declaration.id()), declaration.origin()), arguments);
    }

    void datasetViolation(Symbol declaration, ValidationCode code, DataLocation data,
                          List<String> arguments, DataLocation related) {
        diagnostic(code, data, ruleLocation(plan.ref(declaration.id()), declaration.origin()),
                arguments, Optional.of(related));
    }

    void constraintViolation(ConstraintSymbol declaration, ValidationCode code, DataLocation data,
                             List<String> arguments, Optional<GeometryEvidence> geometryEvidence) {
        diagnostic(code, data, ruleLocation(plan.ref(declaration.id()), declaration.origin()),
                arguments, Optional.empty(), geometryEvidence);
    }

    void identityConflict(SymbolRef type, DataLocation data, List<String> origins, DataLocation related) {
        var declaration = plan.symbol(type.symbol()).orElseThrow();
        diagnostic(AMBIGUOUS_OBJECT_IDENTITY, data,
                ruleLocation(type, declaration.origin()), origins, Optional.of(related));
    }

    /** Evaluates the location synchronously while the occurrence's path is current. */
    void referenceResult(TransferObject object, Symbol slot, Supplier<DataLocation> location, ReferenceResolver.Result result) {
        var ref = plan.ref(slot.id());
        var key = new SlotKey(object.type(), ref, REFERENTIAL_INTEGRITY);
        if (result == ReferenceResolver.Missing.OPEN) {
            missingRuntime.merge(key, 1L, Math::addExact);
            return;
        }
        checked.merge(key, 1L, Math::addExact);
        ValidationCode code;
        List<String> arguments;
        switch (result) {
            case ReferenceResolver.Found ignored -> { return; }
            case ReferenceResolver.Missing ignored -> {
                code = REFERENCE_TARGET_MISSING;
                arguments = List.of();
            }
            case ReferenceResolver.InvalidTarget invalid -> {
                code = invalid.reason() == ReferenceResolver.Reason.TYPE ? REFERENCE_TARGET_TYPE : REFERENCE_TARGET_BASKET;
                arguments = List.of(Long.toString(invalid.target().ordinal()));
            }
            case ReferenceResolver.Ambiguous ambiguous -> {
                code = AMBIGUOUS_OBJECT_IDENTITY;
                arguments = List.of(Long.toString(ambiguous.first().ordinal()), Long.toString(ambiguous.second().ordinal()));
            }
        }
        diagnostic(code, location.get(), ruleLocation(ref, slot.origin()), arguments);
    }

    DatasetValidationSession.Findings findings() {
        return new DatasetValidationSession.Findings(violations, examples);
    }

    private ValidationReport completedReport(List<DatasetRuleCoverage> datasetCoverage, Optional<DatasetScope> scope) {
        var report = new ValidationReport(violations == 0 ? PASSED_CHECKED_SCOPE : FAILED_CHECKED_SCOPE,
                baskets, objects, violations, examples,
                new ValidationCoverage(counts(checked), plan.uncheckedRules(), counts(incomplete),
                        counts(missingRuntime), counts(unsupported),
                        unavailableFamilies(),
                        constraintCounts(), datasetCoverage), scope);
        clear();
        state = State.FINISHED;
        return report;
    }

    private List<ValidationCoverage.RuleFamily> unavailableFamilies() {
        var families = new ArrayList<ValidationCoverage.RuleFamily>();
        if (plan.profile() == ValidationProfile.LOCAL_ONLY) {
            families.add(REFERENTIAL_INTEGRITY);
        }
        if (plan.bindings().geometry().isEmpty()) {
            families.add(TOPOLOGY);
        }
        return families;
    }

    void recordViewGeometry(ViewRow row, AttributeSymbol attribute, EvaluationResult result, Runnable visit) {
        if (!(plan.effectiveType(attribute.declaredType()).orElse(null) instanceof GeometryType type)) {
            return;
        }
        var owner = plan.ref(row.view());
        var slot = plan.ref(attribute.id());
        var key = new SlotKey(owner, slot, TOPOLOGY);
        if (!(result instanceof EvaluationResult.Known known && known.value() instanceof TransferGeometry value)) {
            if (!(result instanceof EvaluationResult.UndefinedByData)) {
                (result instanceof EvaluationResult.Unsupported ? unsupported : missingRuntime).merge(key, 1L, Math::addExact);
            }
            return;
        }
        var origin = row.origins().getFirst();
        var location = origin.location(List.of(new DataLocation.Slot(slot)));
        var context = BasketContext.of(origin.basket(), plan);
        var contexts = row.origins().stream().map(other -> BasketContext.of(other.basket(), plan)).toList();
        checkTopology(type, value, location, attribute, key, row.origins().stream().anyMatch(DatasetRuleContext.Occurrence::partial),
                id -> {
                    var coordinate = effectiveCoordinate(id, context);
                    return contexts.stream().allMatch(other -> Objects.equals(coordinate, effectiveCoordinate(id, other)))
                            ? coordinate : null;
                }, visit);
    }

    /** Releases session state. Repeated close calls are harmless. */
    @Override
    public void close() {
        clear();
        state = State.CLOSED;
    }

    private void inspectObject(TransferEvent.ObjectEvent event, CancellationToken cancellation, boolean prepared) {
        inspect(prepared ? event : NumericRounding.prepare(event, plan, basket, options, cancellation),
                cancellation, !prepared);
        objects = Math.incrementExact(objects);
    }

    private void inspect(TransferEvent.ObjectEvent event, CancellationToken cancellation, boolean reportMalformed) {
        var object = event.object();
        if (!object.identity().currentBasket().equals(basket.start().id())) {
            throw new ValidationStreamException("Object does not belong to the active basket");
        }
        var objectPlan = plan.object(object.type());
        if (objectPlan == null || !objectPlan.descriptor().transferable()) {
            throw new ValidationStreamException("Object type does not belong to the validation plan");
        }
        checkObjectIdentity(object, objectPlan);
        var budget = new ObjectBudget(cancellation, checkValueBudget(object, cancellation, reportMalformed));
        var stack = new ArrayDeque<Iterator<PendingValue>>();
        stack.push(fields(objectPlan, object.data(), null, List.of()).iterator());
        boolean delete = event.operation().orElse(null) == TransferEvent.Operation.DELETE;
        boolean partial = event.consistency() == TransferEvent.Consistency.INCOMPLETE
                || basket.start().consistency() == TransferEvent.Consistency.INCOMPLETE;
        for (var entry : object.data().values().entrySet()) {
            if (entry.getValue() instanceof TransferValue.Structured payload
                    && plan.symbol(entry.getKey().symbol()).orElse(null) instanceof RoleSymbol) {
                var association = plan.object(payload.type());
                if (association != null && association.descriptor().kind() == SymbolKind.ASSOCIATION) {
                    budget.consume();
                    var path = new ValuePath(null, new DataLocation.Slot(entry.getKey()));
                    checkObjectConstraints(object, association, payload, path, delete, partial, basket, budget);
                    stack.push(fields(association, payload, path, List.of(object.data())).iterator());
                }
            }
        }
        while (!stack.isEmpty()) {
            cancellation.throwIfCancellationRequested();
            var iterator = stack.peek();
            if (!iterator.hasNext()) {
                stack.pop();
                continue;
            }
            budget.consume();
            var pending = iterator.next();
            var children = check(object, pending, delete, partial, budget);
            if (children.isPresent()) {
                stack.push(children.orElseThrow());
            }
        }
        checkRoles(object, objectPlan, delete || partial, budget);
        checkObjectConstraints(object, objectPlan, object.data(), null, delete, partial, basket, budget);
    }

    private void checkRoles(TransferObject object, ObjectValidationPlan objectPlan, boolean incomplete, ObjectBudget budget) {
        for (var slot : objectPlan.descriptor().slots()) {
            if (!(slot instanceof RoleSlot role)) {
                continue;
            }
            budget.consume();
            var value = object.value(role.symbol());
            if (value.isEmpty() || value.orElseThrow() == TransferValue.Undefined.INSTANCE) {
                if (!incomplete && plan.transferPlan().model(objectPlan.descriptor().model()).orElseThrow()
                        .languageVersion() == guru.interlis.model.LanguageVersion.ILI23) {
                    checked.merge(new SlotKey(object.type(), role.symbol(), DEFINED_VALUE), 1L, Math::addExact);
                    violation(object, new ValuePath(null, new DataLocation.Slot(role.symbol())), role.role(),
                            value.isEmpty() ? REQUIRED_VALUE_MISSING : REQUIRED_VALUE_UNDEFINED, List.of());
                }
                continue;
            }
            var supplied = value.orElseThrow();
            if (supplied instanceof TransferValue.Malformed) {
                this.incomplete.merge(new SlotKey(object.type(), role.symbol(), REFERENTIAL_INTEGRITY), 1L, Math::addExact);
                continue;
            }
            checked.merge(new SlotKey(object.type(), role.symbol(), VALUE_FAMILY), 1L, Math::addExact);
            if (!(supplied instanceof TransferValue.Reference)) {
                violation(object, new ValuePath(null, new DataLocation.Slot(role.symbol())), role.role(), TYPE_MISMATCH,
                        List.of("REFERENCE", supplied.getClass().getSimpleName()));
            }
        }
    }

    private Stream<PendingValue> fields(ObjectValidationPlan object, TransferValue.Structured value,
                                        ValuePath parent, List<TransferValue.Structured> ancestors) {
        return object.fields().stream().map(field -> new PendingValue(object.descriptor().symbol(), field, 0,
                value.value(field.slot().symbol()), value,
                new ValuePath(parent, new DataLocation.Slot(field.slot().symbol())), ancestors));
    }

    private Stream<PendingValue> structureFields(TransferObject object, PendingValue pending,
                                                  ObjectValidationPlan child, TransferValue.Structured data,
                                                  ValuePath path, boolean partial, BasketContext context,
                                                  ObjectBudget budget) {
        checkObjectConstraints(object, child, data, path, false, partial, context, budget);
        var ancestors = new ArrayList<>(pending.ancestors());
        ancestors.add(pending.container());
        return fields(child, data, path, List.copyOf(ancestors));
    }

    private Optional<Iterator<PendingValue>> check(TransferObject object, PendingValue pending, boolean delete,
                                                   boolean partial, ObjectBudget budget) {
        var field = pending.field();
        var rules = field.values().get(pending.depth());
        var children = checkValue(object, pending, delete, partial, basket, budget);
        if (pending.depth() != 0 || !field.derived() || delete
                || plan.profile() == ValidationProfile.DATASET && plan.derivedNeedsDataset(field.slot().symbol().symbol())) {
            return children;
        }
        var frame = new EvaluationFrame(plan, pending.container(), partial, budget::consume,
                java.util.OptionalLong.empty(), budget.cancellation).withParents(pending.ancestors())
                .withLocalGeometry(location(object, ValuePath.steps(pending.path().parent())), basket.domains());
        var result = DerivedValueResolver.resolve(field.slot().attribute(), frame);
        var computed = checkDerivation(pending, result, effectiveType(rules, basket), partial,
                location(object, ValuePath.steps(pending.path())));
        return pending.value().isPresent() ? children
                : checkComputed(object, pending, computed, partial, basket, budget);
    }

    private Optional<Iterator<PendingValue>> checkComputed(TransferObject object, PendingValue pending,
                                                           Optional<TransferValue> computed, boolean partial,
                                                           BasketContext context, ObjectBudget budget) {
        if (computed.isEmpty()) {
            return Optional.empty();
        }
        var value = pending.withValue(computed);
        return checkValue(object, value, false, partial, context, budget);
    }

    private Optional<Iterator<PendingValue>> checkValue(TransferObject object, PendingValue pending, boolean delete,
                                                        boolean partial, BasketContext context, ObjectBudget budget) {
        var field = pending.field();
        var rules = field.values().get(pending.depth());
        var value = pending.value();
        var actual = value.orElse(TransferValue.Undefined.INSTANCE);
        int textLength = rules.type().kind() == TypeKind.TEXT && actual instanceof TransferValue.Text text
                ? ScalarRules.textLength(text.value()) : -1;
        boolean undefined = actual == TransferValue.Undefined.INSTANCE || textLength == 0;
        boolean uncertain = value.isEmpty() && (delete || partial
                && (field.derived() || rules.type().kind() == TypeKind.GEOMETRY));
        if (rules.required()) {
            count(uncertain ? incomplete : checked, pending, DEFINED_VALUE);
            if (undefined && !uncertain) {
                violation(object, pending, rules.requiredDeclaration().orElseThrow(),
                        value.isEmpty() ? REQUIRED_VALUE_MISSING : REQUIRED_VALUE_UNDEFINED, List.of());
                return Optional.empty();
            }
        }
        if (undefined) {
            if (rules.type() instanceof CollectionType collection) {
                if (uncertain) {
                    count(incomplete, pending, CARDINALITY);
                } else {
                    cardinality(object, pending, collection, 0);
                }
            }
            return Optional.empty();
        }
        var concreteDomain = rules.genericDomain().map(context.domains()::get);
        var type = rules.genericDomain().isPresent() ? concreteDomain.flatMap(plan::domainType) : Optional.of(rules.type());
        if (type.isEmpty()) {
            count(missingRuntime, pending, GEOMETRY_VALUES);
        }
        var effective = type.orElse(rules.type());
        boolean damagedGeometry = actual instanceof InvalidGeometry
                && (effective instanceof CoordinateType || effective instanceof GeometryType);
        boolean malformed = actual instanceof TransferValue.Malformed && !damagedGeometry;
        if (malformed) {
            count(incomplete, pending, switch (effective.kind()) {
                case REFERENCE -> REFERENTIAL_INTEGRITY;
                case COLLECTION -> CARDINALITY;
                case OID -> IDENTITY;
                case NUMERIC, ENUMERATION, ALIGNMENT, FORMATTED, TEXT, CLASS_VALUE, ATTRIBUTE_PATH -> VALUE_RANGE;
                default -> VALUE_FAMILY;
            });
        } else if (!damagedGeometry) {
            switch (ValueFamilies.match(effective, actual)) {
                case UNSUPPORTED -> {
                    count(unsupported, pending, VALUE_FAMILY);
                    return Optional.empty();
                }
                case NO -> {
                    count(checked, pending, VALUE_FAMILY);
                    violation(object, pending, field.slot().attribute(), TYPE_MISMATCH,
                            List.of(effective.kind().name(), actual.getClass().getSimpleName()));
                    return Optional.empty();
                }
                case YES -> count(checked, pending, VALUE_FAMILY);
            }
        }
        if (type.isPresent()) {
            concreteDomain.ifPresent(domain -> {
                for (var declaration : rules.concreteUnsupported().getOrDefault(domain, List.of())) {
                    budget.consume();
                    countConstraint(pending.owner(), Optional.of(field.slot().symbol()), declaration,
                            ConstraintStatus.UNSUPPORTED_EXPRESSION);
                }
            });
            for (var declaration : rules.constraints(concreteDomain)) {
                if (declaration.definition() instanceof DomainConstraint domain) {
                    checkConstraint(object, pending.owner(), Optional.of(field.slot().symbol()), declaration,
                            domain.condition(), actual, pending.path(), false, partial, context, budget);
                }
            }
        }
        if (malformed) {
            return Optional.empty();
        }
        if (actual instanceof TransferGeometry || damagedGeometry) {
            geometry(object, pending, effective, actual, partial, type.isPresent(), context, budget);
            if (effective instanceof GeometryType curve && (actual instanceof InvalidGeometry
                    || GeometryRules.accepts(curve, (TransferGeometry) actual, partial))) {
                var roots = curve.lineAttributes().stream().toList();
                return Optional.of(GeometryRules.lineAttributes(actual, pending.path(),
                        budget.cancellation::throwIfCancellationRequested).flatMap(line -> {
                    var data = line.value();
                    var child = plan.object(data.type());
                    count(checked, pending, STRUCTURE);
                    if (child == null || roots.isEmpty() || !plan.assignable(roots, child)) {
                        violation(object, line.path(), field.slot().attribute(), STRUCTURE_TYPE_MISMATCH, List.of());
                        return Stream.empty();
                    }
                    if (budget.isDeferredDerivation()) {
                        recordUncheckedDerivedLineRules(data.type(), context, budget);
                    }
                    return structureFields(object, pending, child, data, line.path(), partial, context, budget);
                }).iterator());
            }
            return Optional.empty();
        }
        if (effective instanceof OidType oid && actual instanceof TransferValue.Oid valueOid) {
            boolean applied = OidRules.check(plan, oid, valueOid.lexeme(), (code, arguments) ->
                    violation(object, pending, field.slot().attribute(), code, arguments));
            count(applied ? checked : unsupported, pending, IDENTITY);
            return Optional.empty();
        }
        if (actual instanceof TransferValue.ClassName || actual instanceof TransferValue.AttributePath) {
            var result = ModelValueRules.check(plan, effective, actual);
            if (result == ModelValueRules.Result.UNKNOWN) {
                count(missingRuntime, pending, VALUE_RANGE);
            } else {
                count(checked, pending, VALUE_RANGE);
                if (result == ModelValueRules.Result.INVALID) {
                    violation(object, pending, field.slot().attribute(), MODEL_VALUE_NOT_ALLOWED, List.of());
                }
            }
            return Optional.empty();
        }
        var coverage = ScalarRules.check(plan, budget::consume, rules, actual, textLength, field.slot().attribute().languageVersion(),
                field.charset(), (code, arguments) -> violation(object, pending, field.slot().attribute(), code, arguments));
        if (coverage != ScalarRules.Coverage.NOT_APPLICABLE) {
            count(coverage == ScalarRules.Coverage.CHECKED ? checked : unsupported, pending, VALUE_RANGE);
        }
        if (rules.type() instanceof CollectionType collection && actual instanceof TransferValue.Repeated repeated) {
            if (collection.collectionKind() != repeated.kind()) {
                violation(object, pending, field.slot().attribute(), TYPE_MISMATCH,
                        List.of(collection.collectionKind().name(), repeated.kind().name()));
                return Optional.empty();
            }
            cardinality(object, pending, collection, repeated.values().size());
            return Optional.of(java.util.stream.IntStream.range(0, repeated.values().size()).mapToObj(index ->
                    new PendingValue(pending.owner(), field, pending.depth() + 1,
                            Optional.of(repeated.values().get(index)), pending.container(),
                            new ValuePath(pending.path(), new DataLocation.Index(index + 1)), pending.ancestors())).iterator());
        }
        if (rules.type() instanceof StructureValueType structure && actual instanceof TransferValue.Structured data) {
            count(checked, pending, STRUCTURE);
            var child = plan.object(data.type());
            if (child == null || !plan.assignable(structure, child)) {
                violation(object, pending, field.slot().attribute(), STRUCTURE_TYPE_MISMATCH, List.of());
            } else {
                return Optional.of(structureFields(object, pending, child, data, pending.path(), partial, context, budget)
                        .iterator());
            }
        }
        return Optional.empty();
    }

    private void recordUncheckedDerivedLineRules(SymbolRef type, BasketContext context, ObjectBudget budget) {
        for (var rule : plan.uncheckedRules()) {
            budget.cancellation.throwIfCancellationRequested();
            if (rule.reason() == UncheckedRuleInfo.Reason.OUT_OF_SCOPE_GLOBAL && rule.slot().isEmpty()
                    && rule.objectType().equals(type)
                    && plan.symbol(rule.constraint().symbol()).orElse(null) instanceof ConstraintSymbol declaration
                    && ruleApplies(plan, declaration, context.topicScope())) {
                uncheckedDerivedLineRules.merge(new RuleKey(rule.constraint(), type, rule.slot()), 1L, Math::addExact);
            }
        }
    }

    private void checkObjectConstraints(TransferObject root, ObjectValidationPlan objectPlan,
                                        TransferValue.Structured current, ValuePath path,
                                        boolean incomplete, boolean partial, BasketContext context, ObjectBudget budget) {
        for (var declaration : objectPlan.constraints()) {
            if (!ruleApplies(plan, declaration, context.topicScope())) {
                continue;
            }
            if (declaration.definition() instanceof MandatoryConstraint mandatory) {
                checkConstraint(root, objectPlan.descriptor().symbol(), Optional.empty(), declaration,
                        mandatory.condition(), current, path, incomplete, partial, context, budget);
            } else if (declaration.definition() instanceof UniquenessConstraint unique) {
                var status = incomplete ? ConstraintStatus.INCOMPLETE_CONTEXT
                        : LocalUnique.check(unique, plan, current, path, partial, budget::consume,
                                (first, duplicate) -> violation(root, duplicate, declaration, LOCAL_UNIQUE_DUPLICATE,
                                        List.of(indices(first), indices(duplicate))));
                countConstraint(objectPlan.descriptor().symbol(), Optional.empty(), declaration, status);
            }
        }
    }

    static boolean ruleApplies(ValidationPlan plan, ConstraintSymbol declaration, Set<SymbolId> activeTopics) {
        return declaration.target().isEmpty() || declaration.header().owner()
                .filter(id -> plan.symbol(id).orElse(null) instanceof TopicSymbol)
                .filter(id -> !activeTopics.contains(id)).isEmpty();
    }

    private void checkConstraint(TransferObject root, SymbolRef owner, Optional<SymbolRef> slot,
                                 ConstraintSymbol declaration, ExpressionId expression, TransferValue current,
                                 ValuePath path, boolean incomplete, boolean partial, BasketContext context, ObjectBudget budget) {
        if (incomplete) {
            countConstraint(owner, slot, declaration, ConstraintStatus.INCOMPLETE_CONTEXT);
            return;
        }
        if (plan.profile() == ValidationProfile.DATASET && plan.requiresDataset(plan.expression(expression))) {
            return;
        }
        var result = plan.expression(expression).evaluate(new EvaluationFrame(plan, current, partial, budget::consume,
                java.util.OptionalLong.empty(), budget.cancellation)
                .withLocalGeometry(location(root, ValuePath.steps(path)), context.domains()));
        recordConstraint(root, owner, slot, declaration, path, result, null);
    }

    private TypeDescriptor effectiveType(ObjectValidationPlan.ValueRules rules, BasketContext context) {
        return rules.genericDomain().map(context.domains()::get).flatMap(plan::domainType).orElse(rules.type());
    }

    private Optional<TransferValue> checkDerivation(PendingValue pending, EvaluationResult result,
                                                    TypeDescriptor type, boolean partial, DataLocation location) {
        var slot = pending.field().slot();
        var rules = pending.field().values().getFirst();
        var supplied = pending.value();
        var key = new SlotKey(pending.owner(), slot.symbol(), VALUE_RANGE);
        if (supplied.orElse(null) instanceof TransferValue.Malformed) {
            incomplete.merge(key, 1L, Math::addExact);
            return Optional.empty();
        }
        var computed = switch (result) {
            case EvaluationResult.Known known -> known.value();
            case EvaluationResult.KnownNumber number -> number.value().asValue();
            case EvaluationResult.UndefinedByData ignored -> TransferValue.Undefined.INSTANCE;
            case EvaluationResult.BlockedByViolation ignored -> {
                incomplete.merge(key, 1L, Math::addExact);
                yield null;
            }
            case EvaluationResult.Unsupported _, EvaluationResult.KnownObjects _ -> {
                unsupported.merge(key, 1L, Math::addExact);
                yield null;
            }
            case EvaluationResult.MissingContext ignored -> {
                missingRuntime.merge(key, 1L, Math::addExact);
                yield null;
            }
        };
        if (computed == null) {
            return Optional.empty();
        }
        boolean undefined = isUndefined(computed, type);
        if (undefined && partial) {
            incomplete.merge(key, 1L, Math::addExact);
            return Optional.empty();
        }
        if (undefined && rules.required()) {
            // A missing or undefined supplied value already has its own presence finding.
            if (supplied.filter(value -> !isUndefined(value, type)).isPresent()) {
                datasetViolation(rules.requiredDeclaration().orElseThrow(), REQUIRED_VALUE_UNDEFINED, location, List.of());
            }
        } else if (supplied.filter(value -> isUndefined(value, type)
                        ? !rules.required() && !undefined
                        : ValueFamilies.match(type, value) == ValueFamilies.Match.YES
                                && (undefined || !DerivedValueResolver.matches(result, value, type))).isPresent()) {
            datasetViolation(slot.attribute(), DERIVED_VALUE_MISMATCH, location, List.of());
        }
        return undefined ? Optional.empty() : Optional.of(computed);
    }

    private static boolean isUndefined(TransferValue value, TypeDescriptor type) {
        return value == TransferValue.Undefined.INSTANCE
                || type.kind() == TypeKind.TEXT && value instanceof TransferValue.Text text && text.value().isEmpty();
    }

    Optional<TransferValue> checkDeferredDerivation(DatasetRuleContext.Occurrence occurrence,
                                                    ObjectValidationPlan.FieldRule field, EvaluationResult result,
                                                    BasketContext context, TransferValue.Structured current,
                                                    ValuePath path, EvaluationFrame frame) {
        var pending = new PendingValue(current.type(), field, 0, current.value(field.slot().symbol()), current, path, frame.parents());
        var computed = checkDerivation(pending, result, effectiveType(field.values().getFirst(), context),
                occurrence.partial(), occurrence.location(ValuePath.steps(path)));
        if (pending.value().isPresent() || computed.isEmpty()) {
            return Optional.empty();
        }
        var budget = new ObjectBudget(frame.cancellation(), 0, frame.visit());
        var stack = new ArrayDeque<Iterator<PendingValue>>();
        checkComputed(occurrence.object(), pending, computed, occurrence.partial(), context, budget)
                .ifPresent(stack::push);
        while (!stack.isEmpty()) {
            var iterator = stack.peek();
            if (iterator.hasNext()) {
                budget.consume();
                checkValue(occurrence.object(), iterator.next(), false, occurrence.partial(), context, budget)
                        .ifPresent(stack::push);
            } else {
                stack.pop();
            }
        }
        return computed;
    }

    void recordUnavailableView(ViewPlan view) {
        for (var constraint : view.constraints()) {
            countConstraint(plan.ref(view.view().id()), Optional.empty(), constraint,
                    ConstraintStatus.UNSUPPORTED_EXPRESSION);
        }
    }

    void recordViewUnique(ViewRow row, ConstraintSymbol declaration, ConstraintStatus status) {
        countConstraint(plan.ref(row.view()), Optional.empty(), declaration, status);
    }

    void recordViewConstraint(ViewRow row, ConstraintSymbol declaration, EvaluationResult result) {
        var origin = row.origins().getFirst();
        recordConstraint(origin.object(), plan.ref(row.view()), Optional.empty(), declaration, null, result,
                origin.location(List.of()));
    }

    void recordDatasetConstraint(DatasetRuleContext.Occurrence occurrence, SymbolRef owner,
                                 Optional<SymbolRef> slot, ConstraintSymbol declaration,
                                 ValuePath path, EvaluationResult result) {
        recordConstraint(occurrence.object(), owner, slot, declaration, null, result,
                occurrence.location(ValuePath.steps(path)));
    }

    private void recordConstraint(TransferObject root, SymbolRef owner, Optional<SymbolRef> slot,
                                  ConstraintSymbol declaration, ValuePath path, EvaluationResult result,
                                  DataLocation datasetLocation) {
        var status = switch (result) {
            case EvaluationResult.Known known when known.value() instanceof TransferValue.BooleanValue value -> {
                if (!value.value()) {
                    var code = declaration.definition() instanceof DomainConstraint
                            ? DOMAIN_CONSTRAINT_FALSE : MANDATORY_CONSTRAINT_FALSE;
                    var data = datasetLocation == null ? location(root, ValuePath.steps(path)) : datasetLocation;
                    constraintViolation(declaration, code, data, List.of(), known.geometryEvidence());
                }
                yield ConstraintStatus.CHECKED;
            }
            case EvaluationResult.UndefinedByData undefined -> {
                if (declaration.definition() instanceof MandatoryConstraint
                        && (declaration.languageVersion() == LanguageVersion.ILI24 || undefined.comparison())) {
                    yield ConstraintStatus.UNDEFINED_BY_DATA;
                }
                yield ConstraintStatus.UNSUPPORTED_VALUE;
            }
            case EvaluationResult.BlockedByViolation _ -> ConstraintStatus.INCOMPLETE_CONTEXT;
            case EvaluationResult.MissingContext _ -> ConstraintStatus.MISSING_RUNTIME_CONTEXT;
            case EvaluationResult.Unsupported _, EvaluationResult.Known _, EvaluationResult.KnownNumber _, EvaluationResult.KnownObjects _ -> ConstraintStatus.UNSUPPORTED_VALUE;
        };
        countConstraint(owner, slot, declaration, status);
    }

    private void countConstraint(SymbolRef owner, Optional<SymbolRef> slot, ConstraintSymbol rule, ConstraintStatus status) {
        constraints.merge(new ConstraintKey(owner, slot, plan.ref(rule.id()), status), 1L, Math::addExact);
    }

    private List<ValidationCoverage.ConstraintCount> constraintCounts() {
        return constraints.entrySet().stream().map(entry -> {
            var key = entry.getKey();
            return new ValidationCoverage.ConstraintCount(key.owner(), key.slot(), key.declaration(), key.status(),
                    entry.getValue());
        }).toList();
    }

    private void geometry(TransferObject object, PendingValue pending, TypeDescriptor type,
                          TransferValue supplied, boolean partial, boolean concrete, BasketContext context, ObjectBudget budget) {
        final CoordinateType vertices;
        final List<String> forms;
        var value = supplied instanceof TransferGeometry geometry ? geometry : null;
        if (type instanceof CoordinateType coordinate) {
            if (value != null && coordinate.multiCoordinate() != (value instanceof TransferGeometry.MultiCoordinate)) {
                violation(object, pending, pending.field().slot().attribute(), TYPE_MISMATCH,
                        List.of(coordinate.multiCoordinate() ? "MULTICOORD" : "COORD", value.getClass().getSimpleName()));
                return;
            }
            vertices = concrete ? coordinate : null;
            forms = List.of();
        } else if (type instanceof GeometryType geometry) {
            if (value != null && !GeometryRules.accepts(geometry, value, partial)) {
                violation(object, pending, pending.field().slot().attribute(), TYPE_MISMATCH,
                        List.of(geometry.geometryKind().name(), value.getClass().getSimpleName()));
                return;
            }
            vertices = geometry.vertexDomain().map(id -> effectiveCoordinate(id, context)).orElse(null);
            forms = GeometryRules.forms(plan, geometry);
        } else {
            return;
        }
        long before = violations;
        var rules = new GeometryRules(vertices, forms, budget::consume, (code, suffix, arguments) -> {
            var path = geometryPath(pending.path(), suffix);
            violation(object, path, pending.field().slot().attribute(), code, arguments);
        }, plan.bindings().geometry().isPresent());
        if (supplied instanceof InvalidGeometry damage) {
            rules.check(damage);
            count(incomplete, pending, GEOMETRY_VALUES);
            if (type instanceof GeometryType geometry) {
                count(incomplete, pending, TOPOLOGY);
                for (var part : damage.parts()) {
                    budget.consume();
                    var fragment = part.value();
                    boolean segment = !part.path().isEmpty()
                            && part.path().getLast().kind() == InvalidGeometry.Kind.SEGMENT;
                    if (fragment instanceof TransferGeometry.Surface
                            || fragment instanceof TransferGeometry.Polyline && !part.path().isEmpty()
                            && (segment || part.path().getLast().kind() == InvalidGeometry.Kind.LINE)) {
                        checkTopology(geometry, (TransferGeometry) fragment,
                                location(object, ValuePath.steps(geometryPath(pending.path(), GeometryRules.path(part.path())))),
                                pending.field().slot().attribute(),
                                new SlotKey(pending.owner(), pending.field().slot().symbol(), TOPOLOGY),
                                partial, id -> effectiveCoordinate(id, context), budget::consume, segment);
                    }
                }
            }
            return;
        }
        if (rules.check(value)) {
            count(checked, pending, GEOMETRY_VALUES);
        } else if (concrete) {
            count(vertices == null ? missingRuntime : unsupported, pending, GEOMETRY_VALUES);
        }
        if (type instanceof GeometryType geometry) {
            if (before != violations || vertices == null || !GeometryRules.standardForms(forms)) {
                count(vertices == null ? missingRuntime : unsupported, pending, TOPOLOGY);
                return;
            }
            checkTopology(geometry, value, location(object, ValuePath.steps(pending.path())),
                    pending.field().slot().attribute(), new SlotKey(pending.owner(), pending.field().slot().symbol(), TOPOLOGY),
                    partial, id -> effectiveCoordinate(id, context), budget::consume);
        }
    }

    private static ValuePath geometryPath(ValuePath path, List<DataLocation.GeometryComponent> suffix) {
        for (var step : suffix) {
            path = new ValuePath(path, step);
        }
        return path;
    }

    void geometryFinding(AttributeSymbol attribute, GeometryEngine.Finding finding) {
        if (!retainExample()) {
            return;
        }
        var evidence = finding.geometryEvidence();
        var data = evidence.map(GeometryEvidence::location).orElseGet(finding::diagnosticLocation);
        examples.add(new ValidationDiagnostic(finding.code(), Severity.ERROR, data,
                ruleLocation(plan.ref(attribute.id()), attribute.origin()), List.of(finding.detail()),
                finding.relatedData(), evidence));
    }

    private void checkTopology(GeometryType type, TransferGeometry value, DataLocation location, AttributeSymbol attribute,
                               SlotKey key, boolean partial, java.util.function.Function<SymbolId, CoordinateType> coordinates,
                               Runnable visit) {
        checkTopology(type, value, location, attribute, key, partial, coordinates, visit, false);
    }

    private void checkTopology(GeometryType type, TransferGeometry value, DataLocation location, AttributeSymbol attribute,
                               SlotKey key, boolean partial, java.util.function.Function<SymbolId, CoordinateType> coordinates,
                               Runnable visit, boolean independentSegment) {
        var engine = plan.bindings().geometry();
        if (engine.isEmpty() || !GeometryRules.standardForms(GeometryRules.forms(plan, type))) {
            unsupported.merge(key, 1L, Math::addExact);
            return;
        }
        var input = GeometryParameters.input(value, type, location, attribute.languageVersion(), coordinates, partial);
        var control = new GeometryEngine.Control(visit, finding -> geometryFinding(attribute, independentSegment
                ? new GeometryEngine.Finding(finding.location(), List.of(), finding.code(), finding.detail(),
                        finding.relatedLocations(), finding.witness()) : finding));
        switch (engine.orElseThrow().checkValue(input, control)) {
            case VALID, INVALID -> checked.merge(key, 1L, Math::addExact);
            case MISSING_PARAMETERS -> (partial ? incomplete : missingRuntime).merge(key, 1L, Math::addExact);
            case UNSUPPORTED, NUMERICALLY_UNDETERMINED -> unsupported.merge(key, 1L, Math::addExact);
        }
    }

    private CoordinateType effectiveCoordinate(SymbolId id, BasketContext context) {
        return GeometryParameters.coordinate(plan, context, id);
    }

    private void checkBasketIdentity() {
        var event = basket.start();
        var data = new DataLocation(source, event.id(), Optional.empty(), Optional.empty(), Optional.empty(), List.of());
        var checkedDomains = new HashSet<SymbolId>();
        var bid = event.id().origin() == IdOrigin.SOURCE ? Optional.of(event.id().value()) : Optional.<String>empty();
        for (var topic : basket.topics()) {
            for (var rule : topic.oidRules()) {
                if (rule.basket() && rule.domain().filter(checkedDomains::add).isPresent()) {
                    identity(rule, topic.symbol(), event.stableOid(), bid, requiresStableOid(topic.model()), data);
                }
            }
        }
    }

    private void checkObjectIdentity(TransferObject object, ObjectValidationPlan objectPlan) {
        var descriptor = objectPlan.descriptor();
        var rule = descriptor.oidRules().stream().filter(candidate -> !candidate.basket()).findFirst();
        if (rule.isEmpty() && descriptor.kind() == SymbolKind.CLASS) {
            rule = descriptor.topic().flatMap(plan.transferPlan()::topic)
                    .flatMap(topic -> topic.oidRules().stream().filter(candidate -> !candidate.basket()).findFirst());
        }
        var id = object.identity();
        if (rule.isPresent() && rule.orElseThrow().domain().isPresent()) {
            var data = location(object, List.of());
            boolean stableRequired = requiresStableOid(descriptor.model());
            var tid = id.tid().filter(value -> value.origin() == IdOrigin.SOURCE).map(TransferId::value);
            identity(rule.orElseThrow(), object.type(), id.oid().map(oid -> oid.value()), tid, stableRequired, data);
            if (id.tid().isEmpty() && (id.oid().isPresent() || !stableRequired)) {
                diagnostic(REQUIRED_TID_MISSING, data, ruleLocation(object.type(), rule.orElseThrow().origin()), List.of());
            }
        } else if (rule.isEmpty() && descriptor.modifiers().contains(Modifier.OID) && id.tid().isEmpty()) {
            var declaration = plan.symbol(object.type().symbol()).orElseThrow();
            diagnostic(REQUIRED_TID_MISSING, location(object, List.of()),
                    ruleLocation(object.type(), declaration.origin()), List.of());
        }
    }

    private boolean requiresStableOid(SymbolRef model) {
        return basket.start().kind() != TransferEvent.BasketKind.FULL
                || plan.transferPlan().model(model).orElseThrow().languageVersion()
                        != LanguageVersion.ILI23;
    }

    private void identity(OidRule rule, SymbolRef owner, Optional<String> stableOid,
                          Optional<String> transferId, boolean stableRequired, DataLocation data) {
        var domain = plan.ref(rule.domain().orElseThrow());
        var type = plan.domainType(domain.symbol()).orElse(null);
        boolean local = stableOid.isEmpty() && !stableRequired;
        if (local && (transferId.isEmpty() || !(type instanceof OidType oid && oid.oidKind() == OidKind.UUID))) {
            return;
        }
        // A source ID can obey the model's UUID domain even when scoped to one transfer.
        var value = local ? transferId : stableOid;
        var key = new SlotKey(owner, domain, IDENTITY);
        var location = ruleLocation(domain, rule.origin());
        if (value.isEmpty()) {
            checked.merge(key, 1L, Math::addExact);
            diagnostic(REQUIRED_OID_MISSING, data, location, List.of());
        } else if (type instanceof OidType oid
                && OidRules.check(plan, oid, value.orElseThrow(), local,
                    (code, arguments) -> diagnostic(code, data, location, arguments))) {
            checked.merge(key, 1L, Math::addExact);
        } else {
            unsupported.merge(key, 1L, Math::addExact);
        }
    }

    private void cardinality(TransferObject object, PendingValue pending, CollectionType collection, int size) {
        count(checked, pending, CARDINALITY);
        var bound = collection.cardinality();
        var actual = BigInteger.valueOf(size);
        if (actual.compareTo(bound.lower()) < 0
                || (bound.upper() instanceof CardinalityUpper.Finite upper && actual.compareTo(upper.value()) > 0)) {
            violation(object, pending, pending.field().slot().attribute(), CARDINALITY_VIOLATION,
                    List.of(Integer.toString(size), bound.lower().toString(),
                            bound.upper() instanceof CardinalityUpper.Finite upper ? upper.value().toString() : "*"));
        }
    }

    private static void count(Map<SlotKey, Long> counts, PendingValue pending, ValidationCoverage.RuleFamily family) {
        counts.merge(new SlotKey(pending.owner(), pending.field().slot().symbol(), family), 1L, Math::addExact);
    }

    private long checkValueBudget(TransferObject object, CancellationToken cancellation, boolean reportMalformed) {
        var stack = new ArrayDeque<Iterator<? extends TransferValue>>();
        stack.push(object.data().values().values().iterator());
        long visited = 0;
        boolean malformed = false;
        while (!stack.isEmpty()) {
            cancellation.throwIfCancellationRequested();
            var current = stack.peek();
            if (!current.hasNext()) {
                stack.pop();
                continue;
            }
            visited = visit(visited);
            var value = current.next();
            if (reportMalformed && !malformed) {
                malformed = hasMalformedValue(value);
            }
            var children = valueChildren(value, cancellation);
            if (children != null && (!(value instanceof TransferGeometry) || children.hasNext())) {
                if (stack.size() > options.maxNestedDepth()) {
                    throw new ValidationLimitException("Maximum value depth exceeded");
                }
                stack.push(children);
            }
        }
        if (malformed) {
            reportMalformedValues(object, source, Optional.empty(), cancellation);
        }
        return visited;
    }

    static boolean hasMalformedValue(TransferValue value) {
        return value instanceof TransferValue.Malformed
                || value instanceof TransferValue.Reference ref && ref.invalidOrderPosition().isPresent();
    }

    /** Visits occurrences after the same children have passed the object budgets. */
    void reportMalformedValues(TransferObject object, Optional<SourceId> inputSource, Optional<InputId> input,
                               CancellationToken cancellation) {
        var stack = new ArrayDeque<Iterator<LocatedValue>>();
        stack.push(List.of(new LocatedValue(object.data(), null)).iterator());
        while (!stack.isEmpty()) {
            cancellation.throwIfCancellationRequested();
            var iterator = stack.peek();
            if (!iterator.hasNext()) {
                stack.pop();
                continue;
            }
            var found = iterator.next();
            var path = found.path();
            switch (found.value()) {
                case TransferValue.Invalid invalid ->
                        reportMalformedValue(object, inputSource, input, path, null, invalid);
                case TransferValue.InvalidReference ref -> ref.components().forEach((component, invalid) ->
                        reportMalformedValue(object, inputSource, input, path, component, invalid));
                case TransferValue.Reference ref -> ref.invalidOrderPosition().ifPresent(invalid ->
                        reportMalformedValue(object, inputSource, input, path, "orderPosition", invalid));
                case InvalidGeometry damage -> stack.push(damage.parts().stream().map(part ->
                        new LocatedValue(part.value(), geometryPath(path, GeometryRules.path(part.path())))).iterator());
                case TransferValue.Structured structure -> stack.push(structure.values().entrySet().stream()
                        .map(entry -> new LocatedValue(entry.getValue(),
                                new ValuePath(path, new DataLocation.Slot(entry.getKey())))).iterator());
                case TransferValue.Repeated repeated -> stack.push(java.util.stream.IntStream.range(0, repeated.values().size())
                        .mapToObj(index -> new LocatedValue(repeated.values().get(index),
                                new ValuePath(path, new DataLocation.Index(index + 1)))).iterator());
                case TransferGeometry geometry -> stack.push(GeometryRules.lineAttributes(geometry, path,
                                cancellation::throwIfCancellationRequested)
                        .map(attributes -> new LocatedValue(attributes.value(), attributes.path())).iterator());
                default -> { }
            }
        }
    }

    private void reportMalformedValue(TransferObject object, Optional<SourceId> inputSource, Optional<InputId> input,
                                      ValuePath path, String component, TransferValue.Invalid invalid) {
        if (!retainExample()) {
            return;
        }
        var identity = object.identity();
        var data = new DataLocation(identity.source().or(() -> inputSource), Optional.of(identity.currentBasket()),
                identity.tid(), identity.oid(), Optional.of(object.type()), ValuePath.steps(path),
                Optional.of(new DataLocation.WireLocation(input, invalid.line(), invalid.column(),
                        Optional.ofNullable(component))));
        SymbolRef declaration = object.type();
        for (var at = path; at != null; at = at.parent()) {
            if (at.step() instanceof DataLocation.Slot slot) {
                declaration = slot.symbol();
                break;
            }
        }
        var symbol = plan.symbol(declaration.symbol()).orElseThrow();
        var lexeme = invalid.lexeme();
        if (lexeme.length() > 120) {
            lexeme = lexeme.substring(0, 120) + "…";
        }
        examples.add(new ValidationDiagnostic(MALFORMED_TRANSFER_VALUE, Severity.ERROR, data,
                ruleLocation(declaration, symbol.origin()), List.of(invalid.reason(), lexeme)));
    }

    private record LocatedValue(TransferValue value, ValuePath path) { }

    static Iterator<? extends TransferValue> valueChildren(TransferValue value, CancellationToken cancellation) {
        return switch (value) {
            case TransferValue.Structured structure -> structure.values().values().iterator();
            case TransferValue.Repeated repeated -> repeated.values().iterator();
            case TransferValue.InvalidReference ref -> ref.components().values().iterator();
            case TransferValue.Reference ref when ref.invalidOrderPosition().isPresent() ->
                    ref.invalidOrderPosition().stream().iterator();
            case InvalidGeometry damage -> damage.parts().stream().map(InvalidGeometry.Part::value).iterator();
            case TransferGeometry geometry -> GeometryRules.lineAttributes(geometry, null,
                            cancellation::throwIfCancellationRequested)
                    .map(GeometryRules.LineAttributes::value).iterator();
            default -> null;
        };
    }

    private long visit(long visited) {
        if (visited == options.maxValuesPerObject()) {
            throw new ValidationLimitException("Maximum inspected values per object exceeded");
        }
        return visited + 1;
    }

    private void violation(TransferObject object, PendingValue pending, Symbol declaration,
                           ValidationCode code, List<String> arguments) {
        violation(object, pending.path(), declaration, code, arguments);
    }

    private void violation(TransferObject object, ValuePath at, Symbol declaration,
                           ValidationCode code, List<String> arguments) {
        if (!retainExample()) {
            return;
        }
        examples.add(new ValidationDiagnostic(code, Severity.ERROR, location(object, ValuePath.steps(at)),
                ruleLocation(plan.ref(declaration.id()), declaration.origin()), arguments));
    }

    private void diagnostic(ValidationCode code, DataLocation data, RuleLocation rule, List<String> arguments) {
        diagnostic(code, data, rule, arguments, Optional.empty());
    }

    private void diagnostic(ValidationCode code, DataLocation data, RuleLocation rule, List<String> arguments,
                            Optional<DataLocation> related) {
        diagnostic(code, data, rule, arguments, related, Optional.empty());
    }

    private void diagnostic(ValidationCode code, DataLocation data, RuleLocation rule, List<String> arguments,
                            Optional<DataLocation> related, Optional<GeometryEvidence> geometryEvidence) {
        if (retainExample()) {
            examples.add(new ValidationDiagnostic(code, Severity.ERROR, data, rule, arguments, related,
                    geometryEvidence));
        }
    }

    private boolean retainExample() {
        violations = Math.incrementExact(violations);
        return examples.size() < options.maxDiagnosticExamples();
    }

    private DataLocation location(TransferObject object, List<DataLocation.Step> path) {
        var identity = object.identity();
        return new DataLocation(identity.source().or(() -> source), identity.currentBasket(),
                identity.tid(), identity.oid(), Optional.of(object.type()), path);
    }

    private static RuleLocation ruleLocation(SymbolRef declaration, Origin origin) {
        Optional<SourceRange> range = switch (origin) {
            case Origin.DeclaredOrigin declared -> Optional.of(declared.range());
            case Origin.OverlayOrigin overlay -> overlay.range();
            case Origin.SyntheticOrigin synthetic -> synthetic.range();
            case Origin.DerivedOrigin _, Origin.PredefinedOrigin _ -> Optional.empty();
        };
        return new RuleLocation(declaration, range);
    }

    private static List<ValidationCoverage.RuleCount> counts(Map<SlotKey, Long> counts) {
        return counts.entrySet().stream().map(entry -> new ValidationCoverage.RuleCount(
                entry.getKey().objectType(), entry.getKey().slot(), entry.getKey().family(), entry.getValue())).toList();
    }

    private void require(State expected) {
        if (state != expected) {
            throw new ValidationStreamException("Expected " + expected + " but session is " + state);
        }
    }

    private void requireActive() {
        if (state == State.FINISHED || state == State.FAILED || state == State.CLOSED) {
            throw new ValidationStreamException("Session is " + state);
        }
    }

    private void clear() {
        clearContext();
        examples.clear();
    }

    private void clearContext() {
        basket = null;
        source = Optional.empty();
        checked.clear();
        incomplete.clear();
        missingRuntime.clear();
        unsupported.clear();
        constraints.clear();
        uncheckedDerivedLineRules.clear();
    }

    private record SlotKey(SymbolRef objectType, SymbolRef slot, ValidationCoverage.RuleFamily family) { }

    private record ConstraintKey(SymbolRef owner, Optional<SymbolRef> slot, SymbolRef declaration,
                                 ConstraintStatus status) { }

    private static String indices(ValuePath path) {
        var positions = new ArrayList<String>();
        for (var step = path; step != null; step = step.parent()) {
            if (step.step() instanceof DataLocation.Index index) {
                positions.add(Integer.toString(index.position()));
            }
        }
        return String.join("/", positions.reversed());
    }

    record ValuePath(ValuePath parent, DataLocation.Step step) {
        static List<DataLocation.Step> steps(ValuePath at) {
            var steps = new ArrayList<DataLocation.Step>();
            for (var path = at; path != null; path = path.parent()) {
                steps.add(path.step());
            }
            return steps.reversed();
        }
    }

    private record PendingValue(SymbolRef owner, ObjectValidationPlan.FieldRule field, int depth,
                                Optional<TransferValue> value, TransferValue.Structured container, ValuePath path,
                                List<TransferValue.Structured> ancestors) {
        PendingValue withValue(Optional<TransferValue> replacement) {
            return new PendingValue(owner, field, depth, replacement, container, path, ancestors);
        }
    }

    private final class ObjectBudget {
        private final CancellationToken cancellation;
        private long visited;
        private final Runnable datasetVisit;

        private ObjectBudget(CancellationToken cancellation, long visited) {
            this(cancellation, visited, null);
        }

        private ObjectBudget(CancellationToken cancellation, long visited, Runnable datasetVisit) {
            this.cancellation = cancellation;
            this.visited = visited;
            this.datasetVisit = datasetVisit;
        }

        boolean isDeferredDerivation() {
            return datasetVisit != null;
        }

        void consume() {
            cancellation.throwIfCancellationRequested();
            visited = visit(visited);
            if (datasetVisit != null) {
                datasetVisit.run();
            }
        }
    }

    record BasketContext(TransferEvent.StartBasket start, List<TopicDescriptor> topics,
                                 Map<SymbolId, SymbolId> domains, Set<SymbolId> topicScope) {
        static BasketContext of(TransferEvent.StartBasket event, ValidationPlan plan) {
            var topic = topic(plan, event.topic());
            var topics = new ArrayList<TopicDescriptor>();
            topics.add(topic);
            for (var ref : event.additionalTopics()) {
                topics.add(topic(plan, ref));
            }
            Map<SymbolId, SymbolId> supplied = new LinkedHashMap<>();
            for (var binding : event.domainBindings()) {
                if (!plan.snapshotId().equals(binding.generic().snapshot())
                        || !plan.snapshotId().equals(binding.concrete().snapshot())
                        || supplied.putIfAbsent(binding.generic().symbol(), binding.concrete().symbol()) != null) {
                    throw new ValidationStreamException("Invalid basket domain binding");
                }
            }
            Map<SymbolId, SymbolId> selected = new LinkedHashMap<>();
            for (var active : topics) {
                for (var binding : active.genericBindings()) {
                    var generic = binding.genericDomain();
                    var concrete = switch (binding.state()) {
                        case CONCRETE -> supplied.getOrDefault(generic, binding.alternatives().getFirst());
                        case DEFERRED -> supplied.get(generic);
                        case ABSTRACT -> null;
                    };
                    if (concrete != null) {
                        if (!binding.alternatives().contains(concrete)) {
                            throw new ValidationStreamException("Basket domain binding is outside the topic alternatives");
                        }
                        var previous = selected.putIfAbsent(generic, concrete);
                        if (previous != null && !previous.equals(concrete)) {
                            throw new ValidationStreamException("Basket topics disagree on a generic domain");
                        }
                    }
                }
            }
            if (!selected.keySet().containsAll(supplied.keySet())) {
                throw new ValidationStreamException("Unexpected basket domain binding");
            }
            var topicScope = new HashSet<SymbolId>();
            for (var active : topics) {
                var ancestor = active;
                while (topicScope.add(ancestor.symbol().symbol()) && ancestor.baseTopic().isPresent()) {
                    ancestor = topic(plan, ancestor.baseTopic().orElseThrow());
                }
            }
            return new BasketContext(event, List.copyOf(topics), Map.copyOf(selected), Set.copyOf(topicScope));
        }

        private static TopicDescriptor topic(ValidationPlan plan, SymbolRef ref) {
            if (!plan.snapshotId().equals(ref.snapshot())) {
                throw new ValidationStreamException("Basket topic belongs to another snapshot");
            }
            return plan.transferPlan().topic(ref)
                    .orElseThrow(() -> new ValidationStreamException("Basket topic does not belong to the plan"));
        }
    }
}
