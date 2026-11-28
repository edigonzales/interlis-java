package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.transferredStructures;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.Smart2StructureGeometryFixtures.assertPoint;
import static guru.interlis.db.Smart2StructureGeometryFixtures.assertRoute;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class Smart2InheritedStructureFixtures {
    final String model;
    final Path input;
    private final Path source;
    private final int version;

    Smart2InheritedStructureFixtures(Path work, int version) throws Exception {
        this.version = version;
        model = "Smart2InheritedStructure" + version;
        source = ModelFixtures.fixture(work, "structure-geometries/" + model + ".ili");
        input = ModelFixtures.fixture(work, "structure-geometries/" + model + ".xtf");
    }

    void schema(Target db) {
        if (db.postgis()) {
            assertSchemaWithIdentityColumns(db, model, source, "--inheritance", "smart2", "--one-geom-per-table", "--create-fk");
        } else {
            assertSchemaWithIdentityColumns(db, model, source, "--inheritance", "smart2", "--create-fk");
        }
    }

    void assertDelivery(Path transfer) throws Exception {
        var data = readDataSection(transfer, version);
        assertEquals(1, children(data).size());
        var parents = children(basket(data, version, model + ".Data", "work"));
        assertEquals(3, parents.size());

        var photos = parent(parents, "p1", "Photos");
        assertEquals("p", child(photos, "Title").getTextContent());
        var photosMain = transferredStructures(photos, "MainMark");
        assertEquals(1, photosMain.size());
        assertTagged(photosMain.getFirst());
        var photosMarks = transferredStructures(photos, "Marks");
        assertEquals(3, photosMarks.size());
        assertTagged(photosMarks.get(0));
        assertMeasured(photosMarks.get(1));
        assertTagged(photosMarks.get(2));

        var plans = parent(parents, "p2", "Plans");
        assertEquals("q", child(plans, "Name").getTextContent());
        var plansMain = transferredStructures(plans, "MainMark");
        assertEquals(1, plansMain.size());
        assertMeasured(plansMain.getFirst());
        var plansMarks = transferredStructures(plans, "Marks");
        assertEquals(2, plansMarks.size());
        assertMeasured(plansMarks.get(0));
        assertTagged(plansMarks.get(1));

        var empty = parent(parents, "p3", "Plans");
        assertEquals("r", child(empty, "Name").getTextContent());
        assertNull(child(empty, "MainMark"));
        assertNull(child(empty, "Marks"));
    }

    private Element parent(List<Element> parents, String tid, String type) {
        var parent = parents.stream().filter(row -> tid.equals(id(row, version, "tid"))).findFirst().orElseThrow();
        assertName(parent, version, model + ".Data." + type);
        return parent;
    }

    private void assertMeasured(Element value) {
        assertName(value, version, model + ".Data.Measured");
        assertPoint(children(child(value, "Anchor")).getFirst(), version, 2600100, 1200100);
        assertEquals("4", child(value, "Amount").getTextContent());
    }

    private void assertTagged(Element value) {
        assertName(value, version, model + ".Data.Tagged");
        assertPoint(children(child(value, "Anchor")).getFirst(), version, 2600200, 1200200);
        assertPoint(children(child(value, "Location")).getFirst(), version, 2600300, 1200300);
        assertRoute(value, version);
    }
}
