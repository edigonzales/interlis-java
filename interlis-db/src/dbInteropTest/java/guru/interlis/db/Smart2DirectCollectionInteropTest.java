package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ModelFixtures.headerModels;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class Smart2DirectCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var branches = SmartDirectCollectionFixtures.branches(work);
        var baseline = new TestDatabase(work, postgres, "smart2_collections_ref");
        var own = baseline.peer("smart2_collections_native");
        var reference = new ReferenceTool(work, baseline.postgis(), "UTC");
        schema(reference, baseline, work, branches.model(), "smart2", "--createFk");
        assertSchemaWithIdentityColumns(own, branches.model(), branches.source(), "--inheritance", "smart2", "--create-fk");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        importDataset(reference, baseline, "branches", branches.delivery());
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", branches.model(), "branches", nativeExport);
        assertDelivery(branches, nativeExport, false);

        assertCliSuccess(own, "import", branches.model(), "branches", branches.delivery());
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "branches", referenceExport);
        assertDelivery(branches, referenceExport, false);

        assertCliSuccess(baseline, "update", branches.model(), "branches", branches.update());
        var updatedExport = work.resolve("updated-export.xtf");
        exportDataset(reference, baseline, "branches", updatedExport);
        assertDelivery(branches, updatedExport, true);
    }

    private static void assertDelivery(SmartDirectCollectionFixtures branches, Path path, boolean updated) throws Exception {
        var data = readDataSection(path, 24);
        assertEquals(List.of(branches.model()), headerModels(data, 24));
        assertEquals(1, children(data).size());
        branches.assertBranchDelivery(data, updated);
    }
}
