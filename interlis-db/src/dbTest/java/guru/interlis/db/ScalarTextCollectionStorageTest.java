package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ScalarTextCollectionFixtures.HIGH_DECIMAL;
import static guru.interlis.db.ScalarTextCollectionFixtures.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class ScalarTextCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void preservesTypedLexemesAndReferenceIds(Backend backend) throws Exception {
        var fixture = ScalarTextCollectionFixtures.copy(work);
        var db = POSTGIS.target(work.resolve("texts.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.source(), "--sql-cols-as-text", "--create-fk");
        assertCliSuccess(db, "import", MODEL, "lexemes", fixture.input());
        var output = work.resolve("lexemes.xtf");
        assertCliSuccess(db, "export", MODEL, "lexemes", output);
        ScalarTextCollectionFixtures.assertTransfer(output);

        try (var sql = db.connect()) {
            String amounts = db.table("asset_amounts");
            assertEquals(HIGH_DECIMAL, scalar(sql, "SELECT amounts FROM " + amounts + " WHERE t_seq=0"));
            assertEquals("-10.250", scalar(sql, "SELECT amounts FROM " + amounts + " WHERE t_seq=1"));
            assertEquals("10:15:20.120", scalar(sql, "SELECT times FROM " + db.table("asset_times")));
            assertEquals("AAEC/w==", scalar(sql, "SELECT binaryvalues FROM " + db.table("asset_binaryvalues")));
            String asset = db.table("asset");
            assertEquals("0012", scalar(sql, "SELECT singlekey FROM " + asset + " WHERE t_ili_tid='present'"));
            assertNull(scalar(sql, "SELECT singleamount FROM " + asset + " WHERE t_ili_tid='absent'"));
            assertEquals("second", scalar(sql, "SELECT target.t_ili_tid FROM " + db.table("asset_links")
                    + " item JOIN " + db.table("target") + " target ON target.t_id=item.links WHERE item.t_seq=0"));
            assertEquals("first", scalar(sql, "SELECT target.t_ili_tid FROM " + asset + " asset JOIN "
                    + db.table("target") + " target ON target.t_id=asset.singlelink WHERE asset.t_ili_tid='present'"));

            execute(sql, "UPDATE " + amounts + " SET amounts='abc' WHERE t_seq=1");
            assertExportRejected(db, MODEL, "lexemes", output, MODEL + ".Data.Asset.Amounts of object present");
        }
    }
}
