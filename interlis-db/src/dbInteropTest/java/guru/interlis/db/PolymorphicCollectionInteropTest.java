package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.Locale;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.PolymorphicCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class PolymorphicCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null, "newClass"); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container(), "newClass"); }

    @Test void geoPackageSmart1() throws Exception { exchange(null, "smart1"); }
    @Test void geoPackageSmart2() throws Exception { exchange(null, "smart2"); }
    @Test void postgisSmart1() throws Exception { exchange(POSTGIS.container(), "smart1"); }
    @Test void postgisSmart2() throws Exception { exchange(POSTGIS.container(), "smart2"); }

    private void exchange(PostgreSQLContainer postgres, String profile) throws Exception {
        var fixture = PolymorphicCollectionFixture.create(work);
        String suffix = profile.toLowerCase(Locale.ROOT);
        var baseline = new TestDatabase(work, postgres, "poly_collection_ref_" + suffix);
        var own = baseline.peer("poly_collection_native_" + suffix);
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, MODEL, profile, "--createFk");
        fixture.schema(own, profile);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema()).canonicalReferenceAlternatives()
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()).canonicalReferenceAlternatives());
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        importDataset(reference, baseline, "assets", fixture.source());
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", MODEL, "assets", nativeExport);
        PolymorphicCollectionFixture.assertTransfer(nativeExport);

        assertCliSuccess(own, "import", MODEL, "assets", fixture.source());
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "assets", referenceExport);
        PolymorphicCollectionFixture.assertTransfer(referenceExport);
    }
}
