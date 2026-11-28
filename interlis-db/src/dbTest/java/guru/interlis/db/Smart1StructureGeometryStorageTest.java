package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class Smart1StructureGeometryStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void changingTypeRemovesOnlyTheObsoleteGeometryHelpers(Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("smart1-structures.gpkg"), backend);
        var fixture = new Smart1StructureGeometryFixtures(work, version, true);
        fixture.schema(db);
        assertCliSuccess(db, "import", fixture.model, "survey", fixture.delivery);
        String parentId;
        String obsoleteId;
        try (var sql = db.connect()) {
            fixture.assertSplitRows(db, sql, false);
            parentId = scalar(sql, "SELECT t_id FROM " + db.table("survey"));
            obsoleteId = scalar(sql, "SELECT t_id FROM " + db.table("mark") + " WHERE t_seq = 1");
            assertIndex(db, sql, "mark_route", "route");
            assertSearch(db, sql, "mark_route", "route", "2600500", "1200500", true);
            assertSearch(db, sql, "mark_checkpoint", "acheckpoint", "2600700", "1200700", true);
        }

        assertCliSuccess(db, "update", fixture.model, "survey", fixture.retyped());
        try (var sql = db.connect()) {
            fixture.assertSplitRows(db, sql, true);
            assertEquals(parentId, scalar(sql, "SELECT t_id FROM " + db.table("survey")));
            for (String table : List.of("mark_route", "mark_checkpoint")) {
                assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table(table) + " WHERE t_id = " + obsoleteId));
                assertEquals("1", scalar(sql, "SELECT count(*) FROM " + db.table(table)));
            }
            assertSearch(db, sql, "mark_route", "route", "2600500", "1200500", false);
            assertSearch(db, sql, "mark_checkpoint", "acheckpoint", "2600700", "1200700", false);
        }
        var output = work.resolve("retyped-export.xtf");
        assertCliSuccess(db, "export", fixture.model, "survey", output);
        fixture.assertDelivery(output, true);
    }
}
