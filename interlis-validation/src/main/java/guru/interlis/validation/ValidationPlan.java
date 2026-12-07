package guru.interlis.validation;

import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.DomainSymbol;
import guru.interlis.model.DomainReferenceType;
import guru.interlis.model.DomainConstraint;
import guru.interlis.model.EnumerationType;
import guru.interlis.model.MandatoryConstraint;
import guru.interlis.model.ModelSymbol;
import guru.interlis.model.ExpressionId;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.SchemaFingerprint;
import guru.interlis.model.SemanticGraph;
import guru.interlis.model.StructureValueType;
import guru.interlis.model.SymbolKind;
import guru.interlis.model.Modifier;
import guru.interlis.model.Symbol;
import guru.interlis.model.SymbolId;
import guru.interlis.model.TypeDescriptor;
import guru.interlis.model.TypeId;
import guru.interlis.model.TypeRef;
import guru.interlis.model.query.TypeRelations;
import guru.interlis.model.SnapshotId;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferPlan;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Immutable and shareable rules for one checked schema revision. */
public final class ValidationPlan {
    private static final SymbolRef[] NO_STORED_SYMBOLS = {};

    private final TransferPlan transferPlan;
    private final SubjectSelection subjects;
    private final SemanticGraph graph;
    private final TypeRelations typeRelations;
    private final Map<SymbolRef, ObjectValidationPlan> objects;
    private final Map<ExpressionId, Optional<ExpressionProgram>> expressions;
    private final boolean relationPaths;
    private final Set<ExpressionId> deferredExpressions;
    private final Set<SymbolId> deferredAttributes;
    private final Set<SymbolRef> objectsWithDeferredChecks;
    private final Map<SymbolId, ViewPlan> views;
    private final List<UncheckedRuleInfo> uncheckedRules;
    private final ValidationProfile profile;
    private final RuntimeBindings bindings;
    private final List<DatasetRulePlan> datasetRules;
    private final List<SymbolRef> rootModels;
    private final Map<SymbolId, SymbolId> originals;
    private final Map<TypeId, TypeId> originalEnumerations;
    private final DatasetRetention retention;
    private final Map<SymbolId, Integer> storedSymbolIds;
    private final SymbolRef[] storedSymbols;

    ValidationPlan(TransferPlan transferPlan, SemanticGraph graph, Map<SymbolRef, ObjectValidationPlan> objects,
                   List<UncheckedRuleInfo> uncheckedRules, Map<ExpressionId, Optional<ExpressionProgram>> expressions,
                   ValidationProfile profile, List<DatasetRulePlan> datasetRules, List<SymbolRef> rootModels,
                   RuntimeBindings bindings, Map<SymbolId, ViewPlan> views) {
        this.transferPlan = transferPlan;
        this.graph = graph;
        this.views = views;
        this.typeRelations = new TypeRelations(graph);
        this.objects = Map.copyOf(objects);
        this.uncheckedRules = List.copyOf(uncheckedRules);
        this.expressions = Map.copyOf(expressions);
        this.relationPaths = this.expressions.values().stream().flatMap(Optional::stream)
                .anyMatch(program -> program.requirements().relationPathRequired());
        var deferred = new java.util.HashSet<ExpressionId>();
        var attributes = new java.util.HashSet<SymbolId>();
        if (profile == ValidationProfile.DATASET) {
            this.expressions.values().stream().flatMap(Optional::stream)
                    .filter(program -> requiresDataset(program, new java.util.HashSet<>()))
                    .forEach(program -> deferred.add(program.root()));
            var symbols = new ArrayList<>(graph.symbols());
            // Retain the old relation-key order of length followed by UTF-16 code units.
            symbols.sort(Comparator.comparingInt((Symbol symbol) -> symbol.id().value().length())
                    .thenComparing(symbol -> symbol.id().value()));
            var ids = new HashMap<SymbolId, Integer>();
            var snapshot = snapshotId();
            this.storedSymbols = new SymbolRef[symbols.size()];
            int ordinal = 0;
            for (var symbol : symbols) {
                var id = symbol.id();
                ids.put(id, ordinal);
                storedSymbols[ordinal] = new SymbolRef(snapshot, id);
                ordinal++;
                if (symbol instanceof AttributeSymbol && attributeDependsOnDataset(id, new java.util.HashSet<>())) {
                    attributes.add(id);
                }
            }
            this.storedSymbolIds = Map.copyOf(ids);
        } else {
            this.storedSymbolIds = Map.of();
            this.storedSymbols = NO_STORED_SYMBOLS;
        }
        this.deferredExpressions = Set.copyOf(deferred);
        this.deferredAttributes = Set.copyOf(attributes);
        this.objectsWithDeferredChecks = deferred.isEmpty() ? Set.of() : this.objects.entrySet().stream()
                .filter(entry -> hasDeferredChecks(entry.getValue())).map(Map.Entry::getKey)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        this.profile = profile;
        this.bindings = bindings;
        this.datasetRules = List.copyOf(datasetRules);
        this.rootModels = List.copyOf(rootModels);
        this.subjects = new SubjectSelection(this);
        var translatedSymbols = new HashMap<SymbolId, SymbolId>();
        for (var ref : transferPlan.models()) {
            var model = (ModelSymbol) graph.symbol(ref.symbol().symbol()).orElseThrow();
            model.translation().ifPresent(translation -> translation.correspondences().forEach(link ->
                    translatedSymbols.put(link.translated(), link.original())));
        }
        this.originals = Map.copyOf(translatedSymbols);
        var translatedTypes = new HashMap<TypeId, TypeId>();
        for (var entry : originals.entrySet()) {
            var translated = enumType(entry.getKey());
            var original = enumType(entry.getValue());
            if (translated.isPresent() && original.isPresent()
                    && !translated.orElseThrow().id().equals(original.orElseThrow().id())) {
                translatedTypes.put(translated.orElseThrow().id(), original.orElseThrow().id());
            }
        }
        this.originalEnumerations = Map.copyOf(translatedTypes);
        this.retention = DatasetRetention.compile(this);
    }

    /**
     * Returns whether the non-null basket belongs to the selected primary topics.
     * The basket's topic references must belong to this plan's schema snapshot.
     */
    public boolean selectsPrimaryBasket(TransferEvent.StartBasket basket) {
        return subjects.selects(InputRole.PRIMARY, basket);
    }

    /**
     * Returns whether the non-null model belongs to the primary roots or
     * contributes a topic extending a selected topic. The reference must
     * belong to this plan's schema snapshot.
     */
    public boolean selectsPrimaryModel(SymbolRef model) {
        return transferPlan.model(model).filter(descriptor -> rootModels.contains(model)
                || descriptor.topics().stream().anyMatch(subjects::selectsTopic)).isPresent();
    }

    SubjectSelection subjects() {
        return subjects;
    }

    /** Identifies the snapshot that owns all plan references. */
    public SnapshotId snapshotId() {
        return transferPlan.snapshotId();
    }

    /** Identifies the checked schema used to build the plan. */
    public SchemaFingerprint schemaFingerprint() {
        return transferPlan.schemaFingerprint();
    }

    /** Immutable list in object, effective slot and constraint declaration order. */
    public List<UncheckedRuleInfo> uncheckedRules() {
        return uncheckedRules;
    }

    /** Returns the execution profile of this immutable plan. */
    public ValidationProfile profile() {
        return profile;
    }

    /** Dataset declarations pending evaluation, in plan order. Local plans return an empty list. */
    public List<RuleKey> deferredRules() {
        return datasetRules.stream().map(DatasetRulePlan::key).toList();
    }

    Optional<guru.interlis.model.PathExpression> boundPath(ExpressionId id) {
        return graph.expression(id).filter(guru.interlis.model.PathExpression.class::isInstance)
                .map(guru.interlis.model.PathExpression.class::cast);
    }

    Map<SymbolId, ViewPlan> views() {
        return views;
    }

    RuntimeBindings bindings() {
        return bindings;
    }

    List<DatasetRulePlan> datasetRules() {
        return datasetRules;
    }

    List<SymbolRef> rootModels() {
        return rootModels;
    }

    SymbolRef ref(SymbolId id) {
        return new SymbolRef(snapshotId(), id);
    }

    /**
     * Returns this dataset plan's store ordinal for the exact declaration.
     * @throws IllegalArgumentException for a foreign snapshot or absent declaration
     */
    int storedSymbolId(SymbolRef ref) {
        if (!snapshotId().equals(ref.snapshot())) {
            throw new IllegalArgumentException("Stored symbol belongs to another snapshot");
        }
        return storedSymbolId(ref.symbol());
    }

    /** Returns the store ordinal of an exact declaration already bound to this plan. */
    int storedSymbolId(SymbolId symbol) {
        var id = storedSymbolIds.get(symbol);
        if (id == null) {
            throw new IllegalArgumentException("Stored symbol is outside the dataset plan");
        }
        return id;
    }

    /**
     * Returns the immutable handle shared by all decodes of this plan-local ordinal.
     * @throws IOException if the stored ordinal is outside this dataset plan's index
     */
    SymbolRef storedSymbol(int id) throws IOException {
        if (id < 0 || id >= storedSymbols.length) {
            throw new IOException("Invalid stored symbol id: " + id);
        }
        return storedSymbols[id];
    }

    SymbolId canonical(SymbolId id) {
        while (originals.containsKey(id) && !originals.get(id).equals(id)) {
            id = originals.get(id);
        }
        return id;
    }

    EnumerationType canonicalEnumeration(EnumerationType type) {
        var current = type;
        while (originalEnumerations.containsKey(current.id())) {
            current = (EnumerationType) effectiveType(originalEnumerations.get(current.id())).orElseThrow();
        }
        return current;
    }

    private Optional<EnumerationType> enumType(SymbolId symbol) {
        return valueType(symbol).filter(EnumerationType.class::isInstance).map(EnumerationType.class::cast);
    }

    Optional<TypeDescriptor> valueType(SymbolId symbol) {
        return graph.symbol(symbol).flatMap(value -> switch (value) {
            case DomainSymbol domain -> effectiveType(domain.typeId());
            case AttributeSymbol attribute -> effectiveType(attribute.declaredType());
            default -> Optional.empty();
        });
    }

    ObjectValidationPlan.FieldRule field(ObjectValidationPlan type, SymbolId declaration) {
        var field = type.field(declaration);
        if (field != null || originals.isEmpty()) {
            return field;
        }
        var canonical = canonical(declaration);
        return type.fields().stream().filter(candidate -> canonical(candidate.slot().symbol().symbol()).equals(canonical))
                .findFirst().orElse(null);
    }

    AttributeSymbol effectiveAttribute(SymbolId owner, SymbolId target) {
        for (var member : graph.effectiveMembers(owner)) {
            var candidate = graph.symbol(member.declaredSymbol()).orElseThrow();
            if (!(candidate instanceof AttributeSymbol attribute)) {
                continue;
            }
            for (var current = Optional.of(attribute); current.isPresent();) {
                var declaration = current.orElseThrow();
                if (canonical(declaration.id()).equals(canonical(target))) {
                    return attribute;
                }
                current = declaration.overrides().flatMap(graph::symbol).filter(AttributeSymbol.class::isInstance)
                        .map(AttributeSymbol.class::cast);
            }
        }
        return null;
    }

    Optional<Symbol> symbol(SymbolId id) {
        return graph.symbol(id);
    }

    Optional<TypeDescriptor> domainType(SymbolId id) {
        return graph.symbol(id).filter(DomainSymbol.class::isInstance).map(DomainSymbol.class::cast)
                .flatMap(domain -> effectiveType(domain.typeId()));
    }

    Optional<TypeDescriptor> coordinateDomainType(SymbolId id, Map<SymbolId, SymbolId> selections) {
        while (graph.symbol(id).orElse(null) instanceof DomainSymbol domain) {
            if (domain.generic()) {
                return Optional.ofNullable(selections.get(id)).flatMap(this::domainType);
            }
            // The compiled schema has an acyclic domain alias chain.
            if (!(graph.type(domain.typeId()).orElse(null) instanceof DomainReferenceType alias)) {
                return graph.type(domain.typeId());
            }
            id = alias.targetDomain();
        }
        return Optional.empty();
    }

    boolean assignable(StructureValueType type, ObjectValidationPlan child) {
        return assignable(type.targetRoots(), child);
    }

    boolean assignable(List<SymbolId> roots, ObjectValidationPlan child) {
        var descriptor = child.descriptor();
        if (descriptor.kind() != SymbolKind.STRUCTURE || descriptor.modifiers().contains(Modifier.ABSTRACT)) {
            return false;
        }
        return ModelValueRules.specializes(this, descriptor, roots);
    }

    Optional<TypeDescriptor> effectiveType(TypeId id) {
        return typeRelations.resolveAliases(new TypeRef(snapshotId(), id)).known()
                .flatMap(resolved -> graph.type(resolved.effectiveType()));
    }

    QualifiedName qualifiedName(SymbolId id) {
        var parts = new java.util.ArrayDeque<String>();
        var current = graph.symbol(id);
        while (current.isPresent()) {
            var declaration = current.orElseThrow();
            parts.addFirst(declaration.name().value());
            current = declaration.owner().flatMap(graph::symbol);
        }
        return new QualifiedName(List.copyOf(parts));
    }

    List<SymbolId> symbols(QualifiedName name) {
        return graph.qualifiedNames().getOrDefault(name, List.of());
    }

    TypeRelations typeRelations() {
        return typeRelations;
    }

    TransferPlan transferPlan() {
        return transferPlan;
    }

    boolean hasRelationPaths() {
        return relationPaths;
    }

    boolean hasDeferredPaths() {
        return !deferredExpressions.isEmpty();
    }

    boolean objectMayHaveDeferredChecks(SymbolRef type) {
        return objectsWithDeferredChecks.contains(type);
    }

    private boolean hasDeferredChecks(ObjectValidationPlan object) {
        if (object.constraints().stream().anyMatch(declaration ->
                declaration.definition() instanceof MandatoryConstraint constraint
                        && deferredExpressions.contains(constraint.condition()))) {
            return true;
        }
        // A derivation can supply a structure absent from the transfer. Generic domains
        // can contribute rules selected by the basket. Leave both to the deferred pass.
        return object.fields().stream().anyMatch(field -> field.derived() || field.values().stream().anyMatch(value ->
                value.genericDomain().isPresent() || value.constraints().stream().anyMatch(declaration ->
                        declaration.definition() instanceof DomainConstraint constraint
                                && deferredExpressions.contains(constraint.condition()))));
    }

    boolean hasPopulationExpressions() {
        return expressions.values().stream().flatMap(Optional::stream)
                .anyMatch(program -> program.requirements().populationRequired());
    }

    DatasetRetention retention() {
        return retention;
    }

    boolean requiresDataset(ExpressionProgram program) {
        return deferredExpressions.contains(program.root());
    }

    private boolean requiresDataset(ExpressionProgram program, java.util.Set<ExpressionId> seen) {
        if (!seen.add(program.root())) {
            return false;
        }
        if (program.requirements().datasetPathRequired()) {
            return true;
        }
        return program.nodes().values().stream().filter(guru.interlis.model.PathExpression.class::isInstance)
                .map(guru.interlis.model.PathExpression.class::cast)
                .flatMap(path -> path.path().steps().stream()).filter(guru.interlis.model.PathStep.AttributeStep.class::isInstance)
                .map(guru.interlis.model.PathStep.AttributeStep.class::cast)
                .anyMatch(step -> attributeDependsOnDataset(step.target(), seen));
    }

    boolean derivedNeedsDataset(SymbolId attribute) {
        return deferredAttributes.contains(attribute);
    }

    private boolean attributeDependsOnDataset(SymbolId target, java.util.Set<ExpressionId> seen) {
        var declaration = graph.symbol(target).orElse(null);
        while (declaration instanceof AttributeSymbol attribute) {
            if (attribute.derivations().stream().flatMap(id -> datasetExpression(id).stream())
                    .anyMatch(program -> requiresDataset(program, seen))) {
                return true;
            }
            declaration = attribute.overrides().flatMap(graph::symbol).orElse(null);
        }
        return false;
    }

    Optional<guru.interlis.model.TypedExpression> expressionNode(ExpressionId id) {
        return graph.expression(id);
    }

    ExpressionProgram expression(ExpressionId root) {
        return datasetExpression(root).orElseThrow();
    }

    Optional<ExpressionProgram> datasetExpression(ExpressionId root) {
        return expressions.getOrDefault(root, Optional.empty());
    }

    ObjectValidationPlan object(SymbolRef type) {
        return objects.get(type);
    }
}
