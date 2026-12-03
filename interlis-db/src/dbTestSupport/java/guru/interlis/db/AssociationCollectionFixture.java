package guru.interlis.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;

record AssociationCollectionFixture(Path source, Path delivery) {
    static final String MODEL = "LinkCollections";

    static AssociationCollectionFixture create(Path work) throws IOException {
        var source = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL LinkCollections (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                    CLASS Owner = END Owner;
                    CLASS Item = END Item;
                    ASSOCIATION Pairing =
                      Origin -- {0..*} Owner;
                      Destination -- {0..*} Item;
                      Tags : LIST OF TEXT*20;
                      Note : BAG {0..1} OF TEXT*20;
                      Items : LIST OF REFERENCE TO Item;
                    END Pairing;
                    ASSOCIATION Placement =
                      Container -- {0..1} Owner;
                      Member -- {0..*} Item;
                      Notes : BAG OF TEXT*20;
                      SingleNote : LIST {0..1} OF TEXT*20;
                    END Placement;
                  END Data;
                END LinkCollections.
                """);
        var delivery = Files.writeString(work.resolve("input.xtf"), referenceDatasetFixture(MODEL, 24, "links", """
                <Pairing><Origin i:ref="a"/><Destination i:ref="b"/>
                  <Tags>second</Tags><Tags>first</Tags><Note>note</Note>
                  <Items i:ref="c"/><Items i:ref="b"/><Items i:ref="c"/>
                </Pairing>
                <Pairing><Origin i:ref="a"/><Destination i:ref="c"/><Tags>other</Tags></Pairing>
                <Owner i:tid="a"/>
                <Item i:tid="b"><Container i:ref="a"><Placement>
                  <Notes>twice</Notes><Notes>twice</Notes>
                </Placement></Container></Item>
                <Item i:tid="c"><Container i:ref="a"/></Item>
                <Item i:tid="d"/>
                """));
        return new AssociationCollectionFixture(source, delivery);
    }
}
