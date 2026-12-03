package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.StrictCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class StrictCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = StrictCollectionFixture.create(work);
        var baseline = new TestDatabase(work, postgres, "strict_collection_ref");
        var own = baseline.peer("strict_collection_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        reference.run(baseline, work.toString(), "--schemaimport", "--noSmartMapping", "--createBasketCol", "--createTidCol",
                "--defaultSrsAuth", "EPSG", "--defaultSrsCode", "2056", "--createFk", fixture.model().toString());
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        importDataset(reference, baseline, "strict", fixture.source());
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", MODEL, "strict", nativeExport);
        StrictCollectionFixture.assertTransfer(nativeExport);

        assertCliSuccess(own, "import", MODEL, "strict", fixture.source());
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "strict", referenceExport);
        StrictCollectionFixture.assertTransfer(referenceExport);
    }
}
