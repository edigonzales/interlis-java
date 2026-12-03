package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SelfCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SelfCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void storesForwardAndSelfTargetsInTheOwnerTable(Backend backend) throws Exception {
        var fixture = SelfCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("self.gpkg"), backend);
        fixture.schema(db);
        assertCliSuccess(db, "import", MODEL, "nodes", fixture.source());
        try (var sql = db.connect()) {
            var table = db.table("node");
            String target = scalar(sql, "SELECT t_id FROM " + table + " WHERE t_ili_tid = 'second'");
            assertTrue(foreignKeyColumns(db, sql).contains("node:link:node"));
            assertEquals(target, scalar(sql, "SELECT link FROM " + table + " WHERE t_ili_tid = 'first'"));
            assertEquals(target, scalar(sql, "SELECT link FROM " + table + " WHERE t_ili_tid = 'second'"));
            assertNull(scalar(sql, "SELECT link FROM " + table + " WHERE t_ili_tid = 'empty'"));
        }
    }
}
