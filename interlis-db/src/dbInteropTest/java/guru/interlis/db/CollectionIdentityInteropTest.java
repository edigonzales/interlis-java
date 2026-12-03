package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

final class CollectionIdentityInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackageWithoutTid() throws Exception { exchange(null, true, false); }
    @Test void postgisWithoutTid() throws Exception { exchange(POSTGIS.container(), true, false); }
    @Test void geoPackageWithoutBasket() throws Exception { exchange(null, false, true); }
    @Test void postgisWithoutBasket() throws Exception { exchange(POSTGIS.container(), false, true); }
    @Test void geoPackageWithoutIdentityColumns() throws Exception { exchange(null, false, false); }
    @Test void postgisWithoutIdentityColumns() throws Exception { exchange(POSTGIS.container(), false, false); }

    private void exchange(PostgreSQLContainer postgres, boolean basket, boolean tid) throws Exception {
        var fixture = CollectionIdentityFixture.create(work, false);
        var baseline = new TestDatabase(work, postgres, "collection_identity_ref_" + basket + "_" + tid);
        var own = baseline.peer("collection_identity_native_" + basket + "_" + tid);
        var reference = new ReferenceTool(work, baseline.postgis());
        var options = new ArrayList<>(List.of("--schemaimport", "--noSmartMapping", "--sqlEnableNull",
                "--defaultSrsAuth", "EPSG", "--defaultSrsCode", "2056", "--createFk"));
        if (basket) options.add("--createBasketCol");
        if (tid) options.add("--createTidCol");
        options.add(fixture.source().toString());
        reference.run(baseline, work.toString(), options.toArray(String[]::new));
        fixture.schema(own, basket, tid);
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
        }

        var importing = new ArrayList<>(List.of("--import", "--importBid"));
        var exporting = new ArrayList<>(List.of("--export", "--models", fixture.model()));
        if (tid) {
            importing.add("--importTid");
            exporting.add("--exportTid");
        }
        String dataset = basket ? "assets" : null;
        if (basket) {
            importing.addAll(List.of("--dataset", dataset));
            exporting.addAll(List.of("--dataset", dataset));
        }

        importing.add(fixture.delivery().toString());
        reference.run(baseline, "%ILI_FROM_DB", importing.toArray(String[]::new));
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", fixture.model(), dataset, nativeExport);
        fixture.assertTransfer(nativeExport, !tid, List.of("before", "after"));

        assertCliSuccess(own, "import", fixture.model(), dataset, fixture.delivery());
        var referenceExport = work.resolve("reference-export.xtf");
        exporting.add(referenceExport.toString());
        reference.run(own, "%ILI_FROM_DB", exporting.toArray(String[]::new));
        fixture.assertTransfer(referenceExport, !tid, List.of("before", "after"));
        if (!basket) {
            assertGeneratedBasket(nativeExport);
            assertGeneratedBasket(referenceExport);
        }
    }

    private static void assertGeneratedBasket(Path output) throws Exception {
        var baskets = children(readDataSection(output, 24));
        assertEquals(1, baskets.size());
        assertEquals("Data", baskets.getFirst().getLocalName());
        assertFalse(id(baskets.getFirst(), 24, "bid").isEmpty());
        assertNotEquals("fixture-basket", id(baskets.getFirst(), 24, "bid"));
    }
}
