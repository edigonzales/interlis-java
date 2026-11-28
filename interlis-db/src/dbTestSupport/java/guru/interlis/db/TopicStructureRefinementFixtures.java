package guru.interlis.db;

import java.sql.Connection;
import java.util.Set;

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
        return "Detail : Entry;";
    }

    String derivedAttributes() {
        return "Detail (EXTENDED) : ExtraEntry;";
    }

    String details() {
        return detail(entry("single", "field office"));
    }

    private String entry(String note, String origin) {
        if (version == 23) {
            return "<%1$s.Region.ExtraEntry><Note>%2$s</Note><Origin>%3$s</Origin></%1$s.Region.ExtraEntry>"
                    .formatted(derived, note, origin);
        }
        return "<d:ExtraEntry><b:Note>%s</b:Note><d:Origin>%s</d:Origin></d:ExtraEntry>".formatted(note, origin);
    }

    private String detail(String value) {
        return version == 23 ? "<Detail>" + value + "</Detail>" : "<b:Detail>" + value + "</b:Detail>";
    }

    void assertValues(Element object, boolean projected) {
        var detail = child(object, "Detail");
        if (!id(object, version, "tid").equals("one")) {
            assertNull(detail);
            return;
        }
        assertNotNull(detail);
        if (version == 24) assertName(detail, version, base + ".Detail");
        assertEquals(1, children(detail).size());
        assertEntry(children(detail).getFirst(), projected, "single", "field office");
    }

    private void assertEntry(Element entry, boolean projected, String note, String origin) {
        assertName(entry, version, projected ? base + ".Core.Entry" : derived + ".Region.ExtraEntry");
        var noteField = child(entry, "Note");
        assertNotNull(noteField);
        if (version == 24) assertName(noteField, version, base + ".Note");
        assertEquals(note, noteField.getTextContent());
        var originField = child(entry, "Origin");
        if (projected) {
            assertNull(originField);
        } else {
            assertNotNull(originField);
            if (version == 24) assertName(originField, version, derived + ".Origin");
            assertEquals(origin, originField.getTextContent());
        }
    }

    void assertMapping(DbTestSupport.Target db, Connection sql) throws Exception {
        assertEquals(Set.of(base + ".Core.Station.Detail:entry:station_detail:station"), catalogKeys(sql,
                "SELECT iliname || ':' || LOWER(colowner) || ':' || LOWER(sqlname) || ':' || LOWER(target) FROM "
                        + db.table("t_ili2db_attrname") + " WHERE iliname LIKE '%.Detail'"));
        assertEquals("YES", scalar(sql, db.postgis() ? """
                SELECT is_nullable FROM information_schema.columns
                WHERE table_schema = '%s' AND table_name = 'entry' AND column_name = 'station_detail'
                """.formatted(db.schema()) : """
                SELECT CASE "notnull" WHEN 0 THEN 'YES' ELSE 'NO' END
                FROM pragma_table_info('entry') WHERE LOWER(name) = 'station_detail'
                """));
    }

    void assertStored(DbTestSupport.Target db, Connection sql, boolean projected) throws Exception {
        String entry = db.table("entry");
        String station = db.table("station");
        String extra = db.table("extraentry");
        assertEquals("1", scalar(sql, "SELECT COUNT(*) FROM " + entry));
        String detail = " FROM " + entry + " e JOIN " + station
                + " s ON s.t_id=e.station_detail AND s.t_basket=e.t_basket";
        if (projected) {
            assertEquals(Set.of("one:0:single"), catalogKeys(sql,
                    "SELECT s.t_ili_tid || ':' || e.t_seq || ':' || e.note" + detail + " WHERE e.t_ili_tid IS NULL"));
        } else {
            assertEquals("1", scalar(sql, "SELECT COUNT(*) FROM " + extra));
            assertEquals(Set.of("one:0:single:extraentry:field office"), catalogKeys(sql,
                    "SELECT s.t_ili_tid || ':' || e.t_seq || ':' || e.note || ':' || e.t_type || ':' || x.origin" + detail
                            + " JOIN " + extra + " x ON x.t_id=e.t_id AND x.t_basket=e.t_basket WHERE e.t_ili_tid IS NULL"));
        }
    }

    void makeStoredTypeInvalid(DbTestSupport.Target db, Connection sql) throws Exception {
        String entry = db.table("entry");
        String owner = "station_detail IS NOT NULL";
        execute(sql, "DELETE FROM " + db.table("extraentry") + " WHERE t_id IN (SELECT t_id FROM " + entry + " WHERE " + owner + ")");
        execute(sql, "UPDATE " + entry + " SET t_type='entry' WHERE " + owner);
    }
}
