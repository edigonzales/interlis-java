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

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ScalarCollectionFixtures.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

final class ReferenceCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();
    private static final String LINKS = MODEL + ".Data.Asset.Links";

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void rollsBackUnresolvedReferencesAndKeepsSurvivingObjectIds(Backend backend) throws Exception {
        var fixture = new ScalarCollectionFixtures(work);
        var db = POSTGIS.target(work.resolve("references.gpkg"), backend);
        fixture.schema(db);
        assertCliSuccess(db, "import", MODEL, "original", fixture.input);

        var brokenUpdate = Files.writeString(work.resolve("missing-target.xtf"), Files.readString(fixture.update)
                .replace("<Links i:ref=\"fixture-b\"/>", "<Links i:ref=\"fixture-absent\"/>"));
        try (var sql = db.connect()) {
            String asset = objectId(db, sql, "asset", "fixture-data");
            String target = objectId(db, sql, "target", "fixture-b");
            assertNotNull(asset);
            assertNotNull(target);
            assertCliFailure(db, "update", MODEL, "original", brokenUpdate,
                    "Cannot encode reference from fixture-data at " + LINKS + " to fixture-absent");
            assertEquals("original", scalar(sql, "SELECT title FROM " + db.table("asset") + " WHERE t_id=" + asset));
            assertEquals(asset, objectId(db, sql, "asset", "fixture-data"));
            assertEquals(target, objectId(db, sql, "target", "fixture-b"));
            fixture.assertStoredCollections(db, sql, "fixture", false);

            assertCliSuccess(db, "update", MODEL, "original", fixture.update);
            assertEquals(asset, objectId(db, sql, "asset", "fixture-data"));
            assertEquals(target, objectId(db, sql, "target", "fixture-b"));
            assertNull(objectId(db, sql, "target", "fixture-a"));
            assertNull(objectId(db, sql, "target", "fixture-c"));
            fixture.assertStoredCollections(db, sql, "fixture", true);
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void protectsStoredTargetsAndPreservesExportOnBasketMismatch(Backend backend) throws Exception {
        var fixture = new ScalarCollectionFixtures(work);
        var db = POSTGIS.target(work.resolve("split-references.gpkg"), backend);
        fixture.schema(db);
        assertCliSuccess(db, "import", MODEL, "original", fixture.input);
        var other = fixture.copyDelivery(work.resolve("other.xtf"), "other");
        assertCliSuccess(db, "import", MODEL, "other", other);
        var output = work.resolve("published.xtf");
        assertCliSuccess(db, "export", MODEL, "other", output);
        fixture.assertDelivery(output, "other", false);

        try (var sql = db.connect()) {
            String target = objectId(db, sql, "target", "fixture-a");
            String owner = objectId(db, sql, "asset", "other-data");
            assertNotNull(target);
            assertNotNull(owner);
            String helper = db.table("asset_links");
            String link = " WHERE asset_links=" + owner + " AND t_seq=0";
            String original = scalar(sql, "SELECT links FROM " + helper + link);
            try (var patch = sql.prepareStatement("UPDATE " + helper + " SET links=?" + link)) {
                patch.setLong(1, Long.parseLong(target));
                assertEquals(1, patch.executeUpdate());
                assertExportRejected(db, MODEL, "other", output, LINKS);

                assertCliFailure(db, "update", MODEL, "original", fixture.update, "Cannot delete referenced object T_Id " + target);
                assertCliFailure(db, "replace", MODEL, "original", fixture.update, "Cannot replace referenced object T_Id " + target);
                assertCliFailure(db, "delete", MODEL, "original", null, "Cannot delete referenced object T_Id " + target);
                assertEquals(target, objectId(db, sql, "target", "fixture-a"));
                assertEquals(target, scalar(sql, "SELECT links FROM " + helper + link));
                fixture.assertStoredCollections(db, sql, "fixture", false);

                patch.setLong(1, Long.parseLong(original));
                assertEquals(1, patch.executeUpdate());
            }
            assertCliSuccess(db, "delete", MODEL, "original", null);
            assertNull(objectId(db, sql, "target", "fixture-a"));
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + helper));
            fixture.assertStoredCollections(db, sql, "other", false);
        }
    }

    private static String objectId(Target db, Connection sql, String table, String tid) throws Exception {
        return scalar(sql, "SELECT t_id FROM " + db.table(table) + " WHERE t_ili_tid='" + tid + "'");
    }
}
