package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.StructureDirectCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class StructureDirectCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = StructureDirectCollectionFixture.create(work);
        var reference = new ReferenceTool(work, postgres != null);
        for (String profile : List.of("newClass", "smart1", "smart2")) {
            String name = profile.toLowerCase(Locale.ROOT);
            var baseline = new TestDatabase(work, postgres, name + "_structures_ref");
            var own = baseline.peer(name + "_structures_native");
            schema(reference, baseline, work, MODEL, profile, "--createFk");
            if (profile.equals("newClass")) {
                assertSchemaWithIdentityColumns(own, MODEL, fixture.model(), "--create-fk");
            } else {
                assertSchemaWithIdentityColumns(own, MODEL, fixture.model(), "--inheritance", profile, "--create-fk");
            }
            try (var expected = baseline.connect(); var actual = own.connect()) {
                DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                        .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
                assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual), profile);
            }

            importDataset(reference, baseline, "structures", fixture.delivery());
            var nativeExport = work.resolve(profile + "-native-export.xtf");
            assertCliSuccess(baseline, "export", MODEL, "structures", nativeExport);
            StructureDirectCollectionFixture.assertDelivery(nativeExport);

            assertCliSuccess(own, "import", MODEL, "structures", fixture.delivery());
            var referenceExport = work.resolve(profile + "-reference-export.xtf");
            exportDataset(reference, own, "structures", referenceExport);
            StructureDirectCollectionFixture.assertDelivery(referenceExport);
        }
    }
}
