package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;

record StrictCollectionFixture(Path model, Path source) {
    static final String MODEL = "StrictCollection24";

    static StrictCollectionFixture create(Path work) throws Exception {
        var model = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL StrictCollection24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                    STRUCTURE Detail =
                      Tags : BAG {1..*} OF TEXT*20;
                      Mark : LIST {1} OF TEXT*20;
                    END Detail;
                    CLASS Asset =
                      Codes : LIST {2..*} OF 0..999;
                      Code : LIST {1} OF 0..999;
                      Flags : BAG OF BOOLEAN;
                      DetailValue : Detail;
                    END Asset;
                  END Data;
                END StrictCollection24.
                """);
        var source = Files.writeString(work.resolve("strict.xtf"), referenceDatasetFixture(MODEL, 24, "strict-basket", """
                <Asset i:tid="owner">
                  <Codes>10</Codes><Codes>2</Codes><Code>42</Code>
                  <DetailValue><Detail><Tags>tag</Tags><Tags>tag</Tags><Mark>selected</Mark></Detail></DetailValue>
                </Asset>
                """));
        return new StrictCollectionFixture(model, source);
    }

    void schema(Target db) {
        assertSchemaWithIdentityColumns(db, MODEL, model, "--sql-not-null", "--create-fk");
    }

    static void assertTransfer(Path path) throws Exception {
        var rows = children(basket(readDataSection(path, 24), 24, MODEL + ".Data", "strict-basket"));
        assertEquals(1, rows.size());
        var asset = rows.getFirst();
        assertEquals(List.of("10", "2"), items(asset, "Codes"));
        assertEquals(List.of("42"), items(asset, "Code"));
        assertEquals(List.of(), items(asset, "Flags"));
        var detail = child(child(asset, "DetailValue"), "Detail");
        assertEquals(List.of("tag", "tag"), items(detail, "Tags"));
        assertEquals(List.of("selected"), items(detail, "Mark"));
    }
}
