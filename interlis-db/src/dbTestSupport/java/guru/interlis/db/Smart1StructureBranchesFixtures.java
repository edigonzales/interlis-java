package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.catalogKeys;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.text;
import static guru.interlis.db.DbTestSupport.transferredStructures;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class Smart1StructureBranchesFixtures {
    final String model;
    final Path source;
    final Path delivery;
    private final int version;

    Smart1StructureBranchesFixtures(Path work, int version) throws Exception {
        this.version = version;
        model = "Smart1StructureBranches" + version;
        source = ModelFixtures.fixture(work, "structure-geometries/" + model + ".ili");
        delivery = ModelFixtures.fixture(work, "structure-geometries/" + model + ".xtf");
    }

    void schema(Target db) {
        assertSchemaWithIdentityColumns(db, model, source, "--inheritance", "smart1", "--create-geom-index");
    }

    void assertMappings(Target db, Connection sql) throws SQLException {
        assertEquals(Set.of("note:survey_items:survey", "spotted:survey_items:survey"),
                catalogKeys(sql, "SELECT colowner || ':' || sqlname || ':' || target FROM " + db.table("t_ili2db_attrname")
                        + " WHERE iliname = '" + model + ".Data.Survey.Items'"));
    }

    void assertRows(Target db, Connection sql) throws SQLException {
        String query = """
                SELECT elements.branch, elements.t_seq, elements.caption, s.t_ili_tid, b.t_ili_tid
                FROM (
                    SELECT 'note' AS branch, t_seq, caption, survey_items, t_basket FROM %s
                    UNION ALL
                    SELECT 'spotted', t_seq, caption, survey_items, t_basket FROM %s
                ) elements
                LEFT JOIN %s s ON elements.survey_items = s.t_id AND elements.t_basket = s.t_basket
                LEFT JOIN %s b ON elements.t_basket = b.t_id
                ORDER BY elements.t_seq
                """.formatted(db.table("note"), db.table("spotted"), db.table("survey"), db.table("t_ili2db_basket"));
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(query)) {
            var stored = new ArrayList<List<String>>();
            while (rows.next()) {
                assertEquals("survey", rows.getString(4), "owning TID at position " + rows.getString(2));
                assertEquals("branches-basket", rows.getString(5), "BID at position " + rows.getString(2));
                stored.add(List.of(rows.getString(1), rows.getString(2), rows.getString(3)));
            }
            assertEquals(List.of(
                    List.of("note", "0", "first"),
                    List.of("spotted", "1", "middle"),
                    List.of("note", "2", "last")), stored);
        }
    }

    void assertDelivery(Path path) throws Exception {
        var data = readDataSection(path, version);
        assertEquals(1, children(data).size());
        var survey = children(basket(data, version, model + ".Data", "branches-basket")).getFirst();
        assertName(survey, version, model + ".Data.Survey");
        assertEquals("survey", id(survey, version, "tid"));
        var items = transferredStructures(survey, "Items");
        assertEquals(List.of("first", "middle", "last"), items.stream().map(item -> text(item, "Caption")).toList());
        assertNote(items.getFirst(), "N1", 2600100, 1200200);
        var spotted = items.get(1);
        assertName(spotted, version, model + ".Data.Spotted");
        assertPoint(spotted, "Center", 2600300, 1200400);
        assertPoint(spotted, "Pin", 2600700, 1200800);
        assertNote(items.getLast(), "N2", 2600500, 1200600);
    }

    private void assertNote(Element item, String code, int x, int y) {
        assertName(item, version, model + ".Data.Note");
        assertEquals(code, text(item, "Code"));
        assertPoint(item, "Center", x, y);
        assertNull(child(item, "Pin"));
    }

    private void assertPoint(Element item, String field, int x, int y) {
        var coordinate = children(child(item, field)).getFirst();
        assertEquals(x, Double.parseDouble(text(coordinate, version == 23 ? "C1" : "c1")), field + " x");
        assertEquals(y, Double.parseDouble(text(coordinate, version == 23 ? "C2" : "c2")), field + " y");
    }
}
