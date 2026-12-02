package guru.interlis.db;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

import org.w3c.dom.Element;

import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ModelFixtures.headerModels;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

record ExternalTextCollectionFixture(Path source, Path delivery, Path update, Path catalog) {
    static final String MODEL = "ExternalTextCollections24";
    private static final String A = "79A11E73-5DA2-4F23-821D-ABF768A0A4B8";
    private static final String B = "C3EE0960-5285-41C1-B0DA-D0C4E643186E";
    private static final String C = "76AA8ECD-96EE-4A5B-A23A-DE090DCC24C3";
    static final Values ORIGINAL = new Values("before", List.of(A, B, A), List.of(C, C), A, C);
    static final Values SHORTENED = new Values("after", List.of(B, A), List.of(C), B, null);

    static ExternalTextCollectionFixture load(Path work) throws Exception {
        String path = "external-text-collections/";
        return new ExternalTextCollectionFixture(fixture(work, path + MODEL + ".ili"),
                fixture(work, path + "source.xtf"), fixture(work, path + "shortened.xtf"),
                fixture(work, path + "catalog.xtf"));
    }

    static void prepareUuidExtension(DbTestSupport.Target db) throws Exception {
        if (db.postgis()) {
            try (var sql = db.connect()) {
                execute(sql, "CREATE EXTENSION IF NOT EXISTS \"uuid-ossp\"");
            }
        }
    }

    static void assertDelivery(Path output, Values expected) throws Exception {
        var data = readDataSection(output, 24);
        assertEquals(List.of(MODEL), headerModels(data, 24));
        assertEquals(1, children(data).size());
        var assets = children(basket(data, 24, MODEL + ".Data", "source"));
        assertEquals(List.of("empty", "owner"), assets.stream().map(asset -> id(asset, 24, "tid")).sorted().toList());
        for (var asset : assets) {
            assertName(asset, 24, MODEL + ".Data.Asset");
            if (id(asset, 24, "tid").equals("empty")) {
                assertTrue(children(asset).isEmpty());
            } else {
                assertEquals(expected.label(), child(asset, "Label").getTextContent());
                assertEquals(expected.links(), references(asset, "Links"));
                assertEquals(expected.related(), references(asset, "Related"));
                assertEquals(List.of(expected.singleLink()), references(asset, "SingleLink"));
                assertEquals(expected.singleRelated() == null ? List.of() : List.of(expected.singleRelated()),
                        references(asset, "SingleRelated"));
            }
        }
    }

    static String assertStored(DbTestSupport.Target db, Values expected) throws Exception {
        try (var sql = db.connect()) {
            String asset = db.table("asset");
            String owner = " FROM " + asset + " WHERE t_ili_tid='owner'";
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("target")));
            assertEquals(expected.label(), scalar(sql, "SELECT label" + owner));
            assertEquals(expected.singleLink(), scalar(sql, "SELECT singlelink" + owner));
            assertEquals(expected.singleRelated(), scalar(sql, "SELECT singlerelated" + owner));
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + asset
                    + " WHERE t_ili_tid='empty' AND singlelink IS NULL AND singlerelated IS NULL"));
            assertStoredCollection(db, sql, "links", expected.links());
            assertStoredCollection(db, sql, "related", expected.related());
            return scalar(sql, "SELECT t_id" + owner);
        }
    }

    private static void assertStoredCollection(DbTestSupport.Target db, Connection sql, String column,
                                               List<String> expected) throws Exception {
        String helper = "asset_" + column;
        String query = """
                SELECT item.t_seq, item.%s, owner.t_ili_tid, owner.t_basket = item.t_basket
                FROM %s item LEFT JOIN %s owner ON owner.t_id = item.%s
                ORDER BY item.t_seq
                """.formatted(column, db.table(helper), db.table("asset"), helper);
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(query)) {
            for (int position = 0; position < expected.size(); position++) {
                assertTrue(rows.next(), helper + " at position " + position);
                assertEquals(Integer.toString(position), rows.getString(1), helper + " position");
                assertEquals(expected.get(position), rows.getString(2), helper + " REF");
                assertEquals("owner", rows.getString(3), helper + " owner");
                assertTrue(rows.getBoolean(4), helper + " owner basket");
            }
            assertFalse(rows.next(), helper + " has extra rows");
        }
    }

    private static List<String> references(Element asset, String field) {
        return children(asset).stream().filter(element -> field.equals(element.getLocalName())).map(element -> {
            assertEquals("", id(element, 24, "bid"), field);
            return id(element, 24, "ref");
        }).toList();
    }

    record Values(String label, List<String> links, List<String> related, String singleLink, String singleRelated) { }
}
