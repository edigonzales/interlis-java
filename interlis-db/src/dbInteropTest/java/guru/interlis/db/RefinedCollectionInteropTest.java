package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.RefinedCollectionFixture.DERIVED;
import static guru.interlis.db.RefinedCollectionFixture.assertDelivery;

final class RefinedCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = RefinedCollectionFixture.create(work);
        var reference = new ReferenceTool(work, postgres != null);
        for (String profile : List.of("newClass", "smart1")) {
            String suffix = profile.equals("smart1") ? "smart" : "new";
            var baseline = new TestDatabase(work, postgres, "refined_ref_" + suffix);
            var own = baseline.peer("refined_native_" + suffix);
            schema(reference, baseline, work, DERIVED, profile);
            if (profile.equals("smart1")) {
                assertSchemaWithIdentityColumns(own, DERIVED, fixture.derivedSource(), "--model-file",
                        fixture.baseSource().toString(), "--inheritance", "smart1");
            } else {
                assertSchemaWithIdentityColumns(own, DERIVED, fixture.derivedSource(), "--model-file",
                        fixture.baseSource().toString());
            }
            try (var expected = baseline.connect(); var actual = own.connect()) {
                DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                        .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            }

            importDataset(reference, baseline, "refined", fixture.delivery());
            var nativeExport = work.resolve(profile + "-native-export.xtf");
            assertCliSuccess(baseline, "export", DERIVED, "refined", nativeExport);
            assertDelivery(nativeExport, List.of("second", "second"), List.of("Two", "One"));

            assertCliSuccess(own, "import", DERIVED, "refined", fixture.delivery());
            var referenceExport = work.resolve(profile + "-reference-export.xtf");
            exportDataset(reference, own, "refined", referenceExport);
            assertDelivery(referenceExport, List.of("second", "second"), List.of("Two", "One"));
        }
    }
}
