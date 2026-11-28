package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;

final class Smart1StructureBranchesInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage23() throws Exception { exchange(23, null); }
    @Test void geoPackage24() throws Exception { exchange(24, null); }
    @Test void postgis23() throws Exception { exchange(23, POSTGIS.container()); }
    @Test void postgis24() throws Exception { exchange(24, POSTGIS.container()); }

    private void exchange(int version, PostgreSQLContainer postgres) throws Exception {
        var fixture = new Smart1StructureBranchesFixtures(work, version);
        var baseline = new TestDatabase(work, postgres, "smart1_structure_branches_ref", "v" + version + "_");
        var own = baseline.peer("smart1_structure_branches");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, fixture.model, "smart1", "--createGeomIdx");
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            fixture.assertMappings(baseline, expected);
            fixture.assertMappings(own, actual);
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "branches", fixture.delivery);
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", fixture.model, "branches", nativeExport);
        fixture.assertDelivery(nativeExport);

        assertCliSuccess(own, "import", fixture.model, "branches", fixture.delivery);
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "branches", referenceExport);
        fixture.assertDelivery(referenceExport);
    }
}
