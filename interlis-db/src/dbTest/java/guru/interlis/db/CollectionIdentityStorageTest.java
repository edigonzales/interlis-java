package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.scalar;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class CollectionIdentityStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void updatesCollectionsOfStableObjectsWithoutTransferTidOption(Backend backend) throws Exception {
        var fixture = CollectionIdentityFixture.create(work, true);
        var db = POSTGIS.target(work.resolve("collections.gpkg"), backend);
        fixture.schema(db, true, false);
        assertCliSuccess(db, "import", fixture.model(), "assets", fixture.delivery());
        var update = CollectionIdentityFixture.data(work, fixture.model(), "updated", "second", "first");

        try (var sql = db.connect()) {
            var owner = "SELECT t_id FROM " + db.table("asset") + " WHERE t_ili_tid = 'asset'";
            var target = "SELECT t_id FROM " + db.table("target") + " WHERE t_ili_tid = 'target'";
            var ownerId = scalar(sql, owner);
            var targetId = scalar(sql, target);
            assertNotNull(ownerId);
            assertNotNull(targetId);

            assertCliSuccess(db, "update", fixture.model(), "assets", update);
            assertEquals(ownerId, scalar(sql, owner));
            assertEquals(targetId, scalar(sql, target));
            assertEquals(targetId, scalar(sql, "SELECT links FROM " + db.table("asset_links") + " WHERE t_seq = 1"));
        }
        var output = work.resolve("updated-out.xtf");
        assertCliSuccess(db, "export", fixture.model(), "assets", output);
        fixture.assertTransfer(output, false, List.of("second", "first"));
    }

    @ParameterizedTest
    @CsvSource({"GEOPACKAGE,true", "GEOPACKAGE,false", "POSTGIS,true", "POSTGIS,false"})
    void writesCollectionRowsWithoutBasketColumns(Backend backend, boolean tid) throws Exception {
        var fixture = CollectionIdentityFixture.create(work, false);
        var db = POSTGIS.target(work.resolve("basketless.gpkg"), backend);
        fixture.schema(db, false, tid);
        assertCliSuccess(db, "import", fixture.model(), null, fixture.delivery());

        try (var sql = db.connect()) {
            var items = db.table("asset_links");
            var target = scalar(sql, "SELECT t_id FROM " + db.table("target") + " WHERE label = 'destination'");
            assertNotNull(target);
            assertEquals(target, scalar(sql, "SELECT links FROM " + items + " WHERE t_seq = 0"));
            assertEquals(target, scalar(sql, "SELECT links FROM " + items + " WHERE t_seq = 1"));
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("asset_notes")));
        }

        var output = work.resolve("basketless-out.xtf");
        assertCliSuccess(db, "export", fixture.model(), null, output);
        fixture.assertTransfer(output, !tid, List.of("before", "after"));
    }
}
