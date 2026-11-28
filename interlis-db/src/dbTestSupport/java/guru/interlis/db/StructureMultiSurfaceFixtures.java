package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.db.StructureSurfaceFixtures.Boundary;
import guru.interlis.transfer.TransferGeometry.MultiSurface;
import guru.interlis.transfer.TransferGeometry.Surface;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.StructureCollectionFixtures.MODEL;
import static guru.interlis.db.StructureCollectionFixtures.rows;
import static guru.interlis.db.StructureCollectionFixtures.survey;
import static guru.interlis.db.StructureMappingFixtures.members;
import static guru.interlis.db.StructureSurfaceFixtures.boundaries;
import static guru.interlis.db.StructureSurfaceFixtures.sqlBoundary;
import static guru.interlis.db.StructureSurfaceFixtures.xmlBoundary;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

final class StructureMultiSurfaceFixtures {
    private record Tile(String label, List<List<Boundary>> surfaces) { }

    private static final int FAR_COMPONENT_X = 2607000;
    private static final List<Tile> GROUND = List.of(new Tile("ground", List.of(
            boundaries(2600120, 1200120, null, true), boundaries(2600160, 1200120, null, false))));

    private StructureMultiSurfaceFixtures() { }

    static Path replacement(Path work, Path input, int offset, boolean broken) throws Exception {
        String data = Files.readString(input);
        for (int x : List.of(FAR_COMPONENT_X, FAR_COMPONENT_X + 20)) {
            data = data.replace("<g:c1>" + x + "</g:c1>", "<g:c1>" + (x + offset) + "</g:c1>");
        }
        return Files.writeString(work.resolve("surface-" + offset + ".xtf"), broken ? data + "<broken/>" : data);
    }

    static void assertTransfer(Path output, int offset) throws Exception {
        var owner = survey(output);
        assertEquals(GROUND, xmlTiles(owner, "MultiFootprint", "MultiGroundTile"));
        assertEquals(elevations(offset), xmlTiles(owner, "MultiElevations", "MultiElevatedTile"));
    }

    static void assertRows(Target db, int offset) throws SQLException {
        assertTiles(db, "multigroundtile", "survey_multifootprint", 2, GROUND);
        assertTiles(db, "multielevatedtile", "survey_multielevations", 3, elevations(offset));
    }

    private static void assertTiles(Target db, String table, String owner, int dimensions, List<Tile> expected)
            throws SQLException {
        var stored = rows(db, table, owner, "face", DbMapping.Kind.MULTISURFACE, dimensions);
        assertEquals(expected.size(), stored.size(), table);
        for (int index = 0; index < stored.size(); index++) {
            var row = stored.get(index);
            assertEquals(index, row.sequence(), table + " sequence");
            var surfaces = row.geometry() == null ? List.<List<Boundary>>of()
                    : assertInstanceOf(MultiSurface.class, row.geometry()).surfaces().stream()
                            .map(StructureMultiSurfaceFixtures::sqlSurface).toList();
            assertEquals(expected.get(index), new Tile(row.label(), surfaces), table + " at " + index);
        }
    }

    private static List<Boundary> sqlSurface(Surface surface) {
        var rings = new ArrayList<Boundary>();
        rings.add(sqlBoundary(surface.shell()));
        for (var hole : surface.holes()) rings.add(sqlBoundary(hole));
        return rings;
    }

    private static List<Tile> xmlTiles(Element owner, String field, String type) {
        return members(owner, field).stream().map(value -> {
            assertName(value, 24, MODEL + ".Data." + type);
            var face = child(value, "Face");
            var surfaces = face == null ? List.<List<Boundary>>of()
                    : children(child(face, "multisurface")).stream().map(StructureMultiSurfaceFixtures::xmlSurface).toList();
            return new Tile(child(value, "Label").getTextContent(), surfaces);
        }).toList();
    }

    private static List<Boundary> xmlSurface(Element surface) {
        assertEquals("surface", surface.getLocalName());
        var rings = children(surface);
        for (int index = 0; index < rings.size(); index++) {
            assertEquals(index == 0 ? "exterior" : "interior", rings.get(index).getLocalName());
        }
        return rings.stream().map(ring -> xmlBoundary(ring, 24)).toList();
    }

    private static List<Tile> elevations(int offset) {
        return List.of(new Tile("arc", List.of(boundaries(2601000, 1201000, 60.0, true),
                        boundaries(FAR_COMPONENT_X + offset, 1201000, 120.0, false))),
                new Tile("straight", List.of(boundaries(2602000, 1202000, 100.0, false))),
                new Tile("missing", List.of()));
    }
}
