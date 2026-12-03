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
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.StructureDirectCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class StructureDirectCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void rollsBackNestedCollectionsAndRejectsAnOrphanHelper(Backend backend) throws Exception {
        var fixture = StructureDirectCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("structures.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.model());
        assertCliSuccess(db, "import", MODEL, "structures", fixture.delivery());
        var output = work.resolve("structures-out.xtf");
        assertCliSuccess(db, "export", MODEL, "structures", output);
        StructureDirectCollectionFixture.assertDelivery(output);

        try (var sql = db.connect()) {
            String asset = " FROM " + db.table("asset");
            String marker = " FROM " + db.table("marker_tags") + " WHERE t_seq = 0";
            String code = " FROM " + db.table("noteentry_codes") + " WHERE codes = 'c'";
            String owner = scalar(sql, "SELECT t_id" + asset);
            assertEquals(scalar(sql, "SELECT t_id FROM " + db.table("marker")),
                    scalar(sql, "SELECT detailedmarker_details FROM " + db.table("detailedmarker_details") + " WHERE t_seq = 0"));
            String markerRow = scalar(sql, "SELECT t_id" + marker);
            String codeRow = scalar(sql, "SELECT t_id" + code);
            var update = Files.writeString(work.resolve("update.xtf"), Files.readString(fixture.delivery())
                    .replace("<Title>original</Title>", "<Title>updated</Title>")
                    .replace("<Tags>top</Tags>", "<Tags>changed</Tags>"));
            var invalid = Files.writeString(work.resolve("invalid.xtf"), Files.readString(update)
                    .replace("<Codes>c</Codes>", "<Codes>c</Codes><SingleCode>x</SingleCode><SingleCode>y</SingleCode>"));
            assertCliFailure(db, "update", MODEL, "structures", invalid, "Expected at most one");
            assertEquals(owner, scalar(sql, "SELECT t_id" + asset));
            assertEquals("original", scalar(sql, "SELECT title" + asset));
            assertEquals(markerRow, scalar(sql, "SELECT t_id" + marker));
            assertEquals("top", scalar(sql, "SELECT tags" + marker));
            assertEquals(codeRow, scalar(sql, "SELECT t_id" + code));

            assertCliSuccess(db, "update", MODEL, "structures", update);
            assertEquals(owner, scalar(sql, "SELECT t_id" + asset));
            assertEquals("updated", scalar(sql, "SELECT title" + asset));
            assertEquals("changed", scalar(sql, "SELECT tags" + marker));
            String plainNote = scalar(sql, "SELECT noteentry_codes" + code);
            execute(sql, "UPDATE " + db.table("taggednote_keywords") + " SET taggednote_keywords = " + plainNote);
            assertExportRejected(db, MODEL, "structures", output,
                    "Inconsistent direct collection owner or basket at " + MODEL + ".Data.TaggedNote.Keywords");
        }
    }
}
