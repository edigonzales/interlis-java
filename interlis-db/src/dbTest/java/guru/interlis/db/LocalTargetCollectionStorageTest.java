package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.LocalTargetCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class LocalTargetCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @CsvSource({"GEOPACKAGE,smart1", "GEOPACKAGE,smart2", "POSTGIS,smart1", "POSTGIS,smart2"})
    void protectsTargetsOfStoredCollectionReferences(Backend backend, String profile) throws Exception {
        var fixture = LocalTargetCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("local.gpkg"), backend);
        fixture.schema(db, profile);
        assertCliSuccess(db, "import", MODEL, "local", fixture.source());
        assertCliSuccess(db, "import", MODEL, "other", LocalTargetCollectionFixture.data(work, "other"));

        try (var sql = db.connect()) {
            var targets = db.table("provider");
            var owners = db.table("asset");
            var items = db.table("asset_links");
            var target = scalar(sql, "SELECT t_id FROM " + targets + " WHERE t_ili_tid = 'local-b'");
            var owner = scalar(sql, "SELECT t_id FROM " + owners + " WHERE t_ili_tid = 'other-asset'");
            assertNotNull(target);
            assertNotNull(owner);
            String selected = " WHERE asset_links = " + owner + " AND t_seq = 0";
            String original = scalar(sql, "SELECT links FROM " + items + selected);

            execute(sql, "UPDATE " + items + " SET links = " + target + selected);
            assertCliFailure(db, "delete", MODEL, "local", null, "Cannot delete referenced object T_Id " + target);
            assertEquals(target, scalar(sql, "SELECT t_id FROM " + targets + " WHERE t_ili_tid = 'local-b'"));

            execute(sql, "UPDATE " + items + " SET links = " + original + selected);
            assertCliSuccess(db, "delete", MODEL, "local", null);
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + items));
        }
    }
}
