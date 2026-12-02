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
import static guru.interlis.db.ModelFixtures.mergeDeliveries;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class Smart1DirectCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var shared = SmartDirectCollectionFixtures.shared(work);
        var branches = SmartDirectCollectionFixtures.branches(work);
        var delivery = mergeDeliveries(work.resolve("smart1-collections.xtf"), 24, shared.delivery(), branches.delivery());
        var update = mergeDeliveries(work.resolve("smart1-collections-update.xtf"), 24, shared.update(), branches.update());
        var baseline = new TestDatabase(work, postgres, "smart1_collections_ref");
        var own = baseline.peer("smart1_collections_native");
        var reference = new ReferenceTool(work, baseline.postgis(), "UTC");
        schema(reference, baseline, work, shared.model() + ";" + branches.model(), "smart1", "--createFk");
        assertSchemaWithIdentityColumns(own, shared.model(), shared.source(), "--model", branches.model(),
                "--model-file", branches.source().toString(), "--inheritance", "smart1", "--create-fk");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        importDataset(reference, baseline, "collections", delivery);
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", shared.model(), "collections", nativeExport, "--model", branches.model());
        assertDelivery(shared, branches, nativeExport, false);

        assertCliSuccess(own, "import", shared.model(), "collections", delivery, "--model", branches.model());
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "collections", referenceExport);
        assertDelivery(shared, branches, referenceExport, false);

        assertCliSuccess(baseline, "update", shared.model(), "collections", update, "--model", branches.model());
        var updatedExport = work.resolve("updated-export.xtf");
        exportDataset(reference, baseline, "collections", updatedExport);
        assertDelivery(shared, branches, updatedExport, true);
    }

    private static void assertDelivery(SmartDirectCollectionFixtures shared, SmartDirectCollectionFixtures branches,
                                       Path path, boolean updated) throws Exception {
        var data = readDataSection(path, 24);
        assertEquals(List.of(branches.model(), shared.model()), headerModels(data, 24).stream().sorted().toList());
        assertEquals(2, children(data).size());
        shared.assertSharedDelivery(data, updated);
        branches.assertBranchDelivery(data, updated);
    }
}
