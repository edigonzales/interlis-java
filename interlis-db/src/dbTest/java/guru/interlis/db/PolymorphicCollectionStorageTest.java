package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.PolymorphicCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PolymorphicCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void storesReferencesInTheDeclaredBaseAndRollsBackMissingTargets(Backend backend) throws Exception {
        var fixture = PolymorphicCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("targets.gpkg"), backend);
        fixture.schema(db, "newClass");
        assertCliSuccess(db, "import", MODEL, "assets", fixture.source());
        try (var sql = db.connect()) {
            var keys = foreignKeyColumns(db, sql);
            assertTrue(keys.contains("asset_links:links:instrument"), keys::toString);
            assertTrue(keys.contains("asset_limited:limited:instrument"), keys::toString);
            assertTrue(keys.contains("asset:link:instrument"), keys::toString);
            var root = db.table("instrument");
            var items = db.table("asset_links");
            var selected = " WHERE t_seq = 1";
            var gaugeId = scalar(sql, "SELECT t_id FROM " + root + " WHERE t_ili_tid = 'gauge'");
            var meterId = scalar(sql, "SELECT t_id FROM " + root + " WHERE t_ili_tid = 'meter'");
            var itemId = scalar(sql, "SELECT t_id FROM " + items + selected);
            assertEquals(meterId, scalar(sql, "SELECT links FROM " + items + selected));
            assertEquals(gaugeId, scalar(sql, "SELECT links FROM " + items + " WHERE t_seq = 0"));
            assertNotNull(itemId);

            var bad = PolymorphicCollectionFixture.delivery(work, "broken", "missing");
            assertCliFailure(db, "update", MODEL, "assets", bad,
                    "Cannot encode reference from owner at " + MODEL + ".Data.Asset.Links to missing");
            assertEquals(itemId, scalar(sql, "SELECT t_id FROM " + items + selected));
            assertEquals(meterId, scalar(sql, "SELECT links FROM " + items + selected));
        }
    }
}
