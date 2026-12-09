package guru.interlis.compiler.internal;

import guru.interlis.model.*;
import java.util.*;
import java.util.function.Function;

/** One geometry's substitution of INTERLIS.LineCoord. Canonical declarations and
 * foreign targets remain unchanged; only dependent structures/domains are copied.
 * State belongs to one ViewBuilder run, never to a published graph or global cache. */
final class SegmentContextualizer {
    private final SemanticGraphRead.Symbols state;
    private final SemanticWork work;
    private final IndexedDeclarations index;
    private final InheritanceBindings inheritance;
    private final TypeBindings typeBindings;
    private final ExpressionBindings expressionBindings;
    private final LineForms lineForms;
    private final Function<DeclInfo, Symbol> ensureSymbol;
    private final ViewBuilder views;
    private final DeclInfo owner;
    private final String prefix;
    private final SymbolId placeholder;
    private final TypeId placeholderType;
    private final Map<SymbolId, Set<SymbolId>> dependencies = new LinkedHashMap<>();
    private final Map<SymbolId, SymbolId> symbols = new LinkedHashMap<>();
    private final Map<TypeId, TypeId> types = new HashMap<>();
    private final Map<ExpressionId, ExpressionId> expressions = new HashMap<>();

    SegmentContextualizer(SemanticGraphRead.Symbols state, SemanticWork work, IndexedDeclarations index,
                          ViewBuilder views, DeclInfo owner, GeometryType geometry,
                          InheritanceBindings inheritance, TypeBindings typeBindings,
                          ExpressionBindings expressionBindings, LineForms lineForms,
                          Function<DeclInfo, Symbol> ensureSymbol) {
        this.state = state;
        this.work = work;
        this.index = index;
        this.views = views;
        this.owner = owner;
        this.inheritance = inheritance;
        this.typeBindings = typeBindings;
        this.expressionBindings = expressionBindings;
        this.lineForms = lineForms;
        this.ensureSymbol = ensureSymbol;
        prefix = owner.id().value() + ":inspection:" + geometry.id().value() + ":context:";
        placeholder = lineForms.predefined(owner, "INTERLIS.LineCoord", Set.of(SymbolKind.DOMAIN)).orElseThrow();
        SymbolId vertex = geometry.vertexDomain().orElseThrow();
        placeholderType = state.declaredType(placeholder);
        symbols.put(placeholder, vertex); types.put(placeholderType, state.declaredType(vertex));
        List<SymbolId> roots = new ArrayList<>();
        roots.add(lineForms.predefined(owner, "INTERLIS.LineSegment", Set.of(SymbolKind.STRUCTURE)).orElseThrow());
        roots.add(lineForms.predefined(owner, "INTERLIS.StartSegment", Set.of(SymbolKind.STRUCTURE)).orElseThrow());
        for (SymbolId form : geometry.lineForms()) {
            index.byId(form).ifPresent(ensureSymbol::apply);
            if (state.symbol(form) instanceof LineFormSymbol line) line.segmentStructure().ifPresent(roots::add);
        }
        roots.forEach(this::discover);
        // Monotonic closure also handles recursive nested structures without a false
        // memoized "unaffected" result. Source order does not affect this decision.
        Set<SymbolId> affected = new LinkedHashSet<>(); affected.add(placeholder);
        boolean changed;
        do {
            changed = false;
            for (var entry : dependencies.entrySet()) {
                work.checkpoint();
                if (!affected.contains(entry.getKey()) && entry.getValue().stream().anyMatch(affected::contains))
                    changed |= affected.add(entry.getKey());
            }
        } while (changed);
        for (SymbolId id : affected) if (!id.equals(placeholder)) {
            symbols.put(id, new SymbolId(prefix + id.value()));
            if (state.symbol(id) instanceof StructureSymbol s) {
                s.members().forEach(member -> symbols.put(member, new SymbolId(prefix + member.value())));
                s.constraints().forEach(member -> symbols.put(member, new SymbolId(prefix + member.value())));
            } else if (state.symbol(id) instanceof DomainSymbol) {
                index.children(id).stream().filter(d -> d.kind() == SymbolKind.CONSTRAINT)
                        .forEach(d -> symbols.put(d.id(), new SymbolId(prefix + d.id().value())));
            }
        }
        // Allocate identities before copying expressions/types with self references.
        for (SymbolId id : List.copyOf(symbols.keySet())) if (!id.equals(placeholder)) copySymbol(state.symbol(id));
        for (SymbolId id : affected) if (state.symbol(id) instanceof StructureSymbol) {
            var effective = state.effectiveMembers(id).stream().map(m -> new EffectiveMember(
                    symbol(m.declaredSymbol()), symbol(m.effectiveOwner()), m.inheritancePath().stream().map(this::symbol).toList(),
                    m.position(), m.origin(), m.overridden())).toList();
            inheritance.setEffectiveMembers(symbol(id), effective);
            views.contextualMembers(symbol(id), effective.stream().map(EffectiveMember::declaredSymbol).toList());
        }
    }

    SymbolId symbol(SymbolId original) { return symbols.getOrDefault(original, original); }

    /** Exact copied declarations in original order. The LineCoord-to-vertex substitution
     * is intentionally excluded: that declared target is checked by the geometry type.
     * The immutable map belongs to this run and retains no published graph mutation. */
    SymbolId contextOwner() { return owner.id(); }

    Map<SymbolId, SymbolId> contextualSymbols() {
        var result = new LinkedHashMap<SymbolId, SymbolId>();
        symbols.forEach((original, contextual) -> {
            if (!original.equals(placeholder)) result.put(original, contextual);
        });
        return Collections.unmodifiableMap(result);
    }

    private void discover(SymbolId id) {
        work.checkpoint();
        if (dependencies.containsKey(id)) return;
        index.byId(id).ifPresent(ensureSymbol::apply);
        var value = state.symbol(id);
        if (!(value instanceof StructureSymbol) && !(value instanceof DomainSymbol)) return;
        Set<SymbolId> refs = new LinkedHashSet<>(); dependencies.put(id, refs);
        if (value instanceof StructureSymbol s) {
            index.byId(id).ifPresent(inheritance::collectEffective);
            s.baseType().ifPresent(refs::add);
            for (SymbolId member : s.members()) {
                work.checkpoint();
                typeDependencies(state.declaredType(member), refs, new HashSet<>());
                if (state.symbol(member) instanceof AttributeSymbol a)
                    a.derivations().forEach(e -> expressionDependencies(e, refs, new HashSet<>()));
            }
            s.constraints().forEach(c -> constraintExpressions(((ConstraintSymbol)state.symbol(c)).definition())
                    .forEach(e -> expressionDependencies(e, refs, new HashSet<>())));
        } else if (value instanceof DomainSymbol d) typeDependencies(d.typeId(), refs, new HashSet<>());
        for (SymbolId target : List.copyOf(refs)) discover(target);
    }

    private void typeDependencies(TypeId id, Set<SymbolId> refs, Set<TypeId> seen) {
        if (id == null || !seen.add(id)) return;
        if (id.equals(placeholderType)) { refs.add(placeholder); return; }
        work.checkpoint();
        switch (state.type(id)) {
            case DomainReferenceType t -> refs.add(t.targetDomain());
            case StructureValueType t -> { t.target().ifPresent(refs::add); refs.addAll(t.restrictions()); }
            case CollectionType t -> typeDependencies(t.elementType(), refs, seen);
            case ClassValueType t -> refs.addAll(t.restrictions());
            case ObjectArgumentType t -> { t.base().ifPresent(refs::add); refs.addAll(t.restrictions()); }
            case ReferenceType t -> { t.target().ifPresent(refs::add); refs.addAll(t.restrictions()); }
            case FormattedType t -> { t.structure().ifPresent(refs::add); t.baseDomain().ifPresent(refs::add);
                t.parts().forEach(p -> p.format().ifPresent(refs::add)); }
            case GeometryType t -> { t.vertexDomain().ifPresent(refs::add); t.lineAttributes().ifPresent(refs::add); }
            case AttributePathType t -> t.restrictions().forEach(r -> typeDependencies(r, refs, seen));
            default -> { }
        }
    }

    private void expressionDependencies(ExpressionId id, Set<SymbolId> refs, Set<ExpressionId> seen) {
        if (!seen.add(id)) return;
        work.checkpoint(); var e = state.expression(id);
        typeDependencies(e.typeId(), refs, new HashSet<>());
        if (e instanceof SymbolValueExpression s) refs.add(s.target());
        if(e instanceof FunctionCallExpression call) for(var path:call.argumentPaths().values()) {
            typeDependencies(path.expectedType(),refs,new HashSet<>());
            path.binding().ifPresent(binding->expressionDependencies(binding,refs,seen));
        }
        e.children().forEach(child -> expressionDependencies(child, refs, seen));
    }

    private SymbolHeader header(Symbol original) {
        var h = original.header();
        return new SymbolHeader(symbol(h.id()), h.kind(), DeclaredName.synthetic(h.origin() instanceof Origin.PredefinedOrigin && h.name().value().startsWith("INTERLIS.")
                        ? h.name().value().substring(9) : h.name().value()),
                Optional.of(h.owner().map(this::symbol).filter(symbols::containsValue).orElse(owner.id())), h.declarationOrder(),
                new Origin.DerivedOrigin(h.id(), DerivationKind.CONTEXTUALIZATION), Optional.empty(), h.languageVersion(),
                h.documentation(), h.metaAttributes(), h.modifiers(), h.oidRules());
    }

    private void copySymbol(Symbol original) {
        work.checkpoint(); Symbol result = switch (original) {
            case StructureSymbol s -> {
                s.baseType().ifPresent(base -> inheritance.bindBase(symbol(s.id()), symbol(base)));
                yield new StructureSymbol(header(s), s.baseType().map(this::symbol),
                        s.members().stream().map(this::symbol).toList(), s.constraints().stream().map(this::symbol).toList());
            }
            case DomainSymbol d -> new DomainSymbol(header(d), type(d.typeId()), d.baseDomain().map(this::symbol), d.generic());
            case AttributeSymbol a -> new AttributeSymbol(header(a), type(a.declaredType()), a.mandatory(), a.transientAttribute(),
                    a.continuous(), a.subdivision(), a.overrides().map(this::symbol), a.derivations().stream().map(this::expression).toList());
            case ParameterSymbol p -> new ParameterSymbol(header(p), type(p.typeId()), p.mandatory(), p.overrides().map(this::symbol));
            case ConstraintSymbol c -> new ConstraintSymbol(header(c), constraint(c.definition()), c.target().map(this::symbol));
            default -> throw new IllegalStateException("unexpected segment member: " + original.kind());
        };
        state.defineSymbol(result);
        TypeId declared = state.declaredType(original.id());
        if (declared != null) typeBindings.bindDeclaredType(result.id(), type(declared));
    }

    private TypeId type(TypeId original) {
        if (types.containsKey(original)) return types.get(original);
        Set<SymbolId> refs = new HashSet<>(); typeDependencies(original, refs, new HashSet<>());
        if (refs.stream().noneMatch(symbols::containsKey)) return original;
        work.checkpoint(); TypeId id = typeBindings.nextTypeId(); types.put(original, id);
        var origin = state.type(original).origin();
        TypeDescriptor result = switch (state.type(original)) {
            case DomainReferenceType t -> new DomainReferenceType(id, origin, symbol(t.targetDomain()));
            case StructureValueType t -> new StructureValueType(id, origin, t.target().map(this::symbol), t.restrictions().stream().map(this::symbol).toList());
            case CollectionType t -> new CollectionType(id, origin, t.collectionKind(), t.cardinality(), type(t.elementType()));
            case ClassValueType t -> new ClassValueType(id, origin, t.structureValue(), t.restrictions().stream().map(this::symbol).toList());
            case ObjectArgumentType t -> new ObjectArgumentType(id, origin, t.base().map(this::symbol), t.restrictions().stream().map(this::symbol).toList(), t.objects());
            case ReferenceType t -> new ReferenceType(id, origin, t.target().map(this::symbol), t.restrictions().stream().map(this::symbol).toList(), t.external());
            case FormattedType t -> new FormattedType(id, origin, t.formatName(), t.predefined(), t.baseDomain().map(this::symbol), t.structure().map(this::symbol),
                    t.parts().stream().map(p -> new FormattedType.Part(p.attribute().map(this::symbol), p.width(), p.format().map(this::symbol), p.literal(), p.origin())).toList(), t.minimum(), t.maximum());
            case GeometryType t -> new GeometryType(id, origin, t.geometryKind(), t.lineForms(), t.vertexDomain().map(this::symbol), t.lineAttributes().map(this::symbol), t.directed(), t.withoutOverlaps(), t.overlap());
            case AttributePathType t -> new AttributePathType(id, origin, t.owner().map(o -> switch (o) {
                case AttributePathType.ClassAttribute a -> new AttributePathType.ClassAttribute(expression(a.path()));
                case AttributePathType.Viewable v -> new AttributePathType.Viewable(symbol(v.target()));
                case AttributePathType.Argument a -> a;
            }), t.restrictions().stream().map(this::type).toList(), t.mandatoryRestrictions());
            default -> throw new IllegalStateException("unhandled segment type: " + state.type(original).kind());
        };
        typeBindings.defineType(result); return id;
    }

    private ExpressionId expression(ExpressionId original) {
        if (expressions.containsKey(original)) return expressions.get(original);
        work.checkpoint(); var e = state.expression(original);
        var id = new ExpressionId(prefix + original.value()); expressions.put(original, id);
        var type = type(e.typeId()); var state = e.typeState(); var range = e.range();
        var children = e.children().stream().map(this::expression).toList();
        TypedExpression result = switch (e) {
            case LiteralExpression x -> new LiteralExpression(id, type, state, range, children, x.literalKind(), x.lexeme(), x.decimal(), x.textValue());
            case PathExpression x -> new PathExpression(id, type, state, range, children, new ObjectPath(x.path().steps().stream().map(this::step).toList(),
                    x.path().values().stream().map(value -> new ObjectPath.StepValue(value.inputType().map(this::type),
                            value.outputType().map(this::type), value.cardinality())).toList()));
            case BinaryExpression x -> new BinaryExpression(id, type, state, range, children, x.operator(), expression(x.left()), expression(x.right()));
            case UnaryExpression x -> new UnaryExpression(id, type, state, range, children, x.operator(), expression(x.operand()));
            case DefinedExpression x -> new DefinedExpression(id, type, state, range, children, expression(x.operand()));
            case FunctionCallExpression x -> new FunctionCallExpression(id, type, state, range, children, x.functionName(), x.targetFunction().map(this::symbol), x.argumentPaths().entrySet().stream().collect(java.util.stream.Collectors.toMap(java.util.Map.Entry::getKey, e2->new FunctionCallExpression.ArgumentPath(e2.getValue().steps(),e2.getValue().rootArgument(),type(e2.getValue().expectedType()),e2.getValue().binding().map(this::expression)))));
            case SymbolValueExpression x -> new SymbolValueExpression(id, type, state, range, symbol(x.target()));
            case ConstantExpression x -> new ConstantExpression(id, type, state, range, children, x.constantName());
            case ObjectSetExpression x -> new ObjectSetExpression(id, type, state, range, x.explicitSelection());
            case InspectionExpression x -> new InspectionExpression(id, type, state, range, x.view().map(this::symbol), symbol(x.source()), symbol(x.element()), expression(x.path()), x.restriction().map(this::expression), x.area());
            case UndefinedExpression x -> new UndefinedExpression(id, type, state, range, children);
            case ErrorExpression x -> new ErrorExpression(id, type, state, range, children, x.causes());
        };
        expressionBindings.defineExpression(result); return id;
    }

    private PathStep step(PathStep step) {
        return switch (step) {
            case PathStep.AttributeStep s -> new PathStep.AttributeStep(s.name(), symbol(s.target()), s.range());
            case PathStep.RoleStep s -> new PathStep.RoleStep(s.name(), symbol(s.target()), s.range());
            case PathStep.IndexStep s -> new PathStep.IndexStep(s.index(), type(s.resultType()), s.range());
            case PathStep.ViewBaseStep s -> new PathStep.ViewBaseStep(symbol(s.base()), symbol(s.target()), s.range());
            case PathStep.InspectionStep s -> new PathStep.InspectionStep(s.kind(), symbol(s.view()), symbol(s.target()), s.range());
            case PathStep.AssociationAccessStep s -> new PathStep.AssociationAccessStep(s.name(), symbol(s.association()), symbol(s.sourceRole()), symbol(s.targetRole()), s.associationObject(), s.cardinality(), type(s.resultType()), s.range());
            case PathStep.AssociationSourceStep s -> new PathStep.AssociationSourceStep(s.name(), symbol(s.association()), symbol(s.sourceRole()), s.cardinality(), type(s.resultType()), s.range());
            default -> step;
        };
    }

    private static List<ExpressionId> constraintExpressions(ConstraintDefinition definition) {
        List<ExpressionId> result = new ArrayList<>();
        switch (definition) {
            case MandatoryConstraint c -> result.add(c.condition());
            case PlausibilityConstraint c -> result.add(c.condition());
            case DomainConstraint c -> result.add(c.condition());
            case SetConstraint c -> { c.where().ifPresent(result::add); result.add(c.condition()); }
            case ExistenceConstraint c -> { result.add(c.source()); c.targets().forEach(t -> result.add(t.path())); }
            case UniquenessConstraint c -> { c.where().ifPresent(result::add); result.addAll(c.keys()); c.localKeys().forEach(k -> { result.add(k.prefix()); result.addAll(k.fields()); }); }
        }
        return result;
    }

    private ConstraintDefinition constraint(ConstraintDefinition definition) {
        return switch (definition) {
            case MandatoryConstraint c -> new MandatoryConstraint(c.name(), expression(c.condition()));
            case PlausibilityConstraint c -> new PlausibilityConstraint(c.name(), c.percentage(), c.direction(), expression(c.condition()));
            case DomainConstraint c -> new DomainConstraint(expression(c.condition()));
            case SetConstraint c -> new SetConstraint(c.name(), c.scope(), c.where().map(this::expression), expression(c.condition()));
            case ExistenceConstraint c -> new ExistenceConstraint(c.name(), expression(c.source()), c.targets().stream().map(t -> new ExistenceConstraint.ExistenceTarget(symbol(t.viewable()), expression(t.path()))).toList());
            case UniquenessConstraint c -> new UniquenessConstraint(c.name(), c.basket(), c.where().map(this::expression), c.keys().stream().map(this::expression).toList(), c.localKeys().stream().map(k -> new UniquenessConstraint.LocalUniqueness(expression(k.prefix()), k.fields().stream().map(this::expression).toList())).toList());
        };
    }
}
