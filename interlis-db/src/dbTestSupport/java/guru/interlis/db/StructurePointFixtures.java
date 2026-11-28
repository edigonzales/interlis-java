package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.transfer.TransferGeometry.Coordinate;
import org.w3c.dom.Element;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.StructureMappingFixtures.members;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StructurePointFixtures {
    record Tag(String field, int sequence, String label, List<Double> coordinates) { }

    static final List<Tag> ORIGINAL = List.of(
            new Tag("Marker", 0, "single", List.of(2600001.375, 1200002.625)),
            new Tag("Tags", 0, "first", List.of(2600003.625, 1200004.125)),
            new Tag("Tags", 1, "missing point", List.of()),
            new Tag("HeightMarker", 0, "observed height", List.of(2600101.375, 1200102.625, 0.0)),
            new Tag("HeightTags", 0, "below datum", List.of(2600103.625, 1200104.125, -7.125)),
            new Tag("HeightTags", 1, "missing height", List.of()));
    static final List<Tag> UPDATED = List.of(
            new Tag("Tags", 0, "changed", List.of(2600008.125, 1200009.375)),
            new Tag("HeightTags", 0, "height changed", List.of(2600108.125, 1200109.375, 18.375)));
    static final List<Tag> REJECTED = List.of(
            new Tag("Marker", 0, "rollback", List.of(2600012.125, 1200014.375)),
            new Tag("HeightMarker", 0, "height rollback", List.of(2600112.125, 1200114.375, -108.875)));

    private final int version;
    private final ProfileFixtures fixture;
    private final Path source;
    final String model;

    StructurePointFixtures(Path work, int version) throws IOException {
        this.version = version;
        fixture = new ProfileFixtures(work, version);
        model = "StructurePoints" + version;
        source = fixture.source(model, """
                DOMAIN LocalGrid = COORD 2480000.000 .. 2840000.000, 1070000.000 .. 1300000.000;
                DOMAIN HeightGrid = COORD 2480000.000 .. 2840000.000, 1070000.000 .. 1300000.000, -500.000 .. 9000.000;
                STRUCTURE Tag =
                  Label : TEXT*20;
                  Center : LocalGrid;
                END Tag;
                STRUCTURE HeightTag =
                  Label : TEXT*20;
                  Center : HeightGrid;
                END HeightTag;
                CLASS Item =
                  Marker : Tag;
                  Tags : LIST OF Tag;
                  HeightMarker : HeightTag;
                  HeightTags : LIST OF HeightTag;
                END Item;
                """);
    }

    void schema(Target db) {
        assertSchemaWithIdentityColumns(db, model, source, "--create-geom-index");
    }

    Path input(String name, List<Tag> tags) throws IOException {
        return fixture.data(model, name, fixture.object(model, "Item", "item",
                field("Marker", "Tag", tags) + field("Tags", "Tag", tags)
                        + field("HeightMarker", "HeightTag", tags) + field("HeightTags", "HeightTag", tags)));
    }

    private String field(String field, String structureType, List<Tag> tags) {
        String contents = tags.stream().filter(tag -> tag.field().equals(field)).map(tag -> structure(structureType, tag))
                .collect(Collectors.joining());
        return contents.isEmpty() ? "" : "<" + field + ">" + contents + "</" + field + ">";
    }

    private String structure(String structureType, Tag tag) {
        String type = version == 23 ? model + ".Data." + structureType : structureType;
        var ordinates = tag.coordinates();
        String point = ordinates.isEmpty() ? "" : "<Center>" + fixture.point(ordinates.get(0).toString(),
                ordinates.get(1).toString(), ordinates.size() == 3 ? ordinates.get(2).toString() : null) + "</Center>";
        return "<" + type + "><Label>" + tag.label() + "</Label>" + point + "</" + type + ">";
    }

    void assertTransfer(Path output, List<Tag> expected) throws Exception {
        var item = fixture.basketRows(output, "delivery-basket", 1).getFirst();
        assertEquals("item", id(item, version, "tid"));
        var values = new ArrayList<Tag>();
        for (String field : List.of("Marker", "Tags", "HeightMarker", "HeightTags")) {
            var structures = members(item, field);
            for (int index = 0; index < structures.size(); index++) {
                var structure = structures.get(index);
                String type = field.startsWith("Height") ? "HeightTag" : "Tag";
                assertEquals(version == 23 ? model + ".Data." + type : type, structure.getLocalName());
                var geometry = child(structure, "Center");
                var coordinates = geometry == null ? List.<Double>of()
                        : children(child(geometry, version == 23 ? "COORD" : "coord")).stream()
                                .map(ordinate -> Double.valueOf(ordinate.getTextContent())).toList();
                values.add(new Tag(field, index, child(structure, "Label").getTextContent(), coordinates));
            }
        }
        assertEquals(expected, values);
    }

    void assertRows(Target db, Connection sql, List<Tag> expected) throws SQLException {
        var values = new ArrayList<Tag>();
        readRows(db, sql, "tag", "Marker", "Tags", 2, values);
        readRows(db, sql, "heighttag", "HeightMarker", "HeightTags", 3, values);
        assertEquals(expected, values);
    }

    private void readRows(Target db, Connection sql, String table, String single, String list, int dimension,
                          List<Tag> values) throws SQLException {
        String singleOwner = "item_" + single.toLowerCase(Locale.ROOT);
        String listOwner = "item_" + list.toLowerCase(Locale.ROOT);
        String geometry = db.postgis() ? "ST_AsBinary(t.center), ST_SRID(t.center)" : "t.center";
        String query = """
                SELECT p.t_ili_tid, b.t_ili_tid, t.%1$s IS NOT NULL, t.%2$s IS NOT NULL, t.t_seq, t.label, %3$s
                FROM %4$s t LEFT JOIN %5$s p ON p.t_id=coalesce(t.%1$s, t.%2$s) AND p.t_basket=t.t_basket
                LEFT JOIN %6$s b ON b.t_id=t.t_basket
                ORDER BY t.%1$s IS NULL, t.t_seq
                """.formatted(singleOwner, listOwner, geometry, db.table(table), db.table("item"), db.table("t_ili2db_basket"));
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(query)) {
            while (rows.next()) {
                assertEquals("item", rows.getString(1), "structure owner");
                assertEquals("delivery-basket", rows.getString(2));
                boolean marker = rows.getBoolean(3);
                assertTrue(marker != rows.getBoolean(4), "exactly one structure owner column");
                byte[] bytes = rows.getBytes(7);
                List<Double> ordinates = List.of();
                if (bytes != null) {
                    if (db.postgis()) assertEquals(2056, rows.getInt(8));
                    var coordinate = (Coordinate) GeometryBinary.decode(bytes, !db.postgis(), 2056, DbMapping.Kind.POINT, dimension);
                    ordinates = coordinate.ordinates().stream().map(ordinate -> ordinate.exactValue().doubleValue()).toList();
                }
                int sequence = rows.getInt(5);
                assertFalse(rows.wasNull(), "structure sequence");
                values.add(new Tag(marker ? single : list, sequence, rows.getString(6), ordinates));
            }
        }
    }
}
