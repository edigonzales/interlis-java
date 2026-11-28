package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StructureGeometryHierarchyFixtures {
    final String model;
    final Path source;
    final Path delivery;
    private final Path work;
    private final int version;
    final boolean split;

    StructureGeometryHierarchyFixtures(Path work, int version, boolean split) throws Exception {
        this.work = work;
        this.version = version;
        this.split = split;
        model = "StructureGeometryHierarchy" + (split ? "Helper" : "") + version;
        source = ModelFixtures.fixture(work, "structure-geometries/" + model + ".ili");
        delivery = ModelFixtures.fixture(work, "structure-geometries/" + model + ".xtf");
    }

    void schema(Target db) {
        if (split && db.postgis()) {
            assertSchemaWithIdentityColumns(db, model, source, "--create-geom-index", "--one-geom-per-table");
        } else {
            assertSchemaWithIdentityColumns(db, model, source, "--create-geom-index");
        }
    }

    Path retyped() throws Exception {
        var survey = survey(delivery);
        var marks = transferredStructures(survey, "Marks");
        var replacement = (Element) marks.getFirst().cloneNode(true);
        child(replacement, "Amount").setTextContent("8");
        var point = children(child(replacement, "Anchor")).getFirst();
        child(point, version == 23 ? "C1" : "c1").setTextContent("2600900");
        var tagged = marks.get(1);
        tagged.getParentNode().replaceChild(replacement, tagged);

        var output = work.resolve("retyped.xtf");
        TransformerFactory.newDefaultInstance().newTransformer()
                .transform(new DOMSource(survey.getOwnerDocument()), new StreamResult(output.toFile()));
        return output;
    }

    void assertDelivery(Path output, boolean retyped) throws Exception {
        var marks = transferredStructures(survey(output), "Marks");
        assertEquals(3, marks.size());
        var first = marks.getFirst();
        assertName(first, version, model + ".Data.Measured");
        assertEquals("4", child(first, "Amount").getTextContent());
        assertPoint(children(child(first, "Anchor")).getFirst(), 2600100, 1200100);

        var second = marks.get(1);
        assertName(second, version, model + (retyped ? ".Data.Measured" : ".Data.Tagged"));
        assertPoint(children(child(second, "Anchor")).getFirst(), retyped ? 2600900 : 2600200,
                retyped ? 1200100 : 1200200);
        var routes = children(second).stream().filter(element -> element.getLocalName().equals("Route")).toList();
        assertEquals(retyped ? 0 : 1, routes.size());
        if (retyped) {
            assertEquals("8", child(second, "Amount").getTextContent());
        } else {
            var line = children(routes.getFirst());
            assertEquals(1, line.size());
            var positions = children(line.getFirst());
            assertEquals(2, positions.size());
            assertPoint(positions.getFirst(), 2600500, 1200500);
            assertPoint(positions.getLast(), 2600550, 1200570);
        }

        if (split && !retyped) {
            var checkpoints = children(child(second, "Checkpoint"));
            assertEquals(1, checkpoints.size());
            assertPoint(checkpoints.getFirst(), 2600700, 1200700);
        }

        var last = marks.getLast();
        assertName(last, version, model + ".Data.Tagged");
        assertPoint(children(child(last, "Anchor")).getFirst(), 2600300, 1200300);
        assertNull(child(last, "Route"));
        assertNull(child(last, "Checkpoint"));
    }

    private Element survey(Path input) throws Exception {
        var data = readDataSection(input, version);
        assertEquals(1, children(data).size());
        var basket = basket(data, version, model + ".Data", "hierarchy-basket");
        assertEquals(1, children(basket).size());
        var survey = children(basket).getFirst();
        assertName(survey, version, model + ".Data.Survey");
        assertEquals("survey", id(survey, version, "tid"));
        return survey;
    }

    private void assertPoint(Element point, int x, int y) {
        assertNotNull(point);
        assertEquals(x, Double.parseDouble(child(point, version == 23 ? "C1" : "c1").getTextContent()));
        assertEquals(y, Double.parseDouble(child(point, version == 23 ? "C2" : "c2").getTextContent()));
    }

    void assertRows(Target db, Connection sql, boolean retyped) throws SQLException {
        var types = List.of("measured", retyped ? "measured" : "tagged", "tagged");
        String helperJoin = split ? "LEFT JOIN " + db.table("tagged_route")
                + " h ON h.t_id = t.t_id AND h.t_basket = t.t_basket" : "";
        String route = split ? "h.route" : "t.route";
        String hasHelper = split ? "h.t_id IS NOT NULL" : "FALSE";
        String query = """
                SELECT m.t_seq, m.t_type, m.t_ili_tid, p.t_ili_tid, b.t_ili_tid,
                       v.t_id IS NOT NULL, t.t_id IS NOT NULL, %s IS NOT NULL, %s
                FROM %s m
                LEFT JOIN %s p ON p.t_id = m.survey_marks AND p.t_basket = m.t_basket
                LEFT JOIN %s b ON b.t_id = m.t_basket
                LEFT JOIN %s v ON v.t_id = m.t_id AND v.t_basket = m.t_basket
                LEFT JOIN %s t ON t.t_id = m.t_id AND t.t_basket = m.t_basket
                %s
                ORDER BY m.t_seq
                """.formatted(route, hasHelper, db.table("mark"), db.table("survey"), db.table("t_ili2db_basket"),
                db.table("measured"), db.table("tagged"), helperJoin);
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(query)) {
            for (int position = 0; position < types.size(); position++) {
                assertTrue(rows.next(), "structure at position " + position);
                assertEquals(position, rows.getInt(1));
                assertFalse(rows.wasNull());
                assertEquals(types.get(position), rows.getString(2));
                assertNull(rows.getString(3), "anonymous structure TID");
                assertEquals("survey", rows.getString(4), "parent TID");
                assertEquals("hierarchy-basket", rows.getString(5), "BID");
                assertEquals(types.get(position).equals("measured"), rows.getBoolean(6), "Measured fragment");
                assertEquals(types.get(position).equals("tagged"), rows.getBoolean(7), "Tagged fragment");
                assertEquals(!retyped && position == 1, rows.getBoolean(8), "stored Route");
                assertEquals(split && types.get(position).equals("tagged"), rows.getBoolean(9), "Route helper row");
            }
            assertFalse(rows.next());
        }
    }
}
