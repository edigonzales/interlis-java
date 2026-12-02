package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.Set;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DependentReferenceCollectionFixtures.CATALOGUE_MODEL;
import static guru.interlis.db.DependentReferenceCollectionFixtures.MODEL;
import static guru.interlis.db.DependentReferenceCollectionFixtures.SOURCE_BASKET;
import static guru.interlis.db.DependentReferenceCollectionFixtures.assertDelivery;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ModelFixtures.mergeDeliveries;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DependentReferenceCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = new DependentReferenceCollectionFixtures(work);
        var delivery = mergeDeliveries(work.resolve("delivery.xtf"), 24, fixture.owners, fixture.catalogue);
        var baseline = new TestDatabase(work, postgres, "dependent_collections_reference");
        var own = baseline.peer("dependent_collections_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, MODEL, "newClass", "--createFk");
        fixture.schema(own, "--create-fk");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            var keys = foreignKeyColumns(baseline, expected);
            assertEquals(keys, foreignKeyColumns(own, actual));
            assertTrue(keys.containsAll(Set.of("asset:singlelink:entry", "asset:singlerelated:entry",
                    "asset_links:links:entry", "asset_related:related:entry")), keys::toString);
        }

        importDataset(reference, baseline, "delivery", delivery);
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", MODEL, "delivery", nativeExport, "--model", CATALOGUE_MODEL);
        assertDelivery(nativeExport, true);

        assertCliSuccess(own, "import", MODEL, "delivery", delivery, "--model", CATALOGUE_MODEL);
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "delivery", referenceExport, "--models", MODEL + ";" + CATALOGUE_MODEL);
        assertDelivery(referenceExport, true);

        var nativeSelection = work.resolve("native-selection.xtf");
        assertCliSuccess(baseline, "export", MODEL, null, nativeSelection, "--basket", SOURCE_BASKET);
        assertDelivery(nativeSelection, false);
        var referenceSelection = work.resolve("reference-selection.xtf");
        reference.run(own, "%ILI_FROM_DB", "--export", "--models", MODEL, "--baskets", SOURCE_BASKET,
                "--exportTid", referenceSelection.toString());
        assertDelivery(referenceSelection, false);
    }
}
