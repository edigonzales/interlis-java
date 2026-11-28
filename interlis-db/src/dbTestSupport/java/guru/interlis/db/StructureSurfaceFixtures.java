package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.transfer.TransferGeometry.Arc;
import guru.interlis.transfer.TransferGeometry.Coordinate;
import guru.interlis.transfer.TransferGeometry.Ring;
import guru.interlis.transfer.TransferGeometry.Surface;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.StructureMappingFixtures.members;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StructureSurfaceFixtures {
    record Boundary(List<List<Double>> ends, List<List<Double>> arcSupports) { }
    private record Tile(String label, List<Boundary> boundaries) { }

    private static final int SRID = 2056;
    private static final List<Tile> GROUND = List.of(new Tile("ground", boundaries(2600120, 1200120, null, true)));

    private final Path work;
    private final int version;
    private final Path source;
    final String model;
    final Path input;

    StructureSurfaceFixtures(Path work, int version) throws Exception {
        this.work = work;
        this.version = version;
        model = "StructureSurface" + version;
        source = ModelFixtures.fixture(work, "structure-geometries/" + model + ".ili");
        input = ModelFixtures.fixture(work, "structure-geometries/surface" + version + ".xtf");
    }

    void schema(Target db) {
        assertSchemaWithIdentityColumns(db, model, source, "--create-geom-index");
    }

    Path replacement(int offset, boolean broken) throws Exception {
        var text = Files.readString(input).replace("26010", Integer.toString(26010 + offset / 100));
        return Files.writeString(work.resolve("surface-" + offset + ".xtf"), broken ? text + "<broken/>" : text);
    }

    void assertTransfer(Path output, int offset) throws Exception {
        var data = readDataSection(output, version);
        assertEquals(1, children(data).size());
        var basket = ModelFixtures.basket(data, version, model + ".Data", "surface-b");
        assertEquals(1, children(basket).size());
        var owner = children(basket).getFirst();
        assertName(owner, version, model + ".Data.Survey");
        assertEquals("surface-owner", id(owner, version, "tid"));
        assertEquals(GROUND, xmlTiles(owner, "Footprint", "GroundTile"));
        assertEquals(elevations(offset), xmlTiles(owner, "Elevations", "ElevatedTile"));
    }

    void assertRows(Target db, int offset) throws SQLException {
        assertTiles(db, "groundtile", "survey_footprint", 2, GROUND);
        assertTiles(db, "elevatedtile", "survey_elevations", 3, elevations(offset));
    }

    private void assertTiles(Target db, String table, String owner, int dimensions, List<Tile> expected) throws SQLException {
        String geometry = db.postgis() ? "ST_AsBinary(t.face), ST_SRID(t.face)" : "t.face";
        String query = """
                SELECT p.t_ili_tid, b.t_ili_tid, t.t_seq, t.label, %s
                FROM %s t
                LEFT JOIN %s p ON p.t_id=t.%s AND p.t_basket=t.t_basket
                LEFT JOIN %s b ON b.t_id=t.t_basket
                ORDER BY t.t_seq
                """.formatted(geometry, db.table(table), db.table("survey"), owner, db.table("t_ili2db_basket"));
        try (var sql = db.connect(); var statement = sql.createStatement(); var rows = statement.executeQuery(query)) {
            for (int index = 0; index < expected.size(); index++) {
                assertTrue(rows.next(), table + " at " + index);
                assertEquals("surface-owner", rows.getString(1), "structure owner");
                assertEquals("surface-b", rows.getString(2));
                assertEquals(index, rows.getInt(3), "T_Seq");
                assertFalse(rows.wasNull(), "structure sequence");
                var bytes = rows.getBytes(5);
                List<Boundary> boundaries = List.of();
                if (bytes != null) {
                    if (db.postgis()) assertEquals(SRID, rows.getInt(6));
                    var surface = (Surface) GeometryBinary.decode(bytes, !db.postgis(), SRID, DbMapping.Kind.SURFACE, dimensions);
                    var rings = new ArrayList<Boundary>();
                    rings.add(sqlBoundary(surface.shell()));
                    for (var hole : surface.holes()) rings.add(sqlBoundary(hole));
                    boundaries = rings;
                }
                assertEquals(expected.get(index), new Tile(rows.getString(4), boundaries), table + " at " + index);
            }
            assertFalse(rows.next(), "unexpected row in " + table);
        }
    }

    private List<Tile> xmlTiles(Element owner, String field, String type) {
        return members(owner, field).stream().map(value -> {
            assertName(value, version, model + ".Data." + type);
            var face = child(value, "Face");
            List<Boundary> boundaries = List.of();
            if (face != null) {
                var surface = child(face, name("surface", version));
                var rings = children(surface);
                for (int i = 0; i < rings.size(); i++) {
                    assertEquals(version == 23 ? "BOUNDARY" : i == 0 ? "exterior" : "interior", rings.get(i).getLocalName());
                }
                boundaries = rings.stream().map(ring -> xmlBoundary(ring, version)).toList();
            }
            return new Tile(child(value, "Label").getTextContent(), boundaries);
        }).toList();
    }

    static Boundary xmlBoundary(Element ring, int version) {
        var positions = new ArrayList<List<Double>>();
        var supports = new ArrayList<List<Double>>();
        var line = child(ring, name("polyline", version));
        assertEquals(List.of(line), children(ring));
        for (var component : children(line)) {
            var z = child(component, name("c3", version));
            positions.add(position(axis(component, "c1", version), axis(component, "c2", version),
                    z == null ? null : Double.valueOf(z.getTextContent())));
            if (name("arc", version).equals(component.getLocalName())) {
                supports.add(position(axis(component, "a1", version), axis(component, "a2", version), null));
            } else {
                assertEquals(name("coord", version), component.getLocalName());
            }
        }
        return new Boundary(positions, supports);
    }

    static Boundary sqlBoundary(Ring ring) {
        assertEquals(1, ring.lines().size());
        var parts = ring.lines().getFirst().parts();
        assertEquals(1, parts.size());
        var part = parts.getFirst();
        var positions = new ArrayList<List<Double>>();
        var supports = new ArrayList<List<Double>>();
        positions.add(sqlPosition(part.start()));
        for (var segment : part.segments()) {
            positions.add(sqlPosition(segment.end()));
            if (segment instanceof Arc arc) supports.add(sqlPosition(arc.support()));
        }
        return new Boundary(positions, supports);
    }

    private static List<Double> sqlPosition(Coordinate coordinate) {
        return coordinate.ordinates().stream().map(ordinate -> ordinate.exactValue().doubleValue()).toList();
    }

    private static double axis(Element component, String localName, int version) {
        return Double.parseDouble(child(component, name(localName, version)).getTextContent());
    }

    private static String name(String localName, int version) {
        return version == 23 ? localName.toUpperCase(Locale.ROOT) : localName;
    }

    private static List<Tile> elevations(int offset) {
        return List.of(new Tile("arc", boundaries(2601000 + offset, 1201000, 60.0, true)),
                new Tile("straight", boundaries(2602000, 1202000, 100.0, false)),
                new Tile("missing", List.of()));
    }

    static List<Boundary> boundaries(int x, int y, Double z, boolean curved) {
        List<Double> start = position(x, y, z);
        var shell = new Boundary(List.of(start, position(x + 20, y, height(z, 10)),
                position(x + 20, y + 20, height(z, 20)), position(x, y + 20, height(z, 30)), start),
                curved ? List.of(position(x + 10, y - 5, null)) : List.of());
        if (!curved) return List.of(shell);
        var corner = position(x + 4, y + 4, height(z, 4));
        var hole = new Boundary(List.of(corner, position(x + 4, y + 10, height(z, 5)),
                position(x + 10, y + 10, height(z, 6)), position(x + 10, y + 4, height(z, 5)), corner), List.of());
        return List.of(shell, hole);
    }

    private static Double height(Double base, int offset) {
        return base == null ? null : Double.valueOf(base + offset);
    }

    private static List<Double> position(double x, double y, Double z) {
        return z == null ? List.of(x, y) : List.of(x, y, z);
    }
}
