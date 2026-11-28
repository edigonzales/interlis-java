package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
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
}
