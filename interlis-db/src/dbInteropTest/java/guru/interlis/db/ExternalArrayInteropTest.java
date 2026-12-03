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

    @Test void geoPackageNumeric() throws Exception { exchange(null, false); }
    @Test void postgisNumeric() throws Exception { exchange(POSTGIS.container(), false); }

    @Test void geoPackageText() throws Exception { exchange(null, true); }
    @Test void postgisText() throws Exception { exchange(POSTGIS.container(), true); }

    private void exchange(PostgreSQLContainer postgres, boolean text) throws Exception {
        var fixture = ExternalArrayFixture.create(work);
        String suffix = text ? "_text" : "_numeric";
        var baseline = new TestDatabase(work, postgres, "extern_array_ref" + suffix);
        var own = baseline.peer("extern_array_own" + suffix);
        var reference = new ReferenceTool(work, baseline.postgis());
        ExternalTextCollectionFixture.prepareUuidExtension(baseline);
        schema(reference, baseline, work, MODEL, "newClass",
                text ? new String[] {"--coalesceArray", "--sqlExtRefCols"} : new String[] {"--coalesceArray"});
        assertSchemaWithIdentityColumns(own, MODEL, fixture.source(),
                text ? new String[] {"--coalesce-array", "--sql-ext-ref-cols"} : new String[] {"--coalesce-array"});
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
        var input = text ? fixture.owner() : fixture.combined();
        importDataset(reference, baseline, "sources", input);
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", MODEL, "sources", nativeOutput);
        assertReferences(nativeOutput);
        assertCliSuccess(own, "import", MODEL, "sources", input);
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
