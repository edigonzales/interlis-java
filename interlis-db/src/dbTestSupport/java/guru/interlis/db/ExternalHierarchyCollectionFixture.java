package guru.interlis.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

record ExternalHierarchyCollectionFixture(Path source, Path both, Path catalog, Path owner) {
    static final String MODEL = "ExternalStructure24";

    static ExternalHierarchyCollectionFixture create(Path work) throws IOException {
        var model = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL ExternalStructure24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Catalog =
                    CLASS Target (ABSTRACT) = END Target;
                    CLASS CatOne EXTENDS Target = END CatOne;
                    CLASS CatTwo EXTENDS Target = END CatTwo;
                  END Catalog;
                  TOPIC Data =
                    DEPENDS ON ExternalStructure24.Catalog;
                    STRUCTURE Detail =
                      RemoteTargets : LIST OF REFERENCE TO (EXTERNAL) ExternalStructure24.Catalog.Target;
                      RestrictedTargets : BAG OF REFERENCE TO (EXTERNAL) ExternalStructure24.Catalog.Target
                        RESTRICTION (ExternalStructure24.Catalog.CatOne);
                      FirstTarget : BAG {0..1} OF REFERENCE TO (EXTERNAL) ExternalStructure24.Catalog.Target;
                    END Detail;
                    CLASS Source = Detail : Detail; END Source;
                  END Data;
                END ExternalStructure24.
                """);
        String catalog = """
                <Catalog i:bid="catalog-b"><CatOne i:tid="t1"/><CatTwo i:tid="t2"/></Catalog>
                """;
        String owner = """
                <Data i:bid="source-b"><Source i:tid="s"><Detail><Detail>
                  <RemoteTargets i:ref="t2"/><RemoteTargets i:ref="t1"/><RemoteTargets i:ref="t2"/>
                  <RestrictedTargets i:ref="t1"/><RestrictedTargets i:ref="t1"/><FirstTarget i:ref="t1"/>
                </Detail></Detail></Source></Data>
                """;
        return new ExternalHierarchyCollectionFixture(model,
                Files.writeString(work.resolve("both.xtf"), delivery(catalog + owner)),
                Files.writeString(work.resolve("catalog.xtf"), delivery(catalog)),
                Files.writeString(work.resolve("owner.xtf"), delivery(owner)));
    }

    private static String delivery(String baskets) {
        return """
                <i:transfer xmlns:i="http://www.interlis.ch/xtf/2.4/INTERLIS" xmlns="http://www.interlis.ch/xtf/2.4/ExternalStructure24">
                  <i:headersection><i:models><i:model>ExternalStructure24</i:model></i:models><i:sender>interop</i:sender></i:headersection>
                  <i:datasection>%s</i:datasection>
                </i:transfer>
                """.formatted(baskets);
    }
}
