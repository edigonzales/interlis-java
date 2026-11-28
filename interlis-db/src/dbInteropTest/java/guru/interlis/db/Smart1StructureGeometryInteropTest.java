package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;

final class Smart1StructureGeometryInteropTest {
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
        var baseline = new TestDatabase(work, postgres, "smart1_structure_reference", "v" + version + "_");
        var reference = new ReferenceTool(work, baseline.postgis());
        exchangeLayout(version, baseline, baseline.peer("smart1_structure_native"), reference, false);
        var split = baseline.peer("smart1_structure_split_reference");
        exchangeLayout(version, split, split.peer("smart1_structure_split_native"), reference, true);
    }

    private void exchangeLayout(int version, TestDatabase baseline, TestDatabase own, ReferenceTool reference, boolean split)
            throws Exception {
        var fixture = new Smart1StructureGeometryFixtures(work, version, split);
        var options = new ArrayList<>(List.of("--createGeomIdx"));
        if (baseline.postgis() && split) options.add("--oneGeomPerTable");
        if (!baseline.postgis() && !split) options.add("--gpkgMultiGeomPerTable");
        schema(reference, baseline, work, fixture.model, "smart1", options.toArray(String[]::new));
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            var catalog = DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema());
            if (split && !baseline.postgis()) {
                catalog = catalog.expectGeoPackageGeometryExtension("mark_route", "route", "COMPOUNDCURVE");
            }
            catalog.assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "survey", fixture.delivery);
        if (split) {
            try (var sql = baseline.connect()) {
                fixture.assertSplitRows(baseline, sql, false);
            }
        }
        var nativeExport = work.resolve(fixture.model + "-native.xtf");
        assertCliSuccess(baseline, "export", fixture.model, "survey", nativeExport);
        fixture.assertDelivery(nativeExport, false);

        assertCliSuccess(own, "import", fixture.model, "survey", fixture.delivery);
        var referenceExport = work.resolve(fixture.model + "-reference.xtf");
        exportDataset(reference, own, "survey", referenceExport);
        fixture.assertDelivery(referenceExport, false);
    }
}
