package guru.interlis.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;

record ReferenceOwnerCollectionFixture(String model, Path source, Path delivery) {
    static ReferenceOwnerCollectionFixture hierarchy(Path work) throws IOException {
        return create(work, "HierarchyOwner24", """
                CLASS Target = END Target;
                CLASS Parent (ABSTRACT) =
                  LocalTargets : LIST OF REFERENCE TO Target;
                  FirstTarget : BAG {0..1} OF REFERENCE TO Target;
                END Parent;
                CLASS Leaf EXTENDS Parent =
                  OwnTargets : BAG OF REFERENCE TO Target;
                END Leaf;
                """, """
                <Leaf i:tid="s"><LocalTargets i:ref="t2"/><LocalTargets i:ref="t1"/><LocalTargets i:ref="t2"/>
                  <FirstTarget i:ref="t1"/><OwnTargets i:ref="t2"/><OwnTargets i:ref="t2"/></Leaf>
                <Target i:tid="t1"/><Target i:tid="t2"/>
                """);
    }

    static ReferenceOwnerCollectionFixture structures(Path work) throws IOException {
        return create(work, "StructureOwner24", """
                CLASS Target = END Target;
                STRUCTURE Details =
                  LocalTargets : LIST OF REFERENCE TO Target;
                  FirstTarget : BAG {0..1} OF REFERENCE TO Target;
                END Details;
                STRUCTURE SpecialDetails EXTENDS Details =
                  Label : TEXT*20;
                END SpecialDetails;
                STRUCTURE Wrapped =
                  Child : Details;
                END Wrapped;
                CLASS Source =
                  Info : LIST OF Wrapped;
                END Source;
                """, """
                <Source i:tid="s">
                  <Info><Wrapped><Child><SpecialDetails>
                    <LocalTargets i:ref="t2"/><LocalTargets i:ref="t1"/><FirstTarget i:ref="t1"/><Label>special</Label>
                  </SpecialDetails></Child></Wrapped></Info>
                  <Info><Wrapped><Child><Details>
                    <LocalTargets i:ref="t1"/><LocalTargets i:ref="t1"/>
                  </Details></Child></Wrapped></Info>
                </Source>
                <Target i:tid="t1"/><Target i:tid="t2"/>
                """);
    }

    private static ReferenceOwnerCollectionFixture create(Path work, String model, String definitions, String objects)
            throws IOException {
        var source = Files.writeString(work.resolve(model + ".ili"), """
                INTERLIS 2.4;
                MODEL %s (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                %s
                  END Data;
                END %s.
                """.formatted(model, definitions.indent(4), model));
        var delivery = Files.writeString(work.resolve(model + ".xtf"),
                referenceDatasetFixture(model, 24, "source-b", objects));
        return new ReferenceOwnerCollectionFixture(model, source, delivery);
    }
}
