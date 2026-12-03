package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static guru.interlis.db.ScalarCollectionFixtures.references;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

record CollectionIdentityFixture(String model, Path source, Path delivery) {
    static CollectionIdentityFixture create(Path work, boolean stable) throws Exception {
        String model = stable ? "CollectionOid24" : "CollectionIdentity24";
        var source = Files.writeString(work.resolve(model + ".ili"), """
                INTERLIS 2.4;
                MODEL %s (en) AT "https://example.org/interlis/db" VERSION "1" =
                  %s
                  TOPIC Data =
                    %s
                    CLASS Target =
                      Label : TEXT*20;
                    END Target;
                    CLASS Asset =
                      Notes : LIST OF TEXT*20;
                      Links : LIST OF REFERENCE TO Target;
                    END Asset;
                  END Data;
                END %s.
                """.formatted(model, stable ? "DOMAIN TextId = OID TEXT*40;" : "",
                stable ? "BASKET OID AS " + model + ".TextId; OID AS " + model + ".TextId;" : "", model));
        return new CollectionIdentityFixture(model, source, data(work, model, "initial", "before", "after"));
    }

    static Path data(Path work, String model, String filename, String first, String second) throws Exception {
        return Files.writeString(work.resolve(filename + ".xtf"), referenceDatasetFixture(model, 24, "fixture-basket", """
                <Asset i:tid="asset"><Notes>%s</Notes><Notes>%s</Notes><Links i:ref="target"/><Links i:ref="target"/></Asset>
                <Target i:tid="target"><Label>destination</Label></Target>
                """.formatted(first, second)));
    }

    void schema(Target db, boolean basket, boolean tid) {
        var options = new ArrayList<>(List.of("--create-fk"));
        if (basket) options.add("--create-basket-col");
        if (tid) options.add("--create-tid-col");
        assertCliSuccess(db, "schemaimport", model, null, source, options.toArray(String[]::new));
    }

    void assertTransfer(Path path, boolean generatedTids, List<String> notes) throws Exception {
        var baskets = children(readDataSection(path, 24));
        assertEquals(1, baskets.size());
        var rows = children(baskets.getFirst());
        assertEquals(2, rows.size());
        var target = row(rows, "Target");
        var asset = row(rows, "Asset");
        assertEquals(List.of("destination"), items(target, "Label"));
        assertEquals(notes, items(asset, "Notes"));
        String tid = id(target, 24, "tid");
        assertFalse(tid.isEmpty());
        if (generatedTids) assertNotEquals("target", tid);
        else assertEquals("target", tid);
        assertEquals(List.of(tid, tid), references(asset, "Links"));
    }

    private static Element row(List<Element> rows, String name) {
        return rows.stream().filter(row -> row.getLocalName().equals(name)).findFirst().orElseThrow();
    }
}
