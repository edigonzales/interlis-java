package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class TimeCollectionStorageTest {
    private static final String MODEL = "TimeCollections24";
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void storesMillisecondsAndRollsBackAnUpdateWithSubmilliseconds(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("time-collections.gpkg"), backend);
        var model = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL TimeCollections24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                    CLASS Asset =
                      Label : TEXT*40;
                      ClockValues : LIST OF TIMEOFDAY;
                      StampValues : BAG OF DATETIME;
                      SingleClock : BAG {0..1} OF TIMEOFDAY;
                      SingleStamp : LIST {0..1} OF DATETIME;
                    END Asset;
                  END Data;
                END TimeCollections24.
                """);
        var original = delivery("original.xtf", """
                <Asset i:tid="first">
                  <Label>before</Label>
                  <ClockValues>23:59:59.999</ClockValues><ClockValues>00:00:00.001</ClockValues>
                  <StampValues>2024-02-29T23:59:59.123</StampValues><StampValues>2024-02-29T23:59:59.123</StampValues>
                  <SingleClock>12:34:56.125</SingleClock><SingleStamp>2000-01-01T00:00:00.001</SingleStamp>
                </Asset>
                <Asset i:tid="last"><Label>unchanged</Label></Asset>
                """);
        var invalidUpdate = delivery("invalid-update.xtf", """
                <Asset i:tid="first">
                  <Label>changed</Label>
                  <ClockValues>20:00:00.125</ClockValues><StampValues>2025-01-01T20:00:00.125</StampValues>
                </Asset>
                <Asset i:tid="last">
                  <Label>also changed</Label>
                  <StampValues>2025-01-02T20:00:00.125</StampValues><StampValues>2025-01-02T20:00:00.1254</StampValues>
                </Asset>
                """);
        assertSchemaWithIdentityColumns(db, MODEL, model);
        assertCliSuccess(db, "import", MODEL, "assets", original);

        try (var sql = db.connect()) {
            var assets = assets(db, sql);
            assertEquals(List.of("first", "last"), assets.stream().map(Asset::tid).toList());
            assertEquals(List.of("before", "unchanged"), assets.stream().map(Asset::label).toList());
            var first = assets.getFirst();
            assertEquals("12:34:56.125", first.clock());
            assertEquals(sqlStamp(db, "2000-01-01T00:00:00.001"), first.stamp());
            assertNull(assets.getLast().clock());
            assertNull(assets.getLast().stamp());

            var clocks = collection(db, sql, "clockvalues");
            var stamps = collection(db, sql, "stampvalues");
            assertCollection(first, clocks, List.of("23:59:59.999", "00:00:00.001"));
            String leapDay = sqlStamp(db, "2024-02-29T23:59:59.123");
            assertCollection(first, stamps, List.of(leapDay, leapDay));

            assertCliFailure(db, "update", MODEL, "assets", invalidUpdate,
                    "Expected a datetime with millisecond precision at " + MODEL + ".Data.Asset.StampValues");
            assertEquals(assets, assets(db, sql), "Asset rows after rollback");
            assertEquals(clocks, collection(db, sql, "clockvalues"), "TIME rows after rollback");
            assertEquals(stamps, collection(db, sql, "stampvalues"), "DATETIME rows after rollback");
        }
    }

    private Path delivery(String file, String objects) throws Exception {
        return Files.writeString(work.resolve(file), referenceDatasetFixture(MODEL, 24, "time-basket", objects));
    }

    private static String sqlStamp(Target db, String localTimestamp) {
        return db.postgis() ? localTimestamp.replace('T', ' ') : localTimestamp + "Z";
    }

    private record Asset(long id, long basket, String tid, String label, String clock, String stamp) { }

    private record CollectionRow(long id, long basket, long owner, int sequence, String value) { }

    private static List<Asset> assets(Target db, Connection sql) throws SQLException {
        var result = new ArrayList<Asset>();
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(
                "SELECT t_id, t_basket, t_ili_tid, label, singleclock, singlestamp FROM "
                        + db.table("asset") + " ORDER BY t_ili_tid")) {
            while (rows.next()) {
                result.add(new Asset(rows.getLong(1), rows.getLong(2), rows.getString(3),
                        rows.getString(4), rows.getString(5), rows.getString(6)));
            }
        }
        return result;
    }

    private static List<CollectionRow> collection(Target db, Connection sql, String attribute) throws SQLException {
        String table = "asset_" + attribute;
        var result = new ArrayList<CollectionRow>();
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(
                "SELECT t_id, t_basket, " + table + ", t_seq, " + attribute
                        + " FROM " + db.table(table) + " ORDER BY t_seq, t_id")) {
            while (rows.next()) {
                result.add(new CollectionRow(rows.getLong(1), rows.getLong(2), rows.getLong(3),
                        rows.getInt(4), rows.getString(5)));
            }
        }
        return result;
    }

    private static void assertCollection(Asset owner, List<CollectionRow> rows, List<String> expected) {
        assertEquals(expected, rows.stream().map(CollectionRow::value).toList());
        for (int index = 0; index < rows.size(); index++) {
            var row = rows.get(index);
            assertEquals(owner.id(), row.owner());
            assertEquals(owner.basket(), row.basket());
            assertEquals(index, row.sequence());
        }
    }
}
