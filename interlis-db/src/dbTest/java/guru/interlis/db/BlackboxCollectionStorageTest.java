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
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ScalarCollectionFixtures.MODEL;
import static guru.interlis.db.ScalarCollectionFixtures.assets;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class BlackboxCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void preservesEmptyBinaryElementsAndBoundsExportReads(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("binary.gpkg"), backend);
        var fixture = new ScalarCollectionFixtures(work);
        fixture.schema(db);
        var input = Files.writeString(work.resolve("empty-binary.xtf"), Files.readString(fixture.input)
                .replace("<Binaries>YQ==</Binaries>", "<Binaries/>")
                .replace("<SingleBinary>AAEC/w==</SingleBinary>", "<SingleBinary/>"));
        assertCliSuccess(db, "import", MODEL, "binary", input);
        var output = work.resolve("result.xtf");
        assertCliSuccess(db, "export", MODEL, "binary", output);

        var objects = assets(output, "fixture");
        assertEquals(List.of("AAEC/w==", ""), items(objects.get("fixture-data"), "Binaries"));
        assertEquals(List.of(""), items(objects.get("fixture-data"), "SingleBinary"));
        assertEquals(List.of(), items(objects.get("fixture-empty"), "SingleBinary"));
        try (var sql = db.connect()) {
            String length = db.postgis() ? "octet_length" : "length";
            assertEquals("0", scalar(sql, "SELECT " + length + "(singlebinary) FROM " + db.table("asset")
                    + " WHERE t_ili_tid='fixture-data'"));
            assertNull(scalar(sql, "SELECT singlebinary FROM " + db.table("asset")
                    + " WHERE t_ili_tid='fixture-empty'"));
            String large = db.postgis() ? "decode(repeat('00', 786433), 'hex')" : "zeroblob(786433)";
            execute(sql, "UPDATE " + db.table("asset_binaries") + " SET binaries=" + large + " WHERE t_seq=0");
            assertExportRejected(db, MODEL, "binary", output, "Oversized BLACKBOX BINARY");
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void preservesPublishedTransferWhenStoredXmlCannotBeExported(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("xml.gpkg"), backend);
        var fixture = new ScalarCollectionFixtures(work);
        fixture.schema(db);
        assertCliSuccess(db, "import", MODEL, "xml", fixture.input);
        var output = work.resolve("result.xtf");
        assertCliSuccess(db, "export", MODEL, "xml", output);

        try (var sql = db.connect()) {
            String oversized = db.postgis() ? "repeat('x', 1048577)::xml" : "printf('%01048577d', 0)";
            execute(sql, "UPDATE " + db.table("asset_xmlvalues") + " SET xmlvalues=" + oversized + " WHERE t_seq=0");
            assertExportRejected(db, MODEL, "xml", output, "Oversized BLACKBOX XML");
        }
    }
}
