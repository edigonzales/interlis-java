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

record PolymorphicCollectionFixture(Path model, Path source) {
    static final String MODEL = "PolymorphicCollection24";

    static PolymorphicCollectionFixture create(Path work) throws Exception {
        var model = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL PolymorphicCollection24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                    CLASS Instrument (ABSTRACT) =
                      Label : TEXT*40;
                    END Instrument;
                    CLASS Gauge EXTENDS Instrument =
                    END Gauge;
                    CLASS Meter EXTENDS Instrument =
                    END Meter;
                    CLASS Asset =
                      Links : LIST OF REFERENCE TO Instrument;
                      Limited : BAG OF REFERENCE TO Instrument RESTRICTION (Meter);
                      Link : BAG {0..1} OF REFERENCE TO Instrument;
                    END Asset;
                  END Data;
                END PolymorphicCollection24.
                """);
        return new PolymorphicCollectionFixture(model, delivery(work, "targets", "gauge"));
    }

    static Path delivery(Path work, String file, String firstTarget) throws Exception {
        return Files.writeString(work.resolve(file + ".xtf"), referenceDatasetFixture(MODEL, 24, "fixture-basket", """
                <Asset i:tid="owner"><Links i:ref="%s"/><Links i:ref="meter"/><Links i:ref="gauge"/>
                  <Limited i:ref="meter"/><Limited i:ref="meter"/><Link i:ref="gauge"/></Asset>
                <Gauge i:tid="gauge"><Label>gauge</Label></Gauge>
                <Meter i:tid="meter"><Label>meter</Label></Meter>
                <Asset i:tid="empty"/>
                """.formatted(firstTarget)));
    }

    void schema(Target db, String profile) {
        if (profile.equals("newClass")) {
            assertSchemaWithIdentityColumns(db, MODEL, model, "--create-fk");
        } else {
            assertSchemaWithIdentityColumns(db, MODEL, model, "--inheritance", profile, "--create-fk");
        }
    }

    static void assertTransfer(Path path) throws Exception {
        var rows = children(basket(readDataSection(path, 24), 24, MODEL + ".Data", "fixture-basket"));
        assertEquals(List.of("empty", "gauge", "meter", "owner"),
                rows.stream().map(row -> id(row, 24, "tid")).sorted().toList());
        var owner = rows.stream().filter(row -> id(row, 24, "tid").equals("owner")).findFirst().orElseThrow();
        var empty = rows.stream().filter(row -> id(row, 24, "tid").equals("empty")).findFirst().orElseThrow();
        assertEquals(List.of("gauge", "meter", "gauge"), references(owner, "Links"));
        assertEquals(List.of("meter", "meter"), references(owner, "Limited"));
        assertEquals(List.of("gauge"), references(owner, "Link"));
        assertEquals(List.of(), children(empty));
    }
}
