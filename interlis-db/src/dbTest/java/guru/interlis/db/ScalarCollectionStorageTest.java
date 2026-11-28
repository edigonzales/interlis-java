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
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ScalarCollectionFixtures.MODEL;
import static guru.interlis.db.ScalarCollectionFixtures.assets;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

final class ScalarCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void mutatesCollectionRowsAndRollsBackARejectedUpdate(Backend backend) throws Exception {
        var fixture = new ScalarCollectionFixtures(work);
        var db = POSTGIS.target(work.resolve("mutations.gpkg"), backend);
        fixture.schema(db);
        assertCliSuccess(db, "import", MODEL, "original", fixture.input);
        var independent = fixture.copyDelivery(work.resolve("independent.xtf"), "independent");
        assertCliSuccess(db, "import", MODEL, "independent", independent);

        var brokenUpdate = Files.writeString(work.resolve("broken.xtf"), Files.readString(fixture.update) + "<broken/>");
        try (var sql = db.connect()) {
            String parent = idOfAsset(db, sql, "fixture-data");
            String independentParent = idOfAsset(db, sql, "independent-data");
            String label = scalar(sql, "SELECT t_id FROM " + db.table("asset_labels")
                    + " WHERE asset_labels = " + parent + " AND t_seq = 0");
            assertNotNull(label);
            assertCliFailure(db, "update", MODEL, "original", brokenUpdate, "XML");
            assertEquals(parent, idOfAsset(db, sql, "fixture-data"));
            assertEquals("first", scalar(sql, "SELECT labels FROM " + db.table("asset_labels") + " WHERE t_id = " + label));
            fixture.assertStoredCollections(db, sql, "fixture", false);

            assertCliSuccess(db, "update", MODEL, "original", fixture.update);
            assertEquals(parent, idOfAsset(db, sql, "fixture-data"));
            assertNull(idOfAsset(db, sql, "fixture-removed"));
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("asset_labels") + " WHERE t_id = " + label));
            assertEquals("7", scalar(sql, "SELECT count(*) FROM " + db.table("asset_labels")));
            fixture.assertStoredCollections(db, sql, "fixture", true);

            assertCliSuccess(db, "replace", MODEL, "original", fixture.update);
            assertNotEquals(parent, idOfAsset(db, sql, "fixture-data"));
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("asset_labels") + " WHERE asset_labels = " + parent));
            fixture.assertStoredCollections(db, sql, "fixture", true);

            assertCliSuccess(db, "delete", MODEL, "original", null);
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + db.table("asset")));
            assertEquals("5", scalar(sql, "SELECT count(*) FROM " + db.table("asset_labels")));
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("asset_remarks")));
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + db.table("asset_flags")));
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + db.table("asset_scores")));
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + db.table("asset_grades")));
            assertEquals(independentParent, idOfAsset(db, sql, "independent-data"));
            fixture.assertStoredCollections(db, sql, "independent", false);
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void usesStoredColumnNamesAndProtectsTheExportFromCorruptRows(Backend backend) throws Exception {
        var fixture = new ScalarCollectionFixtures(work);
        var db = POSTGIS.target(work.resolve("stored-collections.gpkg"), backend);
        fixture.schema(db);
        var withEmpty = Files.writeString(work.resolve("empty-text.xtf"),
                Files.readString(fixture.input).replace("<Labels>first</Labels>", "<Labels></Labels>"));
        assertCliSuccess(db, "import", MODEL, "original", withEmpty);
        var independent = fixture.copyDelivery(work.resolve("independent.xtf"), "independent");
        assertCliSuccess(db, "import", MODEL, "independent", independent);
        var output = work.resolve("export.xtf");

        try (var sql = db.connect()) {
            String parent = idOfAsset(db, sql, "fixture-data");
            String helper = db.table("asset_labels");
            String first = scalar(sql, "SELECT t_id FROM " + helper + " WHERE asset_labels = " + parent + " AND t_seq = 0");
            String second = scalar(sql, "SELECT t_id FROM " + helper + " WHERE asset_labels = " + parent + " AND t_seq = 1");
            String third = scalar(sql, "SELECT t_id FROM " + helper + " WHERE asset_labels = " + parent + " AND t_seq = 2");
            assertEquals("", scalar(sql, "SELECT labels FROM " + helper + " WHERE t_id = " + first));
            execute(sql, "UPDATE " + helper + " SET labels = NULL WHERE t_id = " + second);
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + helper + " WHERE t_id = " + second + " AND labels IS NULL"));

            renameColumn(db, sql, "labels", "stored_text");
            renameColumn(db, sql, "asset_labels", "stored_owner");
            assertCliSuccess(db, "export", MODEL, "original", output);
            assertEquals(List.of("", "last", "last"), items(assets(output, "fixture").get("fixture-data"), "Labels"));

            execute(sql, "UPDATE " + helper + " SET t_seq = 0 WHERE t_id = " + third);
            assertExportRejected(db, MODEL, "original", output, "Duplicate scalar collection position");
            execute(sql, "UPDATE " + helper + " SET t_seq = 2 WHERE t_id = " + third);
            execute(sql, "UPDATE " + helper + " SET t_seq = NULL WHERE t_id = " + first);
            assertExportRejected(db, MODEL, "original", output, "Missing scalar collection position");
            execute(sql, "UPDATE " + helper + " SET t_seq = 0 WHERE t_id = " + first);

            String mapping = db.table("t_ili2db_trafo") + " SET setting = '%s' WHERE iliname = '"
                    + MODEL + ".Data.Asset.Labels' AND tag = 'ch.ehi.ili2db.secondaryTable'";
            execute(sql, "UPDATE " + mapping.formatted("wrong_table"));
            assertExportRejected(db, MODEL, "original", output, MODEL + ".Data.Asset.Labels");
            execute(sql, "UPDATE " + mapping.formatted("asset_labels"));

            String foreignBasket = scalar(sql, "SELECT t_basket FROM " + db.table("asset") + " WHERE t_ili_tid = 'independent-data'");
            execute(sql, "UPDATE " + helper + " SET t_basket = " + foreignBasket + " WHERE t_id = " + first);
            assertExportRejected(db, MODEL, "original", output, "Inconsistent scalar collection owner or basket");
        }
    }

    private static String idOfAsset(Target db, Connection sql, String tid) throws Exception {
        return scalar(sql, "SELECT t_id FROM " + db.table("asset") + " WHERE t_ili_tid = '" + tid + "'");
    }

    private static void renameColumn(Target db, Connection sql, String previous, String name) throws Exception {
        execute(sql, "ALTER TABLE " + db.table("asset_labels") + " RENAME COLUMN " + previous + " TO " + name);
        execute(sql, "UPDATE " + db.table("t_ili2db_attrname") + " SET sqlname = '" + name
                + "' WHERE colowner = 'asset_labels' AND sqlname = '" + previous + "'");
        execute(sql, "UPDATE " + db.table("t_ili2db_column_prop") + " SET columnname = '" + name
                + "' WHERE tablename = 'asset_labels' AND columnname = '" + previous + "'");
    }
}
