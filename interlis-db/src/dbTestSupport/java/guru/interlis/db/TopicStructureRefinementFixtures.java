package guru.interlis.db;

import java.sql.Connection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.w3c.dom.Element;

import static guru.interlis.db.DbTestSupport.catalogKeys;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ModelFixtures.assertName;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

final class TopicStructureRefinementFixtures {
    private record Entry(String note, String origin) { }

    private static final Entry FIRST = new Entry("zulu", "canal");
    private static final Entry SECOND = new Entry("alpha", "ridge");
    private static final List<Entry> ORIGINAL_HISTORY = List.of(FIRST, SECOND, new Entry("zulu", "spillway"));
    private static final List<Entry> UPDATED_HISTORY = List.of(SECOND, FIRST);
    private static final List<Entry> OBSERVATIONS = List.of(
            new Entry("alpha", "harbour"), new Entry("beta", "citadel"), new Entry("alpha", "bridge"));

    private final int version;
    private final String base;
    private final String derived;

    TopicStructureRefinementFixtures(int version, String base, String derived) {
        this.version = version;
        this.base = base;
        this.derived = derived;
    }

    String baseStructures() {
        return "STRUCTURE Entry = Note : TEXT*30; END Entry;";
    }

    String derivedStructures() {
        return "STRUCTURE ExtraEntry EXTENDS " + base + ".Core.Entry = Origin : TEXT*30; END ExtraEntry;";
    }

    String baseAttributes() {
        return "Detail : Entry; History : LIST {0..*} OF Entry; Observations : BAG {0..*} OF Entry;";
    }

    String derivedAttributes() {
        return "Detail (EXTENDED) : ExtraEntry; History (EXTENDED) : LIST {0..*} OF ExtraEntry; Observations (EXTENDED) : BAG {0..*} OF ExtraEntry;";
    }

    String fields() {
        return fields(false);
    }

    String updatedFields() {
        return fields(true);
    }

    private String fields(boolean changed) {
        var detail = detailValue(changed);
        var history = historyValues(changed);
        String values = field("Detail", entry(detail)) + collection("History", history);
        return changed ? values : values + collection("Observations", OBSERVATIONS);
    }

    String invalidCollection(String name) {
        return field(name, entry(FIRST) + baseEntry());
    }

    private String collection(String name, List<Entry> entries) {
        return field(name, entries.stream().map(this::entry).collect(Collectors.joining()));
    }

    private String baseEntry() {
        return version == 23 ? "<" + base + ".Core.Entry><Note>wrong type</Note></" + base + ".Core.Entry>"
                : "<b:Entry><b:Note>wrong type</b:Note></b:Entry>";
    }

    private static Entry detailValue(boolean changed) {
        return changed ? new Entry("changed", "regional office") : new Entry("single", "field office");
    }

    private static List<Entry> historyValues(boolean changed) {
        return changed ? UPDATED_HISTORY : ORIGINAL_HISTORY;
    }

    private String entry(Entry value) {
        if (version == 23) {
            return "<%1$s.Region.ExtraEntry><Note>%2$s</Note><Origin>%3$s</Origin></%1$s.Region.ExtraEntry>"
                    .formatted(derived, value.note(), value.origin());
        }
        return "<d:ExtraEntry><b:Note>%s</b:Note><d:Origin>%s</d:Origin></d:ExtraEntry>"
                .formatted(value.note(), value.origin());
    }

    private String field(String name, String value) {
        String tag = version == 23 ? name : "b:" + name;
        return "<" + tag + ">" + value + "</" + tag + ">";
    }

    void assertValues(Element object, boolean projected, boolean changed) {
        var detail = child(object, "Detail");
        var history = children(object).stream().filter(element -> element.getLocalName().equals("History")).toList();
        var bag = children(object).stream().filter(element -> element.getLocalName().equals("Observations")).toList();
        if (!id(object, version, "tid").equals("one")) {
            assertNull(detail);
            assertEquals(List.of(), history);
            assertEquals(List.of(), bag);
            return;
        }
        assertNotNull(detail);
        if (version == 24) {
            assertName(detail, version, base + ".Detail");
            for (var wrapper : history) assertName(wrapper, version, base + ".History");
            for (var wrapper : bag) assertName(wrapper, version, base + ".Observations");
        }
        assertEquals(1, children(detail).size());
        var expectedDetail = detailValue(changed);
        assertEntry(children(detail).getFirst(), projected, expectedDetail.note(), expectedDetail.origin());

        var actualHistory = history.stream().flatMap(wrapper -> children(wrapper).stream()).toList();
        var expectedHistory = historyValues(changed);
        assertEquals(expectedHistory.size(), actualHistory.size());
        for (int index = 0; index < expectedHistory.size(); index++) {
            var expected = expectedHistory.get(index);
            assertEntry(actualHistory.get(index), projected, expected.note(), expected.origin());
        }
        if (changed) assertEquals(List.of(), bag);
        var actualBag = bag.stream().flatMap(wrapper -> children(wrapper).stream()).map(entry -> readEntry(entry, projected))
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        var expectedBag = (changed ? List.<Entry>of() : OBSERVATIONS).stream()
                .map(entry -> projected ? new Entry(entry.note(), null) : entry)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        assertEquals(expectedBag, actualBag);
    }

    private void assertEntry(Element entry, boolean projected, String note, String origin) {
        assertEquals(new Entry(note, projected ? null : origin), readEntry(entry, projected));
    }

    private Entry readEntry(Element entry, boolean projected) {
        assertName(entry, version, projected ? base + ".Core.Entry" : derived + ".Region.ExtraEntry");
        var noteField = child(entry, "Note");
        assertNotNull(noteField);
        if (version == 24) assertName(noteField, version, base + ".Note");
        var originField = child(entry, "Origin");
        if (projected) {
            assertNull(originField);
            return new Entry(noteField.getTextContent(), null);
        }
        assertNotNull(originField);
        if (version == 24) assertName(originField, version, derived + ".Origin");
        return new Entry(noteField.getTextContent(), originField.getTextContent());
    }

    void assertMapping(DbTestSupport.Target db, Connection sql) throws Exception {
        assertEquals(Set.of(base + ".Core.Station.Detail:entry:station_detail:station",
                base + ".Core.Station.History:entry:station_history:station",
                base + ".Core.Station.Observations:entry:station_observations:station"), catalogKeys(sql,
                "SELECT iliname || ':' || LOWER(colowner) || ':' || LOWER(sqlname) || ':' || LOWER(target) FROM "
                        + db.table("t_ili2db_attrname") + " WHERE iliname LIKE '%.Detail' OR iliname LIKE '%.History' OR iliname LIKE '%.Observations'"));
        var nullable = db.postgis() ? """
                SELECT column_name || ':' || is_nullable FROM information_schema.columns
                WHERE table_schema = '%s' AND table_name = 'entry' AND column_name IN ('station_detail', 'station_history', 'station_observations')
                """.formatted(db.schema()) : """
                SELECT LOWER(name) || ':' || CASE "notnull" WHEN 0 THEN 'YES' ELSE 'NO' END
                FROM pragma_table_info('entry') WHERE LOWER(name) IN ('station_detail', 'station_history', 'station_observations')
                """;
        assertEquals(Set.of("station_detail:YES", "station_history:YES", "station_observations:YES"), catalogKeys(sql, nullable));
    }

    void assertStored(DbTestSupport.Target db, Connection sql, boolean projected, boolean changed) throws Exception {
        var detail = List.of(detailValue(changed));
        var history = historyValues(changed);
        var bag = changed ? List.<Entry>of() : OBSERVATIONS;
        String count = Integer.toString(detail.size() + history.size() + bag.size());
        assertEquals(count, scalar(sql, "SELECT COUNT(*) FROM " + db.table("entry")));
        if (!projected) assertEquals(count, scalar(sql, "SELECT COUNT(*) FROM " + db.table("extraentry")));

        assertRows(db, sql, "station_detail", detail, projected);
        assertRows(db, sql, "station_history", history, projected);
        assertRows(db, sql, "station_observations", bag, projected);
    }

    private static void assertRows(DbTestSupport.Target db, Connection sql, String owner, List<Entry> items,
                                   boolean projected) throws Exception {
        String columns = "s.t_ili_tid || ':' || e.t_seq || ':' || e.note";
        String tables = " FROM " + db.table("entry") + " e JOIN " + db.table("station")
                + " s ON s.t_id=e." + owner + " AND s.t_basket=e.t_basket";
        if (!projected) {
            columns += " || ':' || e.t_type || ':' || x.origin";
            tables += " JOIN " + db.table("extraentry") + " x ON x.t_id=e.t_id AND x.t_basket=e.t_basket";
        }
        var expected = new HashSet<String>();
        for (int sequence = 0; sequence < items.size(); sequence++) {
            var item = items.get(sequence);
            var value = "one:" + sequence + ":" + item.note();
            if (!projected) value += ":extraentry:" + item.origin();
            expected.add(value);
        }
        assertEquals(expected, catalogKeys(sql, "SELECT " + columns + tables + " WHERE e.t_ili_tid IS NULL"));
    }

    void makeStoredTypeInvalid(DbTestSupport.Target db, Connection sql) throws Exception {
        String entry = db.table("entry");
        String owner = "station_detail IS NOT NULL";
        execute(sql, "DELETE FROM " + db.table("extraentry") + " WHERE t_id IN (SELECT t_id FROM " + entry + " WHERE " + owner + ")");
        execute(sql, "UPDATE " + entry + " SET t_type='entry' WHERE " + owner);
    }
}
