package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.scalar;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class GeometryOwnerCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void smartGeometryHelpersShareOwnerIdentity(Backend backend) throws Exception {
        var fixture = DirectGeometryCollectionFixtures.hierarchy(work);
        var db = POSTGIS.target(work.resolve("geometry-owners.gpkg"), backend);
        fixture.createSchema(db, db.postgis() ? new String[] {"--inheritance", "smart1", "--one-geom-per-table"}
                : new String[] {"--inheritance", "smart1"});
        assertCliSuccess(db, "import", fixture.model(), "hierarchy", fixture.input());
        try (var sql = db.connect()) {
            assertEquals(scalar(sql, "SELECT t_id FROM " + db.table("vehicle")),
                    scalar(sql, "SELECT t_id FROM " + db.table("vehicle_spare") + " WHERE spare IS NOT NULL"));
            assertEquals(scalar(sql, "SELECT t_id FROM " + db.table("leaf")),
                    scalar(sql, "SELECT t_id FROM " + db.table("leaf_alternate") + " WHERE alternate IS NOT NULL"));
        }
    }
    @ParameterizedTest
    @EnumSource(Backend.class)
    void genericPointUsesOnlyActiveSrsColumn(Backend backend) throws Exception {
        var fixture = DirectGeometryCollectionFixtures.genericPoints(work);
        var db = POSTGIS.target(work.resolve("generic-points.gpkg"), backend);
        fixture.createSchema(db, "--multi-srs");
        assertCliSuccess(db, "import", fixture.model(), "points", fixture.input());
        try (var sql = db.connect()) {
            assertEquals("one", scalar(sql, "SELECT t_ili_tid FROM " + db.table("station") + " WHERE location_2056 IS NOT NULL"));
            String oldGeometry = db.table(db.postgis() ? "station" : "station_location_21781");
            assertEquals(scalar(sql, "SELECT t_id FROM " + db.table("station") + " WHERE t_ili_tid = 'two'"),
                    scalar(sql, "SELECT t_id FROM " + oldGeometry + " WHERE location_21781 IS NOT NULL"));
        }
    }
}
