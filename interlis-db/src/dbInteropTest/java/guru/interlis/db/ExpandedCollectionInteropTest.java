package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.orderedOwners;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ExpandedCollectionFixture.MODEL;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ExpandedCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = ExpandedCollectionFixture.create(work);
        var baseline = new TestDatabase(work, postgres, "expanded_values_ref");
        var own = baseline.peer("expanded_values_own");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, MODEL, "newClass", "--expandStruct");
        assertSchemaWithIdentityColumns(own, MODEL, fixture.source(), "--expand-struct");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "expanded", fixture.delivery());
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", MODEL, "expanded", nativeOutput);
        assertValues(nativeOutput);
        assertCliSuccess(own, "import", MODEL, "expanded", fixture.delivery());
        var referenceOutput = work.resolve("reference.xtf");
        exportDataset(reference, own, "expanded", referenceOutput);
        assertValues(referenceOutput);
    }

    private static void assertValues(Path output) throws Exception {
        var owners = orderedOwners(child(readDataSection(output, 24), "Data"), "Asset", 24);
        assertEquals(List.of("second", "first"), items(owners.get("one"), "Tags"));
        assertEquals(List.of("Two", "One", "Two"), items(owners.get("one"), "Codes"));
        assertEquals(List.of("18"), items(owners.get("one"), "Count"));
        assertEquals(List.of(), items(owners.get("empty"), "Tags"));
    }
}
