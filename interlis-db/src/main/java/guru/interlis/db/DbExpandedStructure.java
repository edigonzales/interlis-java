package guru.interlis.db;

import guru.interlis.db.DbMapping.Column;
import guru.interlis.db.DbMapping.Kind;
import guru.interlis.model.CardinalityUpper;
import guru.interlis.model.CollectionKind;
import guru.interlis.model.CollectionType;
import guru.interlis.model.Modifier;
import guru.interlis.model.ReferenceType;
import guru.interlis.model.SymbolKind;
import guru.interlis.model.StructureValueType;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.AttributeSlot;
import guru.interlis.transfer.TransferPlan;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.Repeated;
import guru.interlis.transfer.TransferValue.Structured;
import guru.interlis.transfer.TransferValue.Undefined;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** The ordered columns of an ili2db expanded structure or direct collection. */
record DbExpandedStructure(Optional<SymbolRef> structure, String typeName, Optional<CollectionKind> collection, List<Group> groups) {
    @FunctionalInterface
    interface ColumnName {
        String bind(String path, Kind kind, Optional<SymbolRef> target);
    }

    private static final BigInteger MAX_GROUPS = BigInteger.valueOf(5);

    record Group(String path, Optional<String> typeColumn, List<Column> fields) {
        Group {
            fields = List.copyOf(fields);
        }

        int width() { return (typeColumn.isPresent() ? 1 : 0) + fields.stream().mapToInt(Column::physicalWidth).sum(); }
    }

    DbExpandedStructure {
        groups = List.copyOf(groups);
    }

    boolean direct() { return structure.isEmpty(); }

    static boolean planned(TransferPlan plan, AttributeSlot field) {
        if (!"EXPAND".equals(DbMapping.metaText(field.attribute(), "ili2db.mapping"))) return false;
        boolean bounded = field.cardinality().upper() instanceof CardinalityUpper.Finite upper
                && upper.value().signum() > 0 && upper.value().compareTo(MAX_GROUPS) <= 0;
        if (!bounded && DbStructureShape.type(plan, field) instanceof CollectionType collection
                && !(DbMapping.directCollectionElement(plan, collection) instanceof StructureValueType)) {
            throw DbMapping.unsupported("expanded direct collection requires one to five positions at " + field.name().declared());
        }
        return bounded;
    }

    static DbExpandedStructure bind(TransferPlan plan, AttributeSlot outer, Map<SymbolRef, String> tableNames,
                                    DbInheritance inheritance, Predicate<AttributeSlot> isExpanded, ColumnName bindColumn) {
        return bind(plan, outer, tableNames, inheritance, isExpanded, bindColumn, outer.name().declared().toString(), false);
    }

    private static DbExpandedStructure bind(TransferPlan plan, AttributeSlot outer, Map<SymbolRef, String> tableNames,
                                             DbInheritance inheritance, Predicate<AttributeSlot> isExpanded, ColumnName bindColumn,
                                             String path, boolean nested) {
        var type = DbStructureShape.type(plan, outer);
        Optional<CollectionKind> collection = Optional.empty();
        int count = 1;
        if (type instanceof CollectionType repeated) {
            if (nested || !(outer.cardinality().upper() instanceof CardinalityUpper.Finite upper)
                    || upper.value().signum() <= 0 || upper.value().compareTo(MAX_GROUPS) > 0) {
                throw DbMapping.unsupported("expanded collection at " + path);
            }
            count = upper.value().intValueExact();
            collection = Optional.of(repeated.collectionKind());
            type = DbMapping.directCollectionElement(plan, repeated);
            if (!(type instanceof StructureValueType)) {
                Optional<SymbolRef> target = Optional.empty();
                if (type instanceof ReferenceType reference && !reference.external() && reference.restrictions().isEmpty()) {
                    var owner = plan.object(new SymbolRef(plan.snapshotId(), outer.attribute().owner().orElseThrow())).orElseThrow();
                    target = reference.target().map(id -> new SymbolRef(plan.snapshotId(), id)).flatMap(plan::object)
                            .filter(candidate -> candidate.kind() == SymbolKind.CLASS && candidate.topic().equals(owner.topic())
                                    && DbMapping.flatClass(plan, candidate)
                                    && inheritance.referenceTables(candidate.symbol()).equals(List.of(candidate.symbol())))
                            .map(candidate -> candidate.symbol());
                }
                var kind = target.isPresent() ? Kind.REFERENCE : DbMapping.scalarKind(type);
                if (kind != Kind.TEXT && kind != Kind.BOOLEAN && kind != Kind.INTEGER
                        && kind != Kind.BIGINT && kind != Kind.DECIMAL && kind != Kind.ENUMERATION && kind != Kind.REFERENCE) {
                    throw DbMapping.unsupported("expanded direct collection element at " + path);
                }
                var groups = new ArrayList<Group>(count);
                for (int index = 0; index < count; index++) {
                    String position = path + "[" + index + "]";
                    var field = new Column(outer, bindColumn.bind(position, kind, target), kind, Optional.of(type),
                            target, Optional.empty(), 0, 0, false, Optional.empty(), 0, Optional.empty());
                    groups.add(new Group(position, Optional.empty(), List.of(field)));
                }
                return new DbExpandedStructure(Optional.empty(), path, collection, groups);
            }
        }
        var object = DbStructureShape.target(plan, type)
                .filter(target -> target.kind() == SymbolKind.STRUCTURE && !target.modifiers().contains(Modifier.ABSTRACT))
                .orElseThrow(() -> DbMapping.unsupported("expanded structure at " + path));
        String typeName = tableNames.get(object.symbol());
        if (typeName == null) throw DbMapping.unsupported("expanded structure type at " + path);
        var groups = new ArrayList<Group>(count);
        for (int index = 0; index < count; index++) {
            String position = path + "[" + index + "]";
            String marker = bindColumn.bind(position + "._type", Kind.TEXT, Optional.empty());
            var fields = new ArrayList<Column>();
            for (var slot : object.slots()) {
                if (!(slot instanceof AttributeSlot field) || field.attribute().transientAttribute()) continue;
                String fieldPath = position + "." + field.name().declared().last();
                if (isExpanded.test(field)) {
                    if (nested) throw DbMapping.unsupported("nested expanded structure at " + fieldPath);
                    var child = bind(plan, field, tableNames, inheritance, isExpanded, bindColumn, fieldPath, true);
                    fields.add(DbMapping.expandedColumn(plan, field, child));
                } else {
                    var column = DbMapping.structureScalar(plan, object, field);
                    fields.add(column.withName(bindColumn.bind(fieldPath, column.kind(), Optional.empty())));
                }
            }
            groups.add(new Group(position, Optional.of(marker), fields));
        }
        return new DbExpandedStructure(Optional.of(object.symbol()), typeName, collection, groups);
    }

    List<String> physicalNames() {
        var names = new ArrayList<String>(width());
        for (var group : groups) {
            group.typeColumn().ifPresent(names::add);
            for (var field : group.fields()) names.addAll(field.physicalNames());
        }
        return names;
    }

    int width() { return groups.size() * groups.getFirst().width(); }

    List<TransferValue> items(TransferValue value, String context) {
        if (value == null || value == Undefined.INSTANCE) return List.of();
        if (collection.isEmpty()) return List.of(value);
        if (!(value instanceof Repeated repeated) || repeated.kind() != collection.orElseThrow()) {
            throw new DbException("Unexpected expanded collection at " + context);
        }
        if (repeated.values().size() > groups.size()) {
            throw new DbException("Expanded collection exceeds " + groups.size() + " stored positions at " + context);
        }
        return repeated.values();
    }

    Structured checked(TransferValue value, String context) {
        if (!(value instanceof Structured item) || !structure.orElseThrow().equals(item.type())
                || item.values().keySet().stream().anyMatch(key -> groups.getFirst().fields().stream()
                        .noneMatch(field -> field.slot().symbol().equals(key)))) {
            throw new DbException("Unsupported expanded structure at " + context);
        }
        return item;
    }
}
