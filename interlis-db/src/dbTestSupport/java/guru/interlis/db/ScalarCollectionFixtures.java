package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Base64;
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
import static java.util.Map.entry;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ScalarCollectionFixtures {
    static final String MODEL = "ScalarCollections24";
    static final List<String> FIELDS = List.of("Labels", "Remarks", "Flags", "Scores", "Grades",
            "WideNumbers", "FixedNumbers", "CalendarDates", "TicketCodes", "ClockValues", "StampValues",
            "Classes", "Structures", "Properties",
            "Uuids", "NumberKeys", "TextKeys",
            "HorizontalValues", "VerticalValues",
            "Binaries",
            "GradeNodes");
    private static final String DIRECTORY = "scalar-collections/";
    private static final Map<String, List<String>> ORIGINAL = Map.ofEntries(
            entry("Labels", List.of("first", "é & \"text\"", "last", "last")),
            entry("Remarks", List.of("first\nsecond", "single line")),
            entry("Flags", List.of("true", "false", "true")),
            entry("Scores", List.of("-5", "4", "0")),
            entry("Grades", List.of("Family.High", "Low", "Family.High")),
            entry("WideNumbers", List.of("9007199254740993", "-9007199254740995", "9007199254740993")),
            entry("FixedNumbers", List.of("-12.125", "2.250", "-12.125")),
            entry("CalendarDates", List.of("2024-02-29", "2000-01-01", "2023-12-31")),
            entry("TicketCodes", List.of("0042", "0012", "0012")),
            entry("ClockValues", List.of("23:59:59.999", "00:00:00.001", "12:34:56.120")),
            entry("StampValues", List.of("2024-02-29T23:59:59.123", "2000-01-01T00:00:00.001", "2024-02-29T23:59:59.123")),
            entry("Classes", List.of(MODEL + ".Data.Target", MODEL + ".Data.Asset")),
            entry("Structures", List.of(MODEL + ".Data.Digits", MODEL + ".Data.Digits")),
            entry("Properties", List.of(MODEL + ".Data.Asset.Title", MODEL + ".Data.Digits.Numeral")),
            entry("Uuids", List.of("550e8400-e29b-41d4-a716-446655440000", "550e8400-e29b-41d4-a716-446655440001")),
            entry("NumberKeys", List.of("0012", "0099", "0012")),
            entry("TextKeys", List.of("code:0012", "a-b")),
            entry("HorizontalValues", List.of("Left", "Right", "Center")),
            entry("VerticalValues", List.of("Cap", "Bottom", "Cap")),
            entry("Binaries", List.of("AAEC/w==", "YQ==")),
            entry("GradeNodes", List.of("Family", "Family.High", "Low")));
    private static final Map<String, List<String>> UPDATED = Map.ofEntries(
            entry("Labels", List.of("last", "first")),
            entry("Remarks", List.of()),
            entry("Flags", List.of()),
            entry("Scores", List.of("4", "-5")),
            entry("Grades", List.of("Family.Higher")),
            entry("WideNumbers", List.of("-9007199254740995", "9007199254740997")),
            entry("FixedNumbers", List.of("0.125")),
            entry("CalendarDates", List.of("2023-12-31", "2024-02-29")),
            entry("TicketCodes", List.of("0008")),
            entry("ClockValues", List.of("12:34:56.120", "23:59:59.999")),
            entry("StampValues", List.of("2000-02-29T12:30:15.125")),
            entry("Classes", List.of(MODEL + ".Data.Asset")),
            entry("Structures", List.of()),
            entry("Properties", List.of(MODEL + ".Data.Digits.Numeral")),
            entry("Uuids", List.of("550e8400-e29b-41d4-a716-446655440001")),
            entry("NumberKeys", List.of("0099")),
            entry("TextKeys", List.of("a-b")),
            entry("HorizontalValues", List.of("Center", "Left")),
            entry("VerticalValues", List.of("Half")),
            entry("Binaries", List.of("Yg==")),
            entry("GradeNodes", List.of("Family.High", "Family")));
    private static final Map<String, String> ADDITIONAL_SINGLE_VALUES = Map.of(
            "SingleClass", MODEL + ".Data.Target",
            "SingleStructure", MODEL + ".Data.Digits",
            "SingleProperty", MODEL + ".Data.Asset.Title",
            "SingleUuid", "550e8400-e29b-41d4-a716-446655440000",
            "SingleNumberKey", "0012",
            "SingleTextKey", "code:0012",
            "SingleHorizontal", "Right",
            "SingleVertical", "Top",
            "SingleBinary", "AAEC/w==",
            "SingleGradeNode", "Family");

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

    Element assertDelivery(Path path, String prefix, boolean updated) throws Exception {
        var objects = objects(path, prefix);
        var expectedTids = updated ? List.of(prefix + "-b", prefix + "-data", prefix + "-empty")
                : List.of(prefix + "-a", prefix + "-b", prefix + "-c", prefix + "-data", prefix + "-empty", prefix + "-removed");
        assertEquals(expectedTids, objects.keySet().stream().sorted().toList());
        var asset = objects.get(prefix + "-data");
        assertName(asset, 24, MODEL + ".Data.Asset");
        assertEquals(List.of(updated ? "changed" : "original"), items(asset, "Title"));
        for (String field : FIELDS) {
            var expected = (updated ? UPDATED : ORIGINAL).get(field);
            var actual = items(asset, field);
            switch (field) {
                case "FixedNumbers" -> assertEquals(decimals(expected).stream().sorted().toList(),
                        decimals(actual).stream().sorted().toList(), field);
                case "Flags", "Grades", "TicketCodes", "StampValues", "NumberKeys", "VerticalValues" ->
                        assertEquals(expected.stream().sorted().toList(), actual.stream().sorted().toList(), field);
                default -> assertEquals(expected, actual, field);
            }
        }
        assertXmlValues(asset, "XmlValues", updated ? List.of("changed") : List.of("ascii", "ascii", "other"));
        assertXmlValues(asset, "SingleXml", updated ? List.of() : List.of("ascii"));
        ADDITIONAL_SINGLE_VALUES.forEach((field, value) ->
                assertEquals(updated ? List.of() : List.of(value), items(asset, field), field));
        assertEquals(referenceTids(prefix, "Links", updated), references(asset, "Links"));
        assertEquals(referenceTids(prefix, "Related", updated).stream().sorted().toList(),
                references(asset, "Related").stream().sorted().toList());
        assertName(objects.get(prefix + "-empty"), 24, MODEL + ".Data.Asset");
        assertTrue(children(objects.get(prefix + "-empty")).isEmpty());
        assertTarget(objects.get(prefix + "-b"), "Bravo");
        if (!updated) {
            assertName(objects.get(prefix + "-removed"), 24, MODEL + ".Data.Asset");
            assertEquals(List.of("removed"), items(objects.get(prefix + "-removed"), "Labels"));
            assertTarget(objects.get(prefix + "-a"), "Alpha");
            assertTarget(objects.get(prefix + "-c"), "Charlie");
        }
        return asset;
    }

    static void assertXmlValues(Element object, String field, List<String> expected) throws Exception {
        var contents = new ArrayList<String>();
        for (var value : children(object)) {
            if (!field.equals(value.getLocalName())) continue;
            var embedded = children(value);
            var fragment = embedded.isEmpty() ? ScalarFixtures.parseFragment(value.getTextContent()) : embedded.getFirst();
            String content = fragment.getTextContent();
            ScalarFixtures.assertFragment(fragment, content);
            contents.add(content);
        }
        assertEquals(expected, contents.stream().sorted().toList(), field);
    }

    private static void assertTarget(Element target, String name) {
        assertName(target, 24, MODEL + ".Data.Target");
        assertEquals(List.of(name), items(target, "Name"));
    }

    void assertStoredCollections(Target db, Connection sql, String prefix, boolean updated) throws Exception {
        for (String field : FIELDS) {
            var expected = updated ? UPDATED : ORIGINAL;
            assertStoredCollection(db, sql, field, prefix + "-data", expected.get(field));
            assertStoredCollection(db, sql, field, prefix + "-empty", List.of());
            assertStoredCollection(db, sql, field, prefix + "-removed",
                    !updated && field.equals("Labels") ? List.of("removed") : List.of());
        }
        try (var statement = sql.prepareStatement("SELECT h.xmlvalues FROM " + db.table("asset_xmlvalues")
                + " h JOIN " + db.table("asset") + " p ON p.t_id=h.asset_xmlvalues WHERE p.t_ili_tid=?")) {
            statement.setString(1, prefix + "-data");
            try (var rows = statement.executeQuery()) {
                var contents = new ArrayList<String>();
                while (rows.next()) {
                    var fragment = ScalarFixtures.parseFragment(rows.getString(1));
                    String content = fragment.getTextContent();
                    ScalarFixtures.assertFragment(fragment, content);
                    contents.add(content);
                }
                assertEquals(updated ? List.of("changed") : List.of("ascii", "ascii", "other"),
                        contents.stream().sorted().toList(), "stored BLACKBOX XML");
            }
        }
        for (String field : List.of("Links", "Related")) {
            assertStoredReferences(db, sql, field, prefix + "-data", referenceTids(prefix, field, updated));
            assertStoredReferences(db, sql, field, prefix + "-empty", List.of());
            assertStoredReferences(db, sql, field, prefix + "-removed", List.of());
        }
    }

    private static List<String> referenceTids(String prefix, String field, boolean updated) {
        List<String> ids;
        if (field.equals("Links")) {
            ids = updated ? List.of("b") : List.of("b", "a", "b");
        } else {
            ids = updated ? List.of() : List.of("c", "b", "c");
        }
        return ids.stream().map(id -> prefix + "-" + id).toList();
    }

    private static void assertStoredReferences(Target db, Connection sql, String field, String tid, List<String> expected)
            throws Exception {
        String column = field.toLowerCase(Locale.ROOT);
        String table = "asset_" + column;
        String query = """
                SELECT h.t_seq, t.t_ili_tid, h.t_basket = p.t_basket, h.t_basket = t.t_basket
                FROM %s h JOIN %s p ON h.%s = p.t_id
                LEFT JOIN %s t ON t.t_id = h.%s
                WHERE p.t_ili_tid = ? ORDER BY h.t_seq
                """.formatted(db.table(table), db.table("asset"), table, db.table("target"), column);
        var actual = new ArrayList<String>();
        try (var statement = sql.prepareStatement(query)) {
            statement.setString(1, tid);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    assertEquals(actual.size(), rows.getLong(1), field + " position");
                    assertFalse(rows.wasNull(), field + " position is SQL NULL");
                    actual.add(rows.getString(2));
                    assertTrue(rows.getBoolean(3), field + " owner basket");
                    assertTrue(rows.getBoolean(4), field + " target basket");
                }
            }
        }
        if (field.equals("Related")) {
            assertEquals(expected.stream().sorted().toList(), actual.stream().sorted().toList(), field + " of " + tid);
        } else {
            assertEquals(expected, actual, field + " of " + tid);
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
                String value = field.equals("Flags") ? Boolean.toString(rows.getBoolean(2)) : rows.getString(2);
                assertFalse(rows.wasNull(), field + " value is SQL NULL");
                String expectedValue = expected.get(i);
                switch (field) {
                    case "Binaries" -> assertArrayEquals(Base64.getDecoder().decode(expectedValue), rows.getBytes(2), field);
                    case "FixedNumbers" -> assertEquals(decimal(expectedValue), decimal(value), field);
                    case "ClockValues" -> assertEquals(LocalTime.parse(expectedValue), LocalTime.parse(value), field);
                    case "StampValues" -> {
                        String localValue;
                        if (db.postgis()) {
                            localValue = value.replace(' ', 'T');
                        } else {
                            assertTrue(value.endsWith("Z"), field + " GeoPackage datetime suffix");
                            localValue = value.substring(0, value.length() - 1);
                        }
                        assertEquals(LocalDateTime.parse(expectedValue), LocalDateTime.parse(localValue), field);
                    }
                    default -> assertEquals(expectedValue, value, field);
                }
                assertTrue(rows.getBoolean(3), field + " basket");
            }
            assertFalse(rows.next(), field + " has extra rows for " + tid);
        }
    }

    static Map<String, Element> assets(Path path, String prefix) throws Exception {
        return objects(path, prefix).entrySet().stream()
                .filter(entry -> entry.getValue().getLocalName().equals("Asset"))
                .peek(entry -> assertName(entry.getValue(), 24, MODEL + ".Data.Asset"))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static Map<String, Element> objects(Path path, String prefix) throws Exception {
        var data = readDataSection(path, 24);
        assertEquals(List.of(MODEL), headerModels(data, 24));
        assertEquals(1, children(data).size());
        var basket = basket(data, 24, MODEL + ".Data", prefix + "-basket");
        return children(basket).stream().collect(Collectors.toMap(object -> id(object, 24, "tid"), object -> object));
    }

    static List<String> items(Element asset, String field) {
        return children(asset).stream().filter(item -> field.equals(item.getLocalName()))
                .map(Element::getTextContent).toList();
    }

    static List<BigDecimal> decimals(List<String> values) {
        return values.stream().map(ScalarCollectionFixtures::decimal).toList();
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value).stripTrailingZeros();
    }

    static List<String> references(Element asset, String field) {
        return children(asset).stream().filter(item -> field.equals(item.getLocalName())).map(item -> {
            assertEquals("", id(item, 24, "bid"), field);
            return id(item, 24, "ref");
        }).toList();
    }
}
