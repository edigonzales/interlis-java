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
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.orderedOwners;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ExternalArrayFixture.FIRST;
import static guru.interlis.db.ExternalArrayFixture.MODEL;
import static guru.interlis.db.ExternalArrayFixture.SECOND;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ExternalArrayInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @Test void geoPackageNumeric() throws Exception { exchange(null); }
    @Test void postgisNumeric() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = ExternalArrayFixture.create(work);
        var baseline = new TestDatabase(work, postgres, "extern_array_ref");
        var own = baseline.peer("extern_array_own");
        var reference = new ReferenceTool(work, baseline.postgis());
        ExternalTextCollectionFixture.prepareUuidExtension(baseline);
        schema(reference, baseline, work, MODEL, "newClass", "--coalesceArray");
        assertSchemaWithIdentityColumns(own, MODEL, fixture.source(), "--coalesce-array");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
        importDataset(reference, baseline, "sources", fixture.combined());
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", MODEL, "sources", nativeOutput);
        assertReferences(nativeOutput);
        assertCliSuccess(own, "import", MODEL, "sources", fixture.combined());
        var referenceOutput = work.resolve("reference.xtf");
        exportDataset(reference, own, "sources", referenceOutput);
        assertReferences(referenceOutput);
    }

    private static void assertReferences(Path output) throws Exception {
        var objects = orderedOwners(child(readDataSection(output, 24), "Data"), "Asset", 24);
        var fields = children(objects.get("source"));
        assertEquals(List.of(SECOND, FIRST, SECOND), fields.stream().filter(field -> field.getLocalName().equals("Links"))
                .map(field -> id(field, 24, "ref")).toList());
        assertEquals(List.of(FIRST, FIRST), fields.stream().filter(field -> field.getLocalName().equals("Related"))
                .map(field -> id(field, 24, "ref")).toList());
        assertEquals(List.of(), children(objects.get("empty")));
    }
}
