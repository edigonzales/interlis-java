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

record LocalTargetCollectionFixture(Path model, Path source) {
    static final String MODEL = "LocalTargetCollections24";

    static LocalTargetCollectionFixture create(Path work) throws Exception {
        var model = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL LocalTargetCollections24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                    CLASS Provider =
                    END Provider;
                    CLASS Asset =
                      Links : LIST OF REFERENCE TO Provider;
                      Link : BAG {0..1} OF REFERENCE TO Provider;
                    END Asset;
                  END Data;
                END LocalTargetCollections24.
                """);
        return new LocalTargetCollectionFixture(model, data(work, "local"));
    }

    static Path data(Path work, String prefix) throws Exception {
        return Files.writeString(work.resolve(prefix + ".xtf"), referenceDatasetFixture(MODEL, 24, prefix + "-basket", """
                <Asset i:tid="%1$s-asset"><Links i:ref="%1$s-b"/><Links i:ref="%1$s-a"/><Links i:ref="%1$s-b"/><Link i:ref="%1$s-a"/></Asset>
                <Asset i:tid="%1$s-empty"/>
                <Provider i:tid="%1$s-a"/>
                <Provider i:tid="%1$s-b"/>
                """.formatted(prefix)));
    }

    void schema(Target db, String profile) {
        assertSchemaWithIdentityColumns(db, MODEL, model, "--inheritance", profile, "--create-fk");
    }

    static void assertTransfer(Path path) throws Exception {
        var rows = children(basket(readDataSection(path, 24), 24, MODEL + ".Data", "local-basket"));
        assertEquals(List.of("local-a", "local-asset", "local-b", "local-empty"),
                rows.stream().map(row -> id(row, 24, "tid")).sorted().toList());
        var owner = rows.stream().filter(row -> id(row, 24, "tid").equals("local-asset")).findFirst().orElseThrow();
        var empty = rows.stream().filter(row -> id(row, 24, "tid").equals("local-empty")).findFirst().orElseThrow();
        assertEquals(List.of("local-b", "local-a", "local-b"), references(owner, "Links"));
        assertEquals(List.of("local-a"), references(owner, "Link"));
        assertEquals(List.of(), children(empty));
    }
}
