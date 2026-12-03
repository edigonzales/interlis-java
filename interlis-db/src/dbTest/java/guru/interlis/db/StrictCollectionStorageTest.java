package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.StrictCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class StrictCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void enforcesRequiredValuesAndRollsBackAStrictUpdate(Backend backend) throws Exception {
        var fixture = StrictCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("strict.gpkg"), backend);
        fixture.schema(db);
        assertCliSuccess(db, "import", MODEL, "strict", fixture.source());

        var bad = Files.writeString(work.resolve("broken.xtf"), Files.readString(fixture.source())
                .replace("<Code>42</Code>", "<Code>43</Code>")
                .replace("</Asset>", "</Asset><Asset i:tid=\"second\"><Codes>5</Codes><Codes>6</Codes></Asset>"));
        try (var sql = db.connect()) {
            var items = db.table("asset_codes");
            assertThrows(SQLException.class, () -> execute(sql, "UPDATE " + items + " SET codes = NULL"));
            var tags = db.table("detail_tags");
            assertEquals("2", scalar(sql, "SELECT count(tags) FROM " + tags));
            assertThrows(SQLException.class, () -> execute(sql, "UPDATE " + tags + " SET tags = NULL"));
            execute(sql, "UPDATE " + items + " SET t_seq = NULL WHERE t_seq = 0");
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + items + " WHERE t_seq IS NULL"));
            execute(sql, "UPDATE " + items + " SET t_seq = 0 WHERE t_seq IS NULL");

            assertCliFailure(db, "update", MODEL, "strict", bad,
                    db.postgis() ? "SQL code 23502" : "Database operation failed (SQL code ");
            assertEquals("42", scalar(sql, "SELECT acode FROM " + db.table("asset") + " WHERE t_ili_tid = 'owner'"));
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + db.table("asset")));
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + items));
        }
    }
}
