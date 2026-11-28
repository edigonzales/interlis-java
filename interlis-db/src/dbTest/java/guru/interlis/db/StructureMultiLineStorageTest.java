package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static guru.interlis.db.StructureCollectionFixtures.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class StructureMultiLineStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void reordersAndMovesLineCollectionsThenRollsBackLateFailure(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("lines.gpkg"), backend);
        var fixture = new StructureCollectionFixtures(work);
        fixture.schema(db);
        assertCliSuccess(db, "import", MODEL, "lines", fixture.input);

        String ownerQuery = "SELECT t_id FROM " + db.table("survey");
        String parentId;
        try (var sql = db.connect()) {
            parentId = scalar(sql, ownerQuery);
            assertIndex(db, sql, "curvetrace", "shape");
            assertSearch(db, sql, "curvetrace", "shape", "2600960", "1200970", true);
        }
        StructureMultiLineFixtures.assertRows(db);

        var moved = StructureMultiLineFixtures.shiftedDelivery(fixture.input, work.resolve("moved.xtf"), 1000);
        assertCliSuccess(db, "update", MODEL, "lines", moved);
        StructureMultiLineFixtures.assertRows(db, 1000);
        try (var sql = db.connect()) {
            assertEquals(parentId, scalar(sql, ownerQuery));
            assertSearch(db, sql, "curvetrace", "shape", "2600960", "1200970", false);
            assertSearch(db, sql, "curvetrace", "shape", "2601960", "1200970", true);
        }

        var broken = StructureMultiLineFixtures.shiftedDelivery(fixture.input, work.resolve("broken.xtf"), 3000);
        Files.writeString(broken, Files.readString(broken) + "<broken/>");
        assertCliFailure(db, "update", MODEL, "lines", broken, "XML");
        StructureMultiLineFixtures.assertRows(db, 1000);
        try (var sql = db.connect()) {
            assertEquals(parentId, scalar(sql, ownerQuery));
            assertSearch(db, sql, "curvetrace", "shape", "2601960", "1200970", true);
            assertSearch(db, sql, "curvetrace", "shape", "2603960", "1200970", false);
        }

        var output = work.resolve("retained-lines.xtf");
        assertCliSuccess(db, "export", MODEL, "lines", output);
        StructureMultiLineFixtures.assertDelivery(output, 1000);
    }
}
