package guru.interlis.db;

import guru.interlis.db.DbMapping.Column;
import guru.interlis.db.DbMapping.Composition;
import guru.interlis.db.DbMapping.CompositionColumn;
import guru.interlis.db.DbMapping.EmbeddedAssociation;
import guru.interlis.db.DbMapping.DirectCollection;
import guru.interlis.db.DbMapping.SecondaryGeometry;
import guru.interlis.db.DbMapping.Table;
import guru.interlis.execution.CancellationToken;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.ModelSymbol;
import guru.interlis.model.Modifier;
import guru.interlis.model.OidRule;
import guru.interlis.model.SymbolKind;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.RoleSlot;
import guru.interlis.transfer.TopicDescriptor;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferEvent.BasketKind;
import guru.interlis.transfer.TransferEvent.Consistency;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferIdentity.BasketId;
import guru.interlis.transfer.TransferIdentity.IdOrigin;
import guru.interlis.transfer.TransferIdentity.ObjectOid;
import guru.interlis.transfer.TransferIdentity.TransferId;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferPlan;
import guru.interlis.transfer.TransferReader;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.Binary;
import guru.interlis.transfer.TransferValue.BooleanValue;
import guru.interlis.transfer.TransferValue.Enumeration;
import guru.interlis.transfer.TransferValue.NumberValue;
import guru.interlis.transfer.TransferValue.Oid;
import guru.interlis.transfer.TransferValue.Reference;
import guru.interlis.transfer.TransferValue.Repeated;
import guru.interlis.transfer.TransferValue.Structured;
import guru.interlis.transfer.TransferValue.Text;
import guru.interlis.transfer.TransferValue.Undefined;
import guru.interlis.transfer.TransferValue.XmlFragment;
import guru.interlis.transfer.TransferWriter;
import guru.interlis.xtf23.Xtf23Exception;
import guru.interlis.xtf23.Xtf23Reader;
import guru.interlis.xtf24.Xtf24Exception;
import guru.interlis.xtf24.Xtf24Reader;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static guru.interlis.db.Database.quote;
import static guru.interlis.db.Ili2dbLayout.BASKET;
import static guru.interlis.db.Ili2dbLayout.DATASET;
import static guru.interlis.db.Ili2dbLayout.T_BASKET;
import static guru.interlis.db.Ili2dbLayout.T_CREATE_DATE;
import static guru.interlis.db.Ili2dbLayout.T_DATASET_NAME;
import static guru.interlis.db.Ili2dbLayout.T_ILI_TID;
import static guru.interlis.db.Ili2dbLayout.T_LAST_CHANGE;
import static guru.interlis.db.Ili2dbLayout.T_SEQ;
import static guru.interlis.db.Ili2dbLayout.T_TYPE;
import static guru.interlis.db.Ili2dbLayout.T_USER;

final class DbTransfer {
    // The object tag is at depth four. Each structure adds an attribute tag and its value tag.
    private static final int MAX_STRUCTURE_DEPTH = (128 - 4) / 2;
    private static final GeometrySelection ALL_GEOMETRIES = new GeometrySelection(List.of(), Map.of());

    private DbTransfer() { }

    static void exportData(Database db, DbMapping mapping, List<String> requestedModels, List<String> datasets,
                           List<String> bids, List<String> requestedTopics, List<String> outputModels,
                           TransferWriter writer, CancellationToken token) throws SQLException {
        token.throwIfCancellationRequested();
        var ids = ExportIds.prepare(db, mapping, token);
        var plan = mapping.plan();
        var output = outputModels.stream().map(name -> plan.models().stream()
                .filter(model -> model.name().declared().last().equals(name)).findFirst().orElseThrow().symbol()).toList();
        if (!mapping.hasBasketColumn()) {
            checkStructureOwners(db, mapping, ExportBaskets.UNPARTITIONED, token);
            checkLinkOwners(db, mapping, ExportBaskets.UNPARTITIONED, token);
            var topics = plan.topics().stream().filter(topic -> mapping.models().contains(topic.model()))
                    .filter(topic -> !topic.abstractTopic()).map(topic -> exportTopic(mapping, topic, output)).toList();
            var exported = topics.stream().map(topic -> topic.output().model()).collect(Collectors.toSet());
            startTransfer(mapping, output, exported, writer, token);
            for (var topic : topics) {
                var bid = new BasketId(ids.basket(topic.stored()), IdOrigin.SYNTHETIC);
                writeBasket(db, mapping, ids, topic, 0, bid, DbDomains.read(plan, topic.stored(), null, bid.value()),
                        writer, token);
            }
            writer.write(new TransferEvent.EndTransfer(), token);
            return;
        }
        var topics = plan.topics().stream().filter(topic -> mapping.models().contains(topic.model()))
                .collect(Collectors.toMap(topic -> topic.name().declared().toString(), Function.identity()));
        ExportBaskets selection;
        if (!requestedTopics.isEmpty()) {
            for (var name : requestedTopics) {
                if (!topics.containsKey(name)) throw new DbException("Unknown topic in the selected models: " + name);
            }
            selection = ExportBaskets.byValues("topic", requestedTopics);
        } else if (!bids.isEmpty()) {
            selection = ExportBaskets.byValues(T_ILI_TID, bids);
        } else if (!datasets.isEmpty()) {
            var datasetIds = new ArrayList<Long>();
            for (String dataset : datasets) {
                token.throwIfCancellationRequested();
                datasetIds.add(DbDatasetWrite.findDataset(db, dataset)
                        .orElseThrow(() -> new DbException("Dataset does not exist: " + dataset)));
            }
            selection = ExportBaskets.byValues("dataset", datasetIds);
        } else {
            var modelNames = mapping.crsPair().isPresent() ? requestedModels : mapping.models().stream()
                    .map(ref -> plan.model(ref).orElseThrow().name().declared().last()).toList();
            selection = ExportBaskets.byModels(modelNames);
        }
        var selectedNames = requestedTopics.isEmpty() ? selectedBasketTopics(db, selection, bids, token) : requestedTopics;
        var selectedTopics = new HashMap<String, ExportTopic>();
        for (var name : selectedNames) {
            var stored = requestedTopics.isEmpty() ? selectedTopic(topics, name) : topics.get(name);
            selectedTopics.put(name, exportTopic(mapping, stored, output));
        }
        if (selectedTopics.isEmpty()) {
            throw new DbException(!datasets.isEmpty() ? "Dataset has no baskets: " + String.join(", ", datasets)
                    : "No baskets in the selected models: " + String.join(", ", requestedModels));
        }
        var exported = selectedTopics.values().stream().map(topic -> topic.output().model()).collect(Collectors.toSet());
        checkStructureOwners(db, mapping, selection, token);
        checkLinkOwners(db, mapping, selection, token);
        checkHierarchyTopics(db, mapping, selection, token);
        checkExternalExportReferences(db, mapping, selection, token);
        String sql = "SELECT " + db.rowId() + ", topic, " + T_ILI_TID + ", domains FROM export_baskets ORDER BY " + db.rowId();
        try (var statement = selection.prepare(db, sql)) {
            fetchInPages(db, statement);
            try (var rows = statement.executeQuery()) {
                startTransfer(mapping, output, exported, writer, token);
                while (rows.next()) {
                    token.throwIfCancellationRequested();
                    var topicName = rows.getString(2);
                    var stored = selectedTopic(topics, topicName);
                    var topic = selectedTopics.get(topicName);
                    String domains = rows.getString(4);
                    long basketId = rows.getLong(1);
                    var storedBid = storedBid(rows.getString(3));
                    if (storedBid.isEmpty() && hasStableBasketOid(stored)) {
                        throw new DbException("Missing stable basket OID in " + topicName + " (SQL ID " + basketId + ")");
                    }
                    var bid = storedBid.map(value -> new BasketId(value, IdOrigin.SOURCE))
                            .orElseGet(() -> new BasketId(Long.toString(basketId), IdOrigin.SYNTHETIC));
                    var bindings = DbDomains.read(plan, stored, domains, bid.value());
                    writeBasket(db, mapping, ids, topic, basketId, bid, bindings, writer, token);
                }
            }
        }
        writer.write(new TransferEvent.EndTransfer(), token);
    }

    private static Set<String> selectedBasketTopics(Database db, ExportBaskets selection, List<String> bids,
                                                    CancellationToken token) throws SQLException {
        Set<String> selectedNames = new LinkedHashSet<>();
        var missing = new LinkedHashSet<>(bids);
        String modelQuery = bids.isEmpty() ? "SELECT DISTINCT topic FROM export_baskets"
                : "SELECT topic, " + T_ILI_TID + " FROM export_baskets ORDER BY " + db.rowId();
        try (var statement = selection.prepare(db, modelQuery)) {
            fetchInPages(db, statement);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    token.throwIfCancellationRequested();
                    if (!bids.isEmpty() && !missing.remove(rows.getString(2))) {
                        throw new DbException("Ambiguous basket BID: " + rows.getString(2));
                    }
                    selectedNames.add(rows.getString(1));
                }
            }
        }
        if (!missing.isEmpty()) throw new DbException("Basket does not exist: " + missing.getFirst());
        return selectedNames;
    }

    private record ExportBaskets(String condition, List<?> parameters) {
        private static final ExportBaskets UNPARTITIONED = new ExportBaskets("", List.of());

        static ExportBaskets byValues(String column, List<?> values) {
            return new ExportBaskets(column + " IN (" + String.join(", ", Collections.nCopies(values.size(), "?")) + ")", values);
        }

        static ExportBaskets byModels(List<String> models) {
            var parameters = new ArrayList<String>();
            for (String model : models) {
                String prefix = model + ".";
                parameters.add(prefix);
                parameters.add(prefix);
            }
            return new ExportBaskets(String.join(" OR ",
                    Collections.nCopies(models.size(), "substr(topic, 1, length(?)) = ?")), parameters);
        }

        PreparedStatement prepare(Database db, String sql, Object... values) throws SQLException {
            String prefix = condition.isEmpty() ? "" : "WITH export_baskets AS (SELECT "
                    + db.rowId() + ", topic, " + T_ILI_TID + ", domains FROM " + db.technicalTable(BASKET)
                    + " WHERE " + condition + ") ";
            var statement = db.connection().prepareStatement(prefix + sql);
            try {
                int index = 1;
                for (var parameter : parameters) statement.setObject(index++, parameter);
                for (var value : values) statement.setObject(index++, value);
                return statement;
            } catch (SQLException error) {
                try {
                    statement.close();
                } catch (SQLException closeError) {
                    error.addSuppressed(closeError);
                }
                throw error;
            }
        }
    }

    private static void startTransfer(DbMapping mapping, List<SymbolRef> output, Set<SymbolRef> exported,
                                      TransferWriter writer, CancellationToken token) {
        var plan = mapping.plan();
        boolean ili23 = mapping.version() == LanguageVersion.ILI23;
        var header = output.isEmpty() ? mapping.models().stream().filter(exported::contains) : output.stream();
        var declarations = header.map(ref -> {
            var model = plan.model(ref).orElseThrow();
            var symbol = (ModelSymbol) plan.symbol(ref).known().orElseThrow();
            return new TransferEvent.ModelDeclaration(ref, mapping.version(),
                    ili23 ? Optional.of(model.modelVersion()) : Optional.empty(),
                    ili23 ? Optional.of(symbol.issuer()) : Optional.empty());
        }).toList();
        writer.write(new TransferEvent.StartTransfer(Optional.empty(), Optional.of("interlis-db"), Optional.empty(), declarations), token);
    }

    private record ExportIds(String prefix, String rowId) {
        static ExportIds prepare(Database db, DbMapping mapping, CancellationToken token) throws SQLException {
            var reserved = new HashSet<String>();
            var tables = new ArrayList<String>();
            if (mapping.hasBasketColumn()) tables.add(db.technicalTable(BASKET));
            mapping.tables().stream().filter(table -> table.hasTidColumn() && table.carriesObjectId() && !table.uuidIdentity())
                    .map(table -> db.table(table.name())).forEach(tables::add);
            for (var table : tables) {
                token.throwIfCancellationRequested();
                try (var statement = db.connection().prepareStatement("SELECT " + T_ILI_TID + " FROM " + table
                        + " WHERE " + T_ILI_TID + " LIKE 'dbid%'")) {
                    fetchInPages(db, statement);
                    try (var rows = statement.executeQuery()) {
                        while (rows.next()) {
                            token.throwIfCancellationRequested();
                            var value = rows.getString(1);
                            int dot = value.indexOf('.');
                            if (dot > 0) reserved.add(value.substring(0, dot + 1));
                        }
                    }
                }
            }
            int index = 0;
            while (reserved.contains("dbid" + index + ".")) index++;
            return new ExportIds("dbid" + index + ".", db.rowId());
        }

        String basket(TopicDescriptor topic) {
            return prefix + "b." + topic.name().declared();
        }

        IdOrigin origin(String id) {
            return id.startsWith(prefix) ? IdOrigin.SYNTHETIC : IdOrigin.SOURCE;
        }

        String tid(Table table, String alias) {
            if (table.oidDomain().isPresent()) return tidExpression(table, alias);
            String name = java.util.HexFormat.of().formatHex(table.name().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String generated = "'" + prefix + "o." + name + ".' || CAST(" + alias + "." + rowId + " AS text)";
            return table.hasTidColumn() ? "COALESCE(NULLIF(" + tidExpression(table, alias) + ", ''), " + generated + ")"
                    : generated;
        }
    }

    private static String basketField(DbMapping mapping, String alias) {
        // Keep the row cursor shape for schemas with no physical basket partition.
        return mapping.hasBasketColumn() ? alias + "." + T_BASKET : "0";
    }

    private static TopicDescriptor selectedTopic(Map<String, TopicDescriptor> topics, String name) {
        var topic = topics.get(name);
        if (topic == null) throw new DbException("Basket topic is outside the selected model: " + name);
        if (topic.abstractTopic()) throw new DbException("Basket uses an abstract topic: " + name);
        return topic;
    }

    private record ExportTopic(TopicDescriptor stored, TopicDescriptor output, boolean projected) {
        SymbolRef rowTopic() { return (projected ? stored : output).symbol(); }
    }

    private static ExportTopic exportTopic(DbMapping mapping, TopicDescriptor stored, List<SymbolRef> outputModels) {
        if (outputModels.isEmpty() || outputModels.contains(stored.model())) return new ExportTopic(stored, stored, false);
        var plan = mapping.plan();
        var canonical = plan.model(stored.model()).orElseThrow().name().canonical();
        for (var model : outputModels) {
            if (plan.model(model).orElseThrow().name().canonical().equals(canonical)) {
                return new ExportTopic(stored, mapping.translations().outputTopic(stored, model), false);
            }
        }
        return new ExportTopic(stored, DbBaseProjection.topic(plan, stored, outputModels), true);
    }

    private static void writeBasket(Database db, DbMapping mapping, ExportIds ids, ExportTopic topic, long basketId,
                                    BasketId bid, List<TransferEvent.DomainBinding> bindings, TransferWriter writer,
                                    CancellationToken token) throws SQLException {
        var stableOid = basketOid(mapping, topic.output(), bid);
        if (topic.projected() && (!bindings.isEmpty() || mapping.crsPair().isPresent())) {
            throw DbMapping.unsupported("base-model export with CRS bindings in " + topic.stored().name().declared());
        }
        writer.write(new TransferEvent.StartBasket(bid, topic.output().symbol(), List.of(), BasketKind.FULL,
                Consistency.COMPLETE, Optional.empty(), Optional.empty(), stableOid, bindings), token);
        var selection = new GeometrySelection(bindings,
                mapping.crsPair().map(pair -> pair.epsgCodes(topic.rowTopic())).orElse(Map.of()));
        var projection = topic.projected() ? new DbBaseProjection(mapping, topic.output()) : null;
        for (var table : mapping.tables()) {
            if (table.object().kind() == SymbolKind.STRUCTURE) {
                DbDatasetWrite.checkDirectCollectionOwners(db, mapping, table, "= ?", basketId, token);
                if (table.hasDiscriminator()) checkStructureHierarchy(db, mapping, ids, table, basketId, token);
            }
            if (table.subtype() || table.object().topic().filter(declared -> mapping.includesTopic(topic.rowTopic(), declared)).isEmpty()) {
                continue;
            }
            if (table.hasDiscriminator() && table.object().kind() != SymbolKind.STRUCTURE && !mapping.isEmbeddedLink(table)) {
                writeHierarchyObjects(db, mapping, ids, table, basketId, bid, topic, selection, projection, writer, token);
            } else if (table.object().transferable() && !mapping.isEmbeddedLink(table)) {
                writeObjects(db, mapping, ids, table, basketId, bid, topic, selection, projection, writer, token);
            }
        }
        if (projection != null) projection.requireReferenceTargets(bid, token);
        writer.write(new TransferEvent.EndBasket(bid), token);
    }

    private record GeometrySelection(List<TransferEvent.DomainBinding> domains, Map<SymbolRef, Integer> epsgCodes) {
        boolean active(Column column) {
            return (domains.isEmpty() || DbDomains.active(column, domains))
                    && epsgCodes.getOrDefault(column.slot().symbol(), column.epsgCode()) == column.epsgCode();
        }
    }

    private static void writeObjects(Database db, DbMapping mapping, ExportIds ids, Table table, long basketId, BasketId bid,
                                     ExportTopic topic, GeometrySelection selection, DbBaseProjection projection,
                                     TransferWriter writer, CancellationToken token) throws SQLException {
        var alternate = mapping.crsPair().flatMap(pair -> pair.alternateClass(topic.rowTopic(), table.object().symbol()));
        var projections = new StringJoiner(", ").add("obj." + db.rowId());
        if (table.carriesObjectId()) {
            projections.add(ids.tid(table, "obj"));
        }
        var from = new StringBuilder(db.table(table.name())).append(" obj");
        String basketField = basketField(mapping, "obj");
        appendColumns(db, mapping, ids, table, "obj", projections, from);
        var links = mapping.linkFields(table.object().symbol());
        appendEmbeddedLinks(db, mapping, ids, links, "obj", projections, from);
        String sql = "SELECT " + projections + " FROM " + from
                + " WHERE " + basketField + " = ? ORDER BY obj." + db.rowId();
        try (var collections = new DirectCollectionRows(db, mapping, ids, token);
             var structures = new StructureRows(db, mapping, ids, basketId, topic.rowTopic(), token, collections);
             var statement = db.connection().prepareStatement(sql)) {
            collections.open(table, basketId);
            for (var composition : mapping.compositionsForParent(table.object().symbol())) {
                structures.open(composition);
            }
            fetchInPages(db, statement);
            statement.setLong(1, basketId);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    token.throwIfCancellationRequested();
                    String ownerTid = table.carriesObjectId() ? identifier(rows.getString(2), "TID", table.name()) : null;
                    int start = table.carriesObjectId() ? 3 : 2;
                    var values = readFields(db, mapping, ids, rows, start, table, ownerTid, selection);
                    readEmbeddedLinks(db, mapping, ids, rows, start + projectionSize(mapping, table), links, ownerTid, values, structures);
                    structures.readFor(rows.getLong(1), ownerTid, values, table.object().symbol());
                    collections.readFor(rows.getLong(1), ownerTid, table.object().symbol(), values);
                    var identity = objectIdentity(mapping, ids, table, bid, ownerTid);
                    var data = alternate.isPresent()
                            ? new Structured(alternate.orElseThrow().symbol(),
                                    mapping.crsPair().orElseThrow().alternateValues(table.object().symbol(), values))
                            : new Structured(table.object().symbol(), values);
                    var object = new TransferObject(identity, data);
                    writeObject(mapping, writer, topic, projection, object, ownerTid, rows.getLong(1), token);
                }
                structures.requireExhausted();
                collections.requireExhausted();
            }
        }
    }

    private static void appendEmbeddedLinks(Database db, DbMapping mapping, ExportIds ids, List<EmbeddedAssociation> links,
                                            String owner, StringJoiner projections, StringBuilder from) {
        for (int index = 0; index < links.size(); index++) {
            var association = links.get(index);
            var link = mapping.table(association.object().symbol());
            String alias = "link" + index;
            from.append(" LEFT JOIN ").append(db.table(link.name())).append(' ').append(alias)
                    .append(" ON ").append(alias).append('.').append(linkOwnerColumn(link, association))
                    .append(" = ").append(owner).append('.').append(db.rowId())
                    .append(" AND ").append(basketField(mapping, alias))
                    .append(" = ").append(basketField(mapping, owner));
            projections.add(alias + "." + db.rowId());
            appendColumns(db, mapping, ids, link, alias, projections, from);
        }
    }

    private static void readEmbeddedLinks(Database db, DbMapping mapping, ExportIds ids, ResultSet rows, int next,
                                          List<EmbeddedAssociation> links, String ownerTid,
                                          Map<SymbolRef, TransferValue> values, StructureRows structures)
            throws SQLException {
        for (var association : links) {
            var link = mapping.table(association.object().symbol());
            if (rows.getObject(next) != null) {
                var fields = readFields(db, mapping, ids, rows, next + 1, link, ownerTid);
                long linkId = rows.getLong(next);
                var linkType = link.object().symbol();
                structures.collections.readByOwner(link, linkId, ownerTid, linkType, fields);
                structures.readNested(linkType, linkId, ownerTid, 1, fields);
                var owner = (Reference) fields.remove(association.ownerRole().slot().symbol());
                var role = association.role().symbol();
                if (owner.orderPosition().isPresent()) {
                    fields.put(role, withOrderPosition((Reference) fields.get(role), owner.orderPosition()));
                }
                values.put(role, fields.size() == 1 ? fields.get(role) : new Structured(link.object().symbol(), fields));
            }
            next += 1 + projectionSize(mapping, link);
        }
    }

    private static Reference withOrderPosition(Reference reference, Optional<BigInteger> position) {
        return new Reference(reference.target(), reference.targetBasket(), reference.external(), position);
    }

    private static void writeHierarchyObjects(Database db, DbMapping mapping, ExportIds ids, Table root, long basketId,
                                               BasketId bid, ExportTopic topic, GeometrySelection selection,
                                               DbBaseProjection projection, TransferWriter writer, CancellationToken token)
            throws SQLException {
        boolean hasTid = root.carriesObjectId();
        var fields = new StringJoiner(", ").add("obj." + db.rowId());
        if (hasTid) fields.add(ids.tid(root, "obj"));
        fields.add("obj." + T_TYPE);
        var from = new StringBuilder(db.table(root.name())).append(" obj");
        appendColumns(db, mapping, ids, root, "obj", fields, from);
        var links = mapping.linkFields(root.object().symbol());
        appendEmbeddedLinks(db, mapping, ids, links, "obj", fields, from);
        String sql = "SELECT " + fields + " FROM " + from + " WHERE " + basketField(mapping, "obj")
                + " = ? ORDER BY obj." + db.rowId();
        try (var fragments = new HierarchyRows(db, mapping, ids, basketId, token);
             var collections = new DirectCollectionRows(db, mapping, ids, token);
             var structures = new StructureRows(db, mapping, ids, basketId, topic.rowTopic(), token, collections);
             var statement = db.connection().prepareStatement(sql)) {
            fragments.open(root, true);
            for (var part : mapping.hierarchy(root)) {
                collections.open(part, basketId);
                for (var composition : mapping.compositionsForParent(part.object().symbol())) {
                    structures.open(composition);
                }
            }
            fetchInPages(db, statement);
            statement.setLong(1, basketId);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    token.throwIfCancellationRequested();
                    long id = rows.getLong(1);
                    int field = 2;
                    String tid = hasTid ? identifier(rows.getString(field++), "TID", root.name()) : null;
                    var actual = mapping.concreteType(root, rows.getString(field++), id, topic.rowTopic());
                    var values = readFields(db, mapping, ids, rows, field, root, tid, selection, actual.object().symbol());
                    readEmbeddedLinks(db, mapping, ids, rows, field + projectionSize(mapping, root), links, tid, values, structures);
                    fragments.readFor(actual, id, tid, values, structures);
                    structures.readFor(id, tid, values, actual.object().symbol());
                    collections.readFor(id, tid, actual.object().symbol(), values);
                    mapping.extendedFields(actual.object().symbol()).forEach((base, effective) -> {
                        var value = values.remove(base);
                        if (value != null) values.put(effective, value);
                    });
                    var identity = objectIdentity(mapping, ids, root, bid, tid);
                    var alternate = mapping.crsPair().flatMap(pair -> pair.alternateClass(topic.rowTopic(), actual.object().symbol()));
                    var data = alternate.isPresent()
                            ? new Structured(alternate.orElseThrow().symbol(),
                                    mapping.crsPair().orElseThrow().alternateValues(actual.object().symbol(), values))
                            : new Structured(actual.object().symbol(), values);
                    var object = new TransferObject(identity, data);
                    writeObject(mapping, writer, topic, projection, object, tid, id, token);
                }
                fragments.requireExhausted();
                structures.requireExhausted();
                collections.requireExhausted();
            }
        }
    }

    private static void checkStructureHierarchy(Database db, DbMapping mapping, ExportIds ids, Table root, long basketId,
                                                CancellationToken token) throws SQLException {
        // Composition cursors visit structures in owner and sequence order. Check the complete
        // hierarchy in ID order first, including subtype fragments without reachable owners.
        String sql = "SELECT " + db.rowId() + ", " + T_TYPE + " FROM " + db.table(root.name()) + " obj"
                + " WHERE " + basketField(mapping, "obj") + " = ? ORDER BY " + db.rowId();
        try (var fragments = new HierarchyRows(db, mapping, ids, basketId, token);
             var statement = db.connection().prepareStatement(sql)) {
            fragments.open(root, false);
            fetchInPages(db, statement);
            statement.setLong(1, basketId);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    token.throwIfCancellationRequested();
                    long id = rows.getLong(1);
                    fragments.verifyFor(mapping.concreteType(root, rows.getString(2), id), id);
                }
                fragments.requireExhausted();
            }
        }
    }

    /** Moves each fragment cursor forward in the root's T_Id order and validates its membership. */
    private static final class HierarchyRows implements AutoCloseable {
        private final Database db;
        private final DbMapping mapping;
        private final ExportIds ids;
        private final long basketId;
        private final CancellationToken token;
        private final List<PreparedStatement> statements = new ArrayList<>();
        private final Map<Table, Fragment> fragments = new LinkedHashMap<>();

        HierarchyRows(Database db, DbMapping mapping, ExportIds ids, long basketId, CancellationToken token) {
            this.db = db;
            this.mapping = mapping;
            this.ids = ids;
            this.basketId = basketId;
            this.token = token;
        }

        void open(Table root, boolean includeFields) throws SQLException {
            // A separate ordered query per subtype avoids a join of unbounded width for deep hierarchies.
            for (var part : mapping.hierarchy(root)) {
                if (!part.subtype()) continue;
                token.throwIfCancellationRequested();
                var fields = new StringJoiner(", ").add("part." + db.rowId()).add(basketField(mapping, "part"));
                var from = new StringBuilder(db.table(part.name())).append(" part LEFT JOIN ")
                        .append(db.table(root.name())).append(" root ON root.").append(db.rowId())
                        .append(" = part.").append(db.rowId());
                var links = includeFields ? mapping.linkFields(part.object().symbol()) : List.<EmbeddedAssociation>of();
                if (includeFields) {
                    appendColumns(db, mapping, ids, part, "part", fields, from);
                    appendEmbeddedLinks(db, mapping, ids, links, "part", fields, from);
                }
                String sql = "SELECT " + fields + " FROM " + from + " WHERE " + basketField(mapping, "part")
                        + " = ? OR " + basketField(mapping, "root") + " = ? ORDER BY part." + db.rowId();
                var statement = db.connection().prepareStatement(sql);
                statements.add(statement);
                fetchInPages(db, statement);
                statement.setLong(1, basketId);
                statement.setLong(2, basketId);
                fragments.put(part, new Fragment(part, links, statement.executeQuery()));
            }
        }

        void readFor(DbMapping.ObjectStorage actual, long id, String tid, Map<SymbolRef, TransferValue> values,
                     StructureRows structures) throws SQLException {
            for (var part : actual.rows()) {
                if (part.subtype()) fragments.get(part).readFor(id, tid, values, actual.object().symbol(), structures);
            }
        }

        void verifyFor(DbMapping.ObjectStorage actual, long id) throws SQLException {
            for (var part : actual.rows()) {
                if (!part.subtype()) continue;
                var fragment = fragments.get(part);
                fragment.requireRow(id);
                fragment.advance();
            }
        }

        void requireExhausted() {
            for (var fragment : fragments.values()) {
                if (fragment.available) throw fragment.unexpected();
            }
        }

        @Override
        public void close() throws SQLException {
            closeStatements(statements);
        }

        private final class Fragment {
            private final Table table;
            private final List<EmbeddedAssociation> links;
            private final ResultSet rows;
            private boolean available;
            private long id;

            Fragment(Table table, List<EmbeddedAssociation> links, ResultSet rows) throws SQLException {
                this.table = table;
                this.links = links;
                this.rows = rows;
                advance();
            }

            void readFor(long rootId, String tid, Map<SymbolRef, TransferValue> values, SymbolRef actual,
                         StructureRows structures) throws SQLException {
                requireRow(rootId);
                values.putAll(readFields(db, mapping, ids, rows, 3, table, tid, ALL_GEOMETRIES, actual));
                if (!links.isEmpty()) {
                    readEmbeddedLinks(db, mapping, ids, rows, 3 + projectionSize(mapping, table), links, tid, values, structures);
                }
                advance();
            }

            private void requireRow(long rootId) throws SQLException {
                if (available && id < rootId) throw unexpected();
                if (!available || id != rootId) {
                    throw new DbException("Missing inheritance fragment in " + table.name() + " for T_Id " + rootId);
                }
                if (rows.getLong(2) != basketId) {
                    throw new DbException("Inheritance fragment in " + table.name() + " belongs to a different basket"
                            + " for T_Id " + rootId);
                }
            }

            private void advance() throws SQLException {
                token.throwIfCancellationRequested();
                available = rows.next();
                if (available) id = rows.getLong(1);
            }

            private DbException unexpected() {
                return new DbException("Unexpected or orphan inheritance fragment in " + table.name() + " for T_Id " + id);
            }
        }
    }

    private static void checkHierarchyTopics(Database db, DbMapping mapping, ExportBaskets selection, CancellationToken token)
            throws SQLException {
        for (var table : mapping.tables()) {
            if (table.object().kind() == SymbolKind.STRUCTURE || (!table.hasDiscriminator() && !table.subtype())) continue;
            token.throwIfCancellationRequested();
            String sql = "SELECT obj." + db.rowId() + " FROM " + db.table(table.name())
                    + " obj JOIN export_baskets basket ON basket." + db.rowId() + " = obj." + T_BASKET
                    + " WHERE basket.topic NOT IN " + topicNames(mapping, table) + " LIMIT 1";
            try (var statement = selection.prepare(db, sql)) {
                try (var rows = statement.executeQuery()) {
                    if (rows.next()) {
                        throw new DbException("Inheritance row in " + table.name()
                                + " belongs to a different topic for T_Id " + rows.getLong(1));
                    }
                }
            }
        }
    }

    private static void appendColumns(Database db, DbMapping mapping, ExportIds ids, Table table, String alias,
                                      StringJoiner projections, StringBuilder from) {
        int refIndex = 0;
        for (var column : table.columnBindings().toList()) {
            String field = alias + "." + quote(column.name());
            switch (column.kind()) {
                case POINT, POLYLINE, SURFACE, MULTIPOINT, MULTICURVE, MULTISURFACE ->
                        projections.add(db.geometryProjection(field, column));
                case BINARY -> projections.add(binaryProjection(db, mapping, column, field));
                case XML -> projections.add(db.xmlProjection(field));
                case REFERENCE ->
                        appendReference(db, mapping, ids, column, alias, alias + "ref" + refIndex++, projections, from);
                default -> {
                    if (column.jsonStructure().isPresent() || (db.gpkg() && column.array().isPresent())) {
                        projections.add(db.jsonProjection(field));
                    } else if (column.array().filter(DbArray::temporal).isPresent()) {
                        projections.add("CAST(" + field + " AS text[])");
                    } else {
                        column.physicalNames().forEach(name -> projections.add(alias + "." + quote(name)));
                    }
                    if (column.array().flatMap(DbArray::idTarget).isPresent()) projections.add(basketField(mapping, alias));
                }
            }
        }
        for (var geometry : table.secondaryGeometries()) {
            String field = "fragment." + quote(geometry.column().name());
            String lookup = " FROM " + db.table(geometry.table()) + " fragment WHERE fragment." + db.rowId()
                    + " = " + alias + "." + db.rowId();
            projections.add("(SELECT " + basketField(mapping, "fragment") + " = " + basketField(mapping, alias) + lookup + ")");
            projections.add("(SELECT " + db.geometryProjection(field, geometry.column()) + lookup + ")");
        }
    }

    private static String binaryProjection(Database db, DbMapping mapping, Column column, String field) {
        return column.scalarText(mapping.schemaOptions()) ? db.xmlProjection(field) : db.binaryProjection(field);
    }

    private static void appendReference(Database db, DbMapping mapping, ExportIds ids, Column column,
                                        String alias, String ref, StringJoiner projections, StringBuilder from) {
        String field = alias + "." + quote(column.name());
        SymbolRef declared = column.target().orElseThrow();
        var target = mapping.table(column.targetRelation());
        var root = mapping.referenceRoot(column);
        from.append(" LEFT JOIN ").append(db.table(root.name())).append(' ').append(ref)
                .append(" ON ").append(ref).append('.').append(db.rowId()).append(" = ").append(field);
        String targetBasket = basketField(mapping, ref);
        String sourceBasket = basketField(mapping, alias);
        String baskets = db.technicalTable(BASKET);
        if (column.external() && mapping.hasBasketColumn()) {
            from.append(" AND EXISTS (SELECT 1 FROM ").append(baskets).append(" dst WHERE dst.")
                    .append(db.rowId()).append(" = ").append(targetBasket);
            from.append(" AND dst.topic IN ").append(topicNames(mapping, declared)).append(')');
        } else {
            from.append(" AND ").append(targetBasket).append(" = ").append(sourceBasket);
        }
        if (!target.equals(root)) {
            // Keep one outer join per reference within SQLite's join limit.
            String fragment = ref + "part";
            from.append(" AND EXISTS (SELECT 1 FROM ").append(db.table(target.name())).append(' ').append(fragment)
                    .append(" WHERE ").append(fragment).append('.').append(db.rowId()).append(" = ")
                    .append(ref).append('.').append(db.rowId())
                    .append(" AND ").append(basketField(mapping, fragment)).append(" = ")
                    .append(targetBasket).append(')');
        }
        projections.add(field).add(ids.tid(root, ref));
        if (root.hasDiscriminator()) projections.add(ref + "." + T_TYPE);
        if (projectsTargetBid(mapping, column)) {
            if (mapping.hasBasketColumn()) {
                projections.add("CASE WHEN " + targetBasket + " <> " + sourceBasket + " THEN (SELECT basket."
                        + T_ILI_TID + " FROM " + baskets + " basket WHERE basket." + db.rowId() + " = "
                        + targetBasket + ") END");
            } else {
                var topic = root.object().topic().flatMap(mapping.plan()::topic).orElseThrow();
                projections.add("'" + ids.basket(topic) + "'");
            }
        }
        column.positionColumn().ifPresent(position -> projections.add(alias + "." + quote(position)));
    }

    private static void checkExternalExportReferences(Database db, DbMapping mapping, ExportBaskets selection, CancellationToken token)
            throws SQLException {
        for (var table : mapping.tables()) {
            for (var column : table.columns()) {
                checkExternalExportReference(db, mapping, selection, table.name(), column, token);
            }
            for (var collection : table.directCollections()) {
                for (var element : collection.columns()) {
                    checkExternalExportReference(db, mapping, selection, collection.table(), element, token);
                }
            }
        }
    }

    private static void checkExternalExportReference(Database db, DbMapping mapping, ExportBaskets selection,
                                                     String sourceTable, Column column, CancellationToken token)
            throws SQLException {
        var array = column.array().filter(binding -> binding.external() && binding.idTarget().isPresent());
        if (array.isEmpty() && (column.kind() != DbMapping.Kind.REFERENCE || !column.external())) return;
        token.throwIfCancellationRequested();
        String baskets = db.technicalTable(BASKET);
        var root = array.flatMap(DbArray::idTarget).map(mapping::table).orElseGet(() -> mapping.referenceRoot(column));
        String field = "obj." + quote(column.name());
        String arrayJoin = array.isPresent() ? db.referenceArrayJoin(field) : "";
        String targetId = array.isPresent() ? db.referenceArrayElement() : field;
        String targetTid = root.hasTidColumn() ? tidExpression(root, "ref") : "NULL";
        String sql = "SELECT DISTINCT ref." + db.rowId() + ", " + targetTid + ", dst." + T_ILI_TID
                + " FROM " + db.table(sourceTable) + " obj JOIN export_baskets src"
                + " ON src." + db.rowId() + " = obj." + T_BASKET + arrayJoin + " JOIN " + db.table(root.name())
                + " ref ON ref." + db.rowId() + " = " + targetId + " JOIN " + baskets
                + " dst ON dst." + db.rowId() + " = ref." + T_BASKET
                + " WHERE dst." + db.rowId() + " NOT IN (SELECT " + db.rowId() + " FROM export_baskets)";
        String context = column.slot().name().declared().toString();
        try (var statement = selection.prepare(db, sql)) {
            fetchInPages(db, statement);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    token.throwIfCancellationRequested();
                    String tid = storedTid(root, identifier(rows.getString(2), "reference target TID", context));
                    var bid = mapping.version() == LanguageVersion.ILI23
                            ? storedBid(rows.getString(3)) : Optional.<String>empty();
                    var resolved = array.isPresent()
                            ? findReference(db, mapping, root.object().symbol(), root, tid, bid, context)
                            : findReference(db, mapping, column, tid, bid);
                    if (resolved == null || resolved.id() != rows.getLong(1)
                            || hasExportedTid(db, mapping, selection, tid, token)) {
                        throw new DbException("Cannot export external reference to " + tid
                                + " outside the selected baskets at " + context);
                    }
                }
            }
        }
    }

    private static boolean hasExportedTid(Database db, DbMapping mapping, ExportBaskets selection, String tid, CancellationToken token)
            throws SQLException {
        for (var table : mapping.tables()) {
            if (!table.hasTidColumn() || table.object().kind() == SymbolKind.STRUCTURE) continue;
            token.throwIfCancellationRequested();
            String sql = "SELECT 1 FROM " + db.table(table.name())
                    + " obj JOIN export_baskets basket ON basket." + db.rowId() + " = obj." + T_BASKET
                    + " WHERE basket.topic IN " + topicNames(mapping, table)
                    + " AND " + tidExpression(table, "obj") + " = ? LIMIT 1";
            try (var statement = selection.prepare(db, sql, tid)) {
                try (var rows = statement.executeQuery()) {
                    if (rows.next()) return true;
                }
            }
        }
        return false;
    }

    private static StoredObject findReference(Database db, DbMapping mapping, Column column,
                                              String tid, Optional<String> bid) throws SQLException {
        var declared = column.target().orElseThrow();
        StoredObject result = null;
        for (var target : mapping.referenceTables(declared)) {
            var match = findReference(db, mapping, declared, target, tid, bid, column.slot().name().declared().toString());
            if (match == null) continue;
            if (result != null) throw ambiguousTarget(tid, column.slot().name().declared().toString());
            result = match;
        }
        return result;
    }

    private static StoredObject findReference(Database db, DbMapping mapping, SymbolRef declared, Table target,
                                              String tid, Optional<String> bid, String context) throws SQLException {
        var root = mapping.rootTable(target.object().symbol());
        if (!root.hasTidColumn() || !mapping.hasBasketColumn() && bid.isPresent()) return null;
        String discriminator = root.hasDiscriminator() ? ", ref." + T_TYPE : "";
        String fragment = target.equals(root) ? "" : " AND EXISTS (SELECT 1 FROM " + db.table(target.name())
                + " leaf WHERE leaf." + db.rowId() + " = ref." + db.rowId()
                + " AND " + basketField(mapping, "leaf") + " = " + basketField(mapping, "ref") + ")";
        String baskets = mapping.hasBasketColumn() ? " JOIN " + db.technicalTable(BASKET)
                + " basket ON basket." + db.rowId() + " = ref." + T_BASKET : "";
        String topic = mapping.hasBasketColumn() ? "basket.topic IN " + topicNames(mapping, declared) + " AND " : "";
        String basketTopic = mapping.hasBasketColumn() ? ", basket.topic" : "";
        String sql = "SELECT ref." + db.rowId() + ", " + (mapping.hasBasketColumn() ? "basket." + T_ILI_TID : "NULL")
                + discriminator + basketTopic + " FROM " + db.table(root.name()) + " ref" + baskets
                + " WHERE " + topic + tidExpression(root, "ref") + " = ?"
                + (bid.isPresent() ? " AND basket." + T_ILI_TID + " = ?" : "") + fragment;
        try (var statement = db.connection().prepareStatement(sql)) {
            statement.setString(1, tid);
            if (bid.isPresent()) statement.setString(2, bid.orElseThrow());
            try (var rows = statement.executeQuery()) {
                StoredObject result = null;
                while (rows.next()) {
                    long id = rows.getLong(1);
                    var type = root.hasDiscriminator() ? mapping.concreteType(root, rows.getString(3), id).object().symbol()
                            : root.object().symbol();
                    if (!mapping.isAssignableTo(type, declared)) continue;
                    if (result != null) throw ambiguousTarget(tid, context);
                    Optional<BasketId> basket;
                    if (mapping.hasBasketColumn()) {
                        basket = storedBid(rows.getString(2)).map(value -> new BasketId(value, IdOrigin.SOURCE));
                        if (basket.isEmpty()) {
                            String storedTopic = rows.getString(root.hasDiscriminator() ? 4 : 3);
                            if (mapping.plan().topics().stream().anyMatch(topicDescriptor ->
                                    topicDescriptor.name().declared().toString().equals(storedTopic)
                                            && hasStableBasketOid(topicDescriptor))) {
                                throw new DbException("Missing stable basket OID of reference target in " + context);
                            }
                        }
                    } else {
                        var name = root.object().topic().flatMap(mapping.plan()::topic).orElseThrow().name().declared();
                        basket = Optional.of(new BasketId(name.toString(), IdOrigin.SYNTHETIC));
                    }
                    result = new StoredObject(id, type, basket);
                }
                return result;
            }
        }
    }

    private static DbException ambiguousTarget(String tid, String context) {
        return new DbException("Ambiguous stored reference target " + tid + " at " + context);
    }

    private static String topicNames(DbMapping mapping, Table table) {
        return topicNames(mapping, table.object().symbol());
    }

    private static String topicNames(DbMapping mapping, SymbolRef type) {
        var object = mapping.plan().object(type).orElseThrow();
        return mapping.storedTopicNames(object.topic().orElseThrow()).stream()
                .map(name -> "'" + name.replace("'", "''") + "'").collect(Collectors.joining(", ", "(", ")"));
    }

    static String tidExpression(Table table, String alias) {
        String column = alias + "." + T_ILI_TID;
        return table.uuidIdentity() ? "lower(CAST(" + column + " AS text))" : column;
    }

    private static int projectionSize(DbMapping mapping, Table table) {
        return table.columns().stream().mapToInt(column -> projectionSize(mapping, column)).sum()
                + 2 * table.secondaryGeometries().size();
    }

    private static int projectionSize(DbMapping mapping, Column column) {
        if (column.array().flatMap(DbArray::idTarget).isPresent()) return 2;
        var expanded = column.expandedStructure().filter(DbExpandedStructure::direct);
        if (expanded.isPresent()) {
            return expanded.orElseThrow().groups().stream().flatMap(group -> group.fields().stream())
                    .mapToInt(field -> projectionSize(mapping, field)).sum();
        }
        if (column.kind() != DbMapping.Kind.REFERENCE) return column.physicalWidth();
        int targetFields = mapping.referenceRoot(column).hasDiscriminator() ? 3 : 2;
        return targetFields + (projectsTargetBid(mapping, column) ? 1 : 0)
                + (column.positionColumn().isPresent() ? 1 : 0);
    }

    private static boolean projectsTargetBid(DbMapping mapping, Column column) {
        return mapping.version() == LanguageVersion.ILI23 && column.external();
    }

    private static String linkOwnerColumn(Table table, EmbeddedAssociation association) {
        return quote(table.column(association.ownerRole().slot().symbol()).name());
    }

    private static Map<SymbolRef, TransferValue> readFields(Database db, DbMapping mapping, ExportIds ids, ResultSet rows,
                                                            int index, Table table, String ownerTid) throws SQLException {
        return readFields(db, mapping, ids, rows, index, table, ownerTid, ALL_GEOMETRIES);
    }

    private static Map<SymbolRef, TransferValue> readFields(Database db, DbMapping mapping, ExportIds ids, ResultSet rows,
                                                            int index, Table table, String ownerTid,
                                                            GeometrySelection selection) throws SQLException {
        return readFields(db, mapping, ids, rows, index, table, ownerTid, selection, table.object().symbol());
    }

    private static Map<SymbolRef, TransferValue> readFields(Database db, DbMapping mapping, ExportIds ids, ResultSet rows,
                                                            int index, Table table, String ownerTid,
                                                            GeometrySelection selection, SymbolRef actual) throws SQLException {
        var values = new LinkedHashMap<SymbolRef, TransferValue>();
        for (var column : table.columns()) {
            if (!mapping.applies(column, actual)) {
                int width = column.physicalWidth();
                for (int offset = 0; offset < width; offset++) {
                    if (rows.getObject(index + offset) != null) {
                        throw new DbException("Column " + column.name() + " does not apply to object " + ownerTid);
                    }
                }
                index += projectionSize(mapping, column);
                continue;
            }
            var value = checkGeometrySelection(rows, index, column, ownerTid, selection)
                    ? readValue(db, mapping, ids, rows, index, column, ownerTid) : null;
            value = wrapSingleCollection(mapping, column, value);
            if (value != null && values.putIfAbsent(column.slot().symbol(), value) != null) {
                throw new DbException("Multiple stored values for " + column.slot().name().declared() + " of object " + ownerTid);
            }
            index += projectionSize(mapping, column);
        }
        if (table.object().kind() == SymbolKind.ASSOCIATION) {
            for (var column : table.columns()) {
                if (column.slot() instanceof RoleSlot && !values.containsKey(column.slot().symbol())) {
                    throw new DbException("Missing link endpoint at " + column.slot().name().declared());
                }
            }
        }
        for (var geometry : table.secondaryGeometries()) {
            boolean sameBasket = rows.getBoolean(index++);
            var column = geometry.column();
            if (!mapping.applies(column, actual)) {
                if (!rows.wasNull()) {
                    throw new DbException("Unexpected secondary geometry row for " + column.slot().name().declared()
                            + " of object " + ownerTid);
                }
                index++;
                continue;
            }
            if (!sameBasket) {
                String problem = rows.wasNull() ? "Missing secondary geometry row" : "Secondary geometry belongs to a different basket";
                throw new DbException(problem + " for " + geometry.column().slot().name().declared()
                        + " of object " + ownerTid);
            }
            if (checkGeometrySelection(rows, index, column, ownerTid, selection)) {
                var value = wrapSingleCollection(mapping, column, readGeometry(db, rows, index, column));
                if (value != null) values.put(column.slot().symbol(), value);
            }
            index++;
        }
        return values;
    }

    private static boolean checkGeometrySelection(ResultSet rows, int index, Column column, String ownerTid,
                                                  GeometrySelection selection) throws SQLException {
        if (selection.active(column)) return true;
        if (rows.getBytes(index) != null) {
            throw new DbException("Value in inactive EPSG:" + column.epsgCode() + " column at "
                    + column.slot().name().declared() + " of object " + ownerTid);
        }
        return false;
    }

    private static void checkLinkOwners(Database db, DbMapping mapping, ExportBaskets selection,
                                        CancellationToken token) throws SQLException {
        for (var association : mapping.associations()) {
            if (!association.linkTable()) continue;
            token.throwIfCancellationRequested();
            var link = mapping.table(association.object().symbol());
            var parent = mapping.table(association.owner());
            String owner = "link." + linkOwnerColumn(link, association);
            String basket = db.technicalTable(BASKET);
            String basketJoins = mapping.hasBasketColumn()
                    ? " LEFT JOIN " + basket + " lb ON lb." + db.rowId() + " = link." + T_BASKET
                            + " WHERE " + inExportBaskets(db, "lb") + " OR parent." + T_BASKET
                            + " IN (SELECT " + db.rowId() + " FROM export_baskets)" : "";
            String wrongBasket = mapping.hasBasketColumn() ? " OR lb." + db.rowId() + " IS NULL OR parent." + T_BASKET + " <> link."
                    + T_BASKET + " OR lb.topic NOT IN " + topicNames(mapping, parent) : "";
            String sql = "SELECT COUNT(*) FROM " + db.table(link.name()) + " link LEFT JOIN "
                    + db.table(parent.name()) + " parent ON parent." + db.rowId() + " = " + owner
                    + basketJoins + " GROUP BY " + owner
                    + " HAVING COUNT(*) > 1 OR MAX(CASE WHEN parent." + db.rowId() + " IS NULL"
                    + wrongBasket + " THEN 1 ELSE 0 END) > 0 LIMIT 1";
            try (var statement = selection.prepare(db, sql)) {
                try (var rows = statement.executeQuery()) {
                    if (rows.next()) {
                        String problem = rows.getLong(1) > 1 ? "Multiple link rows" : "Missing or inconsistent link owner";
                        throw new DbException(problem + " at " + association.role().name().declared());
                    }
                }
            }
        }
    }

    private static void checkStructureOwners(Database db, DbMapping mapping, ExportBaskets selection,
                                             CancellationToken token) throws SQLException {
        for (var table : mapping.tables()) {
            if (!table.hasSequenceColumn()) continue;
            token.throwIfCancellationRequested();
            var ownerCount = new StringJoiner(" + ").setEmptyValue("0");
            for (var composition : mapping.compositionsForChild(table.object().symbol())) {
                ownerCount.add("CASE WHEN child." + quote(composition.ownerColumn()) + " IS NULL THEN 0 ELSE 1 END");
            }
            String wrongTopic = mapping.hasBasketColumn() && table.object().topic().isPresent()
                    ? " OR basket.topic NOT IN " + topicNames(mapping, table) : "";
            String basketScope = mapping.hasBasketColumn() ? " JOIN export_baskets"
                    + " basket ON basket." + db.rowId() + " = child." + T_BASKET + " WHERE " : " WHERE ";
            String sql = "SELECT child." + db.rowId() + " FROM " + db.table(table.name()) + " child" + basketScope
                    + "((" + ownerCount + ") <> 1" + wrongTopic + ") LIMIT 1";
            try (var statement = selection.prepare(db, sql)) {
                try (var rows = statement.executeQuery()) {
                    if (rows.next()) {
                        throw new DbException("Expected exactly one structure owner in the correct topic for "
                                + table.name() + " T_Id " + rows.getLong(1));
                    }
                }
            }
        }
        // Nested lookups cannot reach orphans. Check the actual SQL owner, including inherited fields.
        for (var column : mapping.compositionColumns()) {
            var composition = column.composition();
            var parent = mapping.table(composition.parent());
            if (mapping.hasBasketColumn() && mapping.profile() == DbInheritance.Profile.NEW_CLASS && parent.object().kind() == SymbolKind.CLASS
                    && !parent.hasDiscriminator() && !parent.subtype()) continue;
            token.throwIfCancellationRequested();
            var child = mapping.table(column.childRoot());
            String owner = "child." + quote(column.ownerColumn());
            String basket = db.technicalTable(BASKET);
            boolean withBasket = mapping.hasBasketColumn();
            String basketJoins = withBasket ? " LEFT JOIN " + basket + " cb ON cb." + db.rowId() + " = child." + T_BASKET
                    + " LEFT JOIN " + basket + " pb ON pb." + db.rowId() + " = parent." + T_BASKET : "";
            String basketScope = withBasket ? " AND (" + inExportBaskets(db, "cb") + " OR " + inExportBaskets(db, "pb") + ")" : "";
            String wrongBasket = withBasket ? " OR pb." + db.rowId() + " IS NULL OR cb." + db.rowId()
                    + " IS NULL OR parent." + T_BASKET + " <> child." + T_BASKET : "";
            String sql = "SELECT parent." + db.rowId() + " FROM " + db.table(child.name()) + " child LEFT JOIN "
                    + db.table(parent.name()) + " parent ON parent." + db.rowId() + " = " + owner
                    + basketJoins + " WHERE " + owner + " IS NOT NULL" + basketScope
                    + " AND (parent." + db.rowId() + " IS NULL" + wrongBasket + ") LIMIT 1";
            try (var statement = selection.prepare(db, sql)) {
                try (var rows = statement.executeQuery()) {
                    if (rows.next()) {
                        String problem = rows.getObject(1) == null ? "Orphan structure row"
                                : "Structure row and owner are in different baskets";
                        throw new DbException(problem + " at " + composition.slot().name().declared());
                    }
                }
            }
        }
    }

    private static String inExportBaskets(Database db, String basketAlias) {
        return basketAlias + "." + db.rowId() + " IN (SELECT " + db.rowId() + " FROM export_baskets)";
    }

    private static final class DirectCollectionRows implements AutoCloseable {
        private final Database db;
        private final DbMapping mapping;
        private final ExportIds ids;
        private final CancellationToken token;
        private final List<PreparedStatement> statements = new ArrayList<>();
        private final List<Cursor> cursors = new ArrayList<>();
        private final Map<DirectCollection, PreparedStatement> ownerStatements = new HashMap<>();

        DirectCollectionRows(Database db, DbMapping mapping, ExportIds ids, CancellationToken token) {
            this.db = db;
            this.mapping = mapping;
            this.ids = ids;
            this.token = token;
        }

        void open(Table owner, long basketId) throws SQLException {
            for (var collection : owner.directCollections()) {
                token.throwIfCancellationRequested();
                var statement = prepare(owner, collection,
                        basketField(mapping, "item") + " = ? OR " + basketField(mapping, "obj") + " = ?");
                statement.setLong(1, basketId);
                statement.setLong(2, basketId);
                cursors.add(new Cursor(collection, statement.executeQuery()));
            }
        }

        private PreparedStatement prepare(Table owner, DirectCollection collection, String filter) throws SQLException {
            String parent = "item." + quote(collection.ownerColumn());
            String matchesOwner = "obj." + db.rowId() + " IS NOT NULL AND "
                    + basketField(mapping, "obj") + " = " + basketField(mapping, "item");
            var fields = new StringJoiner(", ").add(parent).add("item." + T_SEQ).add(matchesOwner);
            var from = new StringBuilder(DbDatasetWrite.directCollectionOwnerJoin(db, owner, collection));
            int referenceIndex = 0;
            for (var element : collection.columns()) {
                String field = "item." + quote(element.name());
                switch (element.kind()) {
                    case REFERENCE ->
                            appendReference(db, mapping, ids, element, "item", "ref" + referenceIndex++, fields, from);
                    case BINARY -> fields.add(binaryProjection(db, mapping, element, field));
                    case XML -> fields.add(db.xmlProjection(field));
                    default -> element.physicalNames().forEach(name -> fields.add("item." + quote(name)));
                }
            }
            String sql = "SELECT " + fields + " FROM " + from + " WHERE " + filter
                    + " ORDER BY " + parent + ", item." + T_SEQ + ", item." + db.rowId();
            var statement = db.connection().prepareStatement(sql);
            statements.add(statement);
            fetchInPages(db, statement);
            return statement;
        }

        void readByOwner(Table table, long id, String tid, SymbolRef actual, Map<SymbolRef, TransferValue> values)
                throws SQLException {
            // Nested structures and embedded links can be visited out of SQL ID order.
            for (var collection : table.directCollections()) {
                token.throwIfCancellationRequested();
                var statement = ownerStatements.get(collection);
                if (statement == null) {
                    statement = prepare(table, collection, "item." + quote(collection.ownerColumn()) + " = ?");
                    ownerStatements.put(collection, statement);
                }
                statement.setLong(1, id);
                try (var rows = statement.executeQuery()) {
                    new Cursor(collection, rows).readFor(id, tid, actual, values);
                }
            }
        }

        void readFor(long owner, String tid, SymbolRef actual, Map<SymbolRef, TransferValue> values) throws SQLException {
            for (var cursor : cursors) {
                cursor.readFor(owner, tid, actual, values);
            }
        }

        void requireExhausted() {
            for (var cursor : cursors) {
                if (cursor.available) throw DbDatasetWrite.inconsistentDirectCollectionOwner(cursor.collection);
            }
        }

        @Override
        public void close() throws SQLException {
            closeStatements(statements);
        }

        private final class Cursor {
            private final DirectCollection collection;
            private final ResultSet rows;
            private boolean available;
            private long owner;

            Cursor(DirectCollection collection, ResultSet rows) throws SQLException {
                this.collection = collection;
                this.rows = rows;
                advance();
            }

            void readFor(long id, String tid, SymbolRef actual, Map<SymbolRef, TransferValue> values) throws SQLException {
                if (!available || owner > id) return;
                if (owner < id) throw DbDatasetWrite.inconsistentDirectCollectionOwner(collection);
                var element = collection.element();
                if (!mapping.applies(element, actual)) {
                    throw new DbException("Unexpected direct collection row for " + element.slot().name().declared()
                            + " of object " + tid);
                }
                var items = new ArrayList<TransferValue>();
                Long previous = null;
                do {
                    long position = switch (rows.getObject(2)) {
                        case Long sequence -> sequence;
                        case Integer sequence -> sequence;
                        case Short sequence -> sequence;
                        case null -> throw positionProblem("Missing");
                        default -> throw positionProblem("Invalid");
                    };
                    if (previous != null && position == previous) throw positionProblem("Duplicate");
                    previous = position;
                    TransferValue value = null;
                    int index = 4;
                    for (var column : collection.columns()) {
                        var part = readValue(db, mapping, ids, rows, index, column, tid);
                        if (part != null) {
                            if (value != null) throw new DbException("Multiple stored values for "
                                    + element.slot().name().declared() + " of object " + tid);
                            value = part;
                        }
                        index += projectionSize(mapping, column);
                    }
                    if (value != null) items.add(value);
                    advance();
                } while (available && owner == id);
                if (!items.isEmpty()) {
                    values.put(element.slot().symbol(), new Repeated(collection.kind(), items));
                }
            }

            private void advance() throws SQLException {
                token.throwIfCancellationRequested();
                available = rows.next();
                if (available) {
                    if (!rows.getBoolean(3)) throw DbDatasetWrite.inconsistentDirectCollectionOwner(collection);
                    owner = rows.getLong(1);
                }
            }

            private DbException positionProblem(String problem) {
                return new DbException(problem + " direct collection position at " + collection.element().slot().name().declared());
            }
        }
    }

    private static final class StructureRows implements AutoCloseable {
        private final Database db;
        private final DbMapping mapping;
        private final ExportIds ids;
        private final long basketId;
        private final SymbolRef topic;
        private final CancellationToken token;
        private final List<PreparedStatement> statements = new ArrayList<>();
        private final Map<Composition, List<StructureCursor>> cursors = new LinkedHashMap<>();
        private final Map<CompositionColumn, PreparedStatement> nestedStatements = new HashMap<>();
        private final Map<Table, PreparedStatement> subtypeStatements = new HashMap<>();
        private final DirectCollectionRows collections;

        private record PositionedStructure(long sequence, Structured value) { }

        StructureRows(Database db, DbMapping mapping, ExportIds ids, long basketId, SymbolRef topic,
                      CancellationToken token, DirectCollectionRows collections) {
            this.db = db;
            this.mapping = mapping;
            this.ids = ids;
            this.basketId = basketId;
            this.topic = topic;
            this.token = token;
            this.collections = collections;
        }

        void open(Composition composition) throws SQLException {
            var sources = new ArrayList<StructureCursor>();
            for (var column : mapping.compositionColumns(composition)) {
                token.throwIfCancellationRequested();
                var statement = prepare(column, true);
                statement.setLong(1, basketId);
                statement.setLong(2, basketId);
                sources.add(new StructureCursor(column, statement.executeQuery()));
            }
            cursors.put(composition, sources);
        }

        private PreparedStatement prepare(CompositionColumn column, boolean streaming) throws SQLException {
            var child = mapping.table(column.childRoot());
            String owner = "child." + quote(column.ownerColumn());
            String sequence = "child." + T_SEQ;
            String basket = basketField(mapping, "child");
            String id = "child." + db.rowId();
            var fields = new StringJoiner(", ").add(owner).add(sequence).add(basket).add(id);
            if (child.hasDiscriminator()) fields.add("child." + T_TYPE);
            var from = new StringBuilder(db.table(child.name())).append(" child");
            String where;
            if (streaming) {
                var parent = mapping.table(column.composition().parent());
                from.append(" LEFT JOIN ").append(db.table(parent.name())).append(" parent ON parent.")
                        .append(db.rowId()).append(" = ").append(owner);
                where = owner + " IS NOT NULL AND (" + basket + " = ? OR " + basketField(mapping, "parent") + " = ?)";
            } else {
                where = owner + " = ? AND " + basket + " = ?";
            }
            appendColumns(db, mapping, ids, child, "child", fields, from);
            String sql = "SELECT " + fields + " FROM " + from + " WHERE " + where
                    + " ORDER BY " + owner + ", " + sequence + ", " + id;
            var statement = db.connection().prepareStatement(sql);
            statements.add(statement);
            fetchInPages(db, statement);
            return statement;
        }

        void readFor(long parentId, String parentTid, Map<SymbolRef, TransferValue> values, SymbolRef actual) throws SQLException {
            for (var entry : cursors.entrySet()) {
                var items = new ArrayList<PositionedStructure>();
                for (var cursor : entry.getValue()) {
                    cursor.readFor(actual, parentId, parentTid, 1, items);
                }
                putValue(entry.getKey(), items, parentTid, values);
            }
        }

        private void readNested(SymbolRef parent, long parentId, String parentTid, int depth,
                                Map<SymbolRef, TransferValue> values) throws SQLException {
            for (var composition : mapping.compositionsForObject(parent)) {
                var items = new ArrayList<PositionedStructure>();
                for (var column : mapping.compositionColumns(composition)) {
                    token.throwIfCancellationRequested();
                    var statement = nestedStatements.get(column);
                    if (statement == null) {
                        statement = prepare(column, false);
                        nestedStatements.put(column, statement);
                    }
                    statement.setLong(1, parentId);
                    statement.setLong(2, basketId);
                    try (var rows = statement.executeQuery()) {
                        new StructureCursor(column, rows).readFor(parent, parentId, parentTid, depth, items);
                    }
                }
                putValue(composition, items, parentTid, values);
            }
        }

        private void putValue(Composition composition, List<PositionedStructure> items, String parentTid,
                              Map<SymbolRef, TransferValue> values) {
            if (items.isEmpty()) return;
            TransferValue value = items.getFirst().value();
            if (composition.collectionKind().isPresent()) {
                items.sort(Comparator.comparingLong(PositionedStructure::sequence));
                var ordered = new ArrayList<TransferValue>(items.size());
                Long previous = null;
                for (var item : items) {
                    if (previous != null && item.sequence() == previous) {
                        throw problem(composition, "Duplicate or out-of-order T_Seq");
                    }
                    previous = item.sequence();
                    ordered.add(item.value());
                }
                value = new Repeated(composition.collectionKind().orElseThrow(), ordered);
            }
            if (values.putIfAbsent(composition.slot().symbol(), value) != null) {
                throw problem(composition, "Multiple stored structure values for object " + parentTid);
            }
        }

        private void readSubtype(Table table, long id, String parentTid, Map<SymbolRef, TransferValue> values, SymbolRef actual)
                throws SQLException {
            token.throwIfCancellationRequested();
            var statement = subtypeStatements.get(table);
            if (statement == null) {
                var fields = new StringJoiner(", ").add("part." + db.rowId());
                var from = new StringBuilder(db.table(table.name())).append(" part");
                appendColumns(db, mapping, ids, table, "part", fields, from);
                statement = db.connection().prepareStatement("SELECT " + fields + " FROM " + from
                        + " WHERE part." + db.rowId() + " = ? AND " + basketField(mapping, "part") + " = ?");
                statements.add(statement);
                subtypeStatements.put(table, statement);
            }
            statement.setLong(1, id);
            statement.setLong(2, basketId);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new DbException("Missing inheritance fragment in " + table.name() + " for T_Id " + id);
                }
                values.putAll(readFields(db, mapping, ids, rows, 2, table, parentTid, ALL_GEOMETRIES, actual));
            }
        }

        void requireExhausted() {
            for (var entry : cursors.entrySet()) {
                for (var cursor : entry.getValue()) {
                    if (cursor.available) throw problem(entry.getKey(), "Orphan structure row");
                }
            }
        }

        private static DbException problem(Composition composition, String message) {
            return new DbException(message + " at " + composition.slot().name().declared());
        }

        @Override
        public void close() throws SQLException {
            closeStatements(statements);
        }

        private final class StructureCursor {
            private final Table child;
            private final Composition composition;
            private final ResultSet rows;
            private boolean available;
            private long ownerId;

            StructureCursor(CompositionColumn column, ResultSet rows) throws SQLException {
                this.child = mapping.table(column.childRoot());
                this.composition = column.composition();
                this.rows = rows;
                advance();
            }

            void readFor(SymbolRef parent, long parentId, String parentTid, int depth,
                         List<PositionedStructure> items) throws SQLException {
                if (!available || ownerId > parentId) {
                    return;
                }
                if (ownerId < parentId) {
                    throw problem("Orphan structure row");
                }
                if (depth > MAX_STRUCTURE_DEPTH) {
                    throw problem("Structure exceeds the supported XTF depth");
                }
                if (!mapping.applies(composition, parent)) {
                    throw problem("Structure field does not apply to object " + parentTid);
                }
                var binding = mapping.compositionValue(composition, parent);
                boolean single = composition.collectionKind().isEmpty();
                do {
                    if (single && !items.isEmpty()) {
                        throw problem("Multiple rows for a single structure value");
                    }
                    long sequence = single ? 0 : integer(2, "T_Seq");
                    items.add(new PositionedStructure(sequence, readChild(binding, parentTid, depth)));
                } while (available && ownerId == parentId);
            }

            private Structured readChild(DbMapping.CompositionValue binding, String parentTid, int depth) throws SQLException {
                long id = integer(4, db.rowIdColumn());
                var actual = child.hasDiscriminator() ? mapping.concreteType(child, rows.getString(5), id)
                        : mapping.storage(child.object().symbol());
                if (!mapping.acceptsStructure(binding, actual.object(), topic)) {
                    throw new DbException("Unexpected structure type " + actual.discriminator() + " at "
                            + binding.slot().name().declared() + " of object " + parentTid);
                }
                var values = readFields(db, mapping, ids, rows, child.hasDiscriminator() ? 6 : 5, child, parentTid,
                        ALL_GEOMETRIES, actual.object().symbol());
                for (var part : actual.rows()) {
                    if (part.subtype()) readSubtype(part, id, parentTid, values, actual.object().symbol());
                    collections.readByOwner(part, id, parentTid, actual.object().symbol(), values);
                }
                readNested(actual.object().symbol(), id, parentTid, depth + 1, values);
                advance();
                return new Structured(actual.object().symbol(), values);
            }

            private void advance() throws SQLException {
                token.throwIfCancellationRequested();
                available = rows.next();
                if (available) {
                    ownerId = integer(1, "structure owner ID");
                    if (integer(3, "T_Basket") != basketId) {
                        throw problem("Structure row and owner are in different baskets");
                    }
                }
            }

            private long integer(int index, String column) throws SQLException {
                return switch (rows.getObject(index)) {
                    case Long value -> value;
                    case Integer value -> value;
                    case Short value -> value;
                    case null, default -> throw problem("Expected an integer " + column);
                };
            }

            private DbException problem(String message) {
                return StructureRows.problem(composition, message);
            }
        }
    }

    private static void writeObject(DbMapping mapping, TransferWriter writer, ExportTopic topic, DbBaseProjection projection,
                                    TransferObject object, String tid, long id, CancellationToken token) {
        if (projection != null) {
            var projected = projection.object(object);
            if (projected.isEmpty()) return;
            object = projected.orElseThrow();
        } else {
            object = mapping.translations().inTopic(object, topic.output().symbol());
        }
        try {
            writer.write(new TransferEvent.ObjectEvent(object, Optional.empty(), Consistency.COMPLETE), token);
        } catch (Xtf23Exception | Xtf24Exception failure) {
            throw new DbException("Object " + (tid == null ? "T_Id " + id : tid) + ": " + failure.getMessage(), failure);
        }
    }

    private static TransferValue readValue(Database db, DbMapping mapping, ExportIds ids, ResultSet rows, int index,
                                           Column column, String ownerTid) throws SQLException {
        if (column.scalarText(mapping.schemaOptions())) {
            String context = column.slot().name().declared() + " of object " + ownerTid;
            return DbScalarText.read(column.kind(), rows.getString(index), context);
        }
        if (column.expandedStructure().isPresent()) {
            return readExpanded(db, mapping, ids, rows, index, column.expandedStructure().orElseThrow(), ownerTid);
        }
        if (column.jsonStructure().isPresent()) {
            return column.jsonStructure().orElseThrow().decode(rows.getString(index), column.slot().name().declared() + " of object " + ownerTid);
        }
        if (column.array().isPresent()) {
            var array = column.array().orElseThrow();
            String context = column.slot().name().declared() + " of object " + ownerTid;
            var values = db.readArray(rows, index, array, context);
            if (array.idTarget().isPresent()) {
                values = readArrayReferences(db, mapping, ids, mapping.table(array.target().orElseThrow()),
                        rows.getLong(index + 1), array.external(), values, context);
            } else if (array.kind() == DbMapping.Kind.REFERENCE_TEXT) {
                var references = new ArrayList<Reference>(values.size());
                for (var value : values) {
                    if (!(value instanceof String tid)) throw new DbException("Invalid text reference in array at " + context);
                    references.add(readExternalTextReference(mapping, array.target().orElseThrow(), tid));
                }
                values = references;
            }
            return array.assemble(values, context);
        }
        return switch (column.kind()) {
            case POINT, POLYLINE, SURFACE, MULTIPOINT, MULTICURVE, MULTISURFACE -> readGeometry(db, rows, index, column);
            case BOOLEAN, INTEGER, BIGINT, DECIMAL, DATE, TIME, DATETIME, FORMATTED, UUID, OID_TEXT,
                    CLASS_NAME, ATTRIBUTE_PATH, BINARY, XML, ENUMERATION ->
                    readScalar(db, rows, index, column);
            case TEXT -> {
                if (column.textExpansion().isPresent()) {
                    var expansion = column.textExpansion().orElseThrow();
                    var values = new String[expansion.width()];
                    for (int offset = 0; offset < values.length; offset++) values[offset] = rows.getString(index + offset);
                    yield expansion.assemble(values);
                }
                yield readScalar(db, rows, index, column);
            }
            case REFERENCE_TEXT -> {
                String tid = rows.getString(index);
                if (tid == null) yield null;
                yield readExternalTextReference(mapping, column.target().orElseThrow(), tid);
            }
            case REFERENCE -> {
                String path = column.slot().name().declared().toString();
                String context = ownerTid == null ? path : path + " of object " + ownerTid;
                boolean hasTarget = rows.getObject(index) != null;
                var position = column.positionColumn().isPresent()
                        ? readPosition(rows.getObject(index + projectionSize(mapping, column) - 1), hasTarget, context)
                        : Optional.<BigInteger>empty();
                if (!hasTarget) yield null;
                String tid = identifier(rows.getString(index + 1), column.external()
                        ? "same-dataset reference target TID" : "same-basket reference target TID", context);
                SymbolRef declared = column.target().orElseThrow();
                Table root = mapping.referenceRoot(column);
                int next = index + 2;
                if (root.hasDiscriminator()) {
                    var actual = mapping.concreteType(root, rows.getString(next++), rows.getLong(index));
                    if (!mapping.isAssignableTo(actual.object().symbol(), declared)) {
                        throw new DbException("Unexpected reference type " + actual.discriminator() + " at " + context);
                    }
                }
                var bid = projectsTargetBid(mapping, column) ? storedBid(rows.getString(next))
                        .map(value -> new BasketId(value, ids.origin(value)))
                        : Optional.<BasketId>empty();
                String value = storedTid(root, tid);
                TransferIdentity.ObjectKey key = hasWireOid(mapping, root)
                        ? new ObjectOid(value) : new TransferId(value, ids.origin(value));
                var reference = new Reference(key, bid, column.external(), position);
                var catalogue = column.catalogueReference();
                yield catalogue.<TransferValue>map(binding ->
                        new Structured(binding.structure(), Map.of(binding.field().symbol(), reference))).orElse(reference);
            }
        };
    }

    private static TransferValue readExpanded(Database db, DbMapping mapping, ExportIds ids, ResultSet rows, int index, DbExpandedStructure expanded,
                                               String ownerTid) throws SQLException {
        var items = new ArrayList<TransferValue>();
        boolean gap = false;
        for (var group : expanded.groups()) {
            if (expanded.direct()) {
                var field = group.fields().getFirst();
                var value = readValue(db, mapping, ids, rows, index, field, ownerTid);
                index += projectionSize(mapping, field);
                if (value == null) {
                    gap = true;
                } else {
                    if (gap) throw new DbException("Missing earlier expanded position at " + group.path());
                    items.add(value);
                }
                continue;
            }
            String type = rows.getString(index++);
            String context = group.path() + " of object " + ownerTid;
            if (type != null && !expanded.typeName().equals(type)) {
                throw new DbException("Unexpected expanded structure type " + type + " at " + context);
            }
            var values = new LinkedHashMap<SymbolRef, TransferValue>();
            for (var field : group.fields()) {
                var value = field.expandedStructure().isPresent()
                        ? readExpanded(db, mapping, ids, rows, index, field.expandedStructure().orElseThrow(), ownerTid)
                        : readScalar(db, rows, index, field);
                index += field.physicalWidth();
                if (value != null) values.put(field.slot().symbol(), value);
            }
            if (type == null) {
                if (!values.isEmpty()) throw new DbException("Missing expanded structure type at " + context);
                gap = true;
            } else {
                if (gap) throw new DbException("Missing earlier expanded structure position at " + context);
                items.add(new Structured(expanded.structure().orElseThrow(), values));
            }
        }
        if (items.isEmpty()) return null;
        return expanded.collection().<TransferValue>map(kind -> new Repeated(kind, items)).orElseGet(items::getFirst);
    }

    private static TransferValue readScalar(Database db, ResultSet rows, int index, Column column) throws SQLException {
        return switch (column.kind()) {
            case BOOLEAN -> readBoolean(db, rows, index, column);
            case INTEGER -> readInteger(rows.getString(index), column);
            case BIGINT -> readBigInt(rows.getString(index), column.slot().name().declared().toString());
            case DECIMAL -> db.readDecimal(rows, index, column.slot().name().declared().toString());
            case DATE -> db.readDate(rows, index, column.slot().name().declared().toString());
            case TIME -> db.readTime(rows, index, column.slot().name().declared().toString());
            case DATETIME -> db.readTimestamp(rows, index, column.slot().name().declared().toString());
            case ENUMERATION -> {
                String value = rows.getString(index);
                yield column.enumeration().isPresent()
                        ? column.enumeration().orElseThrow().read(value, column.slot().name().declared().toString())
                        : readEnumeration(value, column);
            }
            case CLASS_NAME, ATTRIBUTE_PATH -> DbScalarText.read(column.kind(), rows.getString(index),
                    column.slot().name().declared().toString());
            case BINARY -> db.readBinary(rows, index, column.slot().name().declared().toString());
            case XML -> db.readXml(rows, index, column.slot().name().declared().toString());
            case UUID -> {
                String value = rows.getString(index);
                yield value == null ? null : new Oid(canonicalUuid(value, column.slot().name().declared().toString()));
            }
            case OID_TEXT -> {
                String value = rows.getString(index);
                if (value != null && value.isBlank()) {
                    throw new DbException("Missing OID value at " + column.slot().name().declared());
                }
                yield value == null ? null : new Oid(value);
            }
            case TEXT, FORMATTED -> {
                String value = rows.getString(index);
                yield value == null ? null : new Text(value);
            }
            default -> throw new IllegalArgumentException("Expected a scalar column");
        };
    }

    private static TransferValue readGeometry(Database db, ResultSet rows, int index, Column column) throws SQLException {
        var stored = db.readGeometry(rows, index, column);
        return column.wrappedGeometry().isPresent() ? column.wrappedGeometry().orElseThrow().wrap(stored) : stored;
    }

    private static TransferValue wrapSingleCollection(DbMapping mapping, Column column, TransferValue value) {
        var kind = mapping.singleCollection(column);
        return value == null || kind == null ? value : new Repeated(kind, List.of(value));
    }

    private static TransferGeometry storedGeometry(Column column, TransferValue value, String context) {
        if (column.wrappedGeometry().isPresent()) {
            return column.wrappedGeometry().orElseThrow().unwrap(value, column.slot().name().declared() + " of object " + context);
        }
        return (TransferGeometry) value;
    }

    private static Optional<BigInteger> readPosition(Object value, boolean hasTarget, String context) {
        if (value == null) return Optional.empty();
        if (!hasTarget) throw new DbException("Role position without a reference at " + context);
        if (value instanceof Long || value instanceof Integer || value instanceof Short) {
            long position = ((Number) value).longValue();
            if (position > 0) return Optional.of(BigInteger.valueOf(position));
        }
        throw new DbException("Expected a positive integer role position at " + context);
    }

    private static BooleanValue readBoolean(Database db, ResultSet rows, int index, Column column) throws SQLException {
        if (!db.gpkg()) {
            boolean value = rows.getBoolean(index);
            return rows.wasNull() ? null : new BooleanValue(value);
        }
        var value = rows.getObject(index);
        if (value == null) {
            return null;
        }
        if (value instanceof Integer number && (number == 0 || number == 1)) {
            return new BooleanValue(number != 0);
        }
        throw new DbException("Invalid SQLite boolean in " + column.slot().name().declared());
    }

    static NumberValue readInteger(String value, Column column) {
        return readInteger(value, column.slot().name().declared().toString());
    }

    static NumberValue readInteger(String value, String context) {
        if (value == null) {
            return null;
        }
        try {
            int integer = new BigDecimal(value).intValueExact();
            return new NumberValue(Integer.toString(integer), BigDecimal.valueOf(integer));
        } catch (NumberFormatException | ArithmeticException e) {
            throw new DbException("Invalid 32-bit integer in " + context, e);
        }
    }

    private static NumberValue readBigInt(String value, String context) {
        if (value == null) return null;
        try {
            long integer = new BigDecimal(value).longValueExact();
            return new NumberValue(Long.toString(integer), BigDecimal.valueOf(integer));
        } catch (NumberFormatException | ArithmeticException failure) {
            throw new DbException("Invalid 64-bit integer in " + context, failure);
        }
    }

    static long bigIntValue(NumberValue value, String context) {
        try {
            return value.exactValue().longValueExact();
        } catch (ArithmeticException failure) {
            throw new DbException("Value exceeds the 64-bit integer encoding of " + context, failure);
        }
    }

    static int integerValue(NumberValue value, String context) {
        try {
            return value.exactValue().intValueExact();
        } catch (ArithmeticException failure) {
            throw new DbException("Value exceeds the 32-bit integer encoding of " + context, failure);
        }
    }

    static Enumeration readEnumeration(String value, Column column) {
        return readEnumeration(value, column.slot().name().declared().toString());
    }

    static Enumeration readEnumeration(String value, String context) {
        if (value == null) {
            return null;
        }
        try {
            return new Enumeration(List.of(value.split("\\.", -1)));
        } catch (IllegalArgumentException e) {
            throw new DbException("Invalid enumeration encoding in " + context, e);
        }
    }

    enum WriteMode { IMPORT, REPLACE, UPDATE }

    record InputFile(Path path, String argument) { }

    record InputSelection(Set<String> bids, Set<String> topics) {
        boolean filtered() {
            return !bids.isEmpty() || !topics.isEmpty();
        }

        boolean includes(TransferPlan plan, TransferEvent.StartBasket basket) {
            return (bids.isEmpty() || bids.contains(basket.id().value()))
                    && (topics.isEmpty() || topics.contains(plan.topic(basket.topic()).orElseThrow().name().declared().toString()));
        }
    }

    static void importData(Database db, DbMapping mapping, String dataset, List<InputFile> files, WriteMode mode,
                           boolean rawScalarText, InputSelection selection, CancellationToken token)
            throws IOException, SQLException {
        token.throwIfCancellationRequested();
        if (!mapping.hasBasketColumn() && mapping.schemaOptions().contains(Ili2dbLayout.SchemaOption.IMPORT_TABS)) {
            throw new DbException("Import statistics require --create-basket-col");
        }
        if (mode != WriteMode.IMPORT) DbDatasetWrite.lock(db, mapping);
        var existing = mapping.hasBasketColumn() && dataset != null ? DbDatasetWrite.findDataset(db, dataset)
                : Optional.<Long>empty();
        if (mode == WriteMode.IMPORT && existing.isPresent()) {
            throw new DbException("Dataset already exists: " + dataset);
        }
        boolean multipleFiles = files.size() > 1;
        var models = mapping.plan().modelImportClosure(Set.copyOf(mapping.models()));
        var rawSlots = rawScalarText ? DbScalarText.rawSlots(mapping) : Set.<SymbolRef>of();
        try (var importer = new Import(db, mapping, dataset, mode == WriteMode.UPDATE, rawScalarText, multipleFiles, token)) {
            long datasetId = 0;
            boolean sawBasket = false;
            for (int index = 0; index < files.size(); index++) {
                token.throwIfCancellationRequested();
                var file = files.get(index);
                try (var input = Files.newInputStream(file.path());
                     TransferReader reader = switch (mapping.version()) {
                         case ILI23 -> Xtf23Reader.forIli2db(mapping.plan(), input, rawSlots);
                         case ILI24 -> Xtf24Reader.forIli2db(mapping.plan(), input, rawSlots);
                     }) {
                    if (!(reader.readNext(token).orElseThrow() instanceof TransferEvent.StartTransfer start)
                            || start.models().isEmpty() || start.models().stream().anyMatch(model -> !models.contains(model.model()))
                            || !reader.stableIdentityNamespaces().isEmpty()) {
                        throw new DbException("Expected the selected model and transfer-scoped identities in XTF");
                    }
                    if (index == 0) {
                        if (existing.isPresent()) {
                            datasetId = existing.orElseThrow();
                            if (mode == WriteMode.REPLACE) DbDatasetWrite.clearDataset(db, mapping, datasetId, "replace", token);
                        } else {
                            datasetId = importer.insertDataset(files.getLast().path().getFileName().toString());
                        }
                    }
                    importer.startStatistics(datasetId, file.argument());
                    sawBasket |= importer.readBaskets(reader, datasetId, selection);
                }
            }
            token.throwIfCancellationRequested();
            if (mode != WriteMode.IMPORT && !sawBasket && !selection.filtered() && !multipleFiles) {
                throw new DbException("A transfer must contain at least one basket");
            }
            importer.finishTransfer();
        }
    }

    private static String generatedDatasetName(String filename, long id) {
        var name = new StringBuilder();
        for (char character : filename.toCharArray()) {
            if (Character.isLetter(character) || character == '_'
                    || (!name.isEmpty() && (Character.isDigit(character) || character == '-' || character == '.'))) {
                name.append(character);
            }
        }
        return name.append('-').append(id).toString();
    }

    private static List<Reference> readArrayReferences(Database db, DbMapping mapping, ExportIds ids, Table target, long basket,
                                                       boolean external, List<?> values, String context) throws SQLException {
        var distinct = new HashSet<Long>();
        for (var value : values) {
            if (!(value instanceof Long id)) throw new DbException("Missing or invalid array reference ID at " + context);
            distinct.add(id);
        }
        var targetIds = new ArrayList<>(distinct);
        var references = new HashMap<Long, Reference>();
        final int batchSize = 256;
        for (int offset = 0; offset < targetIds.size(); offset += batchSize) {
            int size = Math.min(batchSize, targetIds.size() - offset);
            String targetBasketScope = external ? " JOIN " + db.technicalTable(BASKET) + " basket ON basket." + db.rowId()
                    + " = obj." + T_BASKET + " WHERE basket.topic IN " + topicNames(mapping, target)
                    : " WHERE " + basketField(mapping, "obj") + " = ?";
            String sql = "SELECT obj." + db.rowId() + ", " + ids.tid(target, "obj") + " FROM " + db.table(target.name()) + " obj"
                    + targetBasketScope + " AND obj." + db.rowId() + " IN ("
                    + String.join(", ", Collections.nCopies(size, "?")) + ")";
            try (var statement = db.connection().prepareStatement(sql)) {
                int parameter = 1;
                if (!external) statement.setLong(parameter++, basket);
                for (int i = 0; i < size; i++) statement.setLong(parameter++, targetIds.get(offset + i));
                try (var rows = statement.executeQuery()) {
                    while (rows.next()) {
                        String tid = storedTid(target, identifier(rows.getString(2), "array reference target TID", context));
                        TransferIdentity.ObjectKey key = hasWireOid(mapping, target)
                                ? new ObjectOid(tid) : new TransferId(tid, ids.origin(tid));
                        references.put(rows.getLong(1), new Reference(key, Optional.empty(), external, Optional.empty()));
                    }
                }
            }
        }
        var result = new ArrayList<Reference>(values.size());
        for (var id : values) {
            var reference = references.get(id);
            if (reference == null) {
                throw new DbException("Missing " + (external ? "external" : "same-basket") + " array target T_Id " + id + " at " + context);
            }
            result.add(reference);
        }
        return result;
    }

    private static TransferIdentity objectIdentity(DbMapping mapping, ExportIds ids, Table root, BasketId bid, String tid) {
        var value = Optional.ofNullable(tid).map(id -> storedTid(root, id));
        return new TransferIdentity(bid, Optional.empty(), value.map(id -> new TransferId(id, ids.origin(id))),
                hasWireOid(mapping, root) ? value.map(ObjectOid::new) : Optional.empty(), Optional.empty());
    }

    private static boolean hasWireOid(DbMapping mapping, Table root) {
        return mapping.version() == LanguageVersion.ILI24 && root.oidDomain().isPresent();
    }

    private static Reference readExternalTextReference(DbMapping mapping, SymbolRef target, String tid) {
        TransferIdentity.ObjectKey key = externalTextOid(mapping, target, tid)
                ? new ObjectOid(tid) : new TransferId(tid, IdOrigin.SOURCE);
        return new Reference(key, Optional.empty(), true, Optional.empty());
    }

    private static String writeExternalTextReference(DbMapping mapping, SymbolRef target, Reference reference, String context) {
        String tid = reference.target().value();
        if (!reference.external() || reference.orderPosition().isPresent()
                || (reference.target() instanceof ObjectOid) != externalTextOid(mapping, target, tid)) {
            throw new DbException("Unsupported external text reference at " + context);
        }
        return tid;
    }

    private static boolean externalTextOid(DbMapping mapping, SymbolRef target, String tid) {
        // XTF 2.3 distinguishes an OID by its wire spelling. XTF 2.4 uses the model.
        return mapping.version() == LanguageVersion.ILI23 ? tid.indexOf(':') >= 0
                : DbMapping.oidDomain(mapping.plan(),
                        mapping.plan().object(target).orElseThrow()).isPresent();
    }

    private static Optional<String> storedBid(String value) {
        return Optional.ofNullable(value).filter(bid -> !bid.isEmpty());
    }

    private static boolean hasStableBasketOid(TopicDescriptor topic) {
        return topic.oidRules().stream().anyMatch(OidRule::basket);
    }

    private static Optional<String> basketOid(DbMapping mapping, TopicDescriptor topic, BasketId bid) {
        var rule = topic.oidRules().stream().filter(ruleCandidate -> ruleCandidate.basket()).findFirst();
        if (rule.isEmpty()) return Optional.empty();
        if (Ili2dbLayout.UUID_OID.equals(DbMapping.oidDomain(mapping.plan(), rule.orElseThrow()))) {
            canonicalUuid(bid.value(), topic.name().declared().toString());
        }
        return mapping.version() == LanguageVersion.ILI24 ? Optional.of(bid.value()) : Optional.empty();
    }

    static String storedTid(Table table, String tid) {
        return table.uuidIdentity() ? canonicalUuid(tid, table.object().name().declared().toString()) : tid;
    }

    private static String canonicalUuid(String tid, String context) {
        return uuid(tid, context).toString();
    }

    static UUID uuid(String tid, String context) {
        try {
            var parsed = UUID.fromString(tid);
            if (parsed.toString().equalsIgnoreCase(tid)) return parsed;
        } catch (IllegalArgumentException ignored) {
            // UUID.fromString also accepts abbreviated segments, which are not the ili2db wire form.
        }
        throw new DbException("Invalid UUID " + tid + " for " + context);
    }

    private static String identifier(String value, String kind, String context) {
        if (value == null || value.isEmpty()) {
            throw new DbException("Missing " + kind + " in " + context);
        }
        return value;
    }

    private static void fetchInPages(Database db, PreparedStatement statement) throws SQLException {
        if (!db.gpkg()) {
            statement.setFetchSize(256);
        }
    }

    private static void closeStatements(Iterable<PreparedStatement> statements) throws SQLException {
        SQLException failure = null;
        for (var statement : statements) {
            try {
                statement.close();
            } catch (SQLException error) {
                if (failure == null) {
                    failure = error;
                } else {
                    failure.addSuppressed(error);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private static final class Import implements AutoCloseable {
        private record AuditStamp(Timestamp time, String user) { }

        private final Database db;
        private final DbMapping mapping;
        private final CancellationToken token;
        private final boolean updating;
        private final Map<String, PreparedStatement> inserts = new HashMap<>();
        private final Map<String, PreparedStatement> objectUpdates = new HashMap<>();
        private final Map<CompositionColumn, PreparedStatement> structureInserts = new HashMap<>();
        private final Map<ReferenceColumn, PreparedStatement> updates = new HashMap<>();
        private final Set<SymbolRef> referenceTargets;
        private final Set<SymbolRef> externalTargets;
        private final Map<String, StoredObject> objects = new HashMap<>();
        private final Map<String, ReferenceReservation> reservations = new LinkedHashMap<>();
        private final Optional<Set<String>> storedBids;
        private final Optional<Set<String>> storedTids;
        private final Map<String, StoredObject> externalObjects = new HashMap<>();
        private final List<Pending> pending = new ArrayList<>();
        private final List<PendingRole> pendingRoles = new ArrayList<>();
        private final List<PendingArray> pendingArrays = new ArrayList<>();
        private final Map<Long, List<PendingArray>> externalArraysByBasket = new LinkedHashMap<>();
        private final Map<Long, List<Pending>> externalPendingByBasket = new LinkedHashMap<>();
        private final Map<Long, List<DbDatasetWrite.ExistingObject>> removedByBasket = new LinkedHashMap<>();
        private Map<DbDatasetWrite.ObjectKey, DbDatasetWrite.ExistingObject> existingObjects = Map.of();
        private long datasetId;
        private long basketId;
        private String dataset;
        private final boolean datasetColumn;
        private final boolean standardColumns;
        private final boolean importStatistics;
        private long importRunId;
        private long basketObjectCount;
        private final boolean rawScalarText;
        private final AuditStamp audit;
        private SymbolRef basketTopic;
        private GeometrySelection basketGeometry = new GeometrySelection(List.of(), Map.of());

        Import(Database db, DbMapping mapping, String dataset, boolean updating, boolean rawScalarText, boolean multipleFiles,
               CancellationToken token) throws SQLException {
            this.db = db;
            this.mapping = mapping;
            this.dataset = dataset;
            datasetColumn = mapping.schemaOptions().contains(Ili2dbLayout.SchemaOption.DATASET_COLUMN);
            standardColumns = mapping.schemaOptions().contains(Ili2dbLayout.SchemaOption.STANDARD_COLUMNS);
            importStatistics = mapping.schemaOptions().contains(Ili2dbLayout.SchemaOption.IMPORT_TABS);
            audit = standardColumns || importStatistics
                    ? new AuditStamp(new Timestamp(System.currentTimeMillis()), db.gpkg()
                            ? System.getProperty("user.name") : db.connection().getMetaData().getUserName()) : null;
            this.token = token;
            this.updating = updating;
            this.rawScalarText = rawScalarText;
            referenceTargets = referenceTargets(false);
            externalTargets = referenceTargets(true);
            storedBids = multipleFiles && !updating ? Optional.of(new HashSet<>()) : Optional.empty();
            storedTids = multipleFiles || mapping.tables().stream().anyMatch(Table::uuidIdentity)
                    ? Optional.of(new HashSet<>()) : Optional.empty();
        }

        private Set<SymbolRef> referenceTargets(boolean external) {
            // External collections resolve against the final database, so they need no cached targets.
            var declaredTargets = mapping.tables().stream().flatMap(table -> external ? table.columns().stream()
                    : Stream.concat(table.columnBindings(),
                            table.directCollections().stream().flatMap(collection -> collection.columns().stream())))
                    .filter(column -> column.kind() != DbMapping.Kind.REFERENCE_TEXT && column.external() == external)
                    .filter(column -> !external || mapping.singleCollection(column) == null)
                    .flatMap(column -> column.target().or(() -> column.array().flatMap(DbArray::idTarget)).stream())
                    .collect(Collectors.toSet());
            return mapping.objectStorage().stream().filter(storage -> storage.object().transferable())
                    .map(storage -> storage.object().symbol())
                    .filter(type -> declaredTargets.stream().anyMatch(declared -> mapping.isAssignableTo(type, declared)))
                    .collect(Collectors.toSet());
        }

        long insertDataset(String filename) throws SQLException {
            long id = db.nextId();
            if (dataset == null) dataset = generatedDatasetName(filename, id);
            String sql = "INSERT INTO " + db.technicalTable(DATASET)
                    + " (" + db.rowId() + ", datasetname) VALUES (?, ?)";
            try (var statement = db.connection().prepareStatement(sql)) {
                statement.setLong(1, id);
                statement.setString(2, dataset);
                statement.executeUpdate();
            }
            return id;
        }

        void startStatistics(long datasetId, String fileArgument) throws SQLException {
            if (!importStatistics) return;
            importRunId = db.nextId();
            String sql = "INSERT INTO " + db.technicalTable(Ili2dbLayout.IMPORT_RUN)
                    + " (" + db.rowId() + ", dataset, importdate, importuser, importfile) VALUES (?, ?, ?, ?, ?)";
            try (var statement = db.connection().prepareStatement(sql)) {
                statement.setLong(1, importRunId);
                statement.setLong(2, datasetId);
                bindAuditTime(statement, 3);
                statement.setString(4, audit.user());
                statement.setString(5, fileArgument);
                statement.executeUpdate();
            }
        }

        boolean readBaskets(TransferReader reader, long datasetId, InputSelection selection) throws SQLException {
            boolean sawBasket = false;
            boolean selectedBasket = false;
            for (var next = reader.readNext(token); next.isPresent(); next = reader.readNext(token)) {
                switch (next.orElseThrow()) {
                    case TransferEvent.StartTransfer ignored -> throw new DbException("Unexpected XTF header");
                    case TransferEvent.StartBasket start -> {
                        selectedBasket = selection.includes(mapping.plan(), start);
                        if (selectedBasket) {
                            startBasket(datasetId, start);
                            sawBasket = true;
                        }
                    }
                    case TransferEvent.ObjectEvent event -> {
                        if (selectedBasket) insertObject(event);
                    }
                    case TransferEvent.EndBasket ignored -> {
                        if (selectedBasket) finishBasket();
                    }
                    case TransferEvent.EndTransfer ignored -> { }
                }
            }
            return sawBasket;
        }

        void startBasket(long datasetId, TransferEvent.StartBasket start) throws SQLException {
            basketObjectCount = 0;
            storedBids.ifPresent(seen -> {
                if (!seen.add(start.id().value())) throw new DbException("Duplicate basket ID " + start.id().value());
            });
            var topic = mapping.plan().topic(start.topic()).orElseThrow();
            if (!mapping.models().contains(topic.model())
                    || start.kind() != BasketKind.FULL || start.consistency() != Consistency.COMPLETE
                    || !start.additionalTopics().isEmpty()
                    || start.startState().isPresent() || start.endState().isPresent()
                    || start.id().origin() != IdOrigin.SOURCE
                    || !start.stableOid().equals(basketOid(mapping, topic, start.id()))) {
                throw new DbException("Unsupported basket metadata for " + start.id().value());
            }
            basketTopic = topic.symbol();
            var domainsForBasket = DbDomains.resolve(mapping.plan(), topic, start.domainBindings(), start.id().value());
            basketGeometry = new GeometrySelection(domainsForBasket,
                    mapping.crsPair().map(pair -> pair.epsgCodes(topic.symbol())).orElse(Map.of()));
            String domains = DbDomains.format(mapping.plan(), start.domainBindings(), start.id().value());
            this.datasetId = datasetId;
            if (updating) {
                if (!mapping.storesTransferTids()) requireStableUpdateOids(topic, start.id().value());
                var stored = DbDatasetWrite.findBasket(db, mapping, datasetId, topic, start.id().value(), domainsForBasket);
                if (stored.isPresent()) {
                    basketId = stored.getAsLong();
                    existingObjects = DbDatasetWrite.readObjects(db, mapping, topic, basketId, token);
                    DbDatasetWrite.clearBasketPayload(db, mapping, basketId, token);
                    externalPendingByBasket.remove(basketId);
                    externalArraysByBasket.remove(basketId);
                    return;
                }
                existingObjects = new HashMap<>();
            }
            basketId = db.nextId();
            String sql = "INSERT INTO " + db.technicalTable(BASKET)
                    + " (" + db.rowId() + ", topic, " + T_ILI_TID
                    + ", attachmentkey, dataset, domains) VALUES (?, ?, ?, ?, ?, ?)";
            try (var statement = db.connection().prepareStatement(sql)) {
                statement.setLong(1, basketId);
                statement.setString(2, topic.name().declared().toString());
                statement.setString(3, start.id().value());
                statement.setString(4, Long.toString(basketId));
                statement.setLong(5, datasetId);
                statement.setString(6, domains);
                statement.executeUpdate();
            }
        }

        private void requireStableUpdateOids(TopicDescriptor topic, String bid) {
            String context = "Cannot update basket " + bid + " without --create-tid-col because ";
            if (!hasStableBasketOid(topic)) {
                throw new DbException(context + topic.name().declared() + " has no basket OID");
            }
            // UPDATE replaces the complete basket contents, including types absent from the input.
            for (var storage : mapping.objectStorage()) {
                token.throwIfCancellationRequested();
                var object = storage.object();
                if (object.kind() == SymbolKind.CLASS && object.transferable() && storage.root().oidDomain().isEmpty()
                        && object.topic().filter(declared -> mapping.includesTopic(topic.symbol(), declared)).isPresent()) {
                    throw new DbException(context + object.name().declared() + " has no stored object OID");
                }
            }
        }

        void insertObject(TransferEvent.ObjectEvent event) throws SQLException {
            if (importStatistics) basketObjectCount++;
            var object = mapping.crsPair().map(pair -> pair.originalObject(event.object())).orElse(event.object());
            object = mapping.translations().toOriginal(object);
            var identity = object.identity();
            if (event.operation().isPresent() || event.consistency() != Consistency.COMPLETE
                    || identity.originalBasket().isPresent()) {
                throw new DbException("Unsupported object metadata for " + object.type());
            }
            var storage = mapping.storage(object.type());
            var table = storage.rows().getLast();
            if (mapping.isEmbeddedLink(table)) {
                throw new DbException("Expected an embedded association at " + table.object().name().declared());
            }
            var chain = storage.rows();
            var root = storage.root();
            boolean hasTid = root.carriesObjectId();
            var sourceTid = identity.tid().filter(value -> value.origin() == IdOrigin.SOURCE).map(TransferId::value);
            var expectedOid = hasWireOid(mapping, root)
                    ? sourceTid : Optional.<String>empty();
            if (!identity.oid().map(ObjectOid::value).equals(expectedOid)) {
                throw new DbException("Unsupported object identity for " + table.object().name().declared());
            }
            var tid = sourceTid.map(value -> storedTid(root, value));
            tid.ifPresent(value -> storedTids.ifPresent(seen -> {
                if (!seen.add(value)) throw new DbException("Duplicate stored object TID " + value);
            }));
            if (hasTid && tid.isEmpty()) {
                throw new DbException("Missing source TID");
            }
            if (!hasTid && identity.tid().isPresent()) {
                throw new DbException("Unexpected TID for link " + table.object().name().declared());
            }
            DbDatasetWrite.ExistingObject previous = updating && tid.isPresent()
                    ? existingObjects.remove(new DbDatasetWrite.ObjectKey(mapping.identityFamily(object.type()), tid.orElseThrow()))
                    : null;
            if (previous != null && !previous.type().equals(storage)) {
                throw new DbException("Cannot change concrete class for TID " + tid.orElseThrow() + " from "
                        + previous.type().object().name().declared() + " to " + storage.object().name().declared());
            }
            if (updating && previous == null && root.oidDomain().isPresent()) {
                DbDatasetWrite.checkStableObjectBasket(db, root, datasetId, basketId, tid.orElseThrow());
            }
            var reserved = tid.map(reservations::remove).orElse(null);
            long id = previous != null ? previous.id() : reserved != null ? reserved.id() : db.nextId();
            if (reserved != null || referenceTargets.contains(object.type())) {
                var target = new StoredObject(id, object.type(), Optional.of(identity.currentBasket()));
                if (reserved != null) {
                    for (var source : reserved.references()) {
                        token.throwIfCancellationRequested();
                        checkReference(source, mappedInColumn(source.column(), target) ? target : null);
                    }
                }
                // Publish the concrete type and ID before binding roles on this object, including self-references.
                objects.put(tid.orElseThrow(), target);
            }
            String context = tid.orElseGet(() -> table.object().name().declared() + " T_Id " + id);
            int found = 0;
            for (var part : chain) {
                token.throwIfCancellationRequested();
                found += writeObjectRow(part, storage.discriminator(), object, id, context, tid, previous != null);
            }
            var compositions = mapping.compositionsForObject(object.type());
            for (var composition : compositions) {
                if (object.value(mapping.compositionValue(composition, object.type()).slot().symbol()).isPresent()) {
                    found++;
                }
            }
            var links = mapping.linkFields(object.type());
            for (var association : links) {
                if (object.value(association.role().symbol()).isPresent()) found++;
            }
            if (found != object.data().values().size()) {
                throw new DbException("Object " + context + " contains a field without a stored mapping");
            }
            insertCompositions(object.data(), compositions, id, context, identity.currentBasket());
            for (var association : links) {
                var value = object.value(association.role().symbol()).orElse(null);
                if (value != null && value != Undefined.INSTANCE) {
                    insertLink(association, id, context, identity.currentBasket(), value);
                }
            }
            if (externalTargets.contains(object.type()) || (!externalTargets.isEmpty() && tid.isPresent())) {
                externalObjects.put(tid.orElseThrow(), new StoredObject(id, object.type(), Optional.of(identity.currentBasket())));
            }
        }

        private int writeObjectRow(Table table, String concreteName, TransferObject object, long id, String context,
                                   Optional<String> tid, boolean update) throws SQLException {
            boolean link = table.object().kind() == SymbolKind.ASSOCIATION;
            var statement = update ? objectUpdateStatement(table) : insertStatement(table);
            int index = 1;
            if (!update) statement.setLong(index++, id);
            index = bindBasketAndMetadata(statement, index, update);
            if (table.hasDiscriminator()) {
                statement.setString(index++, concreteName);
            }
            if (table.hasTidColumn()) {
                if (table.uuidIdentity() && !db.gpkg()) {
                    statement.setObject(index++, UUID.fromString(tid.orElseThrow()));
                } else {
                    statement.setString(index++, tid.orElseThrow());
                }
            }
            var found = new HashSet<SymbolRef>();
            var extendedFields = mapping.extendedFields(object.type());
            for (var column : table.columns()) {
                var slot = column.slot().symbol();
                var effective = extendedFields.getOrDefault(slot, slot);
                var value = basketGeometry.active(column) && mapping.applies(column, object.type())
                        ? object.value(effective)
                        : Optional.<TransferValue>empty();
                if (value.isPresent()) found.add(slot);
                var payload = value.filter(val -> val != Undefined.INSTANCE).orElse(null);
                if (link && column.slot() instanceof RoleSlot && !(payload instanceof Reference)) {
                    throw new DbException("Missing link endpoint at " + column.slot().name().declared());
                }
                if (!link && column.slot() instanceof RoleSlot role && payload instanceof Structured embedded) {
                    var reference = embedded.value(role.symbol()).orElse(null);
                    if (embedded.values().size() != 1 || !(reference instanceof Reference)
                            || role.role().owner().filter(embedded.type().symbol()::equals).isEmpty()) {
                        throw new DbException("Unsupported embedded association payload at " + role.name().declared());
                    }
                    payload = reference;
                }
                if (!effective.equals(slot) && column.enumText().isPresent()) {
                    String label = column.enumText().orElseThrow().label(payload, mapping.extendedEnumLabels(effective));
                    index = bindScalar(statement, index, column, payload, label);
                } else {
                    index = bindColumn(statement, index, table, column, id, context, object.identity().currentBasket(), payload);
                }
            }
            if (update) {
                statement.setLong(index++, id);
                statement.setLong(index, basketId);
            }
            if (statement.executeUpdate() != 1) throw new DbException("Could not write object " + context + " in " + table.name());
            writeSecondaryGeometries(table, object.data(), id, context, update, found);
            writeDirectCollections(table, object.data(), id, context, object.identity().currentBasket(), found);
            return found.size();
        }

        private void writeDirectCollections(Table table, Structured owner, long id, String context, BasketId basket,
                                            Set<SymbolRef> found) throws SQLException {
            var extended = mapping.extendedFields(owner.type());
            for (var collection : table.directCollections()) {
                var element = collection.element();
                if (!mapping.applies(element, owner.type())) continue;
                var slot = element.slot().symbol();
                var value = owner.value(extended.getOrDefault(slot, slot)).orElse(null);
                if (value == null) continue;
                found.add(slot);
                if (value == Undefined.INSTANCE) continue;
                if (!(value instanceof Repeated repeated) || repeated.kind() != collection.kind()) {
                    throw new DbException("Expected a " + collection.kind() + " at " + element.slot().name().declared());
                }
                var statement = inserts.get(collection.table());
                if (statement == null) {
                    var fields = new ArrayList<>(List.of(db.rowId()));
                    if (mapping.hasBasketColumn()) fields.add(T_BASKET);
                    fields.addAll(writeMetadataColumns(false));
                    fields.addAll(List.of(T_SEQ, quote(collection.ownerColumn())));
                    for (var column : collection.columns()) {
                        column.physicalNames().forEach(name -> fields.add(quote(name)));
                    }
                    String sql = "INSERT INTO " + db.table(collection.table()) + " (" + String.join(", ", fields)
                            + ") VALUES (" + String.join(", ", Collections.nCopies(fields.size(), "?")) + ")";
                    statement = db.connection().prepareStatement(sql);
                    inserts.put(collection.table(), statement);
                }
                long sequence = 0;
                for (var item : repeated.values()) {
                    token.throwIfCancellationRequested();
                    long rowId = db.nextId();
                    statement.setLong(1, rowId);
                    int index = bindBasketAndMetadata(statement, 2, false);
                    statement.setLong(index++, sequence++);
                    statement.setLong(index++, id);
                    for (var column : collection.columns()) {
                        if (column.kind() == DbMapping.Kind.REFERENCE) {
                            var source = new ReferenceColumn(collection.table(), column);
                            Long targetId = referenceId(source, rowId, context, basket,
                                    (Reference) item, false, column.external());
                            bindReferenceId(statement, index++, targetId);
                        } else {
                            index = bindScalar(statement, index, column, item);
                        }
                    }
                    statement.executeUpdate();
                }
            }
        }

        private void writeSecondaryGeometries(Table table, Structured data, long id, String context, boolean update,
                                              Set<SymbolRef> found) throws SQLException {
            for (var geometry : table.secondaryGeometries()) {
                token.throwIfCancellationRequested();
                var column = geometry.column();
                if (!mapping.applies(column, data.type())) continue;
                var slot = column.slot().symbol();
                var value = basketGeometry.active(column) ? data.value(slot) : Optional.<TransferValue>empty();
                if (value.isPresent()) found.add(slot);
                var item = unwrapSingleCollection(column, value.orElse(null), context);
                var stored = storedGeometry(column, item == Undefined.INSTANCE ? null : item, context);
                writeSecondaryGeometry(geometry, stored, id, context, update);
            }
        }

        private void writeSecondaryGeometry(SecondaryGeometry geometry, TransferGeometry value, long id,
                                            String context, boolean update) throws SQLException {
            var statements = update ? objectUpdates : inserts;
            var statement = statements.get(geometry.table());
            if (statement == null) {
                String table = db.table(geometry.table());
                String field = quote(geometry.column().name());
                String parameter = db.geometryParameter();
                var metadata = writeMetadataColumns(update);
                String sql = update
                        ? "UPDATE " + table + " SET " + field + " = " + parameter
                                + metadata.stream().map(name -> ", " + name + " = ?").collect(Collectors.joining())
                                + " WHERE " + db.rowId() + " = ? AND " + T_BASKET + " = ?"
                        : "INSERT INTO " + table + " (" + field + ", "
                                + String.join(", ", metadata) + (metadata.isEmpty() ? "" : ", ") + db.rowId()
                                + (mapping.hasBasketColumn() ? ", " + T_BASKET : "")
                                + ") VALUES (" + parameter + ", ?".repeat(metadata.size() + (mapping.hasBasketColumn() ? 2 : 1)) + ")";
                statement = db.connection().prepareStatement(sql);
                statements.put(geometry.table(), statement);
            }
            int index = db.bindGeometry(statement, 1, geometry.table(), geometry.column(), value);
            index = bindRowMetadata(statement, index, update);
            statement.setLong(index++, id);
            if (mapping.hasBasketColumn()) statement.setLong(index, basketId);
            if (statement.executeUpdate() != 1) {
                throw new DbException("Missing or basket-mismatched secondary geometry row for "
                        + geometry.column().slot().name().declared() + " of object " + context);
            }
        }

        private void insertLink(EmbeddedAssociation association, long ownerId, String ownerTid,
                                BasketId basket, TransferValue value) throws SQLException {
            var table = mapping.table(association.object().symbol());
            String context = ownerTid + "." + association.role().name().declared();
            var role = association.role().symbol();
            var fields = switch (value) {
                case Reference reference -> Map.<SymbolRef, TransferValue>of(role, reference);
                case Structured link when link.type().equals(association.object().symbol()) -> link.values();
                default -> throw new DbException("Unsupported embedded association payload at " + context);
            };
            if (!(fields.get(role) instanceof Reference target)) {
                throw new DbException("Missing link endpoint at " + context);
            }
            long id = db.nextId();
            var statement = insertStatement(table);
            statement.setLong(1, id);
            int index = bindBasketAndMetadata(statement, 2, false);
            if (table.hasDiscriminator()) statement.setString(index++, mapping.storage(table.object().symbol()).discriminator());
            var found = new HashSet<SymbolRef>();
            for (var column : table.columns()) {
                var field = column.slot().symbol();
                if (field.equals(association.ownerRole().slot().symbol())) {
                    statement.setLong(index++, ownerId);
                    if (column.positionColumn().isPresent()) {
                        bindPosition(statement, index++, target.orderPosition(), column);
                    }
                } else {
                    var payload = fields.get(field);
                    if (payload != null) found.add(field);
                    if (field.equals(role) && association.ordered() && target.orderPosition().isPresent()) {
                        payload = withOrderPosition(target, Optional.empty());
                    }
                    index = bindColumn(statement, index, table, column, id, context, basket,
                            payload == Undefined.INSTANCE ? null : payload);
                }
            }
            statement.executeUpdate();
            var link = new Structured(table.object().symbol(), fields);
            writeSecondaryGeometries(table, link, id, context, false, found);
            writeDirectCollections(table, link, id, context, basket, found);
            var compositions = mapping.compositionsForObject(link.type());
            for (var composition : compositions) {
                var slot = mapping.compositionValue(composition, link.type()).slot().symbol();
                if (fields.containsKey(slot)) found.add(slot);
            }
            if (found.size() != fields.size()) {
                throw new DbException("Embedded association contains a field without a stored mapping at " + context);
            }
            insertCompositions(link, compositions, id, context, basket);
        }

        private void insertCompositions(Structured parent, List<Composition> compositions, long ownerId,
                                        String ownerTid, BasketId basket) throws SQLException {
            for (var composition : compositions) {
                var binding = mapping.compositionValue(composition, parent.type());
                var value = parent.value(binding.slot().symbol()).orElse(null);
                if (value != null && value != Undefined.INSTANCE) {
                    insertStructures(composition, binding, ownerId, ownerTid, basket, value);
                }
            }
        }

        private void insertStructures(Composition composition, DbMapping.CompositionValue binding, long ownerId,
                                      String ownerTid, BasketId basket, TransferValue value) throws SQLException {
            var collectionKind = composition.collectionKind();
            if (collectionKind.isPresent()) {
                var kind = collectionKind.orElseThrow();
                if (!(value instanceof Repeated collection) || collection.kind() != kind) {
                    throw new DbException("Expected a structure " + kind + " at " + binding.slot().name().declared());
                }
                int sequence = 0;
                for (var child : collection.values()) {
                    insertStructure(composition, binding, ownerId, ownerTid, basket, sequence++, child);
                }
            } else {
                insertStructure(composition, binding, ownerId, ownerTid, basket, 0, value);
            }
        }

        private void insertStructure(Composition composition, DbMapping.CompositionValue binding, long ownerId,
                                     String ownerTid, BasketId basket, int sequence, TransferValue value) throws SQLException {
            token.throwIfCancellationRequested();
            if (!(value instanceof Structured structure)) {
                throw new DbException("Cannot encode structure type at " + binding.slot().name().declared());
            }
            var actual = mapping.storage(structure.type());
            var chain = actual.rows();
            if (actual.object().modifiers().contains(Modifier.ABSTRACT)
                    || !mapping.acceptsStructure(binding, actual.object(), basketTopic)) {
                throw new DbException("Cannot encode structure type " + actual.discriminator() + " at "
                        + binding.slot().name().declared());
            }
            var table = actual.root();
            var column = mapping.compositionColumns(composition).stream()
                    .filter(candidate -> candidate.childRoot().equals(table.object().symbol())).findFirst()
                    .orElseThrow(() -> new DbException("Missing structure owner column in " + table.name() + " for "
                            + binding.slot().name().declared()));
            var statement = structureInserts.get(column);
            if (statement == null) {
                statement = prepareWrite(table, column, false);
                structureInserts.put(column, statement);
            }
            long id = db.nextId();
            statement.setLong(1, id);
            int index = bindBasketAndMetadata(statement, 2, false);
            if (table.hasDiscriminator()) statement.setString(index++, actual.discriminator());
            if (table.hasTidColumn()) statement.setNull(index++, Types.VARCHAR);
            statement.setInt(index++, sequence);
            statement.setLong(index++, ownerId);
            int found = writeStructureRow(statement, index, table, structure, id, ownerTid, basket);
            for (var part : chain) {
                if (!part.subtype()) continue;
                token.throwIfCancellationRequested();
                var fragment = insertStatement(part);
                fragment.setLong(1, id);
                found += writeStructureRow(fragment, bindBasketAndMetadata(fragment, 2, false),
                        part, structure, id, ownerTid, basket);
            }
            var compositions = mapping.compositionsForObject(structure.type());
            for (var nested : compositions) {
                if (structure.value(nested.slot().symbol()).isPresent()) found++;
            }
            if (found != structure.values().size()) {
                throw new DbException("Structure contains a field without a stored mapping at "
                        + composition.slot().name().declared());
            }
            insertCompositions(structure, compositions, id, ownerTid, basket);
        }

        private int writeStructureRow(PreparedStatement statement, int index, Table table, Structured structure,
                                      long id, String ownerTid, BasketId basket) throws SQLException {
            var found = new HashSet<SymbolRef>();
            for (var column : table.columns()) {
                var field = mapping.applies(column, structure.type())
                        ? structure.value(column.slot().symbol()) : Optional.<TransferValue>empty();
                if (field.isPresent()) found.add(column.slot().symbol());
                var payload = field.filter(item -> item != Undefined.INSTANCE).orElse(null);
                index = bindColumn(statement, index, table, column, id, ownerTid, basket, payload);
            }
            statement.executeUpdate();
            writeSecondaryGeometries(table, structure, id, ownerTid, false, found);
            writeDirectCollections(table, structure, id, ownerTid, basket, found);
            return found.size();
        }

        private PreparedStatement insertStatement(Table table) throws SQLException {
            var statement = inserts.get(table.name());
            if (statement == null) {
                statement = prepareWrite(table, null, false);
                inserts.put(table.name(), statement);
            }
            return statement;
        }

        private PreparedStatement objectUpdateStatement(Table table) throws SQLException {
            var statement = objectUpdates.get(table.name());
            if (statement == null) {
                statement = prepareWrite(table, null, true);
                objectUpdates.put(table.name(), statement);
            }
            return statement;
        }

        private int bindBasketAndMetadata(PreparedStatement statement, int index, boolean update) throws SQLException {
            if (mapping.hasBasketColumn()) statement.setLong(index++, basketId);
            return bindRowMetadata(statement, index, update);
        }

        private int bindRowMetadata(PreparedStatement statement, int index, boolean update) throws SQLException {
            if (datasetColumn) statement.setString(index++, dataset);
            if (standardColumns) {
                bindAuditTime(statement, index++);
                if (!update) bindAuditTime(statement, index++);
                statement.setString(index++, audit.user());
            }
            return index;
        }

        private void bindAuditTime(PreparedStatement statement, int index) throws SQLException {
            if (db.gpkg()) statement.setLong(index, audit.time().getTime());
            else statement.setTimestamp(index, audit.time());
        }

        private List<String> writeMetadataColumns(boolean update) {
            var columns = new ArrayList<String>(4);
            if (datasetColumn) columns.add(T_DATASET_NAME);
            if (standardColumns) {
                columns.add(T_LAST_CHANGE);
                if (!update) columns.add(T_CREATE_DATE);
                columns.add(T_USER);
            }
            return columns;
        }

        private PreparedStatement prepareWrite(Table table, CompositionColumn composition, boolean update) throws SQLException {
            var names = new ArrayList<String>();
            var values = new ArrayList<String>();
            if (!update) {
                names.add(db.rowId());
                values.add("?");
            }
            if (mapping.hasBasketColumn()) {
                names.add(T_BASKET);
                values.add("?");
            }
            for (String metadata : writeMetadataColumns(update)) {
                names.add(metadata);
                values.add("?");
            }
            if (table.hasDiscriminator()) {
                names.add(T_TYPE);
                values.add("?");
            }
            if (table.hasTidColumn()) {
                names.add(T_ILI_TID);
                values.add("?");
            }
            if (composition != null) {
                names.add(T_SEQ);
                names.add(quote(composition.ownerColumn()));
                values.add("?");
                values.add("?");
            }
            for (var column : table.columns()) {
                for (var name : column.physicalNames()) {
                    names.add(quote(name));
                    values.add(column.kind().geometry() ? db.geometryParameter()
                            : column.jsonStructure().isPresent() ? db.jsonParameter() : "?");
                }
                column.positionColumn().ifPresent(position -> {
                    names.add(quote(position));
                    values.add("?");
                });
            }
            if (update) {
                var assignments = new StringJoiner(", ");
                for (int i = 0; i < names.size(); i++) assignments.add(names.get(i) + " = " + values.get(i));
                return db.connection().prepareStatement("UPDATE " + db.table(table.name()) + " SET " + assignments
                        + " WHERE " + db.rowId() + " = ? AND " + T_BASKET + " = ?");
            }
            return db.connection().prepareStatement("INSERT INTO " + db.table(table.name())
                    + " (" + String.join(", ", names) + ") VALUES (" + String.join(", ", values) + ")");
        }

        private int bindValue(PreparedStatement statement, int index, Table table, Column column, TransferValue value)
                throws SQLException {
            if (column.kind().geometry()) {
                return db.bindGeometry(statement, index, table.name(), column, (TransferGeometry) value);
            }
            return bindScalar(statement, index, column, value);
        }

        private int bindScalar(PreparedStatement statement, int index, Column column, TransferValue value)
                throws SQLException {
            return bindScalar(statement, index, column, value, column.enumText().map(text -> text.label(value)).orElse(null));
        }

        private int bindScalar(PreparedStatement statement, int index, Column column, TransferValue value, String label)
                throws SQLException {
            int next = index + 1;
            if (column.enumText().isPresent()) statement.setString(next++, label);
            if (value == null || value == Undefined.INSTANCE) {
                statement.setNull(index, Types.NULL);
                return next;
            }
            if (column.scalarText(mapping.schemaOptions())) {
                String text = DbScalarText.write(value);
                if (!rawScalarText) DbScalarText.temporalLexeme(column.kind(), text, column.slot().name().declared().toString());
                statement.setString(index, text);
                return next;
            }
            switch (column.kind()) {
                case TEXT, FORMATTED -> statement.setString(index, ((Text) value).value());
                case OID_TEXT -> statement.setString(index, ((Oid) value).lexeme());
                case CLASS_NAME, ATTRIBUTE_PATH -> statement.setString(index, DbScalarText.write(value));
                case BINARY -> statement.setBytes(index, ((Binary) value).bytes());
                case XML -> db.bindXml(statement, index, (XmlFragment) value);
                case UUID -> db.bindUuid(statement, index,
                        uuid(((Oid) value).lexeme(), column.slot().name().declared().toString()));
                case BOOLEAN -> statement.setBoolean(index, ((BooleanValue) value).value());
                case ENUMERATION -> {
                    var enumeration = (Enumeration) value;
                    if (column.enumeration().isPresent()) {
                        statement.setLong(index, column.enumeration().orElseThrow().number(enumeration,
                                column.slot().name().declared().toString()));
                    } else {
                        statement.setString(index, String.join(".", enumeration.path()));
                    }
                }
                case INTEGER -> statement.setInt(index, integerValue((NumberValue) value, column.slot().name().declared().toString()));
                case BIGINT -> statement.setLong(index, bigIntValue((NumberValue) value, column.slot().name().declared().toString()));
                case DECIMAL -> db.bindDecimal(statement, index, (NumberValue) value, column.slot().name().declared().toString());
                case DATE -> db.bindDate(statement, index, (Text) value, column.slot().name().declared().toString());
                case TIME -> db.bindTime(statement, index, (Text) value, column.slot().name().declared().toString());
                case DATETIME -> db.bindTimestamp(statement, index, (Text) value, column.slot().name().declared().toString());
                case REFERENCE_TEXT -> statement.setString(index, writeExternalTextReference(mapping,
                        column.target().orElseThrow(), (Reference) value, column.slot().name().declared().toString()));
                case POINT, POLYLINE, SURFACE, MULTIPOINT, MULTICURVE, MULTISURFACE, REFERENCE ->
                        throw new DbException("Unsupported value for " + column.slot().name().declared());
            }
            return next;
        }

        private TransferValue unwrapSingleCollection(Column column, TransferValue value, String context) {
            var single = mapping.singleCollection(column);
            if (single != null && value != null && value != Undefined.INSTANCE) {
                if (!(value instanceof Repeated repeated) || repeated.kind() != single || repeated.values().size() > 1) {
                    throw new DbException("Expected at most one " + single + " element in " + context
                            + " at " + column.slot().name().declared());
                }
                value = repeated.values().isEmpty() ? null : repeated.values().getFirst();
            }
            return value;
        }

        private int bindColumn(PreparedStatement statement, int index, Table table, Column column, long id,
                               String context, BasketId basket, TransferValue value) throws SQLException {
            value = unwrapSingleCollection(column, value, context);
            if (column.kind().geometry()) value = storedGeometry(column, value, context);
            if (column.expandedStructure().isPresent()) {
                var expanded = column.expandedStructure().orElseThrow();
                String path = column.slot().name().declared() + " of object " + context;
                if (expanded.direct()) {
                    var items = expanded.items(value, path);
                    for (int position = 0; position < expanded.groups().size(); position++) {
                        var field = expanded.groups().get(position).fields().getFirst();
                        var element = position < items.size() ? items.get(position) : null;
                        index = bindColumn(statement, index, table, field, id, context, basket, element);
                    }
                    return index;
                }
                return bindExpanded(statement, index, expanded, value, path);
            }
            if (column.jsonStructure().isPresent()) {
                statement.setString(index, column.jsonStructure().orElseThrow().encode(value,
                        column.slot().name().declared() + " of object " + context));
                return index + 1;
            }
            if (column.array().isPresent()) {
                var array = column.array().orElseThrow();
                String path = column.slot().name().declared() + " of object " + context;
                var values = array.disassemble(value, path);
                if (array.idTarget().isPresent() && !values.isEmpty()) {
                    var target = mapping.table(array.target().orElseThrow());
                    var references = new ArrayList<Reference>(values.size());
                    for (var item : values) {
                        token.throwIfCancellationRequested();
                        var reference = (Reference) item;
                        if (reference.external() != array.external() || reference.orderPosition().isPresent()
                                || (!array.external() && reference.targetBasket().filter(bid -> !bid.value().equals(basket.value())).isPresent())
                                || (reference.target() instanceof ObjectOid) != hasWireOid(mapping, target)) {
                            throw new DbException("Unsupported array reference at " + path);
                        }
                        references.add(reference);
                    }
                    var patches = array.external() ? externalArraysByBasket.computeIfAbsent(basketId, ignored -> new ArrayList<>())
                            : pendingArrays;
                    patches.add(new PendingArray(new ReferenceColumn(table.name(), column), id, path, references));
                    db.bindArray(statement, index, array, List.of(), path);
                } else if (array.kind() == DbMapping.Kind.REFERENCE_TEXT) {
                    var texts = new ArrayList<Object>(values.size());
                    for (var item : values) {
                        token.throwIfCancellationRequested();
                        texts.add(writeExternalTextReference(mapping, array.target().orElseThrow(), (Reference) item, path));
                    }
                    db.bindArray(statement, index, array, texts, path);
                } else {
                    db.bindArray(statement, index, array, values, path);
                }
                return index + 1;
            }
            if (column.textExpansion().isPresent()) {
                for (var text : column.textExpansion().orElseThrow().disassemble(value, column.slot().name().declared()
                        + " of object " + context)) {
                    statement.setString(index++, text);
                }
                return index;
            }
            if (column.catalogueReference().isPresent() && value != null && value != Undefined.INSTANCE) {
                var binding = column.catalogueReference().orElseThrow();
                if (!(value instanceof Structured structure) || !binding.structure().equals(structure.type())
                        || structure.values().keySet().stream().anyMatch(field -> !binding.field().symbol().equals(field))) {
                    throw new DbException("Unsupported catalogue reference in " + context + " at " + column.slot().name().declared());
                }
                value = structure.values().get(binding.field().symbol());
            }
            Optional<BigInteger> position = Optional.empty();
            if (column.kind() == DbMapping.Kind.REFERENCE && value instanceof Reference reference) {
                Long targetId = referenceId(table, column, id, context, basket, reference);
                bindReferenceId(statement, index++, targetId);
                position = reference.orderPosition();
            } else {
                index = bindValue(statement, index, table, column, value);
            }
            if (column.positionColumn().isPresent()) {
                bindPosition(statement, index++, position, column);
            } else if (position.isPresent()) {
                throw new DbException("Unexpected role position at " + column.slot().name().declared());
            }
            return index;
        }

        private static void bindReferenceId(PreparedStatement statement, int index, Long targetId) throws SQLException {
            if (targetId == null) {
                statement.setNull(index, Types.BIGINT);
            } else {
                statement.setLong(index, targetId);
            }
        }

        private int bindExpanded(PreparedStatement statement, int index, DbExpandedStructure expanded,
                                        TransferValue value, String context) throws SQLException {
            var items = expanded.items(value, context);
            for (int position = 0; position < expanded.groups().size(); position++) {
                var group = expanded.groups().get(position);
                var element = position < items.size() ? items.get(position) : null;
                var item = element == null ? null : expanded.checked(element, context);
                statement.setString(index++, item == null ? null : expanded.typeName());
                for (var field : group.fields()) {
                    var fieldValue = item == null ? null : item.values().get(field.slot().symbol());
                    index = field.expandedStructure().isPresent()
                            ? bindExpanded(statement, index, field.expandedStructure().orElseThrow(), fieldValue,
                                    group.path() + "." + field.slot().name().declared().last())
                            : bindScalar(statement, index, field, fieldValue);
                }
            }
            return index;
        }

        private static void bindPosition(PreparedStatement statement, int index, Optional<BigInteger> position,
                                         Column column) throws SQLException {
            if (position.isEmpty()) {
                statement.setNull(index, Types.BIGINT);
                return;
            }
            try {
                statement.setLong(index, position.orElseThrow().longValueExact());
            } catch (ArithmeticException e) {
                throw new DbException("Role position exceeds the 64-bit integer encoding of "
                        + column.slot().name().declared(), e);
            }
        }

        private Long referenceId(Table table, Column column, long id, String tid, BasketId basket,
                                 Reference reference) throws SQLException {
            if (column.slot() instanceof RoleSlot role && role.role().targets().size() > 1) {
                if (reference.external() || reference.orderPosition().isPresent()
                        || reference.targetBasket().filter(target -> !target.value().equals(basket.value())).isPresent()) {
                    throw new DbException("Unsupported reference in " + tid + " at " + role.name().declared());
                }
                if (table.column(role.symbol()).equals(column)) {
                    pendingRoles.add(new PendingRole(table, role, id, tid, reference));
                }
                return null;
            }
            boolean resolveFromFinalDatabase = column.external() && mapping.singleCollection(column) != null;
            return referenceId(new ReferenceColumn(table.name(), column), id, tid, basket, reference,
                    mapping.requiresEarlyReference(table, column), resolveFromFinalDatabase);
        }

        private Long referenceId(ReferenceColumn source, long id, String tid, BasketId basket, Reference reference,
                                 boolean requiresEarlyReference, boolean resolveFromFinalDatabase) throws SQLException {
            var column = source.column();
            boolean external = column.external();
            var root = mapping.referenceRoot(column);
            if (reference.external() != external
                    || (!external && reference.targetBasket().filter(target -> !target.value().equals(basket.value())).isPresent())
                    || (reference.target() instanceof ObjectOid) != hasWireOid(mapping, root)) {
                throw new DbException("Unsupported reference in " + tid + " at " + column.slot().name().declared());
            }
            String targetTid = storedTid(root, reference.target().value());
            var patch = new Pending(source, id, tid, targetTid, reference.targetBasket(), resolveFromFinalDatabase);
            var target = resolveFromFinalDatabase ? null : (external ? externalObjects : objects).get(patch.targetTid());
            if (target == null && requiresEarlyReference) {
                return reserveReferenceTarget(patch);
            }
            if (target == null) {
                if (external) {
                    externalPendingByBasket.computeIfAbsent(basketId, ignored -> new ArrayList<>()).add(patch);
                } else {
                    pending.add(patch);
                }
            } else {
                checkReference(patch, target);
            }
            return target != null && mappedInColumn(column, target) ? target.id() : null;
        }

        private long reserveReferenceTarget(Pending source) throws SQLException {
            var reserved = reservations.get(source.targetTid());
            if (reserved == null) {
                var family = mapping.identityFamily(source.column().targetRelation());
                var previous = existingObjects.get(new DbDatasetWrite.ObjectKey(family, source.targetTid()));
                reserved = new ReferenceReservation(previous == null ? db.nextId() : previous.id(), new ArrayList<>());
                reservations.put(source.targetTid(), reserved);
            }
            reserved.references().add(source);
            return reserved.id();
        }

        private boolean mappedInColumn(Column column, StoredObject target) {
            return column.referenceTable().isEmpty() || mapping.occupies(target.type(), column.referenceTable().orElseThrow());
        }

        void finishBasket() throws SQLException {
            if (!reservations.isEmpty()) checkReference(reservations.values().iterator().next().references().getFirst(), null);
            patchReferences(pending, objects);
            pending.clear();
            patchAlternativeRoles();
            pendingRoles.clear();
            patchArrayReferences(pendingArrays);
            pendingArrays.clear();
            objects.clear();
            if (updating) {
                if (existingObjects.isEmpty()) {
                    removedByBasket.remove(basketId);
                } else {
                    removedByBasket.put(basketId, List.copyOf(existingObjects.values()));
                }
            }
            existingObjects = Map.of();
            if (importStatistics) writeBasketStatistics();
        }

        private void writeBasketStatistics() throws SQLException {
            String sql = "INSERT INTO " + db.technicalTable(Ili2dbLayout.IMPORT_BASKET)
                    + " (" + db.rowId() + ", importrun, basket, objectcount) VALUES (?, ?, ?, ?)";
            try (var statement = db.connection().prepareStatement(sql)) {
                statement.setLong(1, db.nextId());
                statement.setLong(2, importRunId);
                statement.setLong(3, basketId);
                statement.setLong(4, basketObjectCount);
                statement.executeUpdate();
            }
        }

        void finishTransfer() throws SQLException {
            // Only the last delivery of each basket contributes removals. Some targets were
            // cached while processing an earlier version of a basket in the same update.
            var removedObjects = removedByBasket.values().stream().flatMap(List::stream).toList();
            DbDatasetWrite.deleteRemovedObjects(db, mapping, removedObjects, token);
            if (!removedObjects.isEmpty() && !externalObjects.isEmpty()) {
                var removedIds = removedObjects.stream().map(DbDatasetWrite.ExistingObject::id).collect(Collectors.toSet());
                externalObjects.values().removeIf(target -> removedIds.contains(target.id()));
            }
            for (var references : externalPendingByBasket.values()) {
                patchReferences(references, externalObjects);
            }
            for (var arrays : externalArraysByBasket.values()) patchArrayReferences(arrays);
        }

        private void patchReferences(List<Pending> references, Map<String, StoredObject> targets) throws SQLException {
            for (var patch : references) {
                token.throwIfCancellationRequested();
                // A cached object cannot establish uniqueness in the final set of persisted targets.
                var target = patch.resolveFromFinalDatabase() ? null : targets.get(patch.targetTid());
                if (target == null && patch.column().external()) {
                    target = findReference(db, mapping, patch.column(), patch.targetTid(),
                            patch.targetBasket().map(BasketId::value));
                }
                checkReference(patch, target);
                if (!mappedInColumn(patch.column(), target)) continue;
                patchReference(patch.source(), target, patch.objectId(), patch.objectTid());
            }
        }

        private void patchAlternativeRoles() throws SQLException {
            for (var patch : pendingRoles) {
                token.throwIfCancellationRequested();
                var ref = patch.reference();
                String tid = ref.target().value();
                var exact = objects.get(tid);
                var canonical = objects.get(tid.toLowerCase(Locale.ROOT));
                Column selected = null;
                StoredObject target = null;
                for (var column : patch.table().columns()) {
                    if (!column.slot().symbol().equals(patch.role().symbol())) continue;
                    var root = mapping.referenceRoot(column);
                    var candidate = root.uuidIdentity() ? canonical : exact;
                    if (candidate == null || (ref.target() instanceof ObjectOid) != hasWireOid(mapping, root)
                            || !mapping.isAssignableTo(candidate.type(), column.target().orElseThrow())
                            || !mappedInColumn(column, candidate)) continue;
                    if (selected != null) throw ambiguousTarget(tid, patch.role().name().declared().toString());
                    selected = column;
                    target = candidate;
                }
                if (selected == null) {
                    throw new DbException("Cannot encode reference from " + patch.objectTid() + " at "
                            + patch.role().name().declared() + " to " + tid + " as an ID in an alternative target table in this basket");
                }
                patchReference(new ReferenceColumn(patch.table().name(), selected), target, patch.objectId(), patch.objectTid());
            }
        }

        private void patchReference(ReferenceColumn source, StoredObject target, long objectId, String objectTid)
                throws SQLException {
            var statement = referenceUpdate(source);
            statement.setLong(1, target.id());
            statement.setLong(2, objectId);
            if (statement.executeUpdate() != 1) throw new DbException("Could not patch reference on object " + objectTid);
        }

        private void patchArrayReferences(List<PendingArray> pending) throws SQLException {
            for (var patch : pending) {
                var array = patch.column().column().array().orElseThrow();
                var targetType = array.target().orElseThrow();
                var targetTable = mapping.table(targetType);
                var ids = new ArrayList<Object>(patch.references().size());
                for (var reference : patch.references()) {
                    token.throwIfCancellationRequested();
                    String tid = storedTid(targetTable, reference.target().value());
                    var target = array.external()
                            ? findReference(db, mapping, targetType, targetTable, tid, reference.targetBasket().map(BasketId::value), patch.path())
                            : objects.get(tid);
                    if (target == null || !targetType.equals(target.type())) {
                        String scope = array.external() ? "the schema" : "this basket";
                        throw new DbException("Cannot encode array reference to " + tid + " in " + scope + " at " + patch.path());
                    }
                    ids.add(target.id());
                }
                var statement = referenceUpdate(patch.column());
                db.bindArray(statement, 1, array, ids, patch.path());
                statement.setLong(2, patch.objectId());
                if (statement.executeUpdate() != 1) throw new DbException("Could not patch array at " + patch.path());
            }
        }

        private PreparedStatement referenceUpdate(ReferenceColumn key) throws SQLException {
            var statement = updates.get(key);
            if (statement == null) {
                statement = db.connection().prepareStatement("UPDATE " + db.table(key.table())
                        + " SET " + quote(key.column().name()) + " = ? WHERE " + db.rowId() + " = ?");
                updates.put(key, statement);
            }
            return statement;
        }

        private void checkReference(Pending patch, StoredObject target) {
            if (target == null || !mapping.isAssignableTo(target.type(), patch.column().target().orElseThrow())) {
                String scope = patch.resolveFromFinalDatabase() ? "schema" : patch.column().external() ? "dataset" : "basket";
                throw new DbException("Cannot encode reference from " + patch.objectTid() + " at "
                        + patch.column().slot().name().declared() + " to " + patch.targetTid()
                        + " as an ID in the mapped target table in this " + scope);
            }
            var expectedBid = target.basket().map(BasketId::value);
            var requestedBid = patch.targetBasket().map(BasketId::value);
            if (requestedBid.isPresent() && !requestedBid.equals(expectedBid)) {
                throw new DbException("Wrong target BID for reference from " + patch.objectTid() + " at "
                        + patch.column().slot().name().declared() + " to " + patch.targetTid()
                        + ": expected " + expectedBid.orElse("<none>") + ", got " + requestedBid.orElseThrow());
            }
        }

        @Override
        public void close() throws SQLException {
            var statements = new ArrayList<>(inserts.values());
            statements.addAll(structureInserts.values());
            statements.addAll(objectUpdates.values());
            statements.addAll(updates.values());
            closeStatements(statements);
        }
    }

    private record StoredObject(long id, SymbolRef type, Optional<BasketId> basket) { }

    private record ReferenceReservation(long id, List<Pending> references) { }

    private record ReferenceColumn(String table, Column column) { }

    private record PendingRole(Table table, RoleSlot role, long objectId, String objectTid, Reference reference) { }

    private record PendingArray(ReferenceColumn column, long objectId, String path, List<Reference> references) { }

    private record Pending(ReferenceColumn source, long objectId, String objectTid, String targetTid,
                           Optional<BasketId> targetBasket, boolean resolveFromFinalDatabase) {
        Column column() { return source.column(); }
    }
}
