package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class Smart1StructureGeometryFixtures {
    final String model;
    final Path delivery;
    private final Path work;
    private final Path source;
    private final int version;
    private final boolean split;

    Smart1StructureGeometryFixtures(Path work, int version, boolean split) throws Exception {
        this.work = work;
        this.version = version;
        this.split = split;
        model = "Smart1StructureGeometry" + (split ? "Split" : "") + version;
        source = ModelFixtures.fixture(work, "structure-geometries/" + model + ".ili");
        delivery = ModelFixtures.fixture(work, "structure-geometries/" + model + ".xtf");
    }

    void schema(Target db) {
        var options = new ArrayList<>(List.of("--inheritance", "smart1", "--create-geom-index"));
        if (db.postgis() && split) options.add("--one-geom-per-table");
        if (!db.postgis() && !split) options.add("--gpkg-multi-geom-per-table");
        assertSchemaWithIdentityColumns(db, model, source, options.toArray(String[]::new));
    }

    Path retyped() throws Exception {
        var marks = transferredStructures(survey(delivery), "Marks");
        var measured = (Element) marks.getFirst().cloneNode(true);
        var tagged = marks.get(1);
        tagged.getParentNode().replaceChild(measured, tagged);
        var output = work.resolve("retyped.xtf");
        TransformerFactory.newDefaultInstance().newTransformer()
                .transform(new DOMSource(measured.getOwnerDocument()), new StreamResult(output.toFile()));
        return output;
    }

    void assertDelivery(Path output, boolean retyped) throws Exception {
        var marks = transferredStructures(survey(output), "Marks");
        assertEquals(3, marks.size());
        var first = marks.getFirst();
        assertName(first, version, model + ".Data.Measured");
        assertPoint(children(child(first, "Anchor")).getFirst(), 2600100, 1200100);
        assertEquals("4", child(first, "Amount").getTextContent());

        var second = marks.get(1);
        assertName(second, version, model + (retyped ? ".Data.Measured" : ".Data.Tagged"));
        assertPoint(children(child(second, "Anchor")).getFirst(), retyped ? 2600100 : 2600200,
                retyped ? 1200100 : 1200200);
        if (retyped) assertNull(child(second, "Checkpoint"));
        else assertPoint(children(child(second, "Checkpoint")).getFirst(), 2600700, 1200700);
        var routes = children(second).stream().filter(element -> element.getLocalName().equals("Route")).toList();
        assertEquals(split && !retyped ? 1 : 0, routes.size());
        if (split && !retyped) {
            var line = children(children(routes.getFirst()).getFirst());
            assertEquals(2, line.size());
            assertPoint(line.getFirst(), 2600500, 1200500);
            assertPoint(line.getLast(), 2600550, 1200570);
        }

        var last = marks.getLast();
        assertName(last, version, model + ".Data.Tagged");
        assertPoint(children(child(last, "Anchor")).getFirst(), 2600300, 1200300);
        assertNull(child(last, "Checkpoint"));
        assertNull(child(last, "Route"));
    }

    void assertSplitRows(Target db, Connection sql, boolean retyped) throws SQLException {
        String query = """
                SELECT m.t_seq, m.t_type, m.t_ili_tid, p.t_ili_tid, b.t_ili_tid,
                       c.t_basket = m.t_basket, c.acheckpoint IS NOT NULL,
                       r.t_basket = m.t_basket, r.route IS NOT NULL
                FROM %s m
                JOIN %s p ON p.t_id = m.survey_marks AND p.t_basket = m.t_basket
                JOIN %s b ON b.t_id = m.t_basket
                LEFT JOIN %s c ON c.t_id = m.t_id
                LEFT JOIN %s r ON r.t_id = m.t_id
                ORDER BY m.t_seq
                """.formatted(db.table("mark"), db.table("survey"), db.table("t_ili2db_basket"),
                db.table("mark_checkpoint"), db.table("mark_route"));
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(query)) {
            for (int position = 0; position < 3; position++) {
                boolean tagged = position == 2 || position == 1 && !retyped;
                assertTrue(rows.next(), "structure at position " + position);
                assertEquals(position, rows.getInt(1));
                assertEquals(tagged ? "tagged" : "measured", rows.getString(2));
                assertNull(rows.getString(3), "anonymous structure TID");
                assertEquals("survey", rows.getString(4), "owner TID");
                assertEquals("hierarchy-basket", rows.getString(5), "BID");
                assertEquals(tagged, rows.getBoolean(6), "Checkpoint helper basket");
                assertEquals(!tagged, rows.wasNull(), "Checkpoint helper row");
                assertEquals(position == 1 && !retyped, rows.getBoolean(7), "stored Checkpoint");
                assertEquals(tagged, rows.getBoolean(8), "Route helper basket");
                assertEquals(!tagged, rows.wasNull(), "Route helper row");
                assertEquals(position == 1 && !retyped, rows.getBoolean(9), "stored Route");
            }
            assertFalse(rows.next());
        }
    }

    private Element survey(Path output) throws Exception {
        var data = readDataSection(output, version);
        assertEquals(1, children(data).size());
        var basket = basket(data, version, model + ".Data", "hierarchy-basket");
        assertEquals(1, children(basket).size());
        var survey = children(basket).getFirst();
        assertName(survey, version, model + ".Data.Survey");
        assertEquals("survey", id(survey, version, "tid"));
        return survey;
    }

    private void assertPoint(Element point, int x, int y) {
        assertEquals(x, Double.parseDouble(child(point, version == 23 ? "C1" : "c1").getTextContent()));
        assertEquals(y, Double.parseDouble(child(point, version == 23 ? "C2" : "c2").getTextContent()));
    }
}
