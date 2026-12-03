package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.w3c.dom.Element;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.ArrayList;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ReferenceOwnerCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @Test void geoPackageHierarchy() throws Exception { exchange(null, ReferenceOwnerCollectionFixture.hierarchy(work)); }
    @Test void postgisHierarchy() throws Exception { exchange(POSTGIS.container(), ReferenceOwnerCollectionFixture.hierarchy(work)); }
    @Test void geoPackageStructures() throws Exception { exchange(null, ReferenceOwnerCollectionFixture.structures(work)); }
    @Test void postgisStructures() throws Exception { exchange(POSTGIS.container(), ReferenceOwnerCollectionFixture.structures(work)); }

    private void exchange(PostgreSQLContainer postgres, ReferenceOwnerCollectionFixture fixture) throws Exception {
        var reference = new ReferenceTool(work, postgres != null);
        for (String profile : List.of("newClass", "smart1", "smart2")) {
            var baseline = new TestDatabase(work, postgres, fixture.model().toLowerCase(Locale.ROOT) + "_ref_" + profile.toLowerCase(Locale.ROOT));
            var own = baseline.peer(fixture.model().toLowerCase(Locale.ROOT) + "_own_" + profile.toLowerCase(Locale.ROOT));
            schema(reference, baseline, work, fixture.model(), profile, "--createFk");
            String[] options = profile.equals("newClass") ? new String[] {"--create-fk"}
                    : new String[] {"--create-fk", "--inheritance", profile};
            assertSchemaWithIdentityColumns(own, fixture.model(), fixture.source(), options);
            try (var expected = baseline.connect(); var actual = own.connect()) {
                DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                        .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
                assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
            }
            importDataset(reference, baseline, "owner", fixture.delivery());
            var nativeOutput = work.resolve(profile + "-native.xtf");
            assertCliSuccess(baseline, "export", fixture.model(), "owner", nativeOutput);
            assertDelivery(nativeOutput);
            assertCliSuccess(own, "import", fixture.model(), "owner", fixture.delivery());
            var referenceOutput = work.resolve(profile + "-reference.xtf");
            exportDataset(reference, own, "owner", referenceOutput);
            assertDelivery(referenceOutput);
        }
    }

    private static void assertDelivery(Path output) throws Exception {
        var basket = child(readDataSection(output, 24), "Data");
        var source = child(basket, "Source");
        if (source != null) {
            var details = new ArrayList<Element>();
            for (var info : children(source)) {
                for (var wrapped : children(info)) {
                    details.add(children(child(wrapped, "Child")).getFirst());
                }
            }
            assertEquals(2, details.size());
            assertEquals("SpecialDetails", details.getFirst().getLocalName());
            assertEquals(List.of("t2", "t1"), references(details.getFirst(), "LocalTargets"));
            assertEquals(List.of("t1"), references(details.getFirst(), "FirstTarget"));
            assertEquals(List.of("t1", "t1"), references(details.getLast(), "LocalTargets"));
            assertEquals(List.of(), references(details.getLast(), "FirstTarget"));
            return;
        }
        var leaf = child(basket, "Leaf");
        assertEquals("s", id(leaf, 24, "tid"));
        assertEquals(List.of("t2", "t1", "t2"), references(leaf, "LocalTargets"));
        assertEquals(List.of("t1"), references(leaf, "FirstTarget"));
        assertEquals(List.of("t2", "t2"), references(leaf, "OwnTargets"));
    }

    private static List<String> references(Element parent, String field) {
        return children(parent).stream().filter(element -> element.getLocalName().equals(field))
                .map(element -> id(element, 24, "ref")).toList();
    }
}
