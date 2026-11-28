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

final class StructureGeometryLayoutInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage23() throws Exception { exchange(23, null, false); }
    @Test void geoPackage24() throws Exception { exchange(24, null, false); }
    @Test void postgis23() throws Exception { exchange(23, POSTGIS.container(), false); }
    @Test void postgis24() throws Exception { exchange(24, POSTGIS.container(), false); }

    @Test void geoPackageSplit23() throws Exception { exchange(23, null, true); }
    @Test void geoPackageSplit24() throws Exception { exchange(24, null, true); }
    @Test void postgisSplit23() throws Exception { exchange(23, POSTGIS.container(), true); }
    @Test void postgisSplit24() throws Exception { exchange(24, POSTGIS.container(), true); }

    private void exchange(int version, PostgreSQLContainer postgres, boolean split) throws Exception {
        var fixture = new StructureGeometryLayoutFixtures(work, version);
        String layout = split ? "structure_layout_split_" : "structure_layout_wide_";
        var baseline = new TestDatabase(work, postgres, layout + "reference", "v" + version + "_");
        var own = baseline.peer(layout + "native");
        var reference = new ReferenceTool(work, baseline.postgis());
        var options = new ArrayList<>(List.of("--createGeomIdx"));
        if (baseline.postgis() && split) options.add("--oneGeomPerTable");
        if (!baseline.postgis() && !split) options.add("--gpkgMultiGeomPerTable");
        schema(reference, baseline, work, fixture.model, "newClass", options.toArray(String[]::new));
        fixture.schema(own, split);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            var catalog = DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema());
            if (!baseline.postgis()) catalog = catalog.expectGeoPackageGeometryExtension(
                    split ? "detail_trace" : "detail", "trace", "COMPOUNDCURVE");
            catalog.assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "legacy", fixture.delivery);
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", fixture.model, "legacy", nativeExport);
        fixture.assertDelivery(nativeExport, false, false);

        assertCliSuccess(own, "import", fixture.model, "native", fixture.delivery);
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "native", referenceExport);
        fixture.assertDelivery(referenceExport, false, false);
    }
}
