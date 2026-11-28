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

final class StructureLineInteropTest {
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
        var fixture = new StructureLineFixtures(work, version);
        var baseline = new TestDatabase(work, postgres, "structure_line_reference", "v" + version + "_");
        var own = baseline.peer("structure_line_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, fixture.model, "newClass", "--createGeomIdx");
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            var catalog = DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema());
            if (!baseline.postgis()) {
                catalog = catalog.expectGeoPackageGeometryExtension("trace", "shape", "COMPOUNDCURVE")
                        .expectGeoPackageGeometryExtension("trackelevation", "shape", "COMPOUNDCURVE");
            }
            catalog.assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "legacy", fixture.delivery);
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", fixture.model, "legacy", nativeExport);
        fixture.assertDelivery(nativeExport, 0);
        try (var sql = baseline.connect()) {
            fixture.assertRows(baseline, sql, 0);
        }

        assertCliSuccess(own, "import", fixture.model, "native", fixture.delivery);
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "native", referenceExport);
        fixture.assertDelivery(referenceExport, 0);
        try (var sql = own.connect()) {
            fixture.assertRows(own, sql, 0);
        }
    }
}
