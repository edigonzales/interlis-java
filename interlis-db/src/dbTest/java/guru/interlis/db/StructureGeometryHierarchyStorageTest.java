package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class StructureGeometryHierarchyStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void updatesStructureTypeAndRemovesOldFragments(Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("hierarchy.gpkg"), backend);
        var fixture = new StructureGeometryHierarchyFixtures(work, version, false);
        fixture.schema(db);
        assertCliSuccess(db, "import", fixture.model, "hierarchy", fixture.delivery);
        String parentId;
        String oldFragment;
        try (var sql = db.connect()) {
            fixture.assertRows(db, sql, false);
            parentId = scalar(sql, "SELECT t_id FROM " + db.table("survey"));
            oldFragment = scalar(sql, "SELECT t_id FROM " + db.table("mark") + " WHERE t_seq = 1");
            assertNotNull(oldFragment);
            assertIndex(db, sql, "mark", "anchor");
            assertIndex(db, sql, "tagged", "route");
            assertSearch(db, sql, "tagged", "route", "2600500", "1200500", true);
        }

        assertCliSuccess(db, "update", fixture.model, "hierarchy", fixture.retyped());
        try (var sql = db.connect()) {
            fixture.assertRows(db, sql, true);
            assertEquals(parentId, scalar(sql, "SELECT t_id FROM " + db.table("survey")));
            for (String table : List.of("mark", "tagged")) {
                assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table(table) + " WHERE t_id = " + oldFragment), table);
            }
            assertSearch(db, sql, "mark", "anchor", "2600200", "1200200", false);
            assertSearch(db, sql, "mark", "anchor", "2600900", "1200100", true);
            assertSearch(db, sql, "tagged", "route", "2600500", "1200500", false);
        }

        var output = work.resolve("retyped-export.xtf");
        assertCliSuccess(db, "export", fixture.model, "hierarchy", output);
        fixture.assertDelivery(output, true);
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void rollsBackLateFailureWithFragmentHelper(Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("hierarchy-helper.gpkg"), backend);
        var fixture = new StructureGeometryHierarchyFixtures(work, version, true);
        fixture.schema(db);
        assertCliSuccess(db, "import", fixture.model, "hierarchy", fixture.delivery);
        String fragmentId;
        try (var sql = db.connect()) {
            fixture.assertRows(db, sql, false);
            fragmentId = scalar(sql, "SELECT t_id FROM " + db.table("mark") + " WHERE t_seq = 1");
            assertNotNull(fragmentId);
            assertIndex(db, sql, "tagged_route", "route");
            assertSearch(db, sql, "tagged_route", "route", "2600500", "1200500", true);
        }

        // The changed Route is in the first basket, before the trailing XML error.
        var broken = Files.writeString(work.resolve("broken.xtf"),
                Files.readString(fixture.delivery).replace("2600500", "2600800").replace("2600550", "2600850")
                        + "<broken/>");
        assertCliFailure(db, "update", fixture.model, "hierarchy", broken, "XML");
        try (var sql = db.connect()) {
            fixture.assertRows(db, sql, false);
            assertEquals(fragmentId, scalar(sql, "SELECT t_id FROM " + db.table("tagged_route")
                    + " WHERE route IS NOT NULL"));
            assertSearch(db, sql, "tagged_route", "route", "2600500", "1200500", true);
            assertSearch(db, sql, "tagged_route", "route", "2600800", "1200500", false);
        }
        var output = work.resolve("retained-helper-export.xtf");
        assertCliSuccess(db, "export", fixture.model, "hierarchy", output);
        fixture.assertDelivery(output, false);

        assertCliSuccess(db, "update", fixture.model, "hierarchy", fixture.retyped());
        try (var sql = db.connect()) {
            fixture.assertRows(db, sql, true);
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + db.table("tagged_route")));
            assertSearch(db, sql, "tagged_route", "route", "2600500", "1200500", false);
        }
    }
}
