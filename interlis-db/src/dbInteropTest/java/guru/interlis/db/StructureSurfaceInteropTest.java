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
import static guru.interlis.db.StrokeFixtures.assertGeometryColumn;

final class StructureSurfaceInteropTest {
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
        var fixture = new StructureSurfaceFixtures(work, version);
        var baseline = new TestDatabase(work, postgres, "structure_surface_reference", "v" + version + "_");
        var own = baseline.peer("structure_surface_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, fixture.model, "newClass", "--createGeomIdx");
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            var catalog = DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema());
            if (!baseline.postgis()) {
                catalog = catalog.expectGeoPackageGeometryExtension("groundtile", "face", "CURVEPOLYGON")
                        .expectGeoPackageGeometryExtension("elevatedtile", "face", "CURVEPOLYGON");
            }
            catalog.assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
        assertGeometryColumn(own, "groundtile", "face", "CURVEPOLYGON", 2056);
        assertGeometryColumn(own, "elevatedtile", "face", "CURVEPOLYGON", 2056);

        var output = work.resolve("structure-reference-to-native.xtf");
        importDataset(reference, baseline, "surfaces", fixture.input);
        assertCliSuccess(baseline, "export", fixture.model, "surfaces", output);
        fixture.assertTransfer(output, 0);
        fixture.assertRows(baseline, 0);

        output = work.resolve("structure-native-to-reference.xtf");
        assertCliSuccess(own, "import", fixture.model, "surfaces", fixture.input);
        exportDataset(reference, own, "surfaces", output);
        fixture.assertTransfer(output, 0);
        fixture.assertRows(own, 0);
    }

}
