package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import guru.interlis.transfer.TransferGeometry.Coordinate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StructureGeometryLayoutStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void updatesMultipleGeometriesInOneStructureTable(Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("structures.gpkg"), backend);
        var fixture = new StructureGeometryLayoutFixtures(work, version);
        fixture.schema(db, false);
        assertCliSuccess(db, "import", fixture.model, "report", fixture.delivery);
        assertCliSuccess(db, "update", fixture.model, "report", fixture.update(false));
        String nearPoint = db.postgis() ? "ST_AsBinary(nearpoint)" : "nearpoint";
        try (var sql = db.connect(); var statement = sql.createStatement();
             var rows = statement.executeQuery("SELECT " + nearPoint + ", farpoint IS NULL FROM "
                     + db.table("detail") + " WHERE label='all'")) {
            assertTrue(rows.next());
            var point = (Coordinate) GeometryBinary.decode(rows.getBytes(1), !db.postgis(), 2056, DbMapping.Kind.POINT, 2);
            assertEquals(List.of(2600008.0, 1200002.0),
                    point.ordinates().stream().map(value -> value.exactValue().doubleValue()).toList());
            assertTrue(rows.getBoolean(2), "FarPoint is SQL NULL");
            assertFalse(rows.next());
        }
        var output = work.resolve("updated-export.xtf");
        assertCliSuccess(db, "export", fixture.model, "report", output);
        fixture.assertDelivery(output, true, false);
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void updatesAndRollsBackSplitStructureGeometries(Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("split.gpkg"), backend);
        var fixture = new StructureGeometryLayoutFixtures(work, version);
        fixture.schema(db, true, "--create-fk");
        assertCliSuccess(db, "import", fixture.model, "report", fixture.delivery);
        var updated = fixture.update(true);
        try (var sql = db.connect()) {
            String owner = scalar(sql, "SELECT t_id FROM " + db.table("report"));
            assertHelperRows(db, sql, 5);
            assertIndex(db, sql, "detail_farpoint", "farpoint");
            assertIndex(db, sql, "detail_trace", "trace");
            assertSearch(db, sql, "detail_farpoint", "farpoint", "2600101", "1200102", true);

            assertCliSuccess(db, "update", fixture.model, "report", updated);
            assertEquals(owner, scalar(sql, "SELECT t_id FROM " + db.table("report")));
            assertHelperRows(db, sql, 4);
            assertSearch(db, sql, "detail_farpoint", "farpoint", "2600101", "1200102", false);
            assertSearch(db, sql, "detail", "nearpoint", "2600008", "1200002", true);

            var broken = Files.copy(fixture.delivery, work.resolve("broken.xtf"));
            Files.writeString(broken, "<broken/>", StandardOpenOption.APPEND);
            assertCliFailure(db, "update", fixture.model, "report", broken, "XML");
            assertHelperRows(db, sql, 4);
            assertSearch(db, sql, "detail_farpoint", "farpoint", "2600101", "1200102", false);
            assertSearch(db, sql, "detail", "nearpoint", "2600008", "1200002", true);

            var output = work.resolve("retained-export.xtf");
            assertCliSuccess(db, "export", fixture.model, "report", output);
            fixture.assertDelivery(output, true, true);
            assertForeignBasketRejected(db, sql, fixture, version, updated, output);
            assertCliSuccess(db, "delete", fixture.model, "report", null);
            assertHelperRows(db, sql, 0);
            assertSearch(db, sql, "detail_trace", "trace", "2600320", "1200310", false);
            assertEquals("other", scalar(sql, "SELECT t_ili_tid FROM " + db.table("report")));
        }
    }

    private void assertForeignBasketRejected(DbTestSupport.Target db, Connection sql, StructureGeometryLayoutFixtures fixture,
                                             int version, Path update, Path output) throws Exception {
        String other = new SpatialIndexFixtures(work, version).object(fixture.model, "Report", "other", "");
        var input = Files.writeString(work.resolve("other.xtf"),
                referenceDatasetFixture(fixture.model, version, "other-basket", other));
        assertCliSuccess(db, "import", fixture.model, "other", input);
        if (!db.postgis()) GeoPackageRtree.register(sql);
        String baskets = db.table("t_ili2db_basket");
        String helper = db.table("detail_trace");
        execute(sql, "UPDATE " + helper + " SET t_basket=(SELECT t_id FROM " + baskets
                + " WHERE t_ili_tid='other-basket') WHERE trace IS NOT NULL");
        assertExportRejected(db, fixture.model, "report", output, "Secondary geometry belongs to a different basket");
        assertCliFailure(db, "update", fixture.model, "report", update, "basket-mismatched secondary geometry");
        execute(sql, "UPDATE " + helper + " SET t_basket=(SELECT t_id FROM " + baskets
                + " WHERE t_ili_tid='report-basket') WHERE trace IS NOT NULL");
    }

    private static void assertHelperRows(DbTestSupport.Target db, Connection sql, int count) throws SQLException {
        String details = db.table("detail");
        String expected = Integer.toString(count);
        assertEquals(expected, scalar(sql, "SELECT count(*) FROM " + details));
        for (String table : List.of("detail_farpoint", "detail_trace")) {
            assertEquals(expected, scalar(sql, "SELECT count(*) FROM " + db.table(table)), table);
            assertEquals(expected, scalar(sql, "SELECT count(*) FROM " + db.table(table) + " h JOIN " + details
                    + " d ON h.t_id=d.t_id AND h.t_basket=d.t_basket"), table);
        }
    }
}
