package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.AssociationCollectionFixture.MODEL;
import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class AssociationCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void helpersBelongToIndividualLinkRows(Backend backend) throws Exception {
        var fixture = AssociationCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("association-collections.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.source(), "--create-fk");
        var input = Files.readString(fixture.delivery());
        var missingTarget = Files.writeString(work.resolve("invalid.xtf"),
                input.replace("<Items i:ref=\"b\"/>", "<Items i:ref=\"missing\"/>"));
        assertCliFailure(db, "import", MODEL, "links", missingTarget, "missing");
        try (var sql = db.connect()) {
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("pairing_tags")));
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("pairing")));
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("t_ili2db_dataset")));
        }

        assertCliSuccess(db, "import", MODEL, "links", fixture.delivery());
        try (var sql = db.connect()) {
            String tags = db.table("pairing_tags");
            assertEquals("2", scalar(sql, "SELECT count(DISTINCT pairing_tags) FROM " + tags));
            assertEquals("first", scalar(sql, "SELECT tags FROM " + tags + " WHERE t_seq = 1"));
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("placement_notes") + " n JOIN "
                    + db.table("placement") + " l ON l.t_id = n.placement_notes JOIN "
                    + db.table("item") + " i ON l.amember = i.t_id WHERE i.t_ili_tid = 'b' AND n.notes = 'twice'"));
        }

        var updated = Files.writeString(work.resolve("updated.xtf"), input.replace("<Tags>first</Tags>", ""));
        assertCliSuccess(db, "update", MODEL, "links", updated);
        try (var sql = db.connect()) {
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("pairing_tags")));
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + db.table("pairing_items")));
        }
    }
    @ParameterizedTest
    @EnumSource(Backend.class)
    void structuresUseLinkRowsAndAreReplacedOnUpdate(Backend backend) throws Exception {
        var fixture = AssociationStructureFixture.create(work, 24);
        var db = POSTGIS.target(work.resolve("association-structures.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.model(), fixture.source(), "--create-fk");
        assertCliSuccess(db, "import", fixture.model(), "links", fixture.delivery());
        try (var sql = db.connect()) {
            var entries = db.table("entry");
            assertEquals("first", scalar(sql, "SELECT e.label FROM " + entries + " e JOIN "
                    + db.table("pairing") + " l ON l.t_id = e.pairing_tags WHERE e.t_seq = 1"));
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + entries + " e JOIN "
                    + db.table("placement") + " l ON l.t_id = e.placement_notes WHERE e.label = 'twice'"));
        }

        var updated = Files.writeString(work.resolve("shortened.xtf"), Files.readString(fixture.delivery())
                .replace("<Entry><Label>first</Label></Entry>", ""));
        assertCliSuccess(db, "update", fixture.model(), "links", updated);
        try (var sql = db.connect()) {
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + db.table("entry")));
        }
    }
    @ParameterizedTest
    @EnumSource(Backend.class)
    void geometryHelperTracksEmbeddedLinkReplacement(Backend backend) throws Exception {
        var fixture = AssociationCollectionFixture.geometries(work);
        var db = POSTGIS.target(work.resolve("link-geometries.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.source(), db.postgis()
                ? new String[] {"--one-geom-per-table", "--create-geom-index"} : new String[] {"--create-geom-index"});
        assertCliSuccess(db, "import", MODEL, "links", fixture.delivery());
        String geometryTable = db.table("placement_surveyed");
        String hits = db.postgis()
                ? "SELECT count(*) FROM " + geometryTable
                    + " WHERE surveyed && ST_MakeEnvelope(2600003,1199999,2600005,1200001,2056)"
                : "SELECT count(*) FROM rtree_placement_surveyed_surveyed WHERE minx <= 2600004 AND maxx >= 2600004";
        try (var sql = db.connect()) {
            assertEquals(scalar(sql, "SELECT t_id FROM " + db.table("placement")),
                    scalar(sql, "SELECT t_id FROM " + geometryTable + " WHERE surveyed IS NOT NULL"));
            assertEquals("1", scalar(sql, hits));
        }
        var shortened = Files.writeString(work.resolve("geometry-update.xtf"), Files.readString(fixture.delivery())
                .replaceFirst("(?s)<Surveyed>(?:(?!</Surveyed>).)*2600004\\.000.*?</Surveyed>", ""));
        assertCliSuccess(db, "update", MODEL, "links", shortened);
        try (var sql = db.connect()) {
            assertEquals("0", scalar(sql, hits));
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + geometryTable + " WHERE surveyed IS NULL"));
        }
    }
}
