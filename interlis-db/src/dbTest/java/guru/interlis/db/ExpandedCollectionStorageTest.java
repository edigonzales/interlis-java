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
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ExpandedCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class ExpandedCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void updateClearsPositionsInDirectExpandedCollections(Backend backend) throws Exception {
        var fixture = ExpandedCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("expanded-values.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.source(), "--expand-struct");
        assertCliSuccess(db, "import", MODEL, "expanded", fixture.delivery());
        String row = " FROM " + db.table("asset") + " WHERE t_ili_tid = 'one'";
        String input = Files.readString(fixture.delivery());
        try (var sql = db.connect()) {
            assertEquals("second", scalar(sql, "SELECT tags0" + row));
            assertEquals("first", scalar(sql, "SELECT tags1" + row));
            assertNull(scalar(sql, "SELECT tags2" + row));
            var invalid = Files.writeString(work.resolve("overlong.xtf"), input.replace("<Asset i:tid=\"empty\"/>",
                    "<Asset i:tid=\"empty\"><Tags>a</Tags><Tags>b</Tags><Tags>c</Tags><Tags>d</Tags></Asset>"));
            assertCliFailure(db, "update", MODEL, "expanded", invalid, "exceeds 3 stored positions");
            assertEquals("first", scalar(sql, "SELECT tags1" + row));

            var update = Files.writeString(work.resolve("shortened.xtf"), input.replace("<Tags>first</Tags>", ""));
            assertCliSuccess(db, "update", MODEL, "expanded", update);
            assertEquals("second", scalar(sql, "SELECT tags0" + row));
            assertNull(scalar(sql, "SELECT tags1" + row));

            var missing = Files.writeString(work.resolve("missing.xtf"), input
                    .replace("<Links i:ref=\"a\"/>", "<Links i:ref=\"missing\"/>"));
            assertCliFailure(db, "update", MODEL, "expanded", missing, "missing");
            assertNull(scalar(sql, "SELECT tags1" + row));
            assertEquals(scalar(sql, "SELECT t_id FROM " + db.table("target") + " WHERE t_ili_tid = 'a'"),
                    scalar(sql, "SELECT links1" + row));
        }
    }
}
