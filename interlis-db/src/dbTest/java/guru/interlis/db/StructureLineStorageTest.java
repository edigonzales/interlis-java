package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertMissingTarget;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class StructureLineStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void reordersStructureLinesAndRollsBackLateFailure(Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("lines.gpkg"), backend);
        var fixture = new StructureLineFixtures(work, version);
        fixture.schema(db);
        assertCliSuccess(db, "import", fixture.model, "lines", fixture.delivery);
        String parentId;
        try (var sql = db.connect()) {
            parentId = scalar(sql, "SELECT t_id FROM " + db.table("route"));
            fixture.assertRows(db, sql, 0);
            assertIndex(db, sql, "trace", "shape");
            assertSearch(db, sql, "trace", "shape", "2600120", "1200110", true);
        }

        assertCliSuccess(db, "update", fixture.model, "lines", fixture.update("moved", 100));
        try (var sql = db.connect()) {
            fixture.assertRows(db, sql, 100);
            assertEquals(parentId, scalar(sql, "SELECT t_id FROM " + db.table("route")));
            assertSearch(db, sql, "trace", "shape", "2600120", "1200110", false);
            assertSearch(db, sql, "trace", "shape", "2600220", "1200110", true);
        }

        var broken = fixture.update("broken", 300);
        Files.writeString(broken, Files.readString(broken) + "<broken/>");
        assertCliFailure(db, "update", fixture.model, "lines", broken, "XML");
        try (var sql = db.connect()) {
            fixture.assertRows(db, sql, 100);
            assertEquals(parentId, scalar(sql, "SELECT t_id FROM " + db.table("route")));
            assertSearch(db, sql, "trace", "shape", "2600220", "1200110", true);
            assertSearch(db, sql, "trace", "shape", "2600420", "1200110", false);
        }

        var output = work.resolve("retained-lines.xtf");
        assertCliSuccess(db, "export", fixture.model, "lines", output);
        fixture.assertDelivery(output, 100);
    }

    @ParameterizedTest(name = "GeoPackage XTF {0}")
    @ValueSource(ints = {23, 24})
    void rejectsASplitStructureGeometryBeforePublishingSchema(int version) throws Exception {
        var db = POSTGIS.target(work.resolve("combined.gpkg"), Backend.GEOPACKAGE);
        String model = "CombinedGeometry" + version;
        Path source = new ProfileFixtures(work, version).source(model, """
                DOMAIN LocalGrid = COORD 2460000.000 .. 2870000.000, 1045000.000 .. 1310000.000;
                STRUCTURE Trace =
                  Shape : POLYLINE WITH (STRAIGHTS) VERTEX LocalGrid;
                  Center : LocalGrid;
                END Trace;
                CLASS Route = Traces : LIST OF Trace; END Route;
                """);
        assertCliFailure(db, "schemaimport", model, null, source, "multiple geometries in a structure with a direct geometry");
        assertMissingTarget(db);
    }
}
