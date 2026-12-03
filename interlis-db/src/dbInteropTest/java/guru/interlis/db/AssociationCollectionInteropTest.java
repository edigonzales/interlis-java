package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.w3c.dom.Element;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static guru.interlis.db.AssociationCollectionFixture.MODEL;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.InteropCommands.schema;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class AssociationCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = AssociationCollectionFixture.create(work);
        var baseline = new TestDatabase(work, postgres, "link_collections_ref");
        var own = baseline.peer("link_collections_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, MODEL, "newClass", "--createFk");
        assertSchemaWithIdentityColumns(own, MODEL, fixture.source(), "--create-fk");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        // The reference validator looks up standalone association attributes in a null basket.
        reference.run(baseline, "%ILI_FROM_DB", "--import", "--dataset", "links", "--importBid", "--importTid",
                "--disableValidation", fixture.delivery().toString());
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", MODEL, "links", nativeOutput);
        assertDelivery(nativeOutput);

        assertCliSuccess(own, "import", MODEL, "links", fixture.delivery());
        var referenceOutput = work.resolve("reference.xtf");
        InteropCommands.exportDataset(reference, own, "links", referenceOutput, "--disableValidation");
        assertDelivery(referenceOutput);
    }

    private static void assertDelivery(Path path) throws Exception {
        var basket = child(readDataSection(path, 24), "Data");
        assertEquals("links", id(basket, 24, "bid"));
        var links = children(basket).stream().filter(element -> element.getLocalName().equals("Pairing")).toList();
        assertEquals(List.of("b", "c"), links.stream()
                .map(link -> id(child(link, "Destination"), 24, "ref")).sorted().toList());
        for (var link : links) {
            assertEquals("a", id(child(link, "Origin"), 24, "ref"));
            boolean first = id(child(link, "Destination"), 24, "ref").equals("b");
            assertEquals(first ? List.of("second", "first") : List.of("other"), children(link).stream()
                    .filter(element -> element.getLocalName().equals("Tags")).map(Element::getTextContent).toList());
            assertEquals(first ? List.of("c", "b", "c") : List.of(), children(link).stream()
                    .filter(element -> element.getLocalName().equals("Items")).map(element -> id(element, 24, "ref")).toList());
            assertEquals(first ? List.of("note") : List.of(), children(link).stream()
                    .filter(element -> element.getLocalName().equals("Note")).map(Element::getTextContent).toList());
        }
        var items = children(basket).stream().filter(element -> element.getLocalName().equals("Item"))
                .collect(Collectors.toMap(element -> id(element, 24, "tid"), element -> element));
        var embedded = child(items.get("b"), "Container");
        assertEquals("a", id(embedded, 24, "ref"));
        assertEquals(List.of("twice", "twice"), children(child(embedded, "Placement")).stream()
                .filter(element -> element.getLocalName().equals("Notes")).map(Element::getTextContent).toList());
        var direct = child(items.get("c"), "Container");
        assertEquals("a", id(direct, 24, "ref"));
        assertNull(child(direct, "Placement"));
        assertNull(child(items.get("d"), "Container"));
    }
}
