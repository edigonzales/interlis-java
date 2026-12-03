package guru.interlis.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;

record ExpandedCollectionFixture(Path source, Path delivery) {
    static final String MODEL = "ExpandedCollections24";

    static ExpandedCollectionFixture create(Path work) throws IOException {
        var model = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL ExpandedCollections24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  DOMAIN Code = (One, Two);
                  TOPIC Data =
                    CLASS Target = END Target;
                    CLASS Asset =
                      !!@ili2db.mapping=EXPAND
                      Tags : LIST {0..3} OF TEXT*20;
                      !!@ili2db.mapping=EXPAND
                      Codes : BAG {0..3} OF Code;
                      !!@ili2db.mapping=EXPAND
                      Count : LIST {0..1} OF 0 .. 100;
                      !!@ili2db.mapping=EXPAND
                      Links : LIST {0..3} OF REFERENCE TO Target;
                      !!@ili2db.mapping=EXPAND
                      Related : BAG {0..3} OF REFERENCE TO Target;
                    END Asset;
                  END Data;
                END ExpandedCollections24.
                """);
        var delivery = Files.writeString(work.resolve("expanded.xtf"), referenceDatasetFixture(MODEL, 24, "expanded-b", """
                <Asset i:tid="one">
                  <Tags>second</Tags><Tags>first</Tags><Codes>Two</Codes><Codes>One</Codes><Codes>Two</Codes>
                  <Count>18</Count>
                  <Links i:ref="b"/><Links i:ref="a"/><Links i:ref="b"/>
                  <Related i:ref="a"/><Related i:ref="a"/>
                </Asset>
                <Asset i:tid="empty"/>
                <Target i:tid="a"/><Target i:tid="b"/>
                """));
        return new ExpandedCollectionFixture(model, delivery);
    }
}
