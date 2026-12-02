package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ModelFixtures.fixture;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

final class ExternalReferenceCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();
    private static final String MODEL = "ExternalCollections24";
    private static final String DIRECTORY = "external-reference-collections/";
    private static final String LINKS = MODEL + ".Data.Asset.Links";
    private static final String SINGLE_LINK = MODEL + ".Data.Asset.SingleLink";
    private static final String SINGLE_RELATED = MODEL + ".Data.Asset.SingleRelated";
    private static final List<String> TABLES = List.of(
            "t_ili2db_dataset", "t_ili2db_basket", "asset", "target", "asset_links", "asset_related");

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void resolvesStoredTargetsAndPreservesPublishedSelectionOnAmbiguity(Backend backend) throws Exception {
        Target db = createSchema(backend);
        Path catalog = fixture(work, DIRECTORY + "catalog.xtf");
        Path owner = fixture(work, DIRECTORY + "owner.xtf");
        assertCliSuccess(db, "import", MODEL, "catalog", catalog);
        assertCliSuccess(db, "import", MODEL, "owners", owner);

        Path output = work.resolve("published.xtf");
        assertCliSuccess(db, "export", MODEL, null, output, "--basket", "owners-basket");
        var baskets = children(readDataSection(output, 24));
        assertEquals(List.of("owners-basket"), baskets.stream().map(basket -> id(basket, 24, "bid")).toList());
        var objects = children(baskets.getFirst());
        assertEquals(List.of("owner-asset"), objects.stream().map(object -> id(object, 24, "tid")).toList());
        var fields = children(objects.getFirst());
        assertEquals(List.of("b", "a", "b"), fields.stream().filter(field -> field.getLocalName().equals("Links"))
                .map(field -> id(field, 24, "ref")).toList());
        assertEquals(List.of("a", "a"), fields.stream().filter(field -> field.getLocalName().equals("Related"))
                .map(field -> id(field, 24, "ref")).toList());

        Path missing = Files.writeString(work.resolve("missing.xtf"), Files.readString(owner)
                .replace("owners-basket", "missing-basket").replace("owner-asset", "missing-owner")
                .replace("i:ref=\"a\"", "i:ref=\"absent\""));
        Path ambiguous = fixture(work, DIRECTORY + "ambiguous.xtf");
        try (var sql = db.connect()) {
            assertStoredTargets(db, sql);
            var before = rowCounts(db, sql);
            assertCliFailure(db, "import", MODEL, "missing", missing,
                    "Cannot encode reference from missing-owner at " + LINKS + " to absent");
            assertEquals(before, rowCounts(db, sql), "rows after a missing target");
            assertCliFailure(db, "import", MODEL, "ambiguous", ambiguous, "Ambiguous stored reference target a at " + LINKS);
            assertEquals(before, rowCounts(db, sql), "rows after an ambiguous target");
            assertStoredTargets(db, sql);
        }

        Path additional = Files.writeString(work.resolve("duplicate-catalog.xtf"), Files.readString(catalog)
                .replace("catalog-basket", "other-catalog-basket").replace("i:tid=\"b\"", "i:tid=\"c\""));
        assertCliSuccess(db, "import", MODEL, "other-catalog", additional);
        byte[] published = Files.readAllBytes(output);
        assertCliFailure(db, "export", MODEL, null, output, "Ambiguous stored reference target a at " + LINKS,
                "--basket", "owners-basket");
        assertArrayEquals(published, Files.readAllBytes(output));
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void protectsTargetsFromDatasetMutationsWithoutForeignKeys(Backend backend) throws Exception {
        Target db = createSchema(backend);
        Path catalog = fixture(work, DIRECTORY + "catalog.xtf");
        assertCliSuccess(db, "import", MODEL, "catalog", catalog);
        assertCliSuccess(db, "import", MODEL, "owners", fixture(work, DIRECTORY + "owner.xtf"));
        Path remainingTarget = Files.writeString(work.resolve("remaining-target.xtf"), Files.readString(catalog)
                .replace("      <Target i:tid=\"a\"/>\n", ""));

        try (var sql = db.connect()) {
            var keys = foreignKeyColumns(db, sql);
            assertFalse(keys.contains("asset_links:links:target"));
            assertFalse(keys.contains("asset_related:related:target"));
            var before = rowCounts(db, sql);
            String target = scalar(sql, "SELECT t_id FROM " + db.table("target") + " WHERE t_ili_tid='a'");
            assertNotNull(target);
            assertCliFailure(db, "update", MODEL, "catalog", remainingTarget, "Cannot delete referenced object T_Id " + target);
            assertCliFailure(db, "replace", MODEL, "catalog", remainingTarget, "Cannot replace referenced object T_Id ");
            assertCliFailure(db, "delete", MODEL, "catalog", null, "Cannot delete referenced object T_Id ");
            assertEquals(before, rowCounts(db, sql), "rows after blocked mutations");
            assertStoredTargets(db, sql);

            assertCliSuccess(db, "delete", MODEL, "owners", null);
            assertCliSuccess(db, "update", MODEL, "catalog", remainingTarget);
            assertNull(scalar(sql, "SELECT t_id FROM " + db.table("target") + " WHERE t_ili_tid='a'"));
            assertEquals(List.of("1", "1", "0", "1", "0", "0"), rowCounts(db, sql));
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void updatesSingletonsAndRollsBackInvalidFinalTargets(Backend backend) throws Exception {
        Target db = createSchema(backend);
        assertCliSuccess(db, "import", MODEL, "catalog", fixture(work, DIRECTORY + "catalog.xtf"));
        Path input = fixture(work, DIRECTORY + "singletons.xtf");
        assertCliSuccess(db, "import", MODEL, "owners", input);

        String update = Files.readString(input).replace("<Label>before</Label>", "<Label>after</Label>")
                .replace("        <SingleLink i:ref=\"b\"/>\n", "")
                .replace("<SingleRelated i:ref=\"a\"/>", "<SingleRelated i:ref=\"b\"/>");
        Path updated = Files.writeString(work.resolve("updated-singletons.xtf"), update);
        String invalid = update.replace("<Label>after</Label>", "<Label>not-committed</Label>");
        String last = "<Label>last</Label>\n        <SingleRelated i:ref=\"b\"/>";
        Path tooMany = Files.writeString(work.resolve("too-many-singletons.xtf"), invalid.replace(last,
                "<Label>last</Label>\n        <SingleLink i:ref=\"a\"/>\n        <SingleLink i:ref=\"b\"/>"
                        + "\n        <SingleRelated i:ref=\"b\"/>"));
        Path missing = Files.writeString(work.resolve("missing-singleton.xtf"),
                invalid.replace(last, last.replace("i:ref=\"b\"", "i:ref=\"absent\"")));
        Path ambiguous = Files.writeString(work.resolve("ambiguous-singleton.xtf"),
                Files.readString(fixture(work, DIRECTORY + "ambiguous.xtf")).replace("<Links ", "<SingleLink "));

        try (var sql = db.connect()) {
            String firstId = value(db, sql, "first-owner", "t_id");
            String lastId = value(db, sql, "last-owner", "t_id");
            String a = scalar(sql, "SELECT t_id FROM " + db.table("target") + " WHERE t_ili_tid='a'");
            String b = scalar(sql, "SELECT t_id FROM " + db.table("target") + " WHERE t_ili_tid='b'");
            assertNotNull(firstId);
            assertNotNull(lastId);
            assertNotNull(a);
            assertNotNull(b);
            assertEquals(b, value(db, sql, "first-owner", "singlelink"));
            assertEquals(a, value(db, sql, "first-owner", "singlerelated"));

            assertCliSuccess(db, "update", MODEL, "owners", updated);
            var beforeFailures = rowCounts(db, sql);
            assertCliFailure(db, "update", MODEL, "owners", tooMany,
                    "Expected at most one LIST element in last-owner at " + SINGLE_LINK);
            assertCliFailure(db, "update", MODEL, "owners", missing,
                    "Cannot encode reference from last-owner at " + SINGLE_RELATED + " to absent");
            assertCliFailure(db, "import", MODEL, "ambiguous", ambiguous,
                    "Ambiguous stored reference target a at " + SINGLE_LINK);
            assertEquals(beforeFailures, rowCounts(db, sql));
            assertEquals(firstId, value(db, sql, "first-owner", "t_id"));
            assertEquals(lastId, value(db, sql, "last-owner", "t_id"));
            assertEquals("after", value(db, sql, "first-owner", "label"));
            assertNull(value(db, sql, "first-owner", "singlelink"));
            assertEquals(b, value(db, sql, "first-owner", "singlerelated"));
            assertEquals(b, value(db, sql, "last-owner", "singlerelated"));
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void rejectsTextReferenceStorageForExternalCollections(Backend backend) throws Exception {
        Target db = POSTGIS.target(work.resolve("external-text.gpkg"), backend);
        assertCliFailure(db, "schemaimport", MODEL, null, fixture(work, DIRECTORY + MODEL + ".ili"),
                "--sql-ext-ref-cols for external direct collection at " + LINKS,
                "--create-basket-col", "--create-tid-col", "--sql-ext-ref-cols");
    }

    private Target createSchema(Backend backend) throws Exception {
        Target db = POSTGIS.target(work.resolve("external-collections.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture(work, DIRECTORY + MODEL + ".ili"));
        return db;
    }

    private static List<String> rowCounts(Target db, Connection sql) throws SQLException {
        var counts = new ArrayList<String>();
        for (String table : TABLES) counts.add(scalar(sql, "SELECT count(*) FROM " + db.table(table)));
        return counts;
    }

    private static String value(Target db, Connection sql, String owner, String column) throws SQLException {
        return scalar(sql, "SELECT " + column + " FROM " + db.table("asset") + " WHERE t_ili_tid='" + owner + "'");
    }

    private static void assertStoredTargets(Target db, Connection sql) throws SQLException {
        assertStoredTargets(db, sql, "links", List.of("b", "a", "b"));
        assertStoredTargets(db, sql, "related", List.of("a", "a"));
    }

    private static void assertStoredTargets(Target db, Connection sql, String column, List<String> expected) throws SQLException {
        String helper = "asset_" + column;
        String query = """
                SELECT item.t_seq, target.t_ili_tid, source.t_ili_tid, destination.t_ili_tid, asset.t_ili_tid
                FROM %s AS item
                JOIN %s AS asset ON asset.t_id = item.%s AND asset.t_basket = item.t_basket
                JOIN %s AS target ON target.t_id = item.%s
                JOIN %s AS source ON source.t_id = item.t_basket
                JOIN %s AS destination ON destination.t_id = target.t_basket
                ORDER BY item.t_seq
                """.formatted(db.table(helper), db.table("asset"), helper, db.table("target"), column,
                db.table("t_ili2db_basket"), db.table("t_ili2db_basket"));
        var actual = new ArrayList<String>();
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(query)) {
            while (rows.next()) {
                assertEquals(Integer.toString(actual.size()), rows.getString(1), column + " position");
                assertEquals("owners-basket", rows.getString(3));
                assertEquals("catalog-basket", rows.getString(4));
                assertEquals("owner-asset", rows.getString(5));
                actual.add(rows.getString(2));
            }
        }
        assertEquals(expected, actual, column);
    }
}
