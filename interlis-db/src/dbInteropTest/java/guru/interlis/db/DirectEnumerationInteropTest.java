package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DirectEnumerationInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();
    private static final String MODEL = "EnumCollections24";

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackageItfCodes() throws Exception {
        exchange(null, "--create-enum-col-as-itf-code", "--createEnumColAsItfCode");
    }

    @Test void postgisItfCodes() throws Exception {
        exchange(POSTGIS.container(), "--create-enum-col-as-itf-code", "--createEnumColAsItfCode");
    }

    private void exchange(PostgreSQLContainer postgres, String nativeOption, String referenceOption) throws Exception {
        var model = fixture(work, "enum-collections/" + MODEL + ".ili");
        var input = fixture(work, "enum-collections/values.xtf");
        var baseline = new TestDatabase(work, postgres, "direct_enum_ref");
        var own = baseline.peer("direct_enum_native");
        var reference = new ReferenceTool(work, baseline.postgis(), "UTC");
        schema(reference, baseline, work, MODEL, "newClass", "--createFk", referenceOption);
        assertSchemaWithIdentityColumns(own, MODEL, model, "--create-fk", nativeOption);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "original", input);
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", MODEL, "original", nativeExport);
        assertDelivery(nativeExport);

        assertCliSuccess(own, "import", MODEL, "original", input);
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "original", referenceExport);
        assertDelivery(referenceExport);
    }

    private static void assertDelivery(Path output) throws Exception {
        var rows = children(basket(readDataSection(output, 24), 24, MODEL + ".Data", "enum-basket"));
        assertEquals(2, rows.size());
        var values = rows.stream().filter(row -> id(row, 24, "tid").equals("values")).findFirst().orElseThrow();
        assertEquals(List.of("Family.High", "Low", "Family.High"), items(values, "Grades"));
        assertEquals(List.of("Left", "Right", "Right"), items(values, "Alignments").stream().sorted().toList());
        assertEquals(List.of("false", "true"), items(values, "Flags").stream().sorted().toList());
        assertEquals(List.of("Family.Higher"), items(values, "SingleGrade"));
        assertEquals(List.of("Cap"), items(values, "SingleAlignment"));
        assertEquals(List.of("true"), items(values, "SingleFlag"));
        assertTrue(children(rows.stream().filter(row -> id(row, 24, "tid").equals("empty"))
                .findFirst().orElseThrow()).isEmpty());
    }
}
