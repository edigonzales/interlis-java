package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.w3c.dom.Element;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.InteropCommands.assertSharedIds;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ScalarCollectionFixtures.MODEL;
import static guru.interlis.db.ScalarCollectionFixtures.decimals;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static guru.interlis.db.ScalarCollectionFixtures.references;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ScalarCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();
    private static final SingleValues IMPORTED = new SingleValues("original", "false", "0", "Family.High",
            "9007199254740997", "1.250", "2024-02-29", "0007", "00:00:00.000", "2024-02-29T10:11:12.120",
            "fixture-a", "fixture-c");

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = new ScalarCollectionFixtures(work);
        var baseline = new TestDatabase(work, postgres, "scalar_collection_reference");
        var own = baseline.peer("scalar_collection_native");
        var reference = new ReferenceTool(work, baseline.postgis(), "UTC");
        schema(reference, baseline, work, MODEL, "newClass", "--createFk");
        fixture.schema(own);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        importDataset(reference, baseline, "original", fixture.input);
        try (var sql = baseline.connect()) {
            fixture.assertStoredCollections(baseline, sql, "fixture", false);
        }
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", MODEL, "original", nativeExport);
        assertSingleValues(fixture.assertDelivery(nativeExport, "fixture", false), IMPORTED);

        assertCliSuccess(own, "import", MODEL, "original", fixture.input);
        try (var sql = own.connect()) {
            fixture.assertStoredCollections(own, sql, "fixture", false);
        }
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "original", referenceExport);
        assertSingleValues(fixture.assertDelivery(referenceExport, "fixture", false), IMPORTED);

        assertCliSuccess(baseline, "update", MODEL, "original", fixture.update);
        var updatedExport = work.resolve("updated-export.xtf");
        exportDataset(reference, baseline, "original", updatedExport);
        assertSingleValues(fixture.assertDelivery(updatedExport, "fixture", true),
                new SingleValues("native", "true", "20", null, null, "-0.125", "2000-02-29", null,
                        "12:30:15.125", null, "fixture-b", null));

        var referenceUpdate = fixture(work, "scalar-collections/scalar-collections-reference-update.xtf");
        reference.run(baseline, "%ILI_FROM_DB", "--update", "--dataset", "original", "--importBid", "--importTid",
                referenceUpdate.toString());
        var afterReferenceUpdate = work.resolve("after-reference-update.xtf");
        assertCliSuccess(baseline, "export", MODEL, "original", afterReferenceUpdate);
        assertSingleValues(fixture.assertDelivery(afterReferenceUpdate, "fixture", true),
                new SingleValues(null, "false", "0", "Family.Higher", "-9007199254740997", null, null, "0009",
                        null, "2023-12-31T23:59:59.999", null, "fixture-b"));

        var additional = fixture.copyDelivery(work.resolve("additional.xtf"), "additional");
        importDataset(reference, own, "additional", additional);
        try (var sql = own.connect()) {
            fixture.assertStoredCollections(own, sql, "additional", false);
            fixture.assertStoredCollections(own, sql, "fixture", false);
        }
        assertSharedIds(own, 150, "asset", "target", "asset_labels", "asset_remarks", "asset_flags", "asset_scores",
                "asset_grades", "asset_widenumbers", "asset_fixednumbers", "asset_calendardates", "asset_ticketcodes",
                "asset_clockvalues", "asset_stampvalues", "asset_classes", "asset_structures", "asset_properties",
                "asset_uuids", "asset_numberkeys", "asset_textkeys",
                "asset_horizontalvalues", "asset_verticalvalues",
                "asset_binaries",
                "asset_xmlvalues", "asset_gradenodes", "asset_links", "asset_related");
    }

    private record SingleValues(String label, String flag, String score, String grade,
                                String wide, String fixed, String date, String ticket, String clock, String stamp,
                                String link, String related) { }

    private static void assertSingleValues(Element asset, SingleValues expected) {
        assertEquals(single(expected.label()), items(asset, "SingleLabel"), "SingleLabel");
        assertEquals(single(expected.flag()), items(asset, "SingleFlag"), "SingleFlag");
        assertEquals(single(expected.score()), items(asset, "SingleScore"), "SingleScore");
        assertEquals(single(expected.grade()), items(asset, "SingleGrade"), "SingleGrade");
        assertEquals(single(expected.wide()), items(asset, "SingleWide"), "SingleWide");
        assertEquals(decimals(single(expected.fixed())), decimals(items(asset, "SingleFixed")), "SingleFixed");
        assertEquals(single(expected.date()), items(asset, "SingleDate"), "SingleDate");
        assertEquals(single(expected.ticket()), items(asset, "SingleTicket"), "SingleTicket");
        assertEquals(single(expected.clock()), items(asset, "SingleClock"), "SingleClock");
        assertEquals(single(expected.stamp()), items(asset, "SingleStamp"), "SingleStamp");
        assertEquals(single(expected.link()), references(asset, "SingleLink"), "SingleLink");
        assertEquals(single(expected.related()), references(asset, "SingleRelated"), "SingleRelated");
    }

    private static List<String> single(String value) {
        return value == null ? List.of() : List.of(value);
    }
}
