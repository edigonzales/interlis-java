package guru.interlis.repository;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepositoryIndexReaderTest {
    private static final RepositoryBase BASE =
            new RepositoryBase(URI.create("https://models.example/repo/"));

    private static final String INDEX = """
            <?xml version="1.0" encoding="UTF-8"?>
            <TRANSFER xmlns="http://www.interlis.ch/INTERLIS2.3">
              <DATASECTION>
                <IliRepository20.RepositoryIndex BID="b1">
                  <IliRepository20.RepositoryIndex.ModelMetadata TID="1">
                    <Name>Alpha</Name>
                    <SchemaLanguage>ili2_4</SchemaLanguage>
                    <File>models/Alpha.ili</File>
                    <Version>2024-01-01</Version>
                    <md5>abc</md5>
                  </IliRepository20.RepositoryIndex.ModelMetadata>
                  <IliRepository20.RepositoryIndex.ModelMetadata TID="2">
                    <Name>Beta</Name>
                    <SchemaLanguage>ili2_3</SchemaLanguage>
                    <File>models/nested/Beta.ili</File>
                    <Version>1</Version>
                  </IliRepository20.RepositoryIndex.ModelMetadata>
                </IliRepository20.RepositoryIndex>
              </DATASECTION>
            </TRANSFER>
            """;

    @Test
    void readsStandardModelMetadataAndResolvesRelativeFiles() {
        RepositoryIndex index = new RepositoryIndexReader().read(new IndexPayload(INDEX), BASE);
        assertEquals(2, index.models().size());
        assertEquals("Alpha", index.models().getFirst().name());
        assertEquals("2024-01-01", index.models().getFirst().version());
        assertEquals(URI.create("https://models.example/repo/models/Alpha.ili"),
                index.models().getFirst().location());
        assertEquals("abc", index.models().getFirst().md5().orElseThrow());
        assertTrue(index.models().get(1).precursorVersion().isEmpty());
        var withoutSlash = new RepositoryBase(URI.create("https://models.example/repo"));
        assertEquals(index.models(), new RepositoryIndexReader().read(new IndexPayload(INDEX), withoutSlash).models());
    }

    @Test
    void readsOwn09And20ReferenceProfileFixtures() throws Exception {
        assertEquals(new RepositoryIndex(BASE, List.of(new RepositoryModelMetadata(
                "LegacyModel", "ili2_3", BASE.uri().resolve("models/LegacyModel.ili"),
                "2009-12-01", Optional.empty(), Optional.of("00000000000000000000000000000000"), false))),
                readResource("/repository/index09.xml"));
        assertEquals(new RepositoryIndex(BASE, List.of(new RepositoryModelMetadata(
                "AbstractSymbology", "ili2_4", BASE.uri().resolve("refhb24/AbstractSymbology.ili"),
                "2020-02-20", Optional.empty(), Optional.of("11111111111111111111111111111111"), false))),
                readResource("/repository/index20.xml"));
    }

    private static RepositoryIndex readResource(String resource) throws Exception {
        try (InputStream stream = RepositoryIndexReaderTest.class.getResourceAsStream(resource)) {
            String content = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return new RepositoryIndexReader().read(new IndexPayload(content), BASE);
        }
    }

    @Test
    void rejectsPathEscapingRepositoryBase() {
        String unsafe = INDEX.replace("models/Alpha.ili", "../../outside.ili");
        RepositoryIndexException failure = assertThrows(RepositoryIndexException.class,
                () -> new RepositoryIndexReader().read(new IndexPayload(unsafe), BASE));
        assertEquals(RepositoryIndexException.Reason.UNSAFE_LOCATION, failure.reason());
    }

    @Test
    void rejectsDecodedTraversalAndCanonicalizesFileUriAliases() {
        for (String path : java.util.List.of("%2e%2e/outside.ili", "%2e%2e%2foutside.ili", "models/%2e%2e/%2e%2e/outside.ili", "https://other.example/a.ili")) {
            var invalid = assertThrows(RepositoryIndexException.class, () -> new RepositoryIndexReader().read(
                    new IndexPayload(INDEX.replace("models/Alpha.ili", path)), BASE));
            assertEquals(RepositoryIndexException.Reason.UNSAFE_LOCATION, invalid.reason());
        }
        var local = new RepositoryIndexReader().read(new IndexPayload(INDEX), new RepositoryBase(URI.create("file:/tmp/repository/")));
        assertEquals(java.nio.file.Path.of("/tmp/repository/models/Alpha.ili").toUri(), local.models().getFirst().location());
    }

    @Test
    void opaqueVersionStringsPreserveSignificantWhitespace() {
        var changed=INDEX.replace("<Version>2024-01-01</Version>","<Version>  release 1  </Version>");
        var metadata=new RepositoryIndexReader().read(new IndexPayload(changed),BASE).models().getFirst();
        assertEquals("  release 1  ",metadata.version());
    }

    @Test
    void rejectsMissingMetadataAndMalformedXml() {
        String missing = INDEX.replace("<Version>2024-01-01</Version>", "");
        RepositoryIndexException missingFailure = assertThrows(RepositoryIndexException.class,
                () -> new RepositoryIndexReader().read(new IndexPayload(missing), BASE));
        assertEquals(RepositoryIndexException.Reason.MISSING_METADATA, missingFailure.reason());
        RepositoryIndexException malformed = assertThrows(RepositoryIndexException.class,
                () -> new RepositoryIndexReader().read(new IndexPayload("<broken>"), BASE));
        assertEquals(RepositoryIndexException.Reason.MALFORMED, malformed.reason());
    }

    @Test
    void readsFirstDirectFieldWithAllDescendantTextAndPreservesEntryOrder() {
        String xml = """
                <doc xmlns:p="urn:profile" xmlns:f="urn:fields">
                  <p:IliRepository09.RepositoryIndex>
                    <p:Other.ModelMetadata>
                      <unknown><Name>ignored</Name></unknown>
                      <f:Name>  Ré&#xE9;<![CDATA[🗺]]><!-- comment -->&amp;<nested>A</nested>  </f:Name>
                      <Name>ignored duplicate</Name>
                      <SchemaLanguage> unknown_language </SchemaLanguage>
                      <File> maps/entry.ili </File>
                      <Version>  release&#xD;<![CDATA[ 2]]><?ignore this?>  </Version>
                      <precursorVersion> release 1 </precursorVersion>
                      <md5/>
                      <md5>ignored duplicate</md5>
                      <browseOnly> TrUe </browseOnly>
                    </p:Other.ModelMetadata>
                  </p:IliRepository09.RepositoryIndex>
                  <p:IliRepository20.RepositoryIndex>
                    <ModelMetadata>
                      <Name>Réé🗺&amp;A</Name><SchemaLanguage>ili2_4</SchemaLanguage>
                      <File>maps/entry.ili</File><Version>3</Version><md5> AbC </md5>
                    </ModelMetadata>
                  </p:IliRepository20.RepositoryIndex>
                </doc>
                """;
        URI file = BASE.uri().resolve("maps/entry.ili");
        assertEquals(new RepositoryIndex(BASE, List.of(
                new RepositoryModelMetadata("Réé🗺&A", "unknown_language", file, "  release\r 2  ",
                        Optional.of(" release 1 "), Optional.empty(), true),
                new RepositoryModelMetadata("Réé🗺&A", "ili2_4", file, "3",
                        Optional.empty(), Optional.of("AbC"), false))),
                new RepositoryIndexReader().read(new IndexPayload(xml), BASE));
    }

    @Test
    void nestedMetadataAlsoContributesTextToTheOuterField() {
        String xml = """
                <ModelMetadata>
                  <Name>Outer<Other.ModelMetadata><Name>Inner</Name><SchemaLanguage>ili2_3</SchemaLanguage><File>inner.ili</File><Version>2</Version></Other.ModelMetadata>Tail</Name>
                  <Name>Ignored<Other.ModelMetadata><Name>Another</Name><SchemaLanguage>ili2_3</SchemaLanguage><File>another.ili</File><Version>3</Version></Other.ModelMetadata></Name>
                  <SchemaLanguage>ili2_4</SchemaLanguage><File>outer.ili</File><Version>1</Version>
                </ModelMetadata>
                """;
        assertEquals(new RepositoryIndex(BASE, List.of(
                new RepositoryModelMetadata("OuterInnerili2_3inner.ili2Tail", "ili2_4",
                        BASE.uri().resolve("outer.ili"), "1", Optional.empty(), Optional.empty(), false),
                new RepositoryModelMetadata("Inner", "ili2_3",
                        BASE.uri().resolve("inner.ili"), "2", Optional.empty(), Optional.empty(), false),
                new RepositoryModelMetadata("Another", "ili2_3",
                        BASE.uri().resolve("another.ili"), "3", Optional.empty(), Optional.empty(), false))),
                new RepositoryIndexReader().read(new IndexPayload(xml), BASE));
    }

    @Test
    void recognizesEmptyIndexesAndRejectsUnrelatedDocuments() {
        for (String element : List.of("RepositoryIndex", "IliRepository09.RepositoryIndex",
                "IliRepository20.RepositoryIndex")) {
            String xml = "<doc xmlns:p='urn:index'><p:" + element + "/></doc>";
            assertEquals(new RepositoryIndex(BASE, List.of()),
                    new RepositoryIndexReader().read(new IndexPayload(xml), BASE));
        }
        assertFailure(RepositoryIndexException.Reason.MISSING_METADATA, "<Other.RepositoryIndex/>");
    }

    @Test
    void prioritizesMalformedXmlOverMetadataFailuresAndReportsMetadataInDocumentOrder() {
        String missing = INDEX.replace("<Version>1</Version>", "<Version/><Version>ignored</Version>");
        String unsafe = INDEX.replace("models/nested/Beta.ili", "%2e%2e/outside.ili");
        assertFailure(RepositoryIndexException.Reason.MISSING_METADATA, missing);
        assertFailure(RepositoryIndexException.Reason.UNSAFE_LOCATION, unsafe);
        for (String xml : List.of(INDEX, missing, unsafe)) {
            assertFailure(RepositoryIndexException.Reason.MALFORMED, xml + "<extra/>");
            assertFailure(RepositoryIndexException.Reason.MALFORMED, xml.replace("</TRANSFER>", ""));
        }
        String firstUnsafe = missing.replace("models/Alpha.ili", "../outside.ili");
        assertFailure(RepositoryIndexException.Reason.UNSAFE_LOCATION, firstUnsafe);
    }

    @Test
    void retainsBlankFieldAndXmlLineEndingSemantics() {
        for (String field : List.of("Name", "SchemaLanguage", "File", "Version")) {
            assertFailure(RepositoryIndexException.Reason.MISSING_METADATA,
                    INDEX.replaceFirst("<" + field + ">", "<" + field + "> \t\n </" + field + "><" + field + ">"));
        }
        String longText = "release ".repeat(4096);
        String xml = INDEX.replace("2024-01-01", "first\r\n" + longText + "\rthird")
                .replace("<md5>abc</md5>", "<precursorVersion> \t </precursorVersion>");
        var model = new RepositoryIndexReader().read(new IndexPayload(xml), BASE).models().getFirst();
        assertEquals("first\n" + longText + "\nthird", model.version());
        assertEquals(Optional.empty(), model.precursorVersion());
    }

    @Test
    void retainsByteParserDeclarationAndBomSemantics() {
        String unicode = INDEX.replace("Alpha</Name>", "Ä</Name>");
        var reader = new RepositoryIndexReader();
        assertEquals(reader.read(new IndexPayload(unicode), BASE),
                reader.read(new IndexPayload("\uFEFF" + unicode), BASE));
        var latin = reader.read(new IndexPayload(unicode.replace("UTF-8", "ISO-8859-1")), BASE);
        assertEquals("Ã\u0084", latin.models().getFirst().name());
        assertFailure(RepositoryIndexException.Reason.MALFORMED, unicode.replace("UTF-8", "UTF-16"));
        assertFailure(RepositoryIndexException.Reason.MALFORMED, " \uFEFF" + unicode);
    }

    @Test
    void rejectsDoctypeBeforeAccessingExternalResources() throws Exception {
        assertFailure(RepositoryIndexException.Reason.MALFORMED,
                "<!DOCTYPE RepositoryIndex><RepositoryIndex/>");
        assertFailure(RepositoryIndexException.Reason.MALFORMED,
                "<!DOCTYPE RepositoryIndex [<!ELEMENT RepositoryIndex EMPTY>]><RepositoryIndex/>");
        var requests = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        try {
            assertFailure(RepositoryIndexException.Reason.MALFORMED, """
                    <!DOCTYPE RepositoryIndex SYSTEM "http://127.0.0.1:%d/index.dtd">
                    <RepositoryIndex/>
                    """.formatted(server.getAddress().getPort()));
            String indexWithHints = """
                    <RepositoryIndex xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                                     xmlns:xi="http://www.w3.org/2001/XInclude"
                                     xsi:noNamespaceSchemaLocation="http://127.0.0.1:%1$d/index.xsd">
                      <xi:include href="http://127.0.0.1:%1$d/index.xml"/>
                    </RepositoryIndex>
                    """.formatted(server.getAddress().getPort());
            assertEquals(new RepositoryIndex(BASE, List.of()),
                    new RepositoryIndexReader().read(new IndexPayload(indexWithHints), BASE));
            assertEquals(0, requests.get());
        } finally {
            server.stop(0);
        }
    }

    private static void assertFailure(RepositoryIndexException.Reason reason, String xml) {
        var failure = assertThrows(RepositoryIndexException.class,
                () -> new RepositoryIndexReader().read(new IndexPayload(xml), BASE));
        assertEquals(reason, failure.reason());
    }
}
