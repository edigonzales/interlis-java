package guru.interlis.db;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.AlignmentKind;
import guru.interlis.model.AlignmentType;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.CollectionType;
import guru.interlis.model.DomainReferenceType;
import guru.interlis.model.DomainSymbol;
import guru.interlis.model.EnumerationType;
import guru.interlis.model.ModelSymbol;
import guru.interlis.model.Origin;
import guru.interlis.model.Symbol;
import guru.interlis.model.SymbolId;
import guru.interlis.model.SymbolRef;
import guru.interlis.model.TypeRef;
import guru.interlis.model.TypeDescriptor;
import guru.interlis.model.TypeKind;
import guru.interlis.source.SourceRange;
import guru.interlis.syntax.EnumerationTypeSyntax;
import guru.interlis.syntax.SyntaxNode;
import guru.interlis.syntax.SyntaxSnapshot;
import guru.interlis.transfer.AttributeSlot;
import guru.interlis.transfer.ObjectDescriptor;
import guru.interlis.transfer.TransferPlan;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Planned lookup rows. The transfer continues to use the stored attribute value. */
record DbEnumLookup(String table, Optional<String> mappedName, boolean create, List<Row> rows) {
    static final String BOOLEAN_DEFINITION = "INTERLIS.BOOLEAN";
    DbEnumLookup {
        rows = List.copyOf(rows);
    }

    record Row(String definition, String base, String path, int itfCode, Integer sequence, String label, String documentation) { }

    record Definition(Symbol declaration, EnumerationType type) { }

    static List<DbEnumLookup> plan(DbMapping mapping, SqlNames names, DbEnumOptions options, List<SyntaxSnapshot> syntax,
                                   CancellationToken token) {
        if (options.lookup() == DbEnumOptions.Lookup.NONE) return List.of();
        var plan = mapping.plan();
        var objects = mapping.inheritance().declarations().stream().map(DbInheritance.Declaration::object).toList();
        var roots = DbMapping.storageRoots(plan, mapping.crsPair());
        var orderedDeclarations = orderedDeclarations(syntax, token);
        var definitions = definitions(plan, roots, objects, token);
        if (options.lookup() != DbEnumOptions.Lookup.PER_DEFINITION) {
            definitions = storedDefinitions(plan, definitions, mapping.inheritance());
        }
        var alignments = alignmentKinds(plan, objects);
        if (options.lookup() == DbEnumOptions.Lookup.SINGLE) {
            var rows = new ArrayList<Row>();
            for (var definition : definitions) {
                rows.addAll(rows(plan, definition, orderedDeclarations, options.beautify(), token));
            }
            for (var alignment : alignments) rows.addAll(alignmentRows(alignment));
            return List.of(new DbEnumLookup(Ili2dbLayout.ENUM, Optional.empty(), !names.hasTable(Ili2dbLayout.ENUM), rows));
        }
        var lookups = new ArrayList<DbEnumLookup>();
        if (options.lookup() == DbEnumOptions.Lookup.PER_DEFINITION && hasBoolean(plan, objects)) {
            String table = names.mappedTable(BOOLEAN_DEFINITION, "INTERLIS", null, "BOOLEAN");
            lookups.add(new DbEnumLookup(table, Optional.of(BOOLEAN_DEFINITION), !names.hasClass(BOOLEAN_DEFINITION),
                    List.of(new Row(BOOLEAN_DEFINITION, null, "false", 0, null, "false", null),
                            new Row(BOOLEAN_DEFINITION, null, "true", 1, null, "true", null))));
        }
        for (var alignment : alignments) {
            String definition = DbEnumeration.alignmentName(alignment);
            String table = names.mappedTable(definition, "INTERLIS", null, definition.substring("INTERLIS.".length()));
            lookups.add(new DbEnumLookup(table, Optional.of(definition), !names.hasClass(definition), alignmentRows(alignment)));
        }
        var byTable = new LinkedHashMap<Symbol, List<Row>>();
        for (var definition : definitions) {
            var declaration = options.lookup() == DbEnumOptions.Lookup.WITH_ID
                    ? root(plan, definition.declaration()) : definition.declaration();
            byTable.computeIfAbsent(declaration, ignored -> new ArrayList<>())
                    .addAll(rows(plan, definition, orderedDeclarations, options.beautify(), token));
        }
        byTable.forEach((declaration, rows) -> {
            String path = name(plan, declaration);
            lookups.add(new DbEnumLookup(table(plan, names, declaration, path), Optional.of(path), !names.hasClass(path), rows));
        });
        return List.copyOf(lookups);
    }

    static List<AlignmentKind> alignmentKinds(TransferPlan plan, List<ObjectDescriptor> objects) {
        return objects.stream().flatMap(object -> DbMapping.attributes(object).stream())
                .map(slot -> storedElement(plan, slot))
                .filter(AlignmentType.class::isInstance).map(AlignmentType.class::cast)
                .map(AlignmentType::alignment).distinct().sorted().toList();
    }

    private static List<Row> alignmentRows(AlignmentKind kind) {
        String definition = DbEnumeration.alignmentName(kind);
        var rows = new ArrayList<Row>();
        int code = 0;
        for (var value : DbEnumeration.alignmentCodes(kind)) {
            rows.add(new Row(definition, null, value, code, code, value, null));
            code++;
        }
        return rows;
    }

    static String storedDefinitionName(TransferPlan plan, DbMapping.Column column) {
        if (column.effectiveType().orElseThrow() instanceof AlignmentType alignment) {
            return DbEnumeration.alignmentName(alignment.alignment());
        }
        var definition = DbEnumeration.definition(plan, (AttributeSlot) column.slot());
        return name(plan, root(plan, definition));
    }

    static boolean hasBoolean(TransferPlan plan, List<ObjectDescriptor> objects) {
        return objects.stream().flatMap(object -> DbMapping.attributes(object).stream())
                .anyMatch(slot -> storedElement(plan, slot).kind() == TypeKind.BOOLEAN);
    }

    private static TypeDescriptor storedElement(TransferPlan plan, AttributeSlot slot) {
        var type = plan.type(slot.effectiveType()).known().orElseThrow();
        if (type instanceof CollectionType collection) {
            type = plan.type(new TypeRef(plan.snapshotId(), collection.elementType())).known().orElseThrow();
        }
        while (type instanceof DomainReferenceType alias) {
            var domain = DbDomains.domain(plan, alias.targetDomain());
            type = plan.type(new TypeRef(plan.snapshotId(), domain.typeId())).known().orElseThrow();
        }
        return type;
    }

    static Symbol root(TransferPlan plan, Symbol declaration) {
        for (var base = DbEnumeration.base(plan, declaration); base != null; base = DbEnumeration.base(plan, declaration)) {
            declaration = base;
        }
        return declaration;
    }

    private static Set<SourceRange> orderedDeclarations(List<SyntaxSnapshot> syntax, CancellationToken token) {
        var result = new HashSet<SourceRange>();
        var pending = new ArrayDeque<SyntaxNode>();
        syntax.forEach(snapshot -> pending.add(snapshot.root()));
        while (!pending.isEmpty()) {
            token.throwIfCancellationRequested();
            var node = pending.removeLast();
            if (node instanceof EnumerationTypeSyntax enumeration && (enumeration.ordered() || enumeration.circular())) {
                result.add(enumeration.range());
            }
            pending.addAll(node.children());
        }
        return result;
    }

    private static List<Row> rows(TransferPlan plan, Definition definition, Set<SourceRange> orderedDeclarations,
                                  boolean beautify, CancellationToken token) {
        var symbol = definition.declaration();
        var base = DbEnumeration.base(plan, symbol);
        var elements = DbEnumeration.elements(plan, symbol);
        String name = name(plan, symbol);
        String parent = base == null ? null : name(plan, base);
        String language = DbEnumText.language(plan, symbol);
        var rows = new ArrayList<Row>();
        // ili2db records the declared order separately from the model's effective order.
        var type = definition.type();
        boolean ordered = type.treeValues() ? type.ordered() : type.origin() instanceof Origin.DeclaredOrigin origin
                && orderedDeclarations.contains(origin.range());
        int code = 0;
        for (var value : DbEnumeration.values(type)) {
            token.throwIfCancellationRequested();
            var element = elements.get(value.path());
            String label = element == null ? null : DbEnumText.displayName(element, language);
            String doc = element == null || element.header().documentation().isEmpty()
                    ? null : element.header().documentation().text();
            rows.add(new Row(name, parent, value.path(), code, ordered ? code : null,
                    label == null ? DbEnumText.fallback(value.path(), beautify) : label, doc));
            code++;
        }
        return rows;
    }

    static List<Definition> definitions(TransferPlan plan, List<SymbolRef> models, List<ObjectDescriptor> objects,
                                        CancellationToken token) {
        var definitions = declaredDefinitions(plan, models, objects, token);
        var result = new ArrayList<>(definitions);
        result.addAll(inlineExtensions(plan, objects, token));
        return List.copyOf(result);
    }

    private static List<Definition> declaredDefinitions(TransferPlan plan, List<SymbolRef> models,
                                                         List<ObjectDescriptor> objects, CancellationToken token) {
        var roots = models.stream().map(SymbolRef::symbol).collect(Collectors.toSet());
        var definitions = new LinkedHashMap<SymbolId, Definition>();
        for (var symbol : plan.schema().semanticGraph().symbols()) {
            if (!(symbol instanceof DomainSymbol domain) || !(domain.header().origin() instanceof Origin.DeclaredOrigin)) continue;
            token.throwIfCancellationRequested();
            if (roots.contains(model(plan, domain).id())
                    && plan.type(new TypeRef(plan.snapshotId(), domain.typeId())).known().orElseThrow() instanceof EnumerationType type) {
                definitions.put(domain.id(), new Definition(domain, type));
            }
        }
        for (var object : objects) {
            for (var slot : DbMapping.attributes(object)) {
                var effective = plan.type(slot.effectiveType()).known().orElseThrow();
                var declared = plan.type(slot.declaredType()).known().orElseThrow();
                if (effective instanceof CollectionType collection && declared instanceof CollectionType original) {
                    effective = plan.type(new TypeRef(plan.snapshotId(), collection.elementType())).known().orElseThrow();
                    declared = plan.type(new TypeRef(plan.snapshotId(), original.elementType())).known().orElseThrow();
                }
                if (!(effective instanceof EnumerationType) && !(effective instanceof DomainReferenceType)) continue;
                token.throwIfCancellationRequested();
                var declaration = DbEnumeration.definition(plan, slot, declared);
                var type = declaration instanceof DomainSymbol domain
                        ? plan.type(new TypeRef(plan.snapshotId(), domain.typeId())).known().orElseThrow()
                        : effective;
                if (type instanceof EnumerationType enumeration) {
                    definitions.putIfAbsent(declaration.id(), new Definition(declaration, enumeration));
                }
            }
        }
        return List.copyOf(definitions.values());
    }

    static List<Definition> storedDefinitions(TransferPlan plan, List<Definition> definitions, DbInheritance layout) {
        var extensions = definitions.stream().filter(DbEnumLookup::inlineExtension).toList();
        if (extensions.isEmpty()) return definitions;
        var bases = extensions.stream().map(definition -> root(plan, definition.declaration()).id())
                .collect(Collectors.toSet());
        var stored = layout.relations().stream()
                .flatMap(relation -> relation.contributors().stream()
                        .flatMap(contributor -> DbMapping.storageAttributes(plan, layout.profile(), relation, contributor).stream()))
                .map(slot -> slot.attribute().id()).collect(Collectors.toSet());
        return definitions.stream().filter(definition -> {
            var id = definition.declaration().id();
            return stored.contains(id) || (!inlineExtension(definition) && !bases.contains(id));
        }).toList();
    }

    private static boolean inlineExtension(Definition definition) {
        return definition.declaration() instanceof AttributeSymbol attribute && attribute.overrides().isPresent();
    }

    private static List<Definition> inlineExtensions(TransferPlan plan, List<ObjectDescriptor> objects,
                                                     CancellationToken token) {
        var extensions = new LinkedHashMap<SymbolId, Definition>();
        for (var object : objects) {
            token.throwIfCancellationRequested();
            for (var slot : object.slots()) {
                if (slot instanceof AttributeSlot attr && attr.attribute().overrides().isPresent()
                        && !attr.attribute().transientAttribute() && DbMapping.inlineEnumeration(plan, attr)) {
                    extensions.computeIfAbsent(attr.attribute().id(), unused -> new Definition(attr.attribute(),
                            (EnumerationType) plan.type(attr.effectiveType()).known().orElseThrow()));
                }
            }
        }
        return List.copyOf(extensions.values());
    }

    private static String table(TransferPlan plan, SqlNames names, Symbol declaration, String path) {
        if (names.hasClass(path)) return names.storedClass(path);
        String model = model(plan, declaration).name().value();
        var parent = plan.symbol(new SymbolRef(plan.snapshotId(), declaration.owner().orElseThrow())).known().orElseThrow();
        String local = declaration.name().value();
        String table;
        if (declaration instanceof DomainSymbol) {
            table = names.table(model, parent instanceof ModelSymbol ? null : parent.name().value(), local);
        } else {
            var object = plan.object(new SymbolRef(plan.snapshotId(), parent.id())).orElseThrow();
            String topic = object.topic().map(id -> plan.topic(id).orElseThrow().name().declared().last()).orElse(null);
            table = names.secondaryTable(model, topic, parent.name().value(), local);
        }
        if (Ili2dbLayout.reservedTable(table, false) || Ili2dbLayout.reservedTable(table, true)) {
            throw DbMapping.unsupported("enumeration " + path + " maps to technical table " + table);
        }
        return table;
    }

    private static ModelSymbol model(TransferPlan plan, Symbol symbol) {
        while (!(symbol instanceof ModelSymbol)) {
            symbol = plan.symbol(new SymbolRef(plan.snapshotId(), symbol.owner().orElseThrow())).known().orElseThrow();
        }
        return (ModelSymbol) symbol;
    }

    static String name(TransferPlan plan, Symbol symbol) {
        return symbol.owner().map(id -> name(plan, plan.symbol(new SymbolRef(plan.snapshotId(), id)).known().orElseThrow())
                + "." + symbol.name().value()).orElseGet(() -> symbol.name().value());
    }
}
