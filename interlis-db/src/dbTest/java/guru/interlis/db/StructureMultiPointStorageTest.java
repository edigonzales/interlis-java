package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static guru.interlis.db.StructureCollectionFixtures.MODEL;
import static guru.interlis.db.StructureCollectionFixtures.OUTER_X;
import static guru.interlis.db.StructureCollectionFixtures.assertPointRows;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class StructureMultiPointStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void updatesTheExtentOfAllPointsAndRollsBackALateError(Backend backend) throws Exception {
        var fixture = new StructureCollectionFixtures(work);
        var db = POSTGIS.target(work.resolve("points.gpkg"), backend);
        fixture.schema(db);
        assertCliSuccess(db, "import", MODEL, "survey", fixture.input);
        assertPointRows(db, OUTER_X);
        String parent;
        try (var sql = db.connect()) {
            parent = scalar(sql, "SELECT t_id FROM " + db.table("survey"));
            assertIndex(db, sql, "pointset", "points");
            assertSearch(db, sql, "pointset", "points", "2600040", "1200040", true);
        }

        String input = Files.readString(fixture.input);
        int movedX = 2600030;
        var moved = Files.writeString(work.resolve("moved.xtf"), input.replace(">2600040<", ">2600030<"));
        assertCliSuccess(db, "update", MODEL, "survey", moved);
        assertPointRows(db, movedX);
        try (var sql = db.connect()) {
            assertEquals(parent, scalar(sql, "SELECT t_id FROM " + db.table("survey")));
            assertSearch(db, sql, "pointset", "points", "2600030", "1200040", true);
            assertSearch(db, sql, "pointset", "points", "2600040", "1200040", false);
        }

        var broken = Files.writeString(work.resolve("broken.xtf"), input.replace(">2600040<", ">2600090<") + "<broken/>");
        assertCliFailure(db, "update", MODEL, "survey", broken, "XML");
        assertPointRows(db, movedX);
        try (var sql = db.connect()) {
            assertEquals(parent, scalar(sql, "SELECT t_id FROM " + db.table("survey")));
            assertSearch(db, sql, "pointset", "points", "2600030", "1200040", true);
            assertSearch(db, sql, "pointset", "points", "2600090", "1200040", false);
        }
    }
}
