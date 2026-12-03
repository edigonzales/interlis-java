package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.orderedOwners;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class TypedArrayStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void timesKeepMillisecondsInTheArrayAndOnExport(Backend backend) throws Exception {
        var fixture = TypedArrayFixture.temporal(work);
        var db = POSTGIS.target(work.resolve("typed-arrays.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.model(), fixture.source(), "--coalesce-array");
        var input = Files.writeString(work.resolve("fractional.xtf"), Files.readString(fixture.input())
                .replace("12:12:12.000", "12:12:12.125"));
        assertCliSuccess(db, "import", fixture.model(), "arrays", input);
        try (var sql = db.connect()) {
            String firstTime = db.postgis() ? "times[1]::text" : "json_extract(times, '$[0]')";
            assertEquals("12:12:12.125", scalar(sql, "SELECT " + firstTime + " FROM " + db.table("asset")
                    + " WHERE t_ili_tid = 'values'"));
        }
        var output = work.resolve("times.xtf");
        assertCliSuccess(db, "export", fixture.model(), "arrays", output);
        var owners = orderedOwners(child(readDataSection(output, 24), "Data"), "Asset", 24);
        assertEquals(List.of("12:12:12.125", "01:02:03.000", "01:02:03.000"), items(owners.get("values"), "Times"));
    }
    @org.junit.jupiter.api.Test
    void geoPackageKeepsWideIntegerAndTypedStringsInJsonArray() throws Exception {
        var fixture = TypedArrayFixture.geoPackageValues(work);
        var db = POSTGIS.target(work.resolve("geo-values.gpkg"), Backend.GEOPACKAGE);
        assertSchemaWithIdentityColumns(db, fixture.model(), fixture.source(), "--coalesce-array");
        assertCliSuccess(db, "import", fixture.model(), "arrays", fixture.input());
        try (var sql = db.connect()) {
            String row = " FROM " + db.table("asset") + " WHERE t_ili_tid = 'values'";
            assertEquals("9007199254740993", scalar(sql, "SELECT json_extract(widevalues, '$[0]')" + row));
            assertEquals("0012", scalar(sql, "SELECT json_extract(tickets, '$[0]')" + row));
            assertEquals("YQ==", scalar(sql, "SELECT json_extract(binaries, '$[0]')" + row));
        }
    }
}
