package guru.interlis.repository;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads the standard INTERLIS {@code ilimodels.xml} repository index profile.
 *
 * <p>Model files are resolved relative to the repository base. Entries that
 * escape the base hierarchy or use a non-http(s)/file scheme are rejected.</p>
 */
public final class RepositoryIndexReader {
    /**
     * Reads one index document.
     *
     * @param payload raw index document
     * @param base absolute repository base
     * @return immutable index
     * @throws RepositoryIndexException for malformed, incomplete or unsafe indexes
     */
    public RepositoryIndex read(IndexPayload payload, RepositoryBase base) {
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(base, "base");

        IndexHandler index = new IndexHandler();
        try {
            SAXParserFactory factory = SAXParserFactory.newDefaultInstance();
            factory.setNamespaceAware(true);
            var parser = factory.newSAXParser().getXMLReader();
            parser.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            parser.setFeature("http://xml.org/sax/features/external-general-entities", false);
            parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            parser.setContentHandler(index);
            parser.parse(new InputSource(new ByteArrayInputStream(payload.content().getBytes(StandardCharsets.UTF_8))));
        } catch (ParserConfigurationException | SAXException | IOException failure) {
            throw new RepositoryIndexException(RepositoryIndexException.Reason.MALFORMED,
                    "repository index is not well-formed XML", failure);
        }
        // Interpret entries in document order after checking the entire XML document.
        if (index.entries.isEmpty() && !index.indexProfile) {
            throw new RepositoryIndexException(RepositoryIndexException.Reason.MISSING_METADATA,
                    "repository index contains no ModelMetadata entries", null);
        }
        String baseText = base.uri().normalize().toString();
        URI root = URI.create(baseText.endsWith("/") ? baseText : baseText + "/");
        List<RepositoryModelMetadata> models = new ArrayList<>(index.entries.size());
        for (Entry entry : index.entries) models.add(readModel(entry.values, root));
        return new RepositoryIndex(base, models);
    }


    private static int fieldIndex(String name) {
        return switch (name) {
            case "Name" -> 0;
            case "SchemaLanguage" -> 1;
            case "File" -> 2;
            case "Version" -> 3;
            case "precursorVersion" -> 4;
            case "md5" -> 5;
            case "browseOnly" -> 6;
            default -> -1;
        };
    }

    private static RepositoryModelMetadata readModel(String[] fields, URI root) {
        String name = value(fields[0], false);
        String language = value(fields[1], false);
        String file = value(fields[2], false);
        String version = value(fields[3], true);
        if (name == null || language == null || file == null || version == null) {
            throw new RepositoryIndexException(RepositoryIndexException.Reason.MISSING_METADATA,
                    "ModelMetadata requires Name, SchemaLanguage, File and Version", null);
        }
        return new RepositoryModelMetadata(name, language, resolve(root, file), version,
                Optional.ofNullable(value(fields[4], true)), Optional.ofNullable(value(fields[5], false)),
                Boolean.parseBoolean(value(fields[6], false)));
    }

    private static String value(String text, boolean preserveWhitespace) {
        return text == null || text.isBlank() ? null : preserveWhitespace ? text : text.trim();
    }

    private static URI resolve(URI root, String file) {
        URI candidate;
        try {
            candidate = URI.create(file);
        } catch (IllegalArgumentException failure) {
            throw new RepositoryIndexException(RepositoryIndexException.Reason.UNSAFE_LOCATION,
                    "invalid model file URI", failure);
        }
        if (candidate.isAbsolute()) {
            String scheme = candidate.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)
                    && !"file".equalsIgnoreCase(scheme)) {
                throw new RepositoryIndexException(RepositoryIndexException.Reason.UNSAFE_LOCATION,
                        "model file URI scheme is not allowed", null);
            }
        }
        URI resolved = root.resolve(candidate).normalize();
        String path = resolved.getPath();
        boolean dotSegment = path == null || java.util.Arrays.stream(path.split("/", -1))
                .anyMatch(segment -> segment.equals(".") || segment.equals(".."));
        if (resolved.getScheme() == null || !java.util.Set.of("http", "https", "file").contains(resolved.getScheme().toLowerCase(java.util.Locale.ROOT))
                || !root.getScheme().equalsIgnoreCase(resolved.getScheme())
                || !Objects.equals(root.getRawAuthority(), resolved.getRawAuthority())
                || dotSegment || !path.startsWith(root.getPath())) {
            throw new RepositoryIndexException(RepositoryIndexException.Reason.UNSAFE_LOCATION,
                    "model file URI escapes repository base", null);
        }
        if ("file".equalsIgnoreCase(resolved.getScheme())) {
            try { return java.nio.file.Path.of(resolved).toAbsolutePath().normalize().toUri(); }
            catch (IllegalArgumentException invalid) {
                throw new RepositoryIndexException(RepositoryIndexException.Reason.UNSAFE_LOCATION,
                        "invalid file model URI", invalid);
            }
        }
        return resolved;
    }

    private static final class IndexHandler extends DefaultHandler {
        private final List<Entry> entries = new ArrayList<>();
        private final StringBuilder text = new StringBuilder();
        private Entry current;
        private int depth;
        private int openFields;
        private boolean indexProfile;

        @Override
        public void startElement(String uri, String name, String qualifiedName, Attributes attributes) {
            depth++;
            if (name.equals("RepositoryIndex") || name.equals("IliRepository09.RepositoryIndex")
                    || name.equals("IliRepository20.RepositoryIndex")) {
                indexProfile = true;
            }
            if (name.equals("ModelMetadata") || name.endsWith(".ModelMetadata")) {
                current = new Entry(current, depth);
                entries.add(current);
            } else if (current != null && depth == current.depth + 1) {
                int index = fieldIndex(name);
                if (index >= 0 && current.values[index] == null) {
                    current.field = index;
                    current.offset = text.length();
                    openFields++;
                }
            }
        }

        @Override
        public void characters(char[] characters, int start, int length) {
            if (openFields > 0) text.append(characters, start, length);
        }

        @Override
        public void endElement(String uri, String name, String qualifiedName) {
            if (current != null && depth == current.depth) {
                current = current.parent;
            } else if (current != null && depth == current.depth + 1 && current.field >= 0) {
                // Nested models share the text buffer with any enclosing field.
                current.values[current.field] = text.substring(current.offset);
                current.field = -1;
                if (--openFields == 0) text.setLength(0);
            }
            depth--;
        }
    }

    private static final class Entry {
        private final Entry parent;
        private final int depth;
        private final String[] values = new String[7];
        private int field = -1;
        private int offset;

        Entry(Entry parent, int depth) {
            this.parent = parent;
            this.depth = depth;
        }
    }
}
