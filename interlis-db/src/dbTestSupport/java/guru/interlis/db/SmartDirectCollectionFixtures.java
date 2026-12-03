package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.DbTestSupport.text;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

record SmartDirectCollectionFixtures(String model, String basketName, Path source, Path delivery, Path update) {
    private static final String DIRECTORY = "smart-direct-collections/";

    static SmartDirectCollectionFixtures shared(Path work) throws Exception {
        return load(work, "SharedCollections24", "shared");
    }

    static SmartDirectCollectionFixtures branches(Path work) throws Exception {
        return load(work, "BranchCollections24", "branches");
    }

    private static SmartDirectCollectionFixtures load(Path work, String model, String name) throws Exception {
        return new SmartDirectCollectionFixtures(model, name, ModelFixtures.fixture(work, DIRECTORY + model + ".ili"),
                ModelFixtures.fixture(work, DIRECTORY + name + ".xtf"),
                ModelFixtures.fixture(work, DIRECTORY + name + "-update.xtf"));
    }

    Path copyDelivery(Path output, String prefix) throws Exception {
        return Files.writeString(output, Files.readString(delivery).replace("fixture-", prefix + "-"));
    }

    void assertSharedDelivery(Element data, boolean updated) {
        var basket = basket(data, 24, model + ".Data", "fixture-" + basketName);
        assertEquals(3, children(basket).size());
        assertObject(basket, "site", "Site", "Depot", List.of("base"), List.of(), List.of());
        var station = assertObject(basket, "station", "Station", updated ? "Central updated" : "Central",
                updated ? List.of("a", "b") : List.of("b", "a", "b"),
                updated ? List.of() : List.of("central", "west", "west"),
                updated ? List.of("old") : List.of("new", "old"));
        assertEquals(updated ? List.of() : List.of("station tag"), values(station, "SingleAlias"));
        assertObject(basket, "shelter", "Shelter", "Park", updated ? List.of() : List.of("shelter"), List.of(), List.of());
    }

    void assertBranchDelivery(Element data, boolean updated) throws Exception {
        var basket = basket(data, 24, model + ".Data", "fixture-" + basketName);
        assertEquals(3, children(basket).size());
        var building = assertObject(basket, "building", "Building", updated ? "Town Hall updated" : "Town Hall",
                updated ? List.of("a", "b") : List.of("b", "a", "b"),
                updated ? List.of() : List.of("hall", "west", "west"), List.of("construction"));
        assertEquals(updated ? List.of("building tag") : List.of(), values(building, "SingleLabel"));
        assertNumericCollections(building, updated ? List.of("-9007199254740995", "9007199254740993")
                        : List.of("9007199254740993", "-9007199254740995", "9007199254740993"),
                updated ? List.of("3.625") : List.of("-12.125", "1.125", "1.125"));
        assertDateAndFormatCollections(building, updated ? List.of("2000-01-01", "2024-02-29")
                        : List.of("2024-02-29", "2000-01-01", "2024-02-29"),
                updated ? List.of("0007") : List.of("0012", "0012", "0042"));
        assertTimeCollections(building, updated ? List.of("00:00:00.001", "23:59:59.999")
                        : List.of("23:59:59.999", "00:00:00.001", "12:34:56.120"),
                updated ? List.of("2023-12-31T23:59:59.125")
                        : List.of("2000-01-01T00:00:00.001", "2024-02-29T23:59:59.123", "2024-02-29T23:59:59.123"));
        String dataName = model + ".Data.";
        assertEquals(updated ? List.of(dataName + "Bridge") : List.of(dataName + "Building", dataName + "Bridge"),
                values(building, "Classes"));
        assertEquals(updated ? List.of() : List.of(dataName + "Digits", dataName + "Digits"),
                values(building, "Structures"));
        assertEquals(List.of(dataName + (updated ? "Asset.Name" : "Digits.Numeral")), values(building, "Properties"));
        assertEquals(updated ? List.of("550e8400-e29b-41d4-a716-446655440001") : List.of("550e8400-e29b-41d4-a716-446655440000", "550e8400-e29b-41d4-a716-446655440001"),
                values(building, "Uuids"), "Uuids");
        assertEquals(updated ? List.of("0099") : List.of("0012", "0012", "0099"),
                values(building, "NumberKeys").stream().sorted().toList(), "NumberKeys");
        assertEquals(updated ? List.of("a-b") : List.of("code:0012", "a-b"),
                values(building, "TextKeys"), "TextKeys");
        assertEquals(updated ? List.of("Center", "Left") : List.of("Left", "Right", "Center"),
                values(building, "HorizontalValues"), "HorizontalValues");
        assertEquals(updated ? List.of("Half") : List.of("Bottom", "Cap", "Cap"),
                values(building, "VerticalValues").stream().sorted().toList(), "VerticalValues");
        assertEquals(updated ? List.of("Yg==") : List.of("AAEC/w==", "YQ=="),
                values(building, "Binaries"), "Binaries");
        ScalarCollectionFixtures.assertXmlValues(building, "XmlValues",
                updated ? List.of("changed") : List.of("ascii", "ascii", "other"));
        assertEquals(updated ? List.of("Family.High", "Family") : List.of("Family", "Family.High", "Low"),
                values(building, "GradeNodes"), "GradeNodes");
        var bridge = assertObject(basket, "bridge", "Bridge", "Old Bridge", updated ? List.of() : List.of("north", "south"),
                updated ? List.of() : List.of("crossing", "crossing"), List.of());
        assertEquals(updated ? List.of() : List.of("bridge tag"), values(bridge, "SingleLabel"));
        assertNumericCollections(bridge, updated ? List.of() : List.of("9007199254740997"),
                updated ? List.of() : List.of("-2.375"));
        assertDateAndFormatCollections(bridge, updated ? List.of() : List.of("2020-02-29"),
                updated ? List.of() : List.of("0080"));
        assertTimeCollections(bridge, updated ? List.of() : List.of("15:37:11.001"),
                updated ? List.of() : List.of("2020-02-29T15:37:11.001"));
        assertEquals(updated ? List.of() : List.of(dataName + "Bridge"), values(bridge, "Classes"));
        var empty = assertObject(basket, "empty", "Bridge", null, List.of(), List.of(), List.of());
        assertEquals(List.of(), values(empty, "SingleLabel"));
        assertNumericCollections(empty, List.of(), List.of());
        assertDateAndFormatCollections(empty, List.of(), List.of());
        assertTimeCollections(empty, List.of(), List.of());
        assertEquals(List.of(), values(empty, "Classes"));
    }

    private Element assertObject(Element basket, String tid, String type, String name, List<String> labels,
                                 List<String> aliases, List<String> notes) {
        var object = children(basket).stream().filter(element -> id(element, 24, "tid").equals("fixture-" + tid))
                .findFirst().orElseThrow();
        assertName(object, 24, model + ".Data." + type);
        assertEquals(name, text(object, "Name"), tid);
        assertEquals(labels, values(object, "Labels"), tid + ".Labels");
        assertEquals(aliases, values(object, "Aliases").stream().sorted().toList(), tid + ".Aliases");
        assertEquals(notes, values(object, "Notes"), tid + ".Notes");
        return object;
    }

    private static void assertNumericCollections(Element object, List<String> wide, List<String> fixed) {
        String tid = id(object, 24, "tid");
        assertEquals(wide, values(object, "WideValues"), tid + ".WideValues");
        assertEquals(fixed, values(object, "FixedValues").stream().map(BigDecimal::new)
                .map(BigDecimal::stripTrailingZeros).map(BigDecimal::toPlainString).sorted().toList(), tid + ".FixedValues");
    }

    private static void assertDateAndFormatCollections(Element object, List<String> dates, List<String> codes) {
        String tid = id(object, 24, "tid");
        assertEquals(dates, values(object, "CalendarDays"), tid + ".CalendarDays");
        assertEquals(codes, values(object, "TicketCodes").stream().sorted().toList(), tid + ".TicketCodes");
    }

    private static void assertTimeCollections(Element object, List<String> times, List<String> stamps) {
        String tid = id(object, 24, "tid");
        assertEquals(times, values(object, "ClockValues"), tid + ".ClockValues");
        assertEquals(stamps, values(object, "StampValues").stream().sorted().toList(), tid + ".StampValues");
    }

    private static List<String> values(Element object, String name) {
        return children(object).stream().filter(element -> element.getLocalName().equals(name))
                .map(Element::getTextContent).toList();
    }

    static String objectId(Target db, Connection sql, String owner, String tid) throws Exception {
        return scalar(sql, "SELECT t_id FROM " + db.table(owner) + " WHERE t_ili_tid = '" + tid + "'");
    }

    static void assertRows(Target db, Connection sql, String owner, String tid, String field, List<String> expected)
            throws Exception {
        String column = field.toLowerCase(Locale.ROOT);
        String helper = owner + "_" + column;
        var values = new ArrayList<String>();
        try (var statement = sql.prepareStatement("""
                SELECT h.t_seq, h.%s, h.t_basket = p.t_basket
                FROM %s h JOIN %s p ON h.%s = p.t_id
                WHERE p.t_ili_tid = ? ORDER BY h.t_seq
                """.formatted(column, db.table(helper), db.table(owner), helper))) {
            statement.setString(1, tid);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    assertEquals(values.size(), rows.getInt(1), tid + "." + field + " position");
                    assertFalse(rows.wasNull(), tid + "." + field + " NULL position");
                    assertTrue(rows.getBoolean(3), tid + "." + field + " basket");
                    values.add(rows.getString(2));
                }
            }
        }
        assertEquals(expected, field.equals("Aliases") ? values.stream().sorted().toList() : values, tid + "." + field);
    }
}
