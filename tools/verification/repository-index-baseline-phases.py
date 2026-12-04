"""Place wall-clock probes in a temporary copy of the baseline reader."""
from pathlib import Path
import sys

source = Path(sys.argv[1]).read_text()
out = Path(sys.argv[2])
source = source.replace('    private static final String MODEL_METADATA', '''
    private static final long[] TIMES = new long[8];

    private static long mark(int phase, long start) {
        long now = System.nanoTime();
        TIMES[phase] += now - start;
        return now;
    }

    private static final String MODEL_METADATA''')
source = source.replace('        Document document = parse', '''        java.util.Arrays.fill(TIMES, 0);
        long total = System.nanoTime();
        Document document = parse''')
source = source.replace('        NodeList all = document.getElementsByTagName("*");\n        for (int i = 0; i < all.getLength(); i++) {',
'''        long scan = System.nanoTime();
        NodeList all = document.getElementsByTagName("*");
        int length = all.getLength();
        long afterDiscovery = mark(3, scan);
        for (int i = 0; i < length; i++) {''')
source = source.replace('        return new RepositoryIndex(base, models);', '''        TIMES[4] = System.nanoTime() - afterDiscovery - TIMES[5] - TIMES[6] - TIMES[7];
        RepositoryIndex index = new RepositoryIndex(base, models);
        System.err.println("PHASES," + payload.content().length() + "," + length + "," + models.size()
            + "," + (System.nanoTime() - total) + "," + java.util.Arrays.toString(TIMES));
        return index;''')
source = source.replace('        String name = text', '''        long fields = System.nanoTime();
        String name = text''')
start = source.index('        URI location = resolve(base, file);')
end = source.index('\n    }', start)
source = source[:start] + '''        String precursor = text(element, "precursorVersion");
        String md5 = text(element, "md5");
        boolean browse = Boolean.parseBoolean(text(element, "browseOnly"));
        long uri = mark(5, fields);
        URI location = resolve(base, file);
        long object = mark(6, uri);
        RepositoryModelMetadata metadata = new RepositoryModelMetadata(name, schemaLanguage,
                location, version, Optional.ofNullable(precursor), Optional.ofNullable(md5), browse);
        mark(7, object);
        return metadata;''' + source[end:]
source = source.replace('            DocumentBuilderFactory factory =', '''            long start = System.nanoTime();
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            long factoryStart = mark(0, start);
            DocumentBuilderFactory factory =''')
source = source.replace('''            return factory.newDocumentBuilder().parse(new ByteArrayInputStream(
                    content.getBytes(StandardCharsets.UTF_8)));''', '''            var builder = factory.newDocumentBuilder();
            long parseStart = mark(1, factoryStart);
            Document document = builder.parse(new ByteArrayInputStream(bytes));
            mark(2, parseStart);
            return document;''')
out.write_text(source)
