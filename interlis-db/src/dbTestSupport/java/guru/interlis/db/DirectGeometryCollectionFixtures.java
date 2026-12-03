package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ModelFixtures.headerModels;
import static org.junit.jupiter.api.Assertions.assertEquals;

record DirectGeometryCollectionFixtures(String model, Path source, Path input) {
    static DirectGeometryCollectionFixtures points(Path work) throws Exception {
        String model = "DirectPointValues24";
        String directory = "direct-geometry-collections/";
        return new DirectGeometryCollectionFixtures(model, fixture(work, directory + model + ".ili"),
                fixture(work, directory + "points.xtf"));
    }

    void createSchema(Target db, String... mappingOptions) {
        assertSchemaWithIdentityColumns(db, model, source, mappingOptions);
    }

    static void assertPoints(Path transfer) throws Exception {
        var data = readDataSection(transfer, 24);
        assertEquals(List.of("DirectPointValues24"), headerModels(data, 24));
        assertEquals(1, children(data).size());
        var objects = children(basket(data, 24, "DirectPointValues24.Data", "points-basket"));
        assertEquals(List.of("absent", "present"), objects.stream().map(object -> id(object, 24, "tid")).sorted().toList());
        var present = objects.stream().filter(object -> id(object, 24, "tid").equals("present")).findFirst().orElseThrow();
        var absent = objects.stream().filter(object -> id(object, 24, "tid").equals("absent")).findFirst().orElseThrow();
        assertEquals(List.of(), children(absent));
        assertNumbers(value(present, "Anchor", "coord"), "c1", "2600100.125");
        assertNumbers(value(present, "Anchor", "coord"), "c2", "1200200.375");
        assertNumbers(value(present, "Surveyed", "coord"), "c1", "2600300.250");
        assertNumbers(value(present, "Surveyed", "coord"), "c2", "1200400.500");
        assertNumbers(value(present, "Surveyed", "coord"), "c3", "42.875");
        assertNumbers(value(present, "Marks", "multicoord"), "c1", "600000.250", "600010.375");
        assertNumbers(value(present, "Marks", "multicoord"), "c2", "200000.500", "200040.750");
    }

    private static Element value(Element object, String field, String geometry) {
        var attributes = children(object).stream().filter(element -> field.equals(element.getLocalName())).toList();
        assertEquals(1, attributes.size(), field);
        var values = children(attributes.getFirst());
        assertEquals(List.of(geometry), values.stream().map(Element::getLocalName).toList(), field);
        return values.getFirst();
    }

    private static void assertNumbers(Element geometry, String component, String... expected) {
        var nodes = geometry.getElementsByTagNameNS("http://www.interlis.ch/geometry/1.0", component);
        assertEquals(expected.length, nodes.getLength(), geometry.getLocalName() + " " + component);
        for (int index = 0; index < expected.length; index++) {
            assertEquals(0, new BigDecimal(expected[index]).compareTo(new BigDecimal(nodes.item(index).getTextContent())),
                    geometry.getLocalName() + " " + component + " #" + index);
        }
    }
}
