package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ScalarCollectionFixtures.references;
import static org.junit.jupiter.api.Assertions.assertEquals;

record SelfCollectionFixture(Path model, Path source) {
    static final String MODEL = "SelfCollection24";

    static SelfCollectionFixture create(Path work) throws Exception {
        var model = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL SelfCollection24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                    CLASS Node =
                      Link : LIST {0..1} OF REFERENCE TO Node;
                    END Node;
                  END Data;
                END SelfCollection24.
                """);
        var source = Files.writeString(work.resolve("self-collection.xtf"), referenceDatasetFixture(MODEL, 24, "self-basket", """
                <Node i:tid="first"><Link i:ref="second"/></Node>
                <Node i:tid="second"><Link i:ref="second"/></Node>
                <Node i:tid="empty"/>
                """));
        return new SelfCollectionFixture(model, source);
    }

    void schema(Target db) {
        assertSchemaWithIdentityColumns(db, MODEL, model, "--create-fk");
    }

    static void assertTransfer(Path path) throws Exception {
        var rows = children(basket(readDataSection(path, 24), 24, MODEL + ".Data", "self-basket"));
        assertEquals(List.of("empty", "first", "second"), rows.stream().map(row -> id(row, 24, "tid")).sorted().toList());
        for (var row : rows) {
            var tid = id(row, 24, "tid");
            assertEquals(tid.equals("empty") ? List.of() : List.of("second"), references(row, "Link"), tid);
        }
    }
}
