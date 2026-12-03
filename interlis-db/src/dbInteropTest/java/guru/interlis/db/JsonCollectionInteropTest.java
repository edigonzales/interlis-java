package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.w3c.dom.Element;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.orderedOwners;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.transferredStructures;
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

    @Test void geoPackageReferences() throws Exception { exchange(null, JsonCollectionFixture.references(work), true); }
    @Test void postgisReferences() throws Exception { exchange(POSTGIS.container(), JsonCollectionFixture.references(work), true); }

    @Test void geoPackageNested23() throws Exception { nested(null, 23); }
    @Test void geoPackageNested24() throws Exception { nested(null, 24); }
    @Test void postgisNested23() throws Exception { nested(POSTGIS.container(), 23); }
    @Test void postgisNested24() throws Exception { nested(POSTGIS.container(), 24); }

    private void nested(PostgreSQLContainer postgres, int version) throws Exception {
        var fixture = JsonCollectionFixture.nested(work, version);
        var baseline = new TestDatabase(work, postgres, "json_nested_ref_" + version);
        var own = baseline.peer("json_nested_own_" + version);
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, fixture.model(), "newClass", "--coalesceJson");
        assertSchemaWithIdentityColumns(own, fixture.model(), fixture.source(), "--coalesce-json");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
        importDataset(reference, baseline, "json", fixture.input());
        var nativeOutput = work.resolve("native-nested.xtf");
        assertCliSuccess(baseline, "export", fixture.model(), "json", nativeOutput);
        assertNested(nativeOutput, fixture.model(), version);
        reference.expectFailure(baseline, "%ILI_FROM_DB", "unexpected json token END_OBJECT", "--export",
                "--dataset", "json", "--exportTid", work.resolve("reference-regression.xtf").toString());

        assertCliSuccess(own, "import", fixture.model(), "json", fixture.input());
        var referenceOutput = work.resolve("reference-nested.xtf");
        exportDataset(reference, own, "json", referenceOutput);
        assertNested(referenceOutput, fixture.model(), version);
    }

    private static void assertNested(Path output, String model, int version) throws Exception {
        var data = readDataSection(output, version);
        var basket = child(data, version == 23 ? model + ".Data" : "Data");
        var owners = orderedOwners(basket, version == 23 ? model + ".Data.Asset" : "Asset", version);
        var missing = transferredStructures(owners.get("missing"), "Entries").getFirst();
        var single = transferredStructures(owners.get("single"), "Entries").getFirst();
        var multiple = transferredStructures(owners.get("multiple"), "Entries").getFirst();
        assertEquals(List.of(), labels(missing, "Children"));
        assertEquals(List.of(), labels(missing, "Notes"));
        assertEquals(List.of("only"), labels(single, "Children"));
        assertEquals(List.of("one note"), labels(single, "Notes"));
        assertEquals(List.of("second", "first"), labels(multiple, "Children"));
        assertEquals(List.of("twice", "twice"), labels(multiple, "Notes"));
    }

    private static List<String> labels(Element parent, String field) {
        return transferredStructures(parent, field).stream().map(child -> child(child, "Label").getTextContent()).toList();
    }

    private void scalars(PostgreSQLContainer postgres) throws Exception {
        exchange(postgres, JsonCollectionFixture.scalars(work), false);
    }

    private void exchange(PostgreSQLContainer postgres, JsonCollectionFixture fixture, boolean references) throws Exception {
        String label = references ? "json_refs" : "json_scalars";
        var baseline = new TestDatabase(work, postgres, label + "_ref");
        var own = baseline.peer(label + "_own");
        var reference = new ReferenceTool(work, baseline.postgis());
        if (references) ExternalTextCollectionFixture.prepareUuidExtension(baseline);
        schema(reference, baseline, work, fixture.model(), "newClass", references
                ? new String[] {"--coalesceJson", "--sqlExtRefCols"} : new String[] {"--coalesceJson"});
        assertSchemaWithIdentityColumns(own, fixture.model(), fixture.source(), references
                ? new String[] {"--coalesce-json", "--sql-ext-ref-cols"} : new String[] {"--coalesce-json"});
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
        importDataset(reference, baseline, "json", fixture.input());
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", fixture.model(), "json", nativeOutput);
        assertValues(nativeOutput, references);
        assertCliSuccess(own, "import", fixture.model(), "json", fixture.input());
        var referenceOutput = work.resolve("reference.xtf");
        exportDataset(reference, own, "json", referenceOutput);
        assertValues(referenceOutput, references);
    }

    private static void assertValues(Path output, boolean references) throws Exception {
        var owners = orderedOwners(child(readDataSection(output, 24), "Data"), "Asset", 24);
        var asset = owners.get("values");
        if (references) {
            var fields = children(asset);
            assertEquals(List.of("b", "a", "b"), fields.stream().filter(field -> field.getLocalName().equals("Links"))
                    .map(field -> id(field, 24, "ref")).toList());
            assertEquals(List.of(ExternalArrayFixture.FIRST, ExternalArrayFixture.FIRST), fields.stream()
                    .filter(field -> field.getLocalName().equals("Related")).map(field -> id(field, 24, "ref")).toList());
            assertEquals(List.of(), children(owners.get("empty")));
            return;
        }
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
