package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.w3c.dom.Element;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ExternalHierarchyCollectionFixture.MODEL;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ExternalHierarchyCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @Test void geoPackageNumeric() throws Exception { exchange(null); }
    @Test void postgisNumeric() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = ExternalHierarchyCollectionFixture.create(work);
        var reference = new ReferenceTool(work, postgres != null);
        for (String profile : List.of("newClass", "smart1", "smart2")) {
            String suffix = profile.toLowerCase(Locale.ROOT);
            var baseline = new TestDatabase(work, postgres, "external_struct_ref_" + suffix);
            var own = baseline.peer("external_struct_own_" + suffix);
            schema(reference, baseline, work, MODEL, profile, "--createFk");
            String[] options = profile.equals("newClass") ? new String[] {"--create-fk"}
                    : new String[] {"--create-fk", "--inheritance", profile};
            assertSchemaWithIdentityColumns(own, MODEL, fixture.source(), options);
            try (var expected = baseline.connect(); var actual = own.connect()) {
                DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema()).canonicalReferenceAlternatives()
                        .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()).canonicalReferenceAlternatives());
                assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
            }
            importDataset(reference, baseline, "external", fixture.both());
            var nativeOutput = work.resolve(suffix + "-native.xtf");
            assertCliSuccess(baseline, "export", MODEL, "external", nativeOutput);
            assertDelivery(nativeOutput);
            assertCliSuccess(own, "import", MODEL, "external", fixture.both());
            var referenceOutput = work.resolve(suffix + "-reference.xtf");
            exportDataset(reference, own, "external", referenceOutput);
            assertDelivery(referenceOutput);
        }
    }

    private static void assertDelivery(Path output) throws Exception {
        var data = child(readDataSection(output, 24), "Data");
        var detail = child(child(child(data, "Source"), "Detail"), "Detail");
        assertEquals(List.of("t2", "t1", "t2"), references(detail, "RemoteTargets"));
        assertEquals(List.of("t1", "t1"), references(detail, "RestrictedTargets"));
        assertEquals(List.of("t1"), references(detail, "FirstTarget"));
    }

    private static List<String> references(Element element, String field) {
        return children(element).stream().filter(child -> child.getLocalName().equals(field))
                .map(child -> id(child, 24, "ref")).toList();
    }
}
