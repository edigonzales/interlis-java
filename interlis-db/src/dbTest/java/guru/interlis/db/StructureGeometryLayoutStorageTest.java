package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import guru.interlis.transfer.TransferGeometry.Coordinate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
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
        fixture.schema(db);
        assertCliSuccess(db, "import", fixture.model, "report", fixture.delivery);
        assertCliSuccess(db, "update", fixture.model, "report", fixture.update());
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
        fixture.assertDelivery(output, true);
    }
}
