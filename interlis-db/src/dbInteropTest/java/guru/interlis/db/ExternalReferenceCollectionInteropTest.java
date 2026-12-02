package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.w3c.dom.Element;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ModelFixtures.headerModels;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ExternalReferenceCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();
    private static final String MODEL = "ExternalCollections24";
    private static final String DIRECTORY = "external-reference-collections/";
    private static final CollectionValues ORIGINAL = new CollectionValues(
            "before", List.of("b", "a", "b"), List.of("c", "b", "c"), "b", "c");
    private static final CollectionValues SHORTENED = new CollectionValues(
            "after", List.of("a", "b"), List.of("c"), "a", "b");
    private static final CollectionValues SINGLETON_UPDATE = new CollectionValues(
            "before", ORIGINAL.links(), ORIGINAL.related(), null, "a");

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var source = fixture(work, DIRECTORY + MODEL + ".ili");
        var delivery = fixture(work, DIRECTORY + "initial.xtf");
        var update = fixture(work, DIRECTORY + "shortened.xtf");
        var singletonUpdate = fixture(work, DIRECTORY + "singleton-update.xtf");
        var baseline = new TestDatabase(work, postgres, "external_collection_reference");
        var own = baseline.peer("external_collection_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, MODEL, "newClass", "--createFk");
        assertSchemaWithIdentityColumns(own, MODEL, source, "--create-fk");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            var keys = foreignKeyColumns(baseline, expected);
            assertEquals(keys, foreignKeyColumns(own, actual));
            assertTrue(keys.containsAll(Set.of("asset_links:links:target", "asset_links:asset_links:asset",
                    "asset_links:t_basket:t_ili2db_basket", "asset_related:related:target",
                    "asset_related:asset_related:asset", "asset_related:t_basket:t_ili2db_basket",
                    "asset:singlelink:target", "asset:singlerelated:target")), keys::toString);
        }

        importDataset(reference, baseline, "original", delivery);
        assertStoredCollections(baseline, ORIGINAL);
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", MODEL, "original", nativeExport);
        assertDelivery(nativeExport, ORIGINAL, true);

        assertCliSuccess(own, "import", MODEL, "original", delivery);
        assertStoredCollections(own, ORIGINAL);
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "original", referenceExport);
        assertDelivery(referenceExport, ORIGINAL, true);

        var nativeSelection = work.resolve("native-selection.xtf");
        assertCliSuccess(own, "export", MODEL, null, nativeSelection, "--basket", "source");
        assertDelivery(nativeSelection, ORIGINAL, false);
        var referenceSelection = work.resolve("reference-selection.xtf");
        reference.run(own, "%ILI_FROM_DB", "--export", "--baskets", "source", "--exportTid", referenceSelection.toString());
        assertDelivery(referenceSelection, ORIGINAL, false);

        assertCliSuccess(own, "update", MODEL, "original", update);
        assertStoredCollections(own, SHORTENED);
        var updatedExport = work.resolve("updated-export.xtf");
        exportDataset(reference, own, "original", updatedExport);
        assertDelivery(updatedExport, SHORTENED, true);

        reference.run(baseline, "%ILI_FROM_DB", "--update", "--dataset", "original", "--importBid", "--importTid",
                singletonUpdate.toString());
        assertStoredCollections(baseline, SINGLETON_UPDATE);
        var afterReferenceUpdate = work.resolve("after-reference-update.xtf");
        assertCliSuccess(baseline, "export", MODEL, "original", afterReferenceUpdate);
        assertDelivery(afterReferenceUpdate, SINGLETON_UPDATE, true);
    }

    private static void assertStoredCollections(TestDatabase db, CollectionValues expected) throws SQLException {
        try (var sql = db.connect()) {
            assertStoredCollection(db, sql, "links", expected.links());
            assertStoredCollection(db, sql, "related", expected.related());
            assertStoredSingleton(db, sql, "owner", "singlelink", expected.singleLink());
            assertStoredSingleton(db, sql, "owner", "singlerelated", expected.singleRelated());
            assertStoredSingleton(db, sql, "empty", "singlelink", null);
            assertStoredSingleton(db, sql, "empty", "singlerelated", "a");
        }
    }

    private static void assertStoredSingleton(TestDatabase db, Connection sql, String owner, String column, String tid)
            throws SQLException {
        String expectedId = null;
        if (tid != null) {
            expectedId = scalar(sql, "SELECT t_id FROM " + db.table("target") + " WHERE t_ili_tid='" + tid + "'");
            assertNotNull(expectedId, "target " + tid);
        }
        assertEquals(expectedId, scalar(sql, "SELECT " + column + " FROM " + db.table("asset")
                + " WHERE t_ili_tid='" + owner + "'"), owner + "." + column);
    }

    private static void assertStoredCollection(TestDatabase db, Connection sql, String column, List<String> targetTids)
            throws SQLException {
        String helper = "asset_" + column;
        String query = """
                SELECT item.t_seq, owner.t_ili_tid, source.t_ili_tid, target.t_ili_tid, destination.t_ili_tid,
                       item.t_basket = owner.t_basket
                FROM %s item
                LEFT JOIN %s owner ON owner.t_id = item.%s
                LEFT JOIN %s target ON target.t_id = item.%s
                LEFT JOIN %s source ON source.t_id = item.t_basket
                LEFT JOIN %s destination ON destination.t_id = target.t_basket
                ORDER BY item.t_seq
                """.formatted(db.table(helper), db.table("asset"), helper, db.table("target"), column,
                db.table("t_ili2db_basket"), db.table("t_ili2db_basket"));
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(query)) {
            for (int position = 0; position < targetTids.size(); position++) {
                assertTrue(rows.next(), helper + " at position " + position);
                assertEquals(Integer.toString(position), rows.getString(1), helper + " position");
                assertEquals("owner", rows.getString(2), helper + " owner");
                assertEquals("source", rows.getString(3), helper + " source basket");
                assertEquals(targetTids.get(position), rows.getString(4), helper + " target");
                assertEquals("targets", rows.getString(5), helper + " target basket");
                assertTrue(rows.getBoolean(6), helper + " must share the owner's basket");
            }
            assertFalse(rows.next(), helper + " has extra rows");
        }
    }

    private static void assertDelivery(Path output, CollectionValues expected, boolean includesTargets) throws Exception {
        var data = readDataSection(output, 24);
        assertEquals(List.of(MODEL), headerModels(data, 24));
        assertEquals(includesTargets ? 2 : 1, children(data).size());
        var assets = children(basket(data, 24, MODEL + ".Data", "source"));
        assertEquals(List.of("empty", "owner"), assets.stream().map(asset -> id(asset, 24, "tid")).sorted().toList());
        for (var asset : assets) {
            assertName(asset, 24, MODEL + ".Data.Asset");
            if (id(asset, 24, "tid").equals("owner")) {
                assertEquals(expected.label(), child(asset, "Label").getTextContent());
                assertEquals(expected.links(), references(asset, "Links"));
                assertEquals(expected.related().stream().sorted().toList(), references(asset, "Related").stream().sorted().toList());
                assertEquals(expected.singleLink() == null ? List.of() : List.of(expected.singleLink()),
                        references(asset, "SingleLink"));
                assertEquals(List.of(expected.singleRelated()), references(asset, "SingleRelated"));
            } else {
                assertEquals(1, children(asset).size());
                assertEquals(List.of("a"), references(asset, "SingleRelated"));
            }
        }
        if (includesTargets) {
            var targets = children(basket(data, 24, MODEL + ".Data", "targets"));
            assertEquals(List.of("a", "b", "c"), targets.stream().map(target -> id(target, 24, "tid")).sorted().toList());
            targets.forEach(target -> assertName(target, 24, MODEL + ".Data.Target"));
        }
    }

    private static List<String> references(Element asset, String field) {
        return children(asset).stream().filter(element -> field.equals(element.getLocalName())).map(element -> {
            assertEquals("", id(element, 24, "bid"), field);
            return id(element, 24, "ref");
        }).toList();
    }

    private record CollectionValues(String label, List<String> links, List<String> related,
                                    String singleLink, String singleRelated) { }
}
