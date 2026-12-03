package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ModelFixtures.headerModels;
import static org.junit.jupiter.api.Assertions.assertEquals;

record DirectGeometryCollectionFixtures(String model, Path source, Path input) {
    static DirectGeometryCollectionFixtures geometry(Path work) throws Exception {
        String model = "DirectGeometryValues24";
        String directory = "direct-geometry-collections/";
        return new DirectGeometryCollectionFixtures(model, fixture(work, directory + model + ".ili"),
                fixture(work, directory + "geometries.xtf"));
    }

    static DirectGeometryCollectionFixtures hierarchy(Path work) throws Exception {
        String model = "GeometryOwner24";
        String directory = "direct-geometry-collections/";
        return new DirectGeometryCollectionFixtures(model, fixture(work, directory + model + ".ili"),
                fixture(work, directory + "hierarchy-geometries.xtf"));
    }

    static void assertHierarchyTransfer(Path transfer) throws Exception {
        var car = child(child(readDataSection(transfer, 24), "Data"), "Car");
        var leaf = child(child(child(child(car, "Payload"), "Wrapper"), "Leaves"), "ExtraLeaf");
        assertNumbers(value(car, "Home", "coord"), "c1", "2600000.001");
        assertNumbers(value(leaf, "Marks", "coord"), "c1", "2600000.002");
        assertNumbers(value(leaf, "Alternate", "coord"), "c1", "2600000.003");
        assertNumbers(value(car, "Spare", "coord"), "c1", "2600000.004");
    }

    static DirectGeometryCollectionFixtures genericPoints(Path work) throws Exception {
        String directory = "direct-geometry-collections/";
        return new DirectGeometryCollectionFixtures("ListCrs24", fixture(work, directory + "ListCrs24.ili"),
                fixture(work, directory + "generic-points.xtf"));
    }

    static void assertGenericPoints(Path transfer) throws Exception {
        var data = readDataSection(transfer, 24);
        assertEquals(2, children(data).size());
        var current = basket(data, 24, "ListCrs24.Data", "current");
        var old = basket(data, 24, "ListCrs24.Data", "old");
        assertEquals("ListCrs24.Grid=ListCrs24.CurrentGrid", id(current, 24, "domains"));
        assertEquals("ListCrs24.Grid=ListCrs24.OldGrid", id(old, 24, "domains"));
        assertNumbers(value(child(current, "Station"), "Location", "coord"), "c1", "2600001.625");
        assertNumbers(value(child(old, "Station"), "Location", "coord"), "c1", "600100.125");
    }

    void createSchema(Target db, String... mappingOptions) {
        assertSchemaWithIdentityColumns(db, model, source, mappingOptions);
    }

    static void assertTransfer(Path transfer) throws Exception {
        var data = readDataSection(transfer, 24);
        assertEquals(List.of("DirectGeometryValues24"), headerModels(data, 24));
        assertEquals(1, children(data).size());
        var objects = children(basket(data, 24, "DirectGeometryValues24.Data", "geometry-basket"));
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
        var trace = value(present, "Trace", "polyline");
        assertEquals(List.of("coord", "arc", "coord"), children(trace).stream().map(Element::getLocalName).toList());
        assertNumbers(trace, "c1", "2602360", "2602240", "2602230");
        assertNumbers(trace, "c2", "1202220", "1202380", "1202390");
        assertNumbers(trace, "a1", "2602380");
        assertNumbers(trace, "a2", "1202360");
        var routes = value(present, "Routes", "multipolyline");
        assertEquals(List.of("polyline", "polyline"), children(routes).stream().map(Element::getLocalName).toList());
        assertNumbers(routes, "c1", "2600650", "2600660", "2602360", "2602240");
        assertNumbers(routes, "c2", "1200600", "1200620", "1202220", "1202380");
        assertNumbers(routes, "a1", "2602380");
        assertNumbers(routes, "a2", "1202360");
        var footprint = value(present, "Footprint", "surface");
        assertEquals(List.of("exterior", "interior"), children(footprint).stream().map(Element::getLocalName).toList());
        assertRing(child(footprint, "exterior"), 2600700, 1200700, 80);
        var hole = child(footprint, "interior");
        assertNumbers(hole, "c1", "2600720", "2600720", "2600740", "2600740", "2600720");
        assertNumbers(hole, "c2", "1200720", "1200740", "1200740", "1200720", "1200720");
        assertRing(child(value(present, "Perimeter", "surface"), "exterior"), 2600900, 1200900, 20);
        var patches = children(value(present, "Coverage", "multisurface"));
        assertEquals(List.of("surface", "surface"), patches.stream().map(Element::getLocalName).toList());
        assertRing(child(patches.get(0), "exterior"), 2601100, 1201100, 20);
        assertRing(child(patches.get(1), "exterior"), 2601200, 1201200, 20);
        var districts = children(value(present, "Districts", "multisurface"));
        assertEquals(List.of("surface", "surface"), districts.stream().map(Element::getLocalName).toList());
        assertRing(child(districts.get(0), "exterior"), 2601300, 1201300, 20);
        assertRing(child(districts.get(1), "exterior"), 2601400, 1201400, 20);
    }

    private static void assertRing(Element ring, int x, int y, int size) {
        String west = Integer.toString(x);
        String east = Integer.toString(x + size);
        String south = Integer.toString(y);
        String north = Integer.toString(y + size);
        assertNumbers(ring, "c1", west, east, east, west, west);
        assertNumbers(ring, "c2", south, south, north, north, south);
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
