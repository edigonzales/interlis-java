package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.headerModels;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ScalarCollectionFixtures {
    static final String MODEL = "ScalarCollections24";
    static final List<String> FIELDS = List.of("Labels", "Remarks", "Flags", "Scores", "Grades");
    private static final String DIRECTORY = "scalar-collections/";
    private static final Map<String, List<String>> ORIGINAL = Map.of(
            "Labels", List.of("first", "é & \"text\"", "last", "last"),
            "Remarks", List.of("first\nsecond", "single line"),
            "Flags", List.of("true", "false", "true"),
            "Scores", List.of("-5", "4", "0"),
            "Grades", List.of("Family.High", "Low", "Family.High"));
    private static final Map<String, List<String>> UPDATED = Map.of(
            "Labels", List.of("last", "first"),
            "Remarks", List.of(),
            "Flags", List.of(),
            "Scores", List.of("4", "-5"),
            "Grades", List.of("Family.Higher"));

    final Path source;
    final Path input;
    final Path update;

    ScalarCollectionFixtures(Path work) throws Exception {
        source = ModelFixtures.fixture(work, DIRECTORY + MODEL + ".ili");
        input = ModelFixtures.fixture(work, DIRECTORY + "scalar-collections.xtf");
        update = ModelFixtures.fixture(work, DIRECTORY + "scalar-collections-update.xtf");
    }

    void schema(Target db) {
        assertSchemaWithIdentityColumns(db, MODEL, source, "--create-fk");
    }

    Path copyDelivery(Path destination, String prefix) throws Exception {
        return Files.writeString(destination, Files.readString(input).replace("fixture-", prefix + "-"));
    }

    void assertDelivery(Path path, String prefix, boolean updated) throws Exception {
        var objects = assets(path, prefix);
        var expectedTids = updated ? List.of(prefix + "-data", prefix + "-empty")
                : List.of(prefix + "-data", prefix + "-empty", prefix + "-removed");
        assertEquals(expectedTids, objects.keySet().stream().sorted().toList());
        var asset = objects.get(prefix + "-data");
        assertEquals(List.of(updated ? "changed" : "original"), items(asset, "Title"));
        for (String field : FIELDS) {
            var expected = (updated ? UPDATED : ORIGINAL).get(field);
            var actual = items(asset, field);
            if (field.equals("Flags") || field.equals("Grades")) {
                assertEquals(expected.stream().sorted().toList(), actual.stream().sorted().toList(), field);
            } else {
                assertEquals(expected, actual, field);
            }
        }
        assertTrue(children(objects.get(prefix + "-empty")).isEmpty());
        if (!updated) assertEquals(List.of("removed"), items(objects.get(prefix + "-removed"), "Labels"));
    }

    void assertStoredCollections(Target db, Connection sql, String prefix, boolean updated) throws Exception {
        for (String field : FIELDS) {
            var expected = updated ? UPDATED : ORIGINAL;
            assertStoredCollection(db, sql, field, prefix + "-data", expected.get(field));
            assertStoredCollection(db, sql, field, prefix + "-empty", List.of());
            assertStoredCollection(db, sql, field, prefix + "-removed",
                    !updated && field.equals("Labels") ? List.of("removed") : List.of());
        }
    }

    private static void assertStoredCollection(Target db, Connection sql, String field, String tid, List<String> expected)
            throws Exception {
        String column = field.toLowerCase(Locale.ROOT);
        String table = "asset_" + column;
        String query = """
                SELECT h.t_seq, h.%s, h.t_basket = p.t_basket
                FROM %s h JOIN %s p ON h.%s = p.t_id
                WHERE p.t_ili_tid = '%s' ORDER BY h.t_seq
                """.formatted(column, db.table(table), db.table("asset"), table, tid);
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(query)) {
            for (int i = 0; i < expected.size(); i++) {
                assertTrue(rows.next(), field + " at position " + i + " of " + tid);
                assertEquals(i, rows.getLong(1), field + " position");
                assertFalse(rows.wasNull(), field + " position is SQL NULL");
                assertEquals(expected.get(i), field.equals("Flags") ? Boolean.toString(rows.getBoolean(2)) : rows.getString(2), field);
                assertFalse(rows.wasNull(), field + " value is SQL NULL");
                assertTrue(rows.getBoolean(3), field + " basket");
            }
            assertFalse(rows.next(), field + " has extra rows for " + tid);
        }
    }

    static Map<String, Element> assets(Path path, String prefix) throws Exception {
        var data = readDataSection(path, 24);
        assertEquals(List.of(MODEL), headerModels(data, 24));
        assertEquals(1, children(data).size());
        var basket = basket(data, 24, MODEL + ".Data", prefix + "-basket");
        return children(basket).stream().peek(asset -> assertName(asset, 24, MODEL + ".Data.Asset"))
                .collect(Collectors.toMap(asset -> id(asset, 24, "tid"), asset -> asset));
    }

    static List<String> items(Element asset, String field) {
        return children(asset).stream().filter(item -> field.equals(item.getLocalName()))
                .map(Element::getTextContent).toList();
    }
}
