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

final class Smart2StructureGeometryInteropTest {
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
        var fixture = new Smart2StructureGeometryFixtures(work, version);
        var reference = new ReferenceTool(work, postgres != null);
        for (boolean split : List.of(false, true)) {
            String layout = split ? "split" : "wide";
            var baseline = new TestDatabase(work, postgres, "smart2_structure_" + layout + "_ref", "v" + version + "_");
            var own = baseline.peer("smart2_structure_" + layout);
            var options = new ArrayList<>(List.of("--createGeomIdx"));
            if (baseline.postgis() && split) options.add("--oneGeomPerTable");
            if (!baseline.postgis() && !split) options.add("--gpkgMultiGeomPerTable");
            schema(reference, baseline, work, fixture.model, "smart2", options.toArray(String[]::new));
            fixture.schema(own, split);
            try (var expected = baseline.connect(); var actual = own.connect()) {
                var catalog = DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema());
                if (!baseline.postgis()) {
                    catalog = catalog.expectGeoPackageGeometryExtension(split ? "tagged_route" : "tagged",
                            "route", "COMPOUNDCURVE");
                }
                catalog.assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            }

            importDataset(reference, baseline, "marks", fixture.input);
            var nativeExport = work.resolve(layout + "-native.xtf");
            assertCliSuccess(baseline, "export", fixture.model, "marks", nativeExport);
            fixture.assertDelivery(nativeExport, false);

            assertCliSuccess(own, "import", fixture.model, "marks", fixture.input);
            var referenceExport = work.resolve(layout + "-reference.xtf");
            exportDataset(reference, own, "marks", referenceExport);
            fixture.assertDelivery(referenceExport, false);
        }
    }
}
