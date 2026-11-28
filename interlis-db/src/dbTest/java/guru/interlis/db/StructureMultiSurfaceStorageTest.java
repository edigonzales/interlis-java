package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static guru.interlis.db.StructureCollectionFixtures.MODEL;
import static guru.interlis.db.StructureMultiSurfaceFixtures.assertRows;
import static guru.interlis.db.StructureMultiSurfaceFixtures.assertTransfer;
import static guru.interlis.db.StructureMultiSurfaceFixtures.replacement;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class StructureMultiSurfaceStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(PostgisTestServer.Backend.class)
    void replacesIndexedSurfaceCollectionsAndRollsBackALateError(PostgisTestServer.Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("surface-collections.gpkg"), backend);
        var fixture = new StructureCollectionFixtures(work);
        fixture.schema(db);
        assertCliSuccess(db, "import", MODEL, "surfaces", fixture.input);
        assertRows(db, 0);
        try (var sql = db.connect()) {
            assertIndex(db, sql, "multielevatedtile", "face");
            assertSearch(db, sql, "multielevatedtile", "face", "2601015", "1201015", true);
            assertSearch(db, sql, "multielevatedtile", "face", "2607015", "1201015", true);
        }

        var shifted = replacement(work, fixture.input, -3000, false);
        assertCliSuccess(db, "replace", MODEL, "surfaces", shifted);
        assertRows(db, -3000);
        String owner;
        try (var sql = db.connect()) {
            owner = scalar(sql, "SELECT t_id FROM " + db.table("survey"));
            assertSearch(db, sql, "multielevatedtile", "face", "2607015", "1201015", false);
            assertSearch(db, sql, "multielevatedtile", "face", "2604015", "1201015", true);
        }

        var broken = replacement(work, fixture.input, 3000, true);
        assertCliFailure(db, "replace", MODEL, "surfaces", broken, "XML");
        assertRows(db, -3000);
        try (var sql = db.connect()) {
            assertEquals(owner, scalar(sql, "SELECT t_id FROM " + db.table("survey")));
            assertSearch(db, sql, "multielevatedtile", "face", "2604015", "1201015", true);
            assertSearch(db, sql, "multielevatedtile", "face", "2610015", "1201015", false);
        }
        var output = work.resolve("retained.xtf");
        assertCliSuccess(db, "export", MODEL, "surfaces", output);
        assertTransfer(output, -3000);
    }
}
