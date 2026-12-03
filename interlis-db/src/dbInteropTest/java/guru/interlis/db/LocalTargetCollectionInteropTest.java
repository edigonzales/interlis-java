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
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.LocalTargetCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class LocalTargetCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackageSmart1() throws Exception { exchange(null, "smart1"); }
    @Test void geoPackageSmart2() throws Exception { exchange(null, "smart2"); }
    @Test void postgisSmart1() throws Exception { exchange(POSTGIS.container(), "smart1"); }
    @Test void postgisSmart2() throws Exception { exchange(POSTGIS.container(), "smart2"); }

    private void exchange(PostgreSQLContainer postgres, String profile) throws Exception {
        var fixture = LocalTargetCollectionFixture.create(work);
        var baseline = new TestDatabase(work, postgres, "local_collection_ref_" + profile);
        var own = baseline.peer("local_collection_native_" + profile);
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, MODEL, profile, "--createFk");
        fixture.schema(own, profile);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        importDataset(reference, baseline, "local", fixture.source());
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", MODEL, "local", nativeExport);
        LocalTargetCollectionFixture.assertTransfer(nativeExport);

        assertCliSuccess(own, "import", MODEL, "local", fixture.source());
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "local", referenceExport);
        LocalTargetCollectionFixture.assertTransfer(referenceExport);
    }
}
