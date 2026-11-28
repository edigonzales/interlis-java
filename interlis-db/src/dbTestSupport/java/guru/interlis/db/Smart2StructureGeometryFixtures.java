package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.transferredStructures;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class Smart2StructureGeometryFixtures {
    final String model;
    final Path input;
    private final Path work;
    private final Path source;
    private final int version;

    Smart2StructureGeometryFixtures(Path work, int version) throws Exception {
        this.work = work;
        this.version = version;
        model = "Smart2StructureGeometry" + version;
        source = ModelFixtures.fixture(work, "structure-geometries/" + model + ".ili");
        input = ModelFixtures.fixture(work, "structure-geometries/" + model + ".xtf");
    }

    void schema(Target db, boolean split) {
        var flags = new ArrayList<>(List.of("--inheritance", "smart2", "--create-geom-index"));
        if (db.postgis() && split) flags.add("--one-geom-per-table");
        if (!db.postgis() && !split) flags.add("--gpkg-multi-geom-per-table");
        assertSchemaWithIdentityColumns(db, model, source, flags.toArray(String[]::new));
    }

    Path retyped() throws Exception {
        var survey = survey(input);
        var marks = transferredStructures(survey, "Marks");
        var original = marks.getFirst();
        var replacement = (Element) marks.get(2).cloneNode(true);
        child(replacement, "Amount").setTextContent("8");
        var anchor = children(child(replacement, "Anchor")).getFirst();
        child(anchor, version == 23 ? "C1" : "c1").setTextContent("2600900");
        original.getParentNode().replaceChild(replacement, original);
        var output = work.resolve("retyped.xtf");
        TransformerFactory.newDefaultInstance().newTransformer()
                .transform(new DOMSource(survey.getOwnerDocument()), new StreamResult(output.toFile()));
        return output;
    }

    void assertDelivery(Path output, boolean retyped) throws Exception {
        var marks = transferredStructures(survey(output), "Marks");
        assertEquals(4, marks.size());
        var first = marks.getFirst();
        if (retyped) {
            assertMeasured(first, 2600900, "8");
            assertNull(child(first, "Location"));
            assertNull(child(first, "Route"));
        } else {
            assertName(first, version, model + ".Data.Tagged");
            assertPoint(children(child(first, "Anchor")).getFirst(), version, 2600200, 1200200);
            assertPoint(children(child(first, "Location")).getFirst(), version, 2600300, 1200300);
            assertRoute(first, version);
        }
        var base = marks.get(1);
        assertName(base, version, model + ".Data.Mark");
        assertPoint(children(child(base, "Anchor")).getFirst(), version, 2600000, 1200000);
        assertMeasured(marks.get(2), 2600100, "4");
        var empty = marks.getLast();
        assertName(empty, version, model + ".Data.Tagged");
        assertEquals(List.of(), children(empty));
    }

    private Element survey(Path transfer) throws Exception {
        var data = readDataSection(transfer, version);
        assertEquals(1, children(data).size());
        var rows = children(basket(data, version, model + ".Data", "work"));
        assertEquals(1, rows.size());
        var survey = rows.getFirst();
        assertName(survey, version, model + ".Data.Survey");
        assertEquals("survey", id(survey, version, "tid"));
        return survey;
    }

    private void assertMeasured(Element mark, int x, String amount) {
        assertName(mark, version, model + ".Data.Measured");
        assertPoint(children(child(mark, "Anchor")).getFirst(), version, x, 1200100);
        assertEquals(amount, child(mark, "Amount").getTextContent());
    }

    static void assertPoint(Element coord, int version, int x, int y) {
        assertEquals(x, Double.parseDouble(child(coord, version == 23 ? "C1" : "c1").getTextContent()));
        assertEquals(y, Double.parseDouble(child(coord, version == 23 ? "C2" : "c2").getTextContent()));
    }

    static void assertRoute(Element mark, int version) {
        var values = children(mark).stream().filter(field -> "Route".equals(field.getLocalName())).toList();
        assertEquals(1, values.size());
        var route = children(values.getFirst());
        assertEquals(1, route.size());
        var coordinates = children(route.getFirst());
        assertEquals(2, coordinates.size());
        assertPoint(coordinates.getFirst(), version, 2600500, 1200500);
        assertPoint(coordinates.getLast(), version, 2600550, 1200570);
    }
}
