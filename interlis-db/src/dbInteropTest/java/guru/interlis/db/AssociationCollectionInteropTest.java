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

    @Test void geoPackageStructures23() throws Exception { exchangeStructures(null, 23); }
    @Test void geoPackageStructures24() throws Exception { exchangeStructures(null, 24); }
    @Test void postgisStructures23() throws Exception { exchangeStructures(POSTGIS.container(), 23); }
    @Test void postgisStructures24() throws Exception { exchangeStructures(POSTGIS.container(), 24); }

    private void exchangeStructures(PostgreSQLContainer postgres, int version) throws Exception {
        var fixture = AssociationStructureFixture.create(work, version);
        var baseline = new TestDatabase(work, postgres, "association_structures_ref_" + version);
        var own = baseline.peer("association_structures_native_" + version);
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, fixture.model(), "newClass", "--createFk");
        assertSchemaWithIdentityColumns(own, fixture.model(), fixture.source(), "--create-fk");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        InteropCommands.importDataset(reference, baseline, "links", fixture.delivery());
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", fixture.model(), "links", nativeOutput);
        assertStructureValues(nativeOutput, fixture.model(), version);

        assertCliSuccess(own, "import", fixture.model(), "links", fixture.delivery());
        var referenceOutput = work.resolve("reference.xtf");
        InteropCommands.exportDataset(reference, own, "links", referenceOutput);
        assertStructureValues(referenceOutput, fixture.model(), version);
    }

    private static void assertStructureValues(Path file, String model, int version) throws Exception {
        var prefix = version == 23 ? model + ".Data." : "";
        var basket = child(readDataSection(file, version), version == 23 ? model + ".Data" : "Data");
        var pairing = child(basket, prefix + "Pairing");
        assertEquals(List.of("second", "first"), children(pairing).stream().filter(field -> field.getLocalName().equals("Tags"))
                .flatMap(field -> children(field).stream())
                .map(entry -> child(entry, "Label").getTextContent()).toList());
        var placement = child(child(child(basket, prefix + "Item"), "Container"), prefix + "Placement");
        assertEquals(List.of("twice", "twice"), children(placement).stream().filter(field -> field.getLocalName().equals("Notes"))
                .flatMap(field -> children(field).stream())
                .map(entry -> child(entry, "Label").getTextContent()).toList());
    }

    @Test void geoPackageGeometries() throws Exception { geometries(null); }
    @Test void postgisGeometries() throws Exception { geometries(POSTGIS.container()); }

    private void geometries(PostgreSQLContainer postgres) throws Exception {
        var fixture = AssociationCollectionFixture.geometries(work);
        var baseline = new TestDatabase(work, postgres, "link_geometries_ref");
        var own = baseline.peer("link_geometries_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, MODEL, "newClass",
                baseline.postgis() ? new String[] {"--createGeomIdx", "--oneGeomPerTable"} : new String[] {"--createGeomIdx"});
        assertSchemaWithIdentityColumns(own, MODEL, fixture.source(), baseline.postgis()
                ? new String[] {"--create-geom-index", "--one-geom-per-table"} : new String[] {"--create-geom-index"});
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
        InteropCommands.importDataset(reference, baseline, "links", fixture.delivery());
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", MODEL, "links", nativeOutput);
        assertGeometries(nativeOutput);
        assertCliSuccess(own, "import", MODEL, "links", fixture.delivery());
        var referenceOutput = work.resolve("reference.xtf");
        InteropCommands.exportDataset(reference, own, "links", referenceOutput);
        assertGeometries(referenceOutput);
    }

    private static void assertGeometries(Path output) throws Exception {
        var data = child(readDataSection(output, 24), "Data");
        var pairing = child(data, "Pairing");
        var placement = child(child(child(data, "Item"), "Container"), "Placement");
        assertPoint(pairing, "Anchor", 2600001);
        assertPoint(pairing, "Surveyed", 2600002);
        assertPoint(placement, "Anchor", 2600003);
        assertPoint(placement, "Surveyed", 2600004);
    }

    private static void assertPoint(Element owner, String field, int east) {
        var coordinate = child(child(owner, field), "coord");
        assertEquals(east, new java.math.BigDecimal(child(coordinate, "c1").getTextContent()).intValueExact());
        assertEquals(1200000, new java.math.BigDecimal(child(coordinate, "c2").getTextContent()).intValueExact());
    }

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
