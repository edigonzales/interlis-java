package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.InteropCommands.assertSharedIds;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ScalarCollectionFixtures.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ScalarCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = new ScalarCollectionFixtures(work);
        var baseline = new TestDatabase(work, postgres, "scalar_collection_reference");
        var own = baseline.peer("scalar_collection_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, MODEL, "newClass", "--createFk");
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        importDataset(reference, baseline, "original", fixture.input);
        try (var sql = baseline.connect()) {
            fixture.assertStoredCollections(baseline, sql, "fixture", false);
        }
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", MODEL, "original", nativeExport);
        fixture.assertDelivery(nativeExport, "fixture", false);

        assertCliSuccess(own, "import", MODEL, "original", fixture.input);
        try (var sql = own.connect()) {
            fixture.assertStoredCollections(own, sql, "fixture", false);
        }
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "original", referenceExport);
        fixture.assertDelivery(referenceExport, "fixture", false);

        assertCliSuccess(baseline, "update", MODEL, "original", fixture.update);
        var updatedExport = work.resolve("updated-export.xtf");
        exportDataset(reference, baseline, "original", updatedExport);
        fixture.assertDelivery(updatedExport, "fixture", true);

        var additional = fixture.copyDelivery(work.resolve("additional.xtf"), "additional");
        importDataset(reference, own, "additional", additional);
        try (var sql = own.connect()) {
            fixture.assertStoredCollections(own, sql, "additional", false);
            fixture.assertStoredCollections(own, sql, "fixture", false);
        }
        assertSharedIds(own, 60, "asset", "target", "asset_labels", "asset_remarks", "asset_flags", "asset_scores",
                "asset_grades", "asset_links", "asset_related");
    }
}
