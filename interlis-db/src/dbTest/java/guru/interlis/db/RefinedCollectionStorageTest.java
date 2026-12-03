package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.RefinedCollectionFixture.DERIVED;
import static guru.interlis.db.RefinedCollectionFixture.assertDelivery;
import static guru.interlis.db.SmartDirectCollectionFixtures.objectId;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class RefinedCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void rewritesBaseHelperRowsUsingRefinedValues(Backend backend) throws Exception {
        var fixture = RefinedCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("refined.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, DERIVED, fixture.derivedSource(), "--model-file", fixture.baseSource().toString());
        assertCliSuccess(db, "import", DERIVED, "refined", fixture.delivery());
        var update = Files.writeString(work.resolve("update.xtf"), Files.readString(fixture.delivery())
                .replace("<b:TagValues>second</b:TagValues><b:TagValues>second</b:TagValues>", "<b:TagValues>third</b:TagValues>")
                .replace("<b:StatusCodes>Two</b:StatusCodes><b:StatusCodes>One</b:StatusCodes>",
                        "<b:StatusCodes>One</b:StatusCodes><b:StatusCodes>Three</b:StatusCodes>"));
        try (var sql = db.connect()) {
            String owner = objectId(db, sql, "entry", "one");
            assertEquals(owner, scalar(sql, "SELECT DISTINCT entry_tagvalues FROM " + db.table("entry_tagvalues")));
            assertCliSuccess(db, "update", DERIVED, "refined", update);
            assertEquals(owner, objectId(db, sql, "entry", "one"));
            assertEquals("third", scalar(sql, "SELECT tagvalues FROM " + db.table("entry_tagvalues")
                    + " WHERE entry_tagvalues = " + owner));
            assertEquals("One", scalar(sql, "SELECT statuscodes FROM " + db.table("entry_statuscodes")
                    + " WHERE entry_statuscodes = " + owner + " AND t_seq = 0"));
            assertEquals("9007199254740993", scalar(sql, "SELECT totals FROM " + db.table("entry_totals")
                    + " WHERE entry_totals = " + owner + " AND t_seq = 0"));
            assertEquals("Three", scalar(sql, "SELECT statuscodes FROM " + db.table("entry_statuscodes")
                    + " WHERE entry_statuscodes = " + owner + " AND t_seq = 1"));
        }
        var output = work.resolve("refined-out.xtf");
        assertCliSuccess(db, "export", DERIVED, "refined", output);
        assertDelivery(output, List.of("third"), List.of("One", "Three"));
    }
}
