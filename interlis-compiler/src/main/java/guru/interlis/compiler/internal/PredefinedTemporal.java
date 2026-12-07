package guru.interlis.compiler.internal;

import guru.interlis.model.*;

import java.math.BigInteger;
import java.util.*;
import java.util.function.Supplier;

/** The versioned INTERLIS date/time declarations (reference manuals, appendix A).
 * Built on demand in the owning graph; FORMAT values use the ordinary bound layout. */
final class PredefinedTemporal {
    private final SemanticGraphRead.Symbols state;
    private final UnitBindings units;
    private final Supplier<TypeBindings> typeBindings;
    private final MetadataBindings metadata;
    private final InheritanceBindings inheritance;
    private final ObjectPathBindings paths;

    PredefinedTemporal(SemanticGraphRead.Symbols state,
                       UnitBindings units,
                       Supplier<TypeBindings> typeBindings,
                       MetadataBindings metadata,
                       InheritanceBindings inheritance,
                       ObjectPathBindings paths) {
        this.state = state;
        this.units = units;
        this.typeBindings = typeBindings;
        this.metadata = metadata;
        this.inheritance = inheritance;
        this.paths = paths;
    }

    Optional<SymbolId> find(DeclInfo context, String qualified, Set<SymbolKind> kinds) {
        if (!qualified.startsWith("INTERLIS.")) return Optional.empty();
        String name = qualified.substring(9);
        SymbolKind kind = switch (name) {
            case "XMLDate", "XMLTime", "XMLDateTime", "GregorianYear" -> SymbolKind.DOMAIN;
            case "TimeOfDay", "UTC", "GregorianDate", "GregorianDateTime" -> SymbolKind.STRUCTURE;
            case "h", "min", "d", "M", "Y" -> SymbolKind.UNIT;
            case "TIMESYSTEMS" -> SymbolKind.TOPIC;
            case "TIMESYSTEMS.CALENDAR", "TIMESYSTEMS.TIMEOFDAYSYS" -> SymbolKind.CLASS;
            case "BaseTimeSystems" -> SymbolKind.METADATA_BASKET;
            default -> null;
        };
        if (kind == null || !kinds.contains(kind)) return Optional.empty();
        SymbolId id = id(context, name);
        if (state.hasSymbol(id)) return Optional.of(id);
        if (kind == SymbolKind.TOPIC || kind == SymbolKind.CLASS || kind == SymbolKind.METADATA_BASKET)
            ensureTimeSystems(context);
        else if (kind == SymbolKind.UNIT) unit(context, name);
        else if (kind == SymbolKind.STRUCTURE) structure(context, name);
        else domain(context, name);
        return Optional.of(id);
    }

    private SymbolId require(DeclInfo context, String name, SymbolKind kind) {
        return find(context, "INTERLIS." + name, Set.of(kind)).orElseThrow();
    }

    private void unit(DeclInfo context, String name) {
        String parent = switch (name) { case "min" -> "s"; case "h" -> "min"; case "d" -> "h"; default -> "TIME"; };
        var base = parent.equals("min") || parent.equals("h") ? Optional.of(require(context, parent, SymbolKind.UNIT))
                : units.builtinUnit(context.id(), "INTERLIS." + parent);
        String factor = switch (name) { case "min", "h" -> "60"; case "d" -> "24"; default -> null; };
        var factors = factor == null ? List.<UnitSymbol.ConversionFactor>of() : List.of(
                new UnitSymbol.ConversionFactor(UnitSymbol.Operator.MULTIPLY, UnitSymbol.ConstantKind.DECIMAL,
                        Optional.of(DecimalLiteral.parse(factor)), new guru.interlis.source.SourceRange(new guru.interlis.source.SourceId("predefined:/INTERLIS-" + context.language()), guru.interlis.source.SourceRevision.initial(), 0, 0)));
        var h = header(context, name, SymbolKind.UNIT, Optional.empty(), 0, Set.of());
        state.defineSymbol(new UnitSymbol(h, switch (name) { case "min" -> "Minute"; case "h" -> "Hour";
            case "d" -> "Day"; case "M" -> "Month"; default -> "Year"; }, false, units.builtinUnit(context.id(), "INTERLIS.TIME"),
                factor == null ? Optional.empty() : base, List.of(), factors, Optional.empty(), Optional.empty()));
    }

    private TypeId number(DeclInfo context, String lo, String hi, String unit, boolean circular, String system) {
        var id = typeBindings.get().nextTypeId();
        var boundUnit = unit.equals("s") ? units.builtinUnit(context.id(), "INTERLIS.s")
                : Optional.of(require(context, unit, SymbolKind.UNIT));
        var reference = system == null ? Optional.<NumericRange.ReferenceSystem>empty()
                : Optional.of(new NumericRange.ReferenceSystem(timeSystem(context, system), false, OptionalInt.empty(),
                        Optional.of(id(context, "BaseTimeSystems"))));
        typeBindings.get().defineType(new NumericType(id, origin(context, "numeric:" + unit),
                new NumericRange(Optional.of(DecimalLiteral.parse(lo)), Optional.of(DecimalLiteral.parse(hi)),
                        circular, NumericDirection.NONE, boundUnit, reference)));
        return id;
    }

    private SymbolId timeSystem(DeclInfo context, String name) {
        ensureTimeSystems(context);
        return id(context, "BaseTimeSystems." + name);
    }

    private void ensureTimeSystems(DeclInfo context) {
        if (state.hasSymbol(id(context, "TIMESYSTEMS"))) return;
        var topic = header(context, "TIMESYSTEMS", SymbolKind.TOPIC, Optional.empty(), 0, Set.of());
        var base = metadata.predefined(context, "INTERLIS.SCALSYSTEM", Set.of(SymbolKind.CLASS)).orElseThrow();
        var classes = new ArrayList<SymbolId>();
        for (String className : List.of("CALENDAR", "TIMEOFDAYSYS")) {
            var h = header(context, "TIMESYSTEMS." + className, SymbolKind.CLASS, Optional.of(topic.id()), classes.size(), Set.of());
            inheritance.bindBase(h.id(), base);
            var unitType = typeBindings.get().nextTypeId();
            typeBindings.get().defineType(new NumericType(unitType, h.origin(), new NumericRange(Optional.empty(), Optional.empty(),
                    false, NumericDirection.NONE, units.builtinUnit(context.id(), "INTERLIS.TIME"), Optional.empty())));
            var original = header(context, "TIMESYSTEMS." + className + ".Unit", SymbolKind.PARAMETER, Optional.of(h.id()), 0, Set.of(Modifier.EXTENDED));
            var parameter = new SymbolHeader(original.id(), original.kind(), DeclaredName.declared("Unit"), original.owner(), 0,
                    original.origin(), Optional.empty(), context.language(), Documentation.empty(), MetaAttributeSet.empty(), original.modifiers(), List.of());
            var inherited = ((ClassSymbol)state.symbol(base)).members().stream()
                    .filter(id -> state.symbol(id).kind() == SymbolKind.PARAMETER).findFirst();
            state.defineSymbol(new ParameterSymbol(parameter, unitType, false, inherited));
            typeBindings.get().bindDeclaredType(parameter.id(), unitType);
            state.defineSymbol(new ClassSymbol(h, Optional.of(base), List.of(parameter.id()), List.of()));
            inheritance.setEffectiveMembers(h.id(), state.effectiveMembers(base).stream().map(m ->
                    new EffectiveMember(m.declaredSymbol(), h.id(),
                            java.util.stream.Stream.concat(m.inheritancePath().stream(), java.util.stream.Stream.of(h.id())).toList(),
                            m.position(), EffectiveMemberOrigin.INHERITED, m.overridden())).toList());
            classes.add(h.id());
        }
        state.defineSymbol(new TopicSymbol(topic, Optional.empty(), classes, List.of(), List.of(), List.of()));
        var basket = header(context, "BaseTimeSystems", SymbolKind.METADATA_BASKET, Optional.empty(), 0, Set.of());
        List<SymbolId> objects = new ArrayList<>();
        for (String objectName : List.of("GregorianCalendar", "UTC")) {
            var h = header(context, "BaseTimeSystems." + objectName, SymbolKind.METAOBJECT, Optional.of(basket.id()), objects.size(), Set.of());
            state.defineSymbol(new MetaObjectSymbol(h, Optional.of(classes.get(objects.size())))); objects.add(h.id());
        }
        state.defineSymbol(new MetadataBasketSymbol(basket, MetadataBasketSymbol.Kind.REFSYSTEM,
                Optional.of(topic.id()), Optional.empty(), objects));
    }

    private void structure(DeclInfo context, String name) {
        String parent = switch (name) { case "UTC" -> "TimeOfDay"; case "GregorianDateTime" -> "GregorianDate"; default -> null; };
        var base = parent == null ? Optional.<SymbolId>empty() : Optional.of(require(context, parent, SymbolKind.STRUCTURE));
        var h = header(context, name, SymbolKind.STRUCTURE, Optional.empty(), 0,
                name.equals("TimeOfDay") ? Set.of(Modifier.ABSTRACT) : Set.of());
        base.ifPresent(id -> inheritance.bindBase(h.id(), id));
        List<SymbolId> members = new ArrayList<>();
        if (name.equals("GregorianDate")) {
            var type = typeBindings.get().nextTypeId();
            typeBindings.get().defineType(new DomainReferenceType(type, h.origin(), require(context, "GregorianYear", SymbolKind.DOMAIN)));
            members.add(attribute(context, h, "Year", type, false, false, Optional.empty(), 0));
            members.add(attribute(context, h, "Month", number(context, "1", "12", "M", false, null), true, false, Optional.empty(), 1));
            members.add(attribute(context, h, "Day", number(context, "1", "31", "d", false, null), true, false, Optional.empty(), 2));
        } else {
            Optional<SymbolId> override = name.equals("UTC") ? paths.findMember(base.orElseThrow(), "Hours") : Optional.empty();
            members.add(attribute(context, h, "Hours", number(context, "0", "23", "h", true,
                    name.equals("TimeOfDay") ? null : "UTC"), name.equals("GregorianDateTime"), false, override, 0));
            if (!name.equals("UTC")) {
                members.add(attribute(context, h, "Minutes", number(context, "0", "59", "min", true, null), true, true, Optional.empty(), 1));
                members.add(attribute(context, h, "Seconds", number(context, "0.000", "59.999", "s", true, null), true, true, Optional.empty(), 2));
            }
        }
        state.defineSymbol(new StructureSymbol(h, base, members, List.of()));
        List<EffectiveMember> effective = new ArrayList<>();
        base.ifPresent(id -> state.effectiveMembers(id).forEach(m -> {
            var replacement = members.stream().filter(member -> ((AttributeSymbol)state.symbol(member)).overrides().filter(m.declaredSymbol()::equals).isPresent()).findFirst();
            var path = new ArrayList<SymbolId>();
            if (replacement.isEmpty()) path.addAll(m.inheritancePath());
            path.add(h.id());
            effective.add(new EffectiveMember(replacement.orElse(m.declaredSymbol()), h.id(), path, effective.size(),
                    replacement.isPresent() ? EffectiveMemberOrigin.OVERRIDDEN : EffectiveMemberOrigin.INHERITED,
                    replacement.isPresent() || m.overridden()));
        }));
        for (var member : members) if (effective.stream().noneMatch(m -> m.declaredSymbol().equals(member)))
            effective.add(new EffectiveMember(member, h.id(), List.of(h.id()), effective.size(), EffectiveMemberOrigin.LOCAL, false));
        inheritance.setEffectiveMembers(h.id(), List.copyOf(effective));
    }

    private SymbolId attribute(DeclInfo context, SymbolHeader owner, String name, TypeId type, boolean subdivision,
            boolean continuous, Optional<SymbolId> overrides, int order) {
        var h = header(context, owner.name().value().substring(9) + "." + name, SymbolKind.ATTRIBUTE,
                Optional.of(owner.id()), order, overrides.isPresent() ? Set.of(Modifier.EXTENDED) : Set.of());
        h = new SymbolHeader(h.id(), h.kind(), DeclaredName.declared(name), h.owner(), order, h.origin(), Optional.empty(),
                context.language(), Documentation.empty(), MetaAttributeSet.empty(), h.modifiers(), List.of());
        state.defineSymbol(new AttributeSymbol(h, type, false, false, continuous, subdivision, overrides, List.of()));
        typeBindings.get().bindDeclaredType(h.id(), type); return h.id();
    }

    private void domain(DeclInfo context, String name) {
        var h = header(context, name, SymbolKind.DOMAIN, Optional.empty(), 0, Set.of());
        TypeId type;
        Optional<SymbolId> base = Optional.empty();
        if (name.equals("GregorianYear")) type = number(context, "1582", "2999", "Y", false, "GregorianCalendar");
        else {
            String structureName = switch (name) { case "XMLDate" -> "GregorianDate"; case "XMLTime" -> "UTC"; default -> "GregorianDateTime"; };
            var structure = require(context, structureName, SymbolKind.STRUCTURE);
            List<FormattedType.Part> parts = new ArrayList<>();
            if (!name.equals("XMLTime")) dateParts(context, structure, parts);
            if (name.equals("XMLDateTime")) { literal(parts, "T", h.origin()); base = Optional.of(require(context, "XMLDate", SymbolKind.DOMAIN)); }
            if (!name.equals("XMLDate")) {
                field(parts, structure, "Hours", 2, h.origin()); literal(parts, ":", h.origin());
                field(parts, structure, "Minutes", context.language() == LanguageVersion.ILI24 ? 2 : 0, h.origin()); literal(parts, ":", h.origin());
                field(parts, structure, "Seconds", context.language() == LanguageVersion.ILI24 ? 2 : 0, h.origin());
            }
            type = typeBindings.get().nextTypeId();
            var kind = name.equals("XMLDate") ? TemporalKind.DATE : name.equals("XMLTime") ? TemporalKind.TIMEOFDAY : TemporalKind.DATETIME;
            typeBindings.get().defineType(new FormattedType(type, h.origin(), "INTERLIS." + name, Optional.of(kind), base,
                    Optional.of(structure), parts, Optional.empty(), Optional.empty()));
        }
        state.defineSymbol(new DomainSymbol(h, type, base, false)); typeBindings.get().bindDeclaredType(h.id(), type);
        base.ifPresent(id -> inheritance.bindBase(h.id(), id));
    }

    private void dateParts(DeclInfo context, SymbolId structure, List<FormattedType.Part> parts) {
        var origin = origin(context, "XMLDate");
        field(parts, structure, "Year", context.language() == LanguageVersion.ILI24 ? 4 : 0, origin); literal(parts, "-", origin);
        field(parts, structure, "Month", context.language() == LanguageVersion.ILI24 ? 2 : 0, origin); literal(parts, "-", origin);
        field(parts, structure, "Day", context.language() == LanguageVersion.ILI24 ? 2 : 0, origin);
    }
    private void field(List<FormattedType.Part> parts, SymbolId structure, String name, int width, Origin origin) {
        parts.add(new FormattedType.Part(Optional.of(paths.findMember(structure, name).orElseThrow()),
                width == 0 ? Optional.empty() : Optional.of(BigInteger.valueOf(width)), Optional.empty(), "", origin));
    }
    private void literal(List<FormattedType.Part> parts, String value, Origin origin) {
        parts.add(new FormattedType.Part(Optional.empty(), Optional.empty(), Optional.empty(), value, origin));
    }
    private SymbolId id(DeclInfo context, String name) { return new SymbolId("predefined:" + context.language() + ":temporal:" + name); }
    private Origin origin(DeclInfo context, String name) { return new Origin.PredefinedOrigin(context.language(), "INTERLIS." + name); }
    private SymbolHeader header(DeclInfo context, String name, SymbolKind kind, Optional<SymbolId> owner, int order, Set<Modifier> modifiers) {
        return new SymbolHeader(id(context, name), kind, DeclaredName.synthetic("INTERLIS." + name), owner, order,
                origin(context, name), Optional.empty(), context.language(), Documentation.empty(), MetaAttributeSet.empty(), modifiers, List.of());
    }
}
