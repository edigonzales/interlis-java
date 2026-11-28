package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;

final class StructureGeometryHierarchyInteropTest {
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
        var fixture = new StructureGeometryHierarchyFixtures(work, version, false);
        var baseline = new TestDatabase(work, postgres, "structure_geometry_hierarchy_ref", "v" + version + "_");
        var own = baseline.peer("structure_geometry_hierarchy");
        var reference = new ReferenceTool(work, baseline.postgis());
        schemas(fixture, baseline, own, reference);

        importDataset(reference, baseline, "hierarchy", fixture.delivery);
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", fixture.model, "hierarchy", nativeExport);
        fixture.assertDelivery(nativeExport, false);

        assertCliSuccess(own, "import", fixture.model, "hierarchy", fixture.delivery);
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "hierarchy", referenceExport);
        fixture.assertDelivery(referenceExport, false);
    }

    @Test void geoPackage23FragmentHelper() throws Exception { exchangeFragmentHelper(23, null); }
    @Test void geoPackage24FragmentHelper() throws Exception { exchangeFragmentHelper(24, null); }
    @Test void postgis23FragmentHelper() throws Exception { exchangeFragmentHelper(23, POSTGIS.container()); }
    @Test void postgis24FragmentHelper() throws Exception { exchangeFragmentHelper(24, POSTGIS.container()); }

    private void exchangeFragmentHelper(int version, PostgreSQLContainer postgres) throws Exception {
        var fixture = new StructureGeometryHierarchyFixtures(work, version, true);
        var baseline = new TestDatabase(work, postgres, "structure_geometry_helper_ref", "v" + version + "_");
        var own = baseline.peer("structure_geometry_helper");
        var reference = new ReferenceTool(work, baseline.postgis());
        schemas(fixture, baseline, own, reference);
        importDataset(reference, baseline, "hierarchy", fixture.delivery);
        assertCliSuccess(own, "import", fixture.model, "hierarchy", fixture.delivery);
        // ili2db 5.5.2 repeats the helper geometry while exporting the same data it imported.
        reference.expectFailure(baseline, "%ILI_FROM_DB", "max one POLYLINE value allowed (Route)",
                "--export", "--dataset", "hierarchy", "--exportTid", work.resolve("reference-export.xtf").toString());

        for (var db : List.of(baseline, own)) {
            var exported = work.resolve("fragment-helper.xtf");
            assertCliSuccess(db, "export", fixture.model, "hierarchy", exported);
            fixture.assertDelivery(exported, false);
            assertCliSuccess(db, "delete", fixture.model, "hierarchy", null);
            importDataset(reference, db, "hierarchy", exported);
            var reexported = work.resolve("reimported-fragment-helper.xtf");
            assertCliSuccess(db, "export", fixture.model, "hierarchy", reexported);
            fixture.assertDelivery(reexported, false);
        }
    }

    private void schemas(StructureGeometryHierarchyFixtures fixture, TestDatabase baseline, TestDatabase own,
                         ReferenceTool reference) throws Exception {
        if (baseline.postgis() && fixture.split) {
            schema(reference, baseline, work, fixture.model, "newClass", "--createGeomIdx", "--oneGeomPerTable");
        } else {
            schema(reference, baseline, work, fixture.model, "newClass", "--createGeomIdx");
        }
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            var catalog = DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema());
            if (!baseline.postgis()) {
                catalog = catalog.expectGeoPackageGeometryExtension(fixture.split ? "tagged_route" : "tagged",
                        "route", "COMPOUNDCURVE");
            }
            catalog.assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
    }
}
