package guru.interlis.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

record ExternalArrayFixture(Path source, Path combined, Path owner, Path catalogue) {
    static final String MODEL = "ExternalArrays24";
    static final String FIRST = "c3ee0960-5285-41c1-b0da-d0c4e643186e";
    static final String SECOND = "79a11e73-5da2-4f23-821d-abf768a0a4b8";

    static ExternalArrayFixture create(Path work) throws IOException {
        var source = Files.writeString(work.resolve(MODEL + ".ili"), """
                INTERLIS 2.4;
                MODEL ExternalArrays24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Catalogue =
                    CLASS Target =
                      OID AS INTERLIS.UUIDOID;
                    END Target;
                  END Catalogue;
                  TOPIC Data =
                    DEPENDS ON ExternalArrays24.Catalogue;
                    CLASS Asset =
                      !!@ili2db.mapping=ARRAY
                      Links : LIST OF REFERENCE TO (EXTERNAL) ExternalArrays24.Catalogue.Target;
                      !!@ili2db.mapping=ARRAY
                      Related : BAG OF REFERENCE TO (EXTERNAL) ExternalArrays24.Catalogue.Target;
                    END Asset;
                  END Data;
                END ExternalArrays24.
                """);
        String owner = """
                <Data i:bid="source-b"><Asset i:tid="source">
                  <Links i:ref="%2$s"/><Links i:ref="%1$s"/><Links i:ref="%2$s"/>
                  <Related i:ref="%1$s"/><Related i:ref="%1$s"/>
                </Asset><Asset i:tid="empty"/></Data>
                """.formatted(FIRST, SECOND);
        String catalogue = """
                <Catalogue i:bid="catalogue-b">
                  <Target i:tid="%s"/><Target i:tid="%s"/>
                </Catalogue>
                """.formatted(FIRST, SECOND);
        return new ExternalArrayFixture(source, write(work.resolve("combined.xtf"), owner + catalogue),
                write(work.resolve("owner.xtf"), owner), write(work.resolve("catalogue.xtf"), catalogue));
    }

    private static Path write(Path file, String baskets) throws IOException {
        return Files.writeString(file, """
                <i:transfer xmlns:i="http://www.interlis.ch/xtf/2.4/INTERLIS" xmlns="http://www.interlis.ch/xtf/2.4/ExternalArrays24">
                  <i:headersection><i:models><i:model>ExternalArrays24</i:model></i:models><i:sender>interop</i:sender></i:headersection>
                  <i:datasection>%s</i:datasection>
                </i:transfer>
                """.formatted(baskets));
    }
}
