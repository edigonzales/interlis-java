package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.w3c.dom.Element;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ScalarFixtures.HIGH_DECIMAL;
import static guru.interlis.db.ScalarFixtures.assertNumber;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NumericCollectionStorageTest {
    private static final String MODEL = "NumericCollections24";
    private static final String DIRECTORY = "numeric-collections/";
    private static final List<Long> WIDE_VALUES = List.of(Long.MIN_VALUE, 9007199254740993L, Long.MAX_VALUE);
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void storesNumericCollectionsAndRollsBackLateOverflow(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("numeric-collections.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture(work, DIRECTORY + MODEL + ".ili"));
        assertCliSuccess(db, "import", MODEL, "assets", fixture(work, DIRECTORY + "numeric-collections.xtf"));

        String decimal = db.postgis() ? HIGH_DECIMAL : "9007199254740994";
        try (var sql = db.connect()) {
            var original = readStoredRows(db, sql, decimal);
            assertCliFailure(db, "update", MODEL, "assets", fixture(work, DIRECTORY + "numeric-collections-overflow.xtf"),
                    "Value exceeds the 64-bit integer encoding of " + MODEL + ".Data.Asset.WideValues");
            assertEquals(original, readStoredRows(db, sql, decimal), "parent and helper row IDs after rollback");
        }

        var output = work.resolve("numeric-collections-out.xtf");
        assertCliSuccess(db, "export", MODEL, "assets", output);
        var data = basket(readDataSection(output, 24), 24, MODEL + ".Data", "numeric-basket");
        var first = children(data).stream().filter(row -> id(row, 24, "tid").equals("first")).findFirst().orElseThrow();
        assertEquals(WIDE_VALUES.stream().map(String::valueOf).toList(), items(first, "WideValues"));
        assertEquals(List.of(Long.toString(Long.MAX_VALUE)), items(first, "WideSingle"));
        var fixed = items(first, "FixedValues");
        assertEquals(1, fixed.size());
        assertNumber(decimal, fixed.getFirst());
        var single = items(first, "FixedSingle");
        assertEquals(1, single.size());
        assertNumber(decimal, single.getFirst());
    }

    private record RowIds(long first, long waiting, List<Long> wide, long fixed) { }

    private static RowIds readStoredRows(Target db, Connection sql, String decimal) throws SQLException {
        long first;
        long waiting;
        try (var statement = sql.createStatement();
             var rows = statement.executeQuery(
                     "SELECT t_id, t_ili_tid, label, widesingle, fixedsingle FROM " + db.table("asset") + " ORDER BY t_ili_tid")) {
            assertTrue(rows.next());
            first = rows.getLong(1);
            assertEquals("first", rows.getString(2));
            assertEquals("before", rows.getString(3));
            assertEquals(Long.toString(Long.MAX_VALUE), rows.getString(4), "wide singleton");
            assertStoredDecimal(db, rows, 5, decimal);
            assertTrue(rows.next());
            waiting = rows.getLong(1);
            assertEquals("waiting", rows.getString(2));
            assertEquals("unchanged", rows.getString(3));
            assertNull(rows.getObject(4));
            assertNull(rows.getObject(5));
            assertFalse(rows.next());
        }
        var wide = new ArrayList<Long>();
        try (var statement = sql.createStatement();
             var rows = statement.executeQuery("SELECT t_id, asset_widevalues, t_seq, widevalues FROM "
                     + db.table("asset_widevalues") + " ORDER BY t_seq")) {
            for (long expected : WIDE_VALUES) {
                assertTrue(rows.next());
                assertEquals(first, rows.getLong(2), "wide collection owner");
                assertEquals(Integer.toString(wide.size()), rows.getString(3), "wide collection position");
                assertEquals(Long.toString(expected), rows.getString(4));
                wide.add(rows.getLong(1));
            }
            assertFalse(rows.next());
        }
        long fixed;
        try (var statement = sql.createStatement();
             var rows = statement.executeQuery("SELECT t_id, asset_fixedvalues, fixedvalues FROM " + db.table("asset_fixedvalues"))) {
            assertTrue(rows.next());
            fixed = rows.getLong(1);
            assertEquals(first, rows.getLong(2), "fixed collection owner");
            assertStoredDecimal(db, rows, 3, decimal);
            assertFalse(rows.next());
        }
        return new RowIds(first, waiting, List.copyOf(wide), fixed);
    }

    private static void assertStoredDecimal(Target db, ResultSet rows, int index, String expected) throws SQLException {
        assertNotNull(rows.getObject(index));
        var value = db.postgis() ? rows.getBigDecimal(index) : BigDecimal.valueOf(rows.getDouble(index));
        assertNumber(expected, value.toPlainString());
    }

    private static List<String> items(Element object, String name) {
        return children(object).stream().filter(field -> field.getLocalName().equals(name)).map(Element::getTextContent).toList();
    }
}
