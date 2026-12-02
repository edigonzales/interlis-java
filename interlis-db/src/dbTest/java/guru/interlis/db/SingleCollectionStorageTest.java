package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.db.PostgisTestServer.Backend;
import guru.interlis.execution.CancellationToken;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.cli;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SingleCollectionStorageTest {
    private static final String MODEL = "SingleCollections24";
    private static final String DIRECTORY = "single-collections/";
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void storesSingleValuesAndRollsBackAnUpdateWithAnOverfullCollection(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("single-collections.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture(work, DIRECTORY + MODEL + ".ili"), "--create-fk");
        var input = fixture(work, DIRECTORY + "single-collections.xtf");
        var update = fixture(work, DIRECTORY + "single-collections-update.xtf");
        assertCliSuccess(db, "import", MODEL, "assets", input);

        var overfull = Files.writeString(work.resolve("overfull.xtf"), Files.readString(update)
                .replace("<Label>waiting</Label>", "<Label>waiting</Label><IntEntry>1</IntEntry><IntEntry>2</IntEntry>"));

        try (var sql = db.connect()) {
            var original = new StoredValues("before", "original", "first line\nsecond line", false, "0",
                    "Family.High", "b", "a", "required");
            var waiting = new StoredValues("waiting", null, null, null, null, null, null, null, null);
            var assetId = identity(db, sql, "asset", "asset");
            var waitingId = identity(db, sql, "asset", "waiting");
            var targetA = identity(db, sql, "target", "a");
            var targetB = identity(db, sql, "target", "b");
            assertEquals(original, storedValues(db, sql, "asset"));
            assertEquals(waiting, storedValues(db, sql, "waiting"));

            var rejected = cli(db, "update", MODEL, "assets", overfull, CancellationToken.none());
            assertEquals(1, rejected.code(), rejected::diagnostics);
            assertTrue(rejected.diagnostics().contains(MODEL + ".Data.Asset.IntEntry"), rejected::diagnostics);
            assertTrue(rejected.diagnostics().contains("waiting"), rejected::diagnostics);
            assertEquals(original, storedValues(db, sql, "asset"));
            assertEquals(waiting, storedValues(db, sql, "waiting"));
            assertEquals(assetId, identity(db, sql, "asset", "asset"));

            assertCliSuccess(db, "update", MODEL, "assets", update);
            assertEquals(new StoredValues("after", "", null, true, "20", null, "a", null, "required"),
                    storedValues(db, sql, "asset"));
            assertEquals(waiting, storedValues(db, sql, "waiting"));
            assertEquals(assetId, identity(db, sql, "asset", "asset"));
            assertEquals(waitingId, identity(db, sql, "asset", "waiting"));
            assertEquals(targetA, identity(db, sql, "target", "a"));
            assertEquals(targetB, identity(db, sql, "target", "b"));
        }

        var output = work.resolve("updated.xtf");
        assertCliSuccess(db, "export", MODEL, "assets", output);
        var data = basket(readDataSection(output, 24), 24, MODEL + ".Data", "single-basket");
        var asset = children(data).stream().filter(row -> id(row, 24, "tid").equals("asset")).findFirst().orElseThrow();
        var waiting = children(data).stream().filter(row -> id(row, 24, "tid").equals("waiting")).findFirst().orElseThrow();
        assertEquals(List.of("Label", "TextEntry", "FlagEntry", "IntEntry", "Link", "OneEntry"),
                children(asset).stream().map(Element::getLocalName).toList());
        assertEquals("", DbTestSupport.child(asset, "TextEntry").getTextContent());
        assertEquals("a", id(DbTestSupport.child(asset, "Link"), 24, "ref"));
        assertEquals(List.of("Label"), children(waiting).stream().map(Element::getLocalName).toList());
    }

    private record StoredValues(String label, String text, String memo, Boolean flag, String number,
                                String grade, String link, String related, String required) { }

    private static StoredValues storedValues(Target db, Connection sql, String tid) throws Exception {
        String query = """
                SELECT asset.label, asset.textentry, asset.memo, asset.flagentry, asset.intentry, asset.enumentry,
                       link.t_ili_tid, related.t_ili_tid, asset.oneentry
                FROM %s asset
                LEFT JOIN %s link ON link.t_id = asset.link
                LEFT JOIN %s related ON related.t_id = asset.related
                WHERE asset.t_ili_tid = ?
                """.formatted(db.table("asset"), db.table("target"), db.table("target"));
        try (var statement = sql.prepareStatement(query)) {
            statement.setString(1, tid);
            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next(), tid);
                boolean flag = rows.getBoolean(4);
                var values = new StoredValues(rows.getString(1), rows.getString(2), rows.getString(3),
                        rows.getObject(4) == null ? null : flag, rows.getString(5), rows.getString(6),
                        rows.getString(7), rows.getString(8), rows.getString(9));
                assertFalse(rows.next(), tid);
                return values;
            }
        }
    }

    private static String identity(Target db, Connection sql, String table, String tid) throws Exception {
        String identity = scalar(sql, "SELECT t_id || ':' || t_basket FROM " + db.table(table) + " WHERE t_ili_tid = '" + tid + "'");
        assertTrue(identity != null && !identity.isEmpty(), tid);
        return identity;
    }
}
