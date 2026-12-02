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

final class DateFormatCollectionStorageTest {
    private static final String MODEL = "DateFormatCollections24";
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void storesDateAndFormatCollectionsAndRollsBackLateInvalidDate(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("date-format-collections.gpkg"), backend);
        var model = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL DateFormatCollections24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                    STRUCTURE Digits = Numeral : 0..9999; END Digits;
                    DOMAIN
                      DayValue = DATE;
                      Ticket = FORMAT BASED ON Digits (Numeral/4) "0000" .. "9999";
                    CLASS Asset =
                      Label : TEXT*40;
                      CalendarList : LIST OF DayValue;
                      TicketBag : BAG OF Ticket;
                      SingleDay : LIST {0..1} OF DayValue;
                      SingleTicket : BAG {0..1} OF Ticket;
                    END Asset;
                  END Data;
                END DateFormatCollections24.
                """);
        var original = delivery("original.xtf", """
                <Asset i:tid="first">
                  <Label>before</Label>
                  <CalendarList>2024-02-29</CalendarList><CalendarList>2000-01-01</CalendarList>
                  <TicketBag>0012</TicketBag><TicketBag>0042</TicketBag><TicketBag>0012</TicketBag>
                  <SingleDay>2024-02-29</SingleDay><SingleTicket>0007</SingleTicket>
                </Asset>
                <Asset i:tid="last"><Label>unchanged</Label></Asset>
                """);
        var invalidUpdate = delivery("invalid-update.xtf", """
                <Asset i:tid="first">
                  <Label>changed</Label>
                  <CalendarList>2025-01-01</CalendarList><TicketBag>0008</TicketBag>
                </Asset>
                <Asset i:tid="last">
                  <Label>also changed</Label>
                  <CalendarList>2025-01-02</CalendarList><CalendarList>2023-02-29</CalendarList>
                </Asset>
                """);
        assertSchemaWithIdentityColumns(db, MODEL, model);
        assertCliSuccess(db, "import", MODEL, "assets", original);

        try (var sql = db.connect()) {
            var assets = assets(db, sql);
            assertEquals(List.of("first", "last"), assets.stream().map(AssetRow::tid).toList());
            assertEquals(List.of("before", "unchanged"), assets.stream().map(AssetRow::label).toList());
            var first = assets.getFirst();
            assertEquals("2024-02-29", first.day());
            assertEquals("0007", first.ticket());
            assertNull(assets.getLast().day());
            assertNull(assets.getLast().ticket());

            var days = collection(db, sql, "calendarlist");
            var tickets = collection(db, sql, "ticketbag");
            assertCollection(first, days, List.of("2024-02-29", "2000-01-01"));
            assertCollection(first, tickets, List.of("0012", "0042", "0012"));

            assertCliFailure(db, "update", MODEL, "assets", invalidUpdate,
                    "Invalid SQL date at " + MODEL + ".Data.Asset.CalendarList");
            assertEquals(assets, assets(db, sql), "asset IDs and values after rollback");
            assertEquals(days, collection(db, sql, "calendarlist"), "DATE helper rows after rollback");
            assertEquals(tickets, collection(db, sql, "ticketbag"), "FORMAT helper rows after rollback");
        }
    }

    private Path delivery(String file, String objects) throws Exception {
        return Files.writeString(work.resolve(file), referenceDatasetFixture(MODEL, 24, "date-format-basket", objects));
    }

    private record AssetRow(long id, long basket, String tid, String label, String day, String ticket) { }

    private record CollectionRow(long id, long basket, long owner, int sequence, String value) { }

    private static List<AssetRow> assets(Target db, Connection sql) throws SQLException {
        var assets = new ArrayList<AssetRow>();
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(
                "SELECT t_id, t_basket, t_ili_tid, label, singleday, singleticket FROM "
                        + db.table("asset") + " ORDER BY t_ili_tid")) {
            while (rows.next()) assets.add(new AssetRow(rows.getLong(1), rows.getLong(2), rows.getString(3),
                    rows.getString(4), rows.getString(5), rows.getString(6)));
        }
        return assets;
    }

    private static List<CollectionRow> collection(Target db, Connection sql, String attribute) throws SQLException {
        var result = new ArrayList<CollectionRow>();
        String table = "asset_" + attribute;
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(
                "SELECT t_id, t_basket, " + table + ", t_seq, " + attribute
                        + " FROM " + db.table(table) + " ORDER BY t_seq, t_id")) {
            while (rows.next()) result.add(new CollectionRow(rows.getLong(1), rows.getLong(2), rows.getLong(3),
                    rows.getInt(4), rows.getString(5)));
        }
        return result;
    }

    private static void assertCollection(AssetRow owner, List<CollectionRow> rows, List<String> expected) {
        assertEquals(expected, rows.stream().map(CollectionRow::value).toList());
        for (int index = 0; index < rows.size(); index++) {
            var row = rows.get(index);
            assertEquals(owner.id(), row.owner());
            assertEquals(owner.basket(), row.basket());
            assertEquals(index, row.sequence());
        }
    }
}
