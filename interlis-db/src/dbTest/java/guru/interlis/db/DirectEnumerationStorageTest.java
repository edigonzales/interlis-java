package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ModelFixtures.fixture;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class DirectEnumerationStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();
    private static final String MODEL = "EnumCollections24";

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void storesItfCodesInOwnerAndHelperColumns(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("enum-itf.gpkg"), backend);
        var model = fixture(work, "enum-collections/" + MODEL + ".ili");
        assertSchemaWithIdentityColumns(db, MODEL, model, "--create-enum-col-as-itf-code");
        assertCliSuccess(db, "import", MODEL, "original", fixture(work, "enum-collections/values.xtf"));
        try (var sql = db.connect()) {
            assertEquals("1", scalar(sql, "SELECT grades FROM " + db.table("asset_grades") + " WHERE t_seq=0"));
            assertEquals("0", scalar(sql, "SELECT grades FROM " + db.table("asset_grades") + " WHERE t_seq=1"));
            assertEquals("2", scalar(sql, "SELECT alignments FROM " + db.table("asset_alignments") + " WHERE t_seq=0"));
            assertEquals("2", scalar(sql, "SELECT singlegrade FROM " + db.table("asset") + " WHERE t_ili_tid='values'"));
            assertEquals("1", scalar(sql, "SELECT singlealignment FROM " + db.table("asset") + " WHERE t_ili_tid='values'"));
            assertNull(scalar(sql, "SELECT singlegrade FROM " + db.table("asset") + " WHERE t_ili_tid='empty'"));
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void writesSeparateLookupTablesForCollectionElementDomains(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("enum-lookup.gpkg"), backend);
        var model = fixture(work, "enum-collections/" + MODEL + ".ili");
        assertSchemaWithIdentityColumns(db, MODEL, model, "--create-enum-tabs");
        assertCliSuccess(db, "import", MODEL, "original", fixture(work, "enum-collections/values.xtf"));
        try (var sql = db.connect()) {
            assertEquals("Family.High", scalar(sql, "SELECT grades FROM " + db.table("asset_grades") + " WHERE t_seq=0"));
            assertEquals("High grade", scalar(sql, "SELECT dispname FROM " + db.table("grade") + " WHERE ilicode='Family.High'"));
            assertEquals("2", scalar(sql, "SELECT itfcode FROM " + db.table("halignment") + " WHERE ilicode='Right'"));
            assertEquals("1", scalar(sql, "SELECT itfcode FROM " + db.table("valignment") + " WHERE ilicode='Cap'"));
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void helperAndOwnerValuesReferenceTheStoredLookupIds(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("enum-ids.gpkg"), backend);
        var model = fixture(work, "enum-collections/" + MODEL + ".ili");
        assertSchemaWithIdentityColumns(db, MODEL, model, "--create-enum-tabs-with-id", "--create-fk");
        assertCliSuccess(db, "import", MODEL, "original", fixture(work, "enum-collections/values.xtf"));
        try (var sql = db.connect()) {
            String query = "SELECT e.ilicode FROM %s f JOIN %s e ON e.t_id=f.%s WHERE ";
            assertEquals("Family.High", scalar(sql, query.formatted(db.table("asset_grades"), db.table("grade"), "grades")
                    + "f.t_seq=0"));
            assertEquals("Family.Higher", scalar(sql, query.formatted(db.table("asset"), db.table("grade"), "singlegrade")
                    + "f.t_ili_tid='values'"));
            assertEquals("Right", scalar(sql, query.formatted(db.table("asset_alignments"), db.table("halignment"),
                    "alignments") + "f.t_seq=0"));
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void updatesTheLabelsOfCollectionElements(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("enum-labels.gpkg"), backend);
        var model = fixture(work, "enum-collections/" + MODEL + ".ili");
        assertSchemaWithIdentityColumns(db, MODEL, model, "--create-enum-txt-col");
        var input = fixture(work, "enum-collections/values.xtf");
        assertCliSuccess(db, "import", MODEL, "original", input);
        try (var sql = db.connect()) {
            String grade = "SELECT grades_txt FROM " + db.table("asset_grades") + " WHERE t_seq=0";
            assertEquals("High grade", scalar(sql, grade));
            assertEquals("Right", scalar(sql, "SELECT alignments_txt FROM " + db.table("asset_alignments") + " WHERE t_seq=0"));
            assertEquals("true", scalar(sql, "SELECT singleflag_txt FROM " + db.table("asset") + " WHERE t_ili_tid='values'"));

            var update = Files.writeString(work.resolve("update.xtf"),
                    Files.readString(input).replace("<Grades>Family.High</Grades>", "<Grades>Family.Higher</Grades>"));
            assertCliSuccess(db, "update", MODEL, "original", update);
            assertEquals("Family.Higher", scalar(sql, grade));
        }
    }
}
