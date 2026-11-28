package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.scalar;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class Smart2InheritedStructureStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void keepsInheritedOwnersSeparateAndRejectsAmbiguousSingleValues(Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("smart2-inherited.gpkg"), backend);
        var fixture = new Smart2InheritedStructureFixtures(work, version);
        fixture.schema(db);
        assertCliSuccess(db, "import", fixture.model, "surveys", fixture.input);
        var output = work.resolve("surveys.xtf");
        assertCliSuccess(db, "export", fixture.model, "surveys", output);
        fixture.assertDelivery(output);

        String tagged = db.table("tagged");
        String measured = db.table("measured");
        try (var sql = db.connect()) {
            String photos = scalar(sql, "SELECT t_id FROM " + db.table("photos") + " WHERE t_ili_tid = 'p1'");
            String plans = scalar(sql, "SELECT t_id FROM " + db.table("plans") + " WHERE t_ili_tid = 'p2'");
            assertEquals(photos, scalar(sql, "SELECT photos_mainmark FROM " + tagged + " WHERE photos_mainmark IS NOT NULL"));
            assertEquals(plans, scalar(sql, "SELECT plans_mainmark FROM " + measured + " WHERE plans_mainmark IS NOT NULL"));

            execute(sql, "UPDATE " + tagged + " SET plans_mainmark = " + plans + " WHERE photos_mainmark IS NOT NULL");
            assertExportRejected(db, fixture.model, "surveys", output, "Expected exactly one structure owner");
            execute(sql, "UPDATE " + tagged + " SET plans_mainmark = NULL WHERE photos_mainmark IS NOT NULL");

            execute(sql, "UPDATE " + measured + " SET photos_mainmark = photos_marks, photos_marks = NULL, t_seq = 0"
                    + " WHERE photos_marks IS NOT NULL");
            assertExportRejected(db, fixture.model, "surveys", output, "Multiple rows for a single structure value");
        }
    }
}
