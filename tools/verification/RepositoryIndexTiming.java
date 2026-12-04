import com.sun.management.ThreadMXBean;
import guru.interlis.repository.IndexPayload;
import guru.interlis.repository.RepositoryBase;
import guru.interlis.repository.RepositoryIndex;
import guru.interlis.repository.RepositoryIndexReader;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;

class RepositoryIndexTiming {
    public static void main(String[] args) throws Exception {
        int warmups = Integer.parseInt(args[0]);
        int runs = Integer.parseInt(args[1]);
        var metrics = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        var reader = new RepositoryIndexReader();
        for (int a = 2; a < args.length; a += 2) {
            var file = Path.of(args[a]);
            var payload = new IndexPayload(Files.readString(file));
            var base = new RepositoryBase(URI.create(args[a + 1]));
            RepositoryIndex first = null;
            for (int i = 0; i < warmups + runs; i++) {
                long bytes = metrics.getCurrentThreadAllocatedBytes();
                long cpu = metrics.getCurrentThreadCpuTime();
                long start = System.nanoTime();
                var index = reader.read(payload, base);
                long wall = System.nanoTime() - start;
                cpu = metrics.getCurrentThreadCpuTime() - cpu;
                bytes = metrics.getCurrentThreadAllocatedBytes() - bytes;
                if (i == 0) first = index;
                if (!first.equals(index)) throw new AssertionError(file);
                if (i >= warmups) {
                    System.out.printf("%s,%d,%d,%d,%d,%d%n",
                            file.getFileName(), i, wall, cpu, bytes, index.models().size());
                }
            }
            var digest = MessageDigest.getInstance("SHA-256");
            try (var output = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
                write(output, first.base().uri().toString());
                output.writeInt(first.models().size());
                for (var model : first.models()) {
                    write(output, model.name());
                    write(output, model.schemaLanguage());
                    write(output, model.location().toString());
                    write(output, model.version());
                    write(output, model.precursorVersion());
                    write(output, model.md5());
                    output.writeBoolean(model.browseOnly());
                }
            }
            System.err.printf("%s %s%n", file.getFileName(), HexFormat.of().formatHex(digest.digest()));
        }
    }

    private static void write(DataOutputStream output, String value) throws IOException {
        output.writeInt(value.length());
        output.writeChars(value);
    }

    private static void write(DataOutputStream output, Optional<String> value) throws IOException {
        output.writeBoolean(value.isPresent());
        if (value.isPresent()) write(output, value.orElseThrow());
    }
}
