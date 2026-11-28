package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferGeometry.MultiCoordinate;
import org.w3c.dom.Element;

import java.nio.file.Path;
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
import static guru.interlis.db.ModelFixtures.headerModels;
import static guru.interlis.db.StructureMappingFixtures.members;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

final class StructureCollectionFixtures {
    static final String MODEL = "StructureCollections24";
    static final int OUTER_X = 2600040;
    private static final List<List<Double>> HEIGHTS = List.of(
            List.of(2600100.0, 1200200.0, -8.25), List.of(2600130.0, 1200240.0, 0.0));

    record StoredRow(int sequence, String label, TransferGeometry geometry) { }

    final Path input;
    private final Path source;

    StructureCollectionFixtures(Path work) throws Exception {
        source = ModelFixtures.fixture(work, "structure-geometries/" + MODEL + ".ili");
        input = ModelFixtures.fixture(work, "structure-geometries/collections24.xtf");
    }

    void schema(Target db) {
        assertSchemaWithIdentityColumns(db, MODEL, source, "--create-geom-index");
    }

    static Element survey(Path output) throws Exception {
        var data = readDataSection(output, 24);
        assertEquals(List.of(MODEL), headerModels(data, 24));
        assertEquals(1, children(data).size());
        var objects = children(basket(data, 24, MODEL + ".Data", "survey-basket"));
        assertEquals(1, objects.size());
        var survey = objects.getFirst();
        assertName(survey, 24, MODEL + ".Data.Survey");
        assertEquals("survey", id(survey, 24, "tid"));
        return survey;
    }

    static List<StoredRow> rows(Target db, String table, String ownerColumn, String geometryColumn,
                                DbMapping.Kind kind, int dimensions) throws SQLException {
        String geometry = "t." + geometryColumn;
        String projection = db.postgis() ? "ST_AsBinary(" + geometry + "), ST_SRID(" + geometry + ")" : geometry;
        String query = """
                SELECT p.t_ili_tid, b.t_ili_tid, t.t_seq, t.label, %s
                FROM %s t LEFT JOIN %s p ON p.t_id=t.%s AND p.t_basket=t.t_basket
                LEFT JOIN %s b ON b.t_id=t.t_basket
                ORDER BY t.t_seq
                """.formatted(projection, db.table(table), db.table("survey"), ownerColumn, db.table("t_ili2db_basket"));
        var values = new ArrayList<StoredRow>();
        try (var sql = db.connect(); var stmt = sql.createStatement(); var rows = stmt.executeQuery(query)) {
            while (rows.next()) {
                assertEquals("survey", rows.getString(1), table + " owner");
                assertEquals("survey-basket", rows.getString(2), table + " basket");
                int sequence = rows.getInt(3);
                assertFalse(rows.wasNull(), table + " sequence");
                byte[] bytes = rows.getBytes(5);
                TransferGeometry value = null;
                if (bytes != null) {
                    if (db.postgis()) assertEquals(2056, rows.getInt(6), table + " SRID");
                    value = GeometryBinary.decode(bytes, !db.postgis(), 2056, kind, dimensions);
                }
                values.add(new StoredRow(sequence, rows.getString(4), value));
            }
        }
        return values;
    }

    static void assertPoints(Path output, int outerX) throws Exception {
        var owner = survey(output);
        var groups = members(owner, "Groups");
        assertEquals(List.of("Repeated points", "Absent points"), labels(groups));
        for (var group : groups) assertName(group, 24, MODEL + ".Data.PointSet");
        assertEquals(points(outerX), xmlPoints(groups.getFirst()));
        assertNull(child(groups.getLast(), "Points"));
        var elevation = members(owner, "Elevation");
        assertEquals(List.of("Below datum"), labels(elevation));
        assertName(elevation.getFirst(), 24, MODEL + ".Data.HeightSet");
        assertEquals(HEIGHTS, xmlPoints(elevation.getFirst()));
    }

    static void assertPointRows(Target db, int outerX) throws SQLException {
        var groups = rows(db, "pointset", "survey_groups", "points", DbMapping.Kind.MULTIPOINT, 2);
        assertEquals(List.of(0, 1), groups.stream().map(StoredRow::sequence).toList());
        assertEquals("Repeated points", groups.getFirst().label());
        assertEquals(points(outerX), storedPoints(groups.getFirst()));
        assertEquals(new StoredRow(1, "Absent points", null), groups.getLast());
        var heights = rows(db, "heightset", "survey_elevation", "points", DbMapping.Kind.MULTIPOINT, 3);
        assertEquals(List.of(0), heights.stream().map(StoredRow::sequence).toList());
        assertEquals("Below datum", heights.getFirst().label());
        assertEquals(HEIGHTS, storedPoints(heights.getFirst()));
    }

    private static List<String> labels(List<Element> structures) {
        return structures.stream().map(item -> child(item, "Label").getTextContent()).toList();
    }

    private static List<List<Double>> points(int outerX) {
        var first = List.of(2600001.0, 1200002.0);
        return List.of(first, List.of((double) outerX, 1200040.0), first);
    }

    private static List<List<Double>> xmlPoints(Element structure) {
        return children(child(child(structure, "Points"), "multicoord")).stream()
                .map(point -> children(point).stream().map(value -> Double.valueOf(value.getTextContent())).toList()).toList();
    }

    private static List<List<Double>> storedPoints(StoredRow row) {
        return ((MultiCoordinate) row.geometry()).coordinates().stream()
                .map(point -> point.ordinates().stream().map(value -> value.exactValue().doubleValue()).toList()).toList();
    }
}
