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
import static guru.interlis.db.StructureCollectionFixtures.MODEL;
import static guru.interlis.db.StructureCollectionFixtures.OUTER_X;

final class StructureCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = new StructureCollectionFixtures(work);
        var baseline = new TestDatabase(work, postgres, "structure_collection_reference", "v24_");
        var own = baseline.peer("structure_collection_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, MODEL, "newClass", "--createGeomIdx");
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            var catalog = DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema());
            if (!baseline.postgis()) {
                catalog = catalog.expectGeoPackageGeometryExtension("curvetrace", "shape", "MULTICURVE")
                        .expectGeoPackageGeometryExtension("elevatedtrace", "shape", "MULTICURVE")
                        .expectGeoPackageGeometryExtension("multigroundtile", "face", "MULTISURFACE")
                        .expectGeoPackageGeometryExtension("multielevatedtile", "face", "MULTISURFACE");
            }
            catalog.assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "reference", fixture.input);
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", MODEL, "reference", nativeOutput);
        assertTransfer(baseline, nativeOutput);

        assertCliSuccess(own, "import", MODEL, "native", fixture.input);
        var referenceOutput = work.resolve("reference.xtf");
        exportDataset(reference, own, "native", referenceOutput);
        assertTransfer(own, referenceOutput);
    }

    private static void assertTransfer(TestDatabase db, Path output) throws Exception {
        StructureCollectionFixtures.assertPoints(output, OUTER_X);
        StructureCollectionFixtures.assertPointRows(db, OUTER_X);
        StructureMultiLineFixtures.assertDelivery(output);
        StructureMultiLineFixtures.assertRows(db);
        StructureMultiSurfaceFixtures.assertTransfer(output, 0);
        StructureMultiSurfaceFixtures.assertRows(db, 0);
    }
}
