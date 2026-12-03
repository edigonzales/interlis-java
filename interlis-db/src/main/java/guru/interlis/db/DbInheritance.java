package guru.interlis.db;

import guru.interlis.model.Modifier;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.ObjectDescriptor;
import guru.interlis.transfer.TransferPlan;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Resolves the per-declaration ili2db strategies into physical relations. */
final class DbInheritance {
    enum Profile {
        NEW_CLASS(null), SMART1("smart1"), SMART2("smart2");

        final String setting;
        Profile(String setting) { this.setting = setting; }
    }
    enum Strategy {
        NEW_CLASS("newClass"), SUPER_CLASS("superClass"), SUB_CLASS("subClass"), NEW_AND_SUB_CLASS("newAndSubClass");

        final String value;
        Strategy(String value) { this.value = value; }

        boolean createsTable() { return this == NEW_CLASS || this == NEW_AND_SUB_CLASS; }
        boolean copiesFields() { return this == SUB_CLASS || this == NEW_AND_SUB_CLASS; }
    }

    record Declaration(ObjectDescriptor object, String sqlName, Strategy strategy) { }
    record Relation(Declaration declaration, Optional<SymbolRef> base, List<ObjectDescriptor> contributors,
                    boolean discriminator, Optional<String> oidDomain) {
        Relation {
            contributors = List.copyOf(contributors);
        }
        ObjectDescriptor object() { return declaration.object(); }
    }

    private final List<Declaration> declarations;
    private final Profile profile;
    private final List<Relation> relations;
    private final Map<SymbolRef, SymbolRef> owners;
    private final Map<SymbolRef, SymbolRef> roots;
    private final Map<SymbolRef, Strategy> strategies;
    private final Map<SymbolRef, List<SymbolRef>> children;

    DbInheritance(TransferPlan plan, List<Declaration> declarations, Profile profile, boolean alwaysDiscriminate) {
        this.declarations = List.copyOf(declarations);
        this.profile = profile;
        var strategies = new LinkedHashMap<SymbolRef, Strategy>();
        var children = new LinkedHashMap<SymbolRef, List<SymbolRef>>();
        for (var declaration : declarations) {
            var object = declaration.object();
            strategies.put(object.symbol(), declaration.strategy());
            object.baseType().ifPresent(base -> children.computeIfAbsent(base, unused -> new ArrayList<>()).add(object.symbol()));
        }
        this.strategies = Map.copyOf(strategies);
        this.children = Map.copyOf(children);
        var placements = new LinkedHashMap<SymbolRef, SymbolRef>();
        for (var declaration : declarations) {
            var object = declaration.object();
            if (declaration.strategy() == Strategy.SUB_CLASS) {
                if (!object.modifiers().contains(Modifier.ABSTRACT)) throw invalid(object);
                continue;
            }
            SymbolRef owner = object.symbol();
            if (declaration.strategy() == Strategy.SUPER_CLASS) {
                owner = nearestTable(plan, object, strategies, true).orElseThrow(() -> invalid(object));
            }
            placements.put(object.symbol(), owner);
        }
        owners = Map.copyOf(placements);
        var bases = new LinkedHashMap<SymbolRef, Optional<SymbolRef>>();
        for (var declaration : declarations) {
            if (declaration.strategy().createsTable()) {
                bases.put(declaration.object().symbol(), nearestTable(plan, declaration.object(), strategies, false));
            }
        }
        var physicalRoots = new LinkedHashMap<SymbolRef, SymbolRef>();
        var typesByRoot = new LinkedHashMap<SymbolRef, List<ObjectDescriptor>>();
        for (var declaration : declarations) {
            var object = declaration.object();
            var owner = owners.get(object.symbol());
            if (owner == null) continue;
            var root = owner;
            while (bases.get(root).isPresent()) root = bases.get(root).orElseThrow();
            physicalRoots.put(owner, root);
            typesByRoot.computeIfAbsent(root, unused -> new ArrayList<>()).add(object);
        }
        roots = Map.copyOf(physicalRoots);
        var relations = new ArrayList<Relation>();
        for (var declaration : declarations) {
            if (!declaration.strategy().createsTable()) continue;
            var object = declaration.object();
            var ref = object.symbol();
            var contributors = new ArrayList<ObjectDescriptor>();
            contributors.add(object);
            for (var parent = base(plan, object); parent != null && strategies.get(parent.symbol()).copiesFields();
                 parent = base(plan, parent)) {
                contributors.add(parent);
            }
            for (var extension : declarations) {
                if (extension.strategy() == Strategy.SUPER_CLASS && ref.equals(owners.get(extension.object().symbol()))) {
                    contributors.add(extension.object());
                }
            }
            var physicalBase = bases.get(ref);
            boolean discriminator = physicalBase.isEmpty() && (alwaysDiscriminate || typesByRoot.get(ref).stream().anyMatch(type ->
                    !ref.equals(type.symbol()) && (profile == Profile.NEW_CLASS || !type.modifiers().contains(Modifier.ABSTRACT))));
            Optional<String> oidDomain = Optional.empty();
            if (physicalBase.isEmpty()) {
                var identities = typesByRoot.get(ref).stream().filter(ObjectDescriptor::transferable)
                        .map(type -> DbMapping.concreteOidDomain(plan, type)).distinct().toList();
                if (identities.size() > 1) {
                    throw DbMapping.unsupported("different OID rules in the table for " + object.name().declared());
                }
                oidDomain = identities.isEmpty() ? DbMapping.concreteOidDomain(plan, object) : identities.getFirst();
            }
            relations.add(new Relation(declaration, physicalBase, contributors, discriminator, oidDomain));
        }
        this.relations = List.copyOf(relations);
    }

    static DbInheritance plan(TransferPlan plan, List<ObjectDescriptor> objects, Map<SymbolRef, String> names,
                              Profile profile, SqlNames allocator, Set<SymbolRef> referenced, boolean alwaysDiscriminate) {
        var strategies = new LinkedHashMap<SymbolRef, Strategy>();
        var usedStoredNames = new HashSet<String>();
        for (var object : objects) {
            if (profile == Profile.NEW_CLASS || !names.containsKey(object.symbol())) continue;
            String path = object.name().declared().toString();
            if (!allocator.hasClass(path)) continue;
            String name = names.get(object.symbol());
            if (!usedStoredNames.add(Ili2dbLayout.foldedName(name))) {
                throw new DbException("Conflicting stored CLASSNAME SQL name " + name + " for " + path);
            }
            strategies.put(object.symbol(), storedStrategy(object, allocator.storedStrategy(path)));
        }
        var declarations = new ArrayList<Declaration>();
        for (var object : objects) {
            if (!names.containsKey(object.symbol())) continue;
            var strategy = strategies.get(object.symbol());
            if (strategy == null) strategy = switch (profile) {
                case NEW_CLASS -> Strategy.NEW_CLASS;
                case SMART1 -> smart1(plan, object, strategies, referenced);
                case SMART2 -> object.modifiers().contains(Modifier.ABSTRACT) ? Strategy.SUB_CLASS : Strategy.NEW_AND_SUB_CLASS;
            };
            declarations.add(new Declaration(object, names.get(object.symbol()), strategy));
        }
        return new DbInheritance(plan, declarations, profile, alwaysDiscriminate);
    }

    static Strategy storedStrategy(ObjectDescriptor object, String value) {
        return switch (value) {
            case Ili2dbLayout.NEW_CLASS -> Strategy.NEW_CLASS;
            case "superClass" -> Strategy.SUPER_CLASS;
            case "subClass" -> Strategy.SUB_CLASS;
            case "newAndSubClass" -> Strategy.NEW_AND_SUB_CLASS;
            case null, default -> throw invalid(object);
        };
    }

    private static Strategy smart1(TransferPlan plan, ObjectDescriptor object, Map<SymbolRef, Strategy> strategies,
                                   Set<SymbolRef> referenced) {
        var pending = new ArrayDeque<ObjectDescriptor>();
        for (var current = object; current != null && !strategies.containsKey(current.symbol()); current = base(plan, current)) {
            pending.addFirst(current);
        }
        for (var current : pending) {
            var ref = current.symbol();
            Strategy strategy;
            if (referenced.contains(ref) && nearestTable(plan, current, strategies, false).isEmpty()) {
                strategy = Strategy.NEW_CLASS;
            } else if (current.modifiers().contains(Modifier.ABSTRACT)) {
                strategy = Strategy.SUB_CLASS;
            } else if (current.baseType().isEmpty() || strategies.get(current.baseType().orElseThrow()) == Strategy.SUB_CLASS) {
                strategy = Strategy.NEW_CLASS;
            } else {
                strategy = Strategy.SUPER_CLASS;
            }
            strategies.put(ref, strategy);
        }
        return strategies.get(object.symbol());
    }

    Profile profile() { return profile; }
    List<Declaration> declarations() { return declarations; }

    String declaredName(SymbolRef type) {
        return declarations.stream().filter(declaration -> declaration.object().symbol().equals(type))
                .findFirst().orElseThrow().sqlName();
    }
    List<Relation> relations() { return relations; }
    Strategy strategy(SymbolRef type) { return strategies.get(type); }

    List<SymbolRef> referenceTables(SymbolRef declared) {
        var tables = new LinkedHashSet<SymbolRef>();
        var pending = new ArrayDeque<SymbolRef>();
        pending.add(declared);
        while (!pending.isEmpty()) {
            var candidate = pending.removeFirst();
            var strategy = strategies.get(candidate);
            if (strategy == null) continue;
            var owner = owners.get(candidate);
            if (owner != null) tables.add(owner);
            if (strategy.copiesFields()) pending.addAll(children.getOrDefault(candidate, List.of()));
        }
        return List.copyOf(tables);
    }

    List<SymbolRef> compositionRoots(SymbolRef declared) {
        return referenceTables(declared).stream().map(roots::get).distinct().toList();
    }

    List<DbMapping.StorageAlias> aliases() {
        return declarations.stream().filter(entry -> entry.strategy() == Strategy.SUPER_CLASS)
                .map(entry -> new DbMapping.StorageAlias(entry.object(), entry.sqlName(), owners.get(entry.object().symbol())))
                .toList();
    }

    private static Optional<SymbolRef> nearestTable(TransferPlan plan, ObjectDescriptor object,
                                                     Map<SymbolRef, Strategy> strategies, boolean includeFullTables) {
        for (var parent = base(plan, object); parent != null; parent = base(plan, parent)) {
            var strategy = strategies.get(parent.symbol());
            if (strategy == null) throw invalid(object);
            if (strategy == Strategy.NEW_CLASS || (includeFullTables && strategy.createsTable())) {
                return Optional.of(parent.symbol());
            }
        }
        return Optional.empty();
    }

    private static ObjectDescriptor base(TransferPlan plan, ObjectDescriptor object) {
        return object.baseType().flatMap(plan::object).orElse(null);
    }

    static DbException invalid(ObjectDescriptor object) {
        return DbMapping.unsupported("inheritance TRAFO for " + object.name().declared());
    }
}
