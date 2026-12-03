package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SmartDirectCollectionFixtures.assertRows;
import static guru.interlis.db.SmartDirectCollectionFixtures.objectId;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class NewClassDirectCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void collectionsInClassFragments(Backend backend) throws Exception {
        var fixture = SmartDirectCollectionFixtures.shared(work);
        var db = POSTGIS.target(work.resolve("newclass-collections.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.model(), fixture.source());
        assertCliSuccess(db, "import", fixture.model(), "collections", fixture.delivery());
        var output = work.resolve("objects.xtf");
        try (var sql = db.connect()) {
            String station = objectId(db, sql, "site", "fixture-station");
            String fragmentId = "SELECT t_id FROM " + db.table("station");
            String helperOwner = "SELECT DISTINCT station_notes FROM " + db.table("station_notes");
            assertEquals(station, scalar(sql, fragmentId));
            assertEquals(station, scalar(sql, helperOwner));
            assertRows(db, sql, "site", "fixture-station", "Labels", List.of("b", "a", "b"));

            assertCliSuccess(db, "update", fixture.model(), "collections", fixture.update());
            assertEquals(station, objectId(db, sql, "site", "fixture-station"));
            assertEquals(station, scalar(sql, fragmentId));
            assertEquals(station, scalar(sql, helperOwner));
            assertRows(db, sql, "site", "fixture-station", "Labels", List.of("a", "b"));
            assertCliSuccess(db, "export", fixture.model(), "collections", output);
            fixture.assertSharedDelivery(readDataSection(output, 24), true);

            String shelter = objectId(db, sql, "site", "fixture-shelter");
            execute(sql, "UPDATE " + db.table("station_notes") + " SET station_notes = " + shelter);
            assertExportRejected(db, fixture.model(), "collections", output, fixture.model() + ".Data.Station.Notes");
        }
    }
}
