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

final class Smart2InheritedStructureInteropTest {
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
        var fixture = new Smart2InheritedStructureFixtures(work, version);
        var baseline = new TestDatabase(work, postgres, "smart2_inherited_structure_ref", "v" + version + "_");
        var own = baseline.peer("smart2_inherited_structure");
        var reference = new ReferenceTool(work, baseline.postgis());
        if (baseline.postgis()) {
            schema(reference, baseline, work, fixture.model, "smart2", "--oneGeomPerTable", "--createFk");
        } else {
            schema(reference, baseline, work, fixture.model, "smart2", "--createFk");
        }
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            var catalog = DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema());
            if (!baseline.postgis()) {
                catalog = catalog.expectGeoPackageGeometryExtension("tagged_route", "route", "COMPOUNDCURVE");
            }
            catalog.assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "surveys", fixture.input);
        var nativeExport = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", fixture.model, "surveys", nativeExport);
        fixture.assertDelivery(nativeExport);

        assertCliSuccess(own, "import", fixture.model, "surveys", fixture.input);
        var referenceExport = work.resolve("reference.xtf");
        exportDataset(reference, own, "surveys", referenceExport);
        fixture.assertDelivery(referenceExport);
    }
}
