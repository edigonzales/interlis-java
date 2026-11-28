package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.transfer.TransferGeometry.Arc;
import guru.interlis.transfer.TransferGeometry.Coordinate;
import guru.interlis.transfer.TransferGeometry.Polyline;
import org.w3c.dom.Element;

import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.StructureMappingFixtures.members;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StructureLineFixtures {
    private record Line(List<List<Double>> positions, List<Double> support) { }

    private static final Line STRAIGHT = new Line(List.of(List.of(2600000.0, 1200000.0), List.of(2600010.0, 1200010.0)), List.of());
    private static final Line ELEVATION = new Line(List.of(List.of(2600300.0, 1200300.0, 5.25),
            List.of(2600320.0, 1200300.0, -9.375), List.of(2600330.0, 1200320.0, 3.25)), List.of(2600310.0, 1200304.0));

    private final Path work;
    private final int version;
    final String model;
    final Path source;
    final Path delivery;

    StructureLineFixtures(Path work, int version) throws Exception {
        this.work = work;
        this.version = version;
        model = "StructureLine" + version;
        source = ModelFixtures.fixture(work, "structure-geometries/" + model + ".ili");
        delivery = ModelFixtures.fixture(work, "structure-geometries/line" + version + ".xtf");
    }

    void schema(Target db) {
        assertSchemaWithIdentityColumns(db, model, source, "--create-geom-index");
    }

    Path update(String name, int shift) throws Exception {
        var route = route(delivery);
        var traces = child(route, "Traces");
        var entries = children(traces);
        traces.insertBefore(entries.getLast(), entries.getFirst());
        var curve = child(entries.get(1), "Shape");
        for (String axis : version == 23 ? List.of("C1", "A1") : List.of("c1", "a1")) {
            var coordinates = curve.getElementsByTagNameNS("*", axis);
            for (int i = 0; i < coordinates.getLength(); i++) {
                var value = coordinates.item(i);
                value.setTextContent(Integer.toString(Integer.parseInt(value.getTextContent()) + shift));
            }
        }
        var output = work.resolve(name + ".xtf");
        TransformerFactory.newDefaultInstance().newTransformer()
                .transform(new DOMSource(route.getOwnerDocument()), new StreamResult(output.toFile()));
        return output;
    }

    void assertDelivery(Path output, int curveShift) throws Exception {
        var route = route(output);
        var traces = members(route, "Traces");
        assertEquals(labels(curveShift), traces.stream().map(trace -> child(trace, "Label").getTextContent()).toList());
        for (var trace : traces) {
            assertName(trace, version, model + ".Data.Trace");
            var label = child(trace, "Label").getTextContent();
            var expected = expected(label, curveShift);
            var shape = child(trace, "Shape");
            if (expected == null) {
                assertNull(shape);
            } else {
                assertXmlLine(shape, expected, 2);
            }
        }
        var elevation = members(route, "Elevation");
        assertEquals(1, elevation.size());
        assertName(elevation.getFirst(), version, model + ".Data.TrackElevation");
        assertXmlLine(child(elevation.getFirst(), "Shape"), ELEVATION, 3);
    }

    private Element route(Path input) throws Exception {
        var data = readDataSection(input, version);
        assertEquals(1, children(data).size());
        var basket = basket(data, version, model + ".Data", "delivery-basket");
        assertEquals(1, children(basket).size());
        var route = children(basket).getFirst();
        assertName(route, version, model + ".Data.Route");
        assertEquals("route", id(route, version, "tid"));
        return route;
    }

    private void assertXmlLine(Element field, Line expected, int dimensions) {
        assertNotNull(field);
        assertEquals(1, children(field).size());
        var segments = children(children(field).getFirst());
        assertEquals(expected.positions(), segments.stream().map(segment -> xmlPosition(segment, "c", dimensions)).toList());
        var arcs = segments.stream().filter(segment -> (version == 23 ? "ARC" : "arc").equals(segment.getLocalName())).toList();
        assertEquals(expected.support().isEmpty() ? 0 : 1, arcs.size());
        if (!arcs.isEmpty()) {
            assertEquals(segments.get(1), arcs.getFirst());
            assertEquals(expected.support(), xmlPosition(arcs.getFirst(), "a", 2));
        }
    }

    private List<Double> xmlPosition(Element element, String prefix, int dimensions) {
        if (version == 23) prefix = prefix.equals("c") ? "C" : "A";
        var position = new ArrayList<Double>();
        for (int axis = 1; axis <= dimensions; axis++) {
            position.add(Double.valueOf(child(element, prefix + axis).getTextContent()));
        }
        return position;
    }

    void assertRows(Target db, Connection sql, int curveShift) throws SQLException {
        String traces = rowQuery(db, "trace", "route_traces", "t.label");
        try (var stmt = sql.createStatement(); var rows = stmt.executeQuery(traces)) {
            var labels = labels(curveShift);
            for (int sequence = 0; sequence < labels.size(); sequence++) {
                assertTrue(rows.next());
                assertRowIdentity(rows, sequence);
                var label = labels.get(sequence);
                assertEquals(label, rows.getString(4));
                assertStoredLine(db, rows.getBytes(5), db.postgis() ? rows.getInt(6) : 2056, expected(label, curveShift), 2);
            }
            assertFalse(rows.next());
        }
        String elevation = rowQuery(db, "trackelevation", "route_elevation", "NULL");
        try (var stmt = sql.createStatement(); var rows = stmt.executeQuery(elevation)) {
            assertTrue(rows.next());
            assertRowIdentity(rows, 0);
            assertStoredLine(db, rows.getBytes(5), db.postgis() ? rows.getInt(6) : 2056, ELEVATION, 3);
            assertFalse(rows.next());
        }
    }

    private static String rowQuery(Target db, String table, String owner, String label) {
        String geometry = db.postgis() ? "ST_AsBinary(t.shape), ST_SRID(t.shape)" : "t.shape";
        return """
                SELECT p.t_ili_tid, b.t_ili_tid, t.t_seq, %s, %s
                FROM %s t LEFT JOIN %s p ON p.t_id=t.%s AND p.t_basket=t.t_basket
                LEFT JOIN %s b ON b.t_id=t.t_basket
                ORDER BY t.t_seq
                """.formatted(label, geometry, db.table(table), db.table("route"), owner, db.table("t_ili2db_basket"));
    }

    private static void assertRowIdentity(ResultSet rows, int sequence) throws SQLException {
        assertEquals("route", rows.getString(1), "structure owner");
        assertEquals("delivery-basket", rows.getString(2));
        assertEquals(sequence, rows.getInt(3), "structure position");
        assertFalse(rows.wasNull());
    }

    private static void assertStoredLine(Target db, byte[] bytes, int srid, Line expected, int dimensions) {
        if (expected == null) {
            assertNull(bytes);
            return;
        }
        assertNotNull(bytes);
        assertEquals(2056, srid);
        var line = (Polyline) GeometryBinary.decode(bytes, !db.postgis(), 2056, DbMapping.Kind.POLYLINE, dimensions);
        assertEquals(1, line.parts().size());
        var part = line.parts().getFirst();
        List<List<Double>> positions = new ArrayList<>();
        positions.add(ordinates(part.start()));
        for (var segment : part.segments()) positions.add(ordinates(segment.end()));
        assertEquals(expected.positions(), positions);
        var arcs = part.segments().stream().filter(Arc.class::isInstance).map(Arc.class::cast).toList();
        assertEquals(expected.support().isEmpty() ? 0 : 1, arcs.size());
        if (!arcs.isEmpty()) {
            assertEquals(part.segments().getFirst(), arcs.getFirst());
            assertEquals(expected.support(), ordinates(arcs.getFirst().support()));
        }
    }

    private static List<Double> ordinates(Coordinate coordinate) {
        return coordinate.ordinates().stream().map(value -> value.exactValue().doubleValue()).toList();
    }

    private static List<String> labels(int curveShift) {
        return curveShift == 0 ? List.of("straight", "curve", "absent") : List.of("absent", "straight", "curve");
    }

    private static Line expected(String label, int curveShift) {
        return switch (label) {
            case "straight" -> STRAIGHT;
            case "curve" -> new Line(List.of(List.of(2600100.0 + curveShift, 1200100.0),
                    List.of(2600140.0 + curveShift, 1200100.0), List.of(2600150.0 + curveShift, 1200120.0)),
                    List.of(2600120.0 + curveShift, 1200110.0));
            case "absent" -> null;
            default -> throw new IllegalArgumentException(label);
        };
    }
}
