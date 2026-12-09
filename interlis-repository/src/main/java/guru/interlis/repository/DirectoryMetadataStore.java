package guru.interlis.repository;

import guru.interlis.source.SourceId;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.ext.DefaultHandler2;

/** Stores the current, atomically published content digest for each URL. */
final class DirectoryMetadataStore {
    private static final int LIMIT = 4096;
    record Current(ContentDigest digest, Instant downloadedAt) { }

    private final Path directory;
    private final Runnable writeFailure;

    DirectoryMetadataStore(Path root, Runnable writeFailure) {
        this.directory = root.resolve("by-url");
        this.writeFailure = writeFailure;
    }

    private Path file(String key) {
        return directory.resolve(key).resolve(".current.xml");
    }

    Optional<Current> lookup(SourceId source) {
        String key = RepositoryCachePath.key(source);
        try (var input = Files.newInputStream(file(key))) {
            byte[] bytes = input.readNBytes(LIMIT + 1);
            if (bytes.length > LIMIT) return Optional.empty();
            var parser = SAXParserFactory.newDefaultInstance().newSAXParser().getXMLReader();
            parser.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            parser.setFeature("http://xml.org/sax/features/external-general-entities", false);
            parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var receipt = new Receipt(key);
            parser.setContentHandler(receipt);
            parser.setErrorHandler(receipt);
            parser.setProperty("http://xml.org/sax/properties/lexical-handler", receipt);
            parser.parse(new InputSource(new ByteArrayInputStream(bytes)));
            return Optional.ofNullable(receipt.current);
        } catch (IOException | ParserConfigurationException | SAXException | IllegalArgumentException
                 | DateTimeParseException failure) {
            return Optional.empty();
        }
    }

    private static final class Receipt extends DefaultHandler2 {
        private final String key;
        private Current current;
        private boolean inRoot;

        Receipt(String key) { this.key = key; }

        @Override
        public void startElement(String uri, String localName, String name, Attributes attributes) throws SAXException {
            String digest = attributes.getValue("sha256");
            String downloadedAt = attributes.getValue("downloaded-at");
            if (current != null || !name.equals("interlis-cache") || attributes.getLength() != 4
                    || !"3".equals(attributes.getValue("version")) || !key.equals(attributes.getValue("source-key"))
                    || digest == null || downloadedAt == null) throw new SAXException("invalid cache receipt");
            current = new Current(new ContentDigest("sha256", digest), Instant.parse(downloadedAt));
            inRoot = true;
        }

        @Override
        public void endElement(String uri, String localName, String name) { inRoot = false; }

        @Override
        public void characters(char[] text, int start, int length) throws SAXException {
            for (int i = start; i < start + length; i++) {
                if (!Character.isWhitespace(text[i])) throw new SAXException("text in cache receipt");
            }
        }

        @Override
        public void processingInstruction(String target, String data) throws SAXException { requireOutsideRoot(); }

        @Override
        public void comment(char[] text, int start, int length) throws SAXException { requireOutsideRoot(); }

        @Override
        public void startCDATA() throws SAXException { requireOutsideRoot(); }

        private void requireOutsideRoot() throws SAXException {
            if (inRoot) throw new SAXException("extra content in cache receipt");
        }
    }

    void put(SourceId source, ContentDigest digest, Instant downloadedAt) {
        String key = RepositoryCachePath.key(source);
        Path target = file(key);
        Path temporary = null;
        try {
            Files.createDirectories(target.getParent());
            temporary = Files.createTempFile(target.getParent(), ".metadata-", ".tmp");
            // Keys contain only portable ASCII. Digest and Instant also need no XML escaping.
            Files.writeString(temporary, """
                    <interlis-cache version="3" source-key="%s" sha256="%s" downloaded-at="%s"/>
                    """.formatted(key, digest.value(), downloadedAt));
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException unavailable) {
            writeFailure.run();
        } finally {
            if (temporary != null) {
                try { Files.deleteIfExists(temporary); } catch (IOException ignored) { /* optional cache */ }
            }
        }
    }

    void remove(SourceId source) {
        try {
            Files.deleteIfExists(file(RepositoryCachePath.key(source)));
        } catch (IOException failure) {
            writeFailure.run();
        }
    }
}
