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
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class JsonCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @Test void geoPackageScalars() throws Exception { scalars(null); }
    @Test void postgisScalars() throws Exception { scalars(POSTGIS.container()); }

    private void scalars(PostgreSQLContainer postgres) throws Exception {
        var fixture = JsonCollectionFixture.scalars(work);
        var baseline = new TestDatabase(work, postgres, "json_scalars_ref");
        var own = baseline.peer("json_scalars_own");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, fixture.model(), "newClass", "--coalesceJson");
        assertSchemaWithIdentityColumns(own, fixture.model(), fixture.source(), "--coalesce-json");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
        importDataset(reference, baseline, "json", fixture.input());
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", fixture.model(), "json", nativeOutput);
        assertScalars(nativeOutput);
        assertCliSuccess(own, "import", fixture.model(), "json", fixture.input());
        var referenceOutput = work.resolve("reference.xtf");
        exportDataset(reference, own, "json", referenceOutput);
        assertScalars(referenceOutput);
    }

    private static void assertScalars(Path output) throws Exception {
        var owners = orderedOwners(child(readDataSection(output, 24), "Data"), "Asset", 24);
        var asset = owners.get("values");
        assertEquals(List.of("second", "first"), items(asset, "Labels"));
        assertEquals(List.of("true", "false", "true"), items(asset, "Flags"));
        assertEquals(List.of("Two", "One"), items(asset, "GradeValues"));
        assertEquals(List.of("9007199254740993.125"), items(asset, "Amount"));
        assertEquals(List.of("9007199254740993"), items(asset, "Wide"));
        assertEquals(List.of("12:12:12.125"), items(asset, "Times"));
        assertEquals(List.of("0012"), items(asset, "Tickets"));
        assertEquals(List.of("0009"), items(asset, "Keys"));
        assertEquals(List.of("YQ==", "Yg=="), items(asset, "Binaries"));
        assertEquals(List.of(), items(owners.get("empty"), "Amount"));
    }
}
