package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class CollectionIdentityInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackageWithoutTid() throws Exception { exchangeWithoutTid(null); }
    @Test void postgisWithoutTid() throws Exception { exchangeWithoutTid(POSTGIS.container()); }

    private void exchangeWithoutTid(PostgreSQLContainer postgres) throws Exception {
        var fixture = CollectionIdentityFixture.create(work, false);
        var baseline = new TestDatabase(work, postgres, "collection_without_tid_ref");
        var own = baseline.peer("collection_without_tid_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        reference.run(baseline, work.toString(), "--schemaimport", "--noSmartMapping", "--sqlEnableNull", "--createBasketCol",
                "--defaultSrsAuth", "EPSG", "--defaultSrsCode", "2056", "--createFk", fixture.source().toString());
        fixture.schema(own, true);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        reference.run(baseline, "%ILI_FROM_DB", "--import", "--dataset", "assets", "--importBid", fixture.delivery().toString());
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", fixture.model(), "assets", nativeExport);
        fixture.assertTransfer(nativeExport, true, List.of("before", "after"));

        assertCliSuccess(own, "import", fixture.model(), "assets", fixture.delivery());
        var referenceExport = work.resolve("reference-export.xtf");
        reference.run(own, "%ILI_FROM_DB", "--export", "--dataset", "assets", referenceExport.toString());
        fixture.assertTransfer(referenceExport, true, List.of("before", "after"));
    }
}
