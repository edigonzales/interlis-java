package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ScalarTextCollectionFixtures.MODEL;

final class ScalarTextCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = ScalarTextCollectionFixtures.copy(work);
        var baseline = new TestDatabase(work, postgres, "scalar_text_collections_reference");
        var own = baseline.peer("scalar_text_collections_native");
        var reference = new ReferenceTool(work, baseline.postgis(), "UTC");
        schema(reference, baseline, work, MODEL, "newClass", "--sqlColsAsText", "--createFk");
        assertSchemaWithIdentityColumns(own, MODEL, fixture.source(), "--sql-cols-as-text", "--create-fk");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "lexemes", fixture.input());
        var nativeOutput = work.resolve("native-lexemes.xtf");
        assertCliSuccess(baseline, "export", MODEL, "lexemes", nativeOutput);
        ScalarTextCollectionFixtures.assertTransfer(nativeOutput);

        assertCliSuccess(own, "import", MODEL, "lexemes", fixture.input());
        var referenceOutput = work.resolve("reference-lexemes.xtf");
        exportDataset(reference, own, "lexemes", referenceOutput);
        ScalarTextCollectionFixtures.assertTransfer(referenceOutput);
    }
}
