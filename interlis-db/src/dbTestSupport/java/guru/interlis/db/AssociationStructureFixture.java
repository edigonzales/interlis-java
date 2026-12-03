package guru.interlis.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;

record AssociationStructureFixture(String model, Path source, Path delivery) {
    static AssociationStructureFixture create(Path work, int version) throws IOException {
        String name = "AssociationStructures" + version;
        var source = Files.writeString(work.resolve(name + ".ili"), """
                INTERLIS 2.%d;
                MODEL %s (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                    CLASS Owner = END Owner;
                    CLASS Item = END Item;
                    STRUCTURE Entry = Label : TEXT*20; END Entry;
                    ASSOCIATION Pairing =
                      Origin -- {0..*} Owner;
                      Destination -- {0..*} Item;
                      Tags : LIST OF Entry;
                    END Pairing;
                    ASSOCIATION Placement =
                      Container -- {0..1} Owner;
                      Member -- {0..*} Item;
                      Notes : BAG OF Entry;
                    END Placement;
                  END Data;
                END %s.
                """.formatted(version - 20, name, name));
        String objects = """
                <Pairing><Origin i:ref="a"/><Destination i:ref="b"/>
                  <Tags><Entry><Label>second</Label></Entry><Entry><Label>first</Label></Entry></Tags>
                </Pairing>
                <Owner i:tid="a"/>
                <Item i:tid="b"><Container i:ref="a"><Placement>
                  <Notes><Entry><Label>twice</Label></Entry><Entry><Label>twice</Label></Entry></Notes>
                </Placement></Container></Item>
                """;
        if (version == 23) {
            for (String type : new String[] {"Pairing", "Owner", "Item", "Placement", "Entry"}) {
                objects = objects.replace("<" + type, "<" + name + ".Data." + type)
                        .replace("</" + type, "</" + name + ".Data." + type);
            }
            objects = objects.replace("i:ref", "REF").replace("i:tid", "TID");
        }
        var delivery = Files.writeString(work.resolve("structures.xtf"),
                referenceDatasetFixture(name, version, "links", objects));
        return new AssociationStructureFixture(name, source, delivery);
    }
}
