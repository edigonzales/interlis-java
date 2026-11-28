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

final class Smart1StructureBranchesStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void rejectsDuplicateSequenceAcrossStructureTables(Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("branches.gpkg"), backend);
        var fixture = new Smart1StructureBranchesFixtures(work, version);
        fixture.schema(db);
        assertCliSuccess(db, "import", fixture.model, "branches", fixture.delivery);

        var output = work.resolve("retained-export.xtf");
        assertCliSuccess(db, "export", fixture.model, "branches", output);
        fixture.assertDelivery(output);

        try (var sql = db.connect()) {
            fixture.assertRows(db, sql);
            if (!db.postgis()) GeoPackageRtree.register(sql);
            execute(sql, "UPDATE " + db.table("spotted") + " SET t_seq = 2 WHERE t_seq = 1");
        }
        assertExportRejected(db, fixture.model, "branches", output, "Duplicate or out-of-order T_Seq");
    }
}
