package guru.interlis.db;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;
import java.util.Set;

import static guru.interlis.db.DbTestSupport.catalogKeys;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.headerModels;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class TopicRefinementFixtures {
    final String base;
    final String derived;
    final Path baseSource;
    final Path derivedSource;
    final TopicStructureRefinementFixtures structures;
    private final Path work;
    private final int version;

    TopicRefinementFixtures(Path work, int version) throws Exception {
        this.work = work;
        this.version = version;
        base = "RefinementBase" + version;
        derived = "RefinementDerived" + version;
        structures = new TopicStructureRefinementFixtures(version, base, derived);
        baseSource = Files.writeString(work.resolve(base + ".ili"), """
                INTERLIS 2.%d;
                MODEL %s AT "https://example.org/enum" VERSION "1" =
                  TOPIC Core =
                    %s
                    CLASS Station =
                      State : (open, closed);
                      Label : TEXT*30;
                      Size : 0..100;
                      WideSize : 0..9007199254741099;
                      Measure : -999.99 .. 123.45;
                      %s
                    END Station;
                  END Core;
                END %s.
                """.formatted(version % 10, base, structures.baseStructures(), structures.baseAttributes(), base));
        derivedSource = Files.writeString(work.resolve(derived + ".ili"), """
                INTERLIS 2.%d;
                MODEL %s AT "https://example.org/enum" VERSION "1" =
                  IMPORTS %s;
                  TOPIC Region EXTENDS %s.Core =
                    %s
                    CLASS LocalStation EXTENDS %s.Core.Station =
                      State (EXTENDED) : (open (daily, weekend));
                      Label (EXTENDED) : TEXT*20;
                      Size (EXTENDED) : 0..10;
                      WideSize (EXTENDED) : 0..9007199254740999;
                      Measure (EXTENDED) : -9.99 .. 9.99;
                      %s
                    END LocalStation;
                  END Region;
                END %s.
                """.formatted(version % 10, derived, base, base, structures.derivedStructures(), base,
                        structures.derivedAttributes(), derived));
    }

    Path delivery(String name, String openValue, int size) throws Exception {
        return delivery(name, openValue, size, structures.fields(), "");
    }

    Path delivery(String name, String openValue, int size, String firstStructures, String lastStructures) throws Exception {
        String contents = version == 23 ? """
                <?xml version="1.0" encoding="UTF-8"?>
                <TRANSFER xmlns="http://www.interlis.ch/INTERLIS2.3">
                  <HEADERSECTION VERSION="2.3" SENDER="test"><MODELS>
                    <MODEL NAME="%1$s" VERSION="1" URI="https://example.org/enum"/>
                  </MODELS></HEADERSECTION>
                  <DATASECTION><%1$s.Region BID="region">
                    <%1$s.Region.LocalStation TID="one"><State>%2$s</State><Label>Nord</Label><Size>%3$d</Size><WideSize>9007199254740993</WideSize><Measure>4.10</Measure>%4$s</%1$s.Region.LocalStation>
                    <%1$s.Region.LocalStation TID="two"><State>closed</State><Label>Süd</Label><Size>10</Size><WideSize>2147483648</WideSize><Measure>-7.25</Measure></%1$s.Region.LocalStation>
                    <%1$s.Region.LocalStation TID="three">%5$s</%1$s.Region.LocalStation>
                  </%1$s.Region></DATASECTION>
                </TRANSFER>
                """.formatted(derived, openValue, size, firstStructures, lastStructures) : """
                <i:transfer xmlns:i="http://www.interlis.ch/xtf/2.4/INTERLIS"
                      xmlns:d="http://www.interlis.ch/xtf/2.4/%1$s" xmlns:b="http://www.interlis.ch/xtf/2.4/%2$s">
                  <i:headersection><i:models><i:model>%1$s</i:model></i:models><i:sender>test</i:sender></i:headersection>
                  <i:datasection><d:Region i:bid="region">
                    <d:LocalStation i:tid="one"><b:State>%3$s</b:State><b:Label>Nord</b:Label><b:Size>%4$d</b:Size><b:WideSize>9007199254740993</b:WideSize><b:Measure>4.10</b:Measure>%5$s</d:LocalStation>
                    <d:LocalStation i:tid="two"><b:State>closed</b:State><b:Label>Süd</b:Label><b:Size>10</b:Size><b:WideSize>2147483648</b:WideSize><b:Measure>-7.25</b:Measure></d:LocalStation>
                    <d:LocalStation i:tid="three">%6$s</d:LocalStation>
                  </d:Region></i:datasection>
                </i:transfer>
                """.formatted(derived, base, openValue, size, firstStructures, lastStructures);
        return Files.writeString(work.resolve(name + ".xtf"), contents);
    }

    void assertValues(Path file, String openValue, int size) throws Exception {
        assertValues(file, openValue, size, false);
    }

    void assertValues(Path file, String openValue, int size, boolean changed) throws Exception {
        assertValues(file, derived, derived + ".Region", derived + ".Region.LocalStation", openValue, size, changed);
    }

    void assertProjected(Path file) throws Exception {
        assertValues(file, base, base + ".Core", base + ".Core.Station", "open", 0, false);
    }

    private void assertValues(Path file, String model, String topic, String type, String openValue, int firstSize,
                              boolean changed) throws Exception {
        var data = readDataSection(file, version);
        assertEquals(List.of(model), headerModels(data, version));
        var objects = children(basket(data, version, topic, "region"));
        assertEquals(3, objects.size());
        for (var object : objects) {
            assertName(object, version, type);
            var state = child(object, "State");
            var label = child(object, "Label");
            var size = child(object, "Size");
            var wideSize = child(object, "WideSize");
            var measure = child(object, "Measure");
            String tid = id(object, version, "tid");
            if (tid.equals("three")) {
                assertNull(state);
                assertNull(label);
                assertNull(size);
                assertNull(wideSize);
                assertNull(measure);
            } else {
                if (version == 24) {
                    assertName(state, version, base + ".State");
                    assertName(label, version, base + ".Label");
                    assertName(size, version, base + ".Size");
                    assertName(wideSize, version, base + ".WideSize");
                    assertName(measure, version, base + ".Measure");
                }
                assertEquals(tid.equals("one") ? "Nord" : "Süd", label.getTextContent());
                assertEquals(Integer.toString(tid.equals("one") ? firstSize : 10), size.getTextContent());
                assertEquals(tid.equals("one") ? "9007199254740993" : "2147483648", wideSize.getTextContent());
                assertDecimal(tid.equals("one") ? "4.10" : "-7.25", measure.getTextContent());
                assertEquals(tid.equals("one") ? openValue : "closed", state.getTextContent());
            }
            structures.assertValues(object, model.equals(base), changed);
        }
        assertEquals(Set.of("one", "two", "three"), Set.copyOf(objects.stream()
                .map(object -> id(object, version, "tid")).toList()));
    }

    void assertStored(DbTestSupport.Target db, Connection sql, String value, int size) throws Exception {
        assertStored(db, sql, value, size, false);
    }

    void assertStored(DbTestSupport.Target db, Connection sql, String value, int size, boolean changed) throws Exception {
        assertEquals(Set.of("one:" + value + ":Nord:" + size + ":9007199254740993",
                        "two:closed:Süd:10:2147483648", "three:NULL:NULL:NULL:NULL"), catalogKeys(sql, """
                SELECT s.t_ili_tid || ':' || COALESCE(s.astate, 'NULL') || ':' || COALESCE(s.label, 'NULL')
                       || ':' || COALESCE(CAST(s.asize AS TEXT), 'NULL') || ':' || COALESCE(CAST(s.widesize AS TEXT), 'NULL')
                FROM %s s JOIN %s l ON l.t_id=s.t_id AND l.t_basket=s.t_basket
                """.formatted(db.table("station"), db.table("localstation"))));
        assertStoredMeasures(db, sql);
        structures.assertStored(db, sql, false, changed);
    }

    void assertMapping(DbTestSupport.Target db, Connection sql) throws Exception {
        assertEquals(Set.of(base + ".Core.Station.State:station:astate", base + ".Core.Station.Label:station:label",
                        base + ".Core.Station.Size:station:asize", base + ".Core.Station.WideSize:station:widesize",
                        base + ".Core.Station.Measure:station:measure"), catalogKeys(sql,
                "SELECT iliname || ':' || colowner || ':' || sqlname FROM " + db.table("t_ili2db_attrname")
                + " WHERE iliname LIKE '%.State' OR iliname LIKE '%.Label' OR iliname LIKE '%.Size' OR iliname LIKE '%.WideSize' OR iliname LIKE '%.Measure'"));
        if (db.postgis()) {
            assertEquals("30", scalar(sql, "SELECT character_maximum_length FROM information_schema.columns WHERE table_schema='"
                    + db.schema() + "' AND table_name='station' AND column_name='label'"));
            assertEquals("integer", scalar(sql, "SELECT data_type FROM information_schema.columns WHERE table_schema='"
                    + db.schema() + "' AND table_name='station' AND column_name='asize'"));
            assertEquals("bigint", scalar(sql, "SELECT data_type FROM information_schema.columns WHERE table_schema='"
                    + db.schema() + "' AND table_name='station' AND column_name='widesize'"));
            assertEquals("numeric:5:2", scalar(sql, """
                    SELECT data_type || ':' || numeric_precision || ':' || numeric_scale
                    FROM information_schema.columns
                    WHERE table_schema='%s' AND table_name='station' AND column_name='measure'
                    """.formatted(db.schema())));
        } else {
            assertEquals("TEXT(30)", scalar(sql, "SELECT upper(type) FROM pragma_table_info('station') WHERE name='label'"));
            assertEquals("INTEGER", scalar(sql, "SELECT upper(type) FROM pragma_table_info('station') WHERE name='asize'"));
            assertEquals("INTEGER", scalar(sql, "SELECT upper(type) FROM pragma_table_info('station') WHERE name='widesize'"));
            assertEquals("DOUBLE", scalar(sql, "SELECT upper(type) FROM pragma_table_info('station') WHERE name='measure'"));
        }
        structures.assertMapping(db, sql);
    }

    void assertBaseStored(DbTestSupport.Target db) throws Exception {
        try (var sql = db.connect()) {
            assertEquals(Set.of("one:open:Nord:0:9007199254740993", "two:closed:Süd:10:2147483648", "three:NULL:NULL:NULL:NULL"), catalogKeys(sql, """
                    SELECT t_ili_tid || ':' || COALESCE(astate, 'NULL') || ':' || COALESCE(label, 'NULL')
                           || ':' || COALESCE(CAST(asize AS TEXT), 'NULL') || ':' || COALESCE(CAST(widesize AS TEXT), 'NULL')
                    FROM %s
                    """.formatted(db.table("station"))));
            assertStoredMeasures(db, sql);
            structures.assertStored(db, sql, true, false);
        }
    }

    private static void assertStoredMeasures(DbTestSupport.Target db, Connection sql) throws Exception {
        var select = "SELECT measure FROM " + db.table("station") + " WHERE t_ili_tid=";
        assertDecimal("4.10", scalar(sql, select + "'one'"));
        assertDecimal("-7.25", scalar(sql, select + "'two'"));
        assertNull(scalar(sql, select + "'three'"));
    }

    private static void assertDecimal(String expected, String actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(new BigDecimal(actual)), () -> expected + " vs " + actual);
    }
}
