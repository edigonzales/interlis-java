package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class StructureSurfaceStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void replacesIndexedSurfacesAndRollsBackALateError(PostgisTestServer.Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("surfaces.gpkg"), backend);
        var fixture = new StructureSurfaceFixtures(work, version);
        fixture.schema(db);
        assertCliSuccess(db, "import", fixture.model, "surfaces", fixture.input);
        fixture.assertRows(db, 0);
        try (var sql = db.connect()) {
            assertIndex(db, sql, "groundtile", "face");
            assertIndex(db, sql, "elevatedtile", "face");
            assertSearch(db, sql, "elevatedtile", "face", "2601015", "1201015", true);
        }

        assertCliSuccess(db, "replace", fixture.model, "surfaces", fixture.replacement(3000, false));
        fixture.assertRows(db, 3000);
        String owner;
        try (var sql = db.connect()) {
            owner = scalar(sql, "SELECT t_id FROM " + db.table("survey"));
            assertSearch(db, sql, "elevatedtile", "face", "2601015", "1201015", false);
            assertSearch(db, sql, "elevatedtile", "face", "2604015", "1201015", true);
        }

        assertCliFailure(db, "replace", fixture.model, "surfaces", fixture.replacement(6000, true), "XML");
        fixture.assertRows(db, 3000);
        try (var sql = db.connect()) {
            assertEquals(owner, scalar(sql, "SELECT t_id FROM " + db.table("survey")));
            assertSearch(db, sql, "elevatedtile", "face", "2604015", "1201015", true);
            assertSearch(db, sql, "elevatedtile", "face", "2607015", "1201015", false);
        }
        var output = work.resolve("retained.xtf");
        assertCliSuccess(db, "export", fixture.model, "surfaces", output);
        fixture.assertTransfer(output, 3000);
    }
}
