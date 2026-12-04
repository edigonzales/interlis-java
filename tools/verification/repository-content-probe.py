#!/usr/bin/env python3
"""Patch an installed CLI temporarily to measure repository byte operations."""
import argparse
from pathlib import Path
import shlex
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
for name in ("checkout", "distribution", "output"):
    parser.add_argument(name, type=lambda value: Path(value).resolve())
args = parser.parse_args()
module = "guru.interlis.repository"
source = args.checkout / "interlis-repository/src/main/java/guru/interlis/repository"
package = args.output / "src/guru/interlis/repository"
package.mkdir(parents=True, exist_ok=True)


def edit(name, replacements):
    path = source / (name + ".java")
    java = path.read_text()
    for old, new in replacements:
        if java.count(old) != 1:
            raise ValueError(f"{path}: expected one occurrence of {old}")
        java = java.replace(old, new)
    (package / path.name).write_text(java)


def measure(name, statement, bytes_expr):
    return (statement, f'var probe = ContentProbe.start();\n            {statement}\n'
            f'            ContentProbe.end("{name}", probe, {bytes_expr});')


def optional(name, replacements):
    java = (source / (name + ".java")).read_text()
    return [pair for pair in replacements if pair[0] in java]


digest_source = (source / "ContentDigest.java").read_text()
digest_result = "HexFormat.of().formatHex(guru.interlis.source.Sha256.digest(bytes))"
if "private static String sha256Hex(" not in digest_source:
    digest_result = f'new ContentDigest("sha256",\n                {digest_result})'
edit("ContentDigest", [
    ('Objects.requireNonNull(algorithm, "algorithm");',
     'var validation = ContentProbe.start();\n        Objects.requireNonNull(algorithm, "algorithm");'),
    ('throw new IllegalArgumentException("invalid sha256 digest");\n        }',
     'throw new IllegalArgumentException("invalid sha256 digest");\n        }\n'
     '        ContentProbe.end("validate-digest", validation, value.length());'),
    (f"return {digest_result};", f"""var probe = ContentProbe.start();
        var result = {digest_result};
        ContentProbe.end(ContentProbe.shaSite, probe, bytes.length);
        return result;"""),
])
edit("DirectoryContentStore", [
    measure("read-cache", "byte[] bytes = input.readNBytes(maxEntryBytes + 1);", "bytes.length"),
    *optional("DirectoryContentStore", [
        ("!digest.matches(bytes)", '!ContentProbe.matches("sha.directory", digest, bytes)'),
    ]),
])
edit("VerifiedContent", [
    measure("copy-in", 'bytes = Arrays.copyOf(Objects.requireNonNull(bytes, "bytes"), bytes.length);', "bytes.length"),
    ("return Arrays.copyOf(bytes, bytes.length);", '''var probe = ContentProbe.start();
        var copy = Arrays.copyOf(bytes, bytes.length);
        ContentProbe.end("copy-out", probe, bytes.length);
        return copy;'''),
    ("!digest.matches(bytes)", '!ContentProbe.matches("sha.immutable-copy", digest, bytes)'),
])
edit("RepositoryCacheRequest", [
    measure("md5", 'var actual = HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes));', "bytes.length"),
])
edit("HttpSourceLoader", [
    ("StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)\n                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()",
     "ContentProbe.decode(\"decode-http\", bytes)"),
    ("ContentDigest.sha256(bytes)", "ContentProbe.sha(" +
     ('origin.equals("verified-cache") ? "sha.http-hit" : "sha.http-download"'
      if "ContentDigest.sha256(bytes).value(),origin" in (source / "HttpSourceLoader.java").read_text()
      else '"sha.http-download"') + ", bytes)"),
])
closure_source = (source / "RepositoryClosureService.java").read_text()
selected_text = "text.text()" if "ContentDigest.sha256(text.text().getBytes(" in closure_source else "text"
edit("RepositoryClosureService", [
    ("StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)\n                                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()",
     'ContentProbe.decode("decode-offline-pin", bytes)'),
    ("result.text().getBytes(StandardCharsets.UTF_8)", 'ContentProbe.encode("encode-loader", result.text())'),
    ("ContentDigest.sha256(bytes)", 'ContentProbe.sha("sha.loader", bytes)'),
    (f"ContentDigest.sha256({selected_text}.getBytes(StandardCharsets.UTF_8))",
     f'ContentProbe.sha("sha.selected", ContentProbe.encode("encode-selected", {selected_text}))'),
    *optional("RepositoryClosureService", [
        ("!expected.matches(bytes)", '!ContentProbe.matches("sha.offline-pin", expected, bytes)'),
    ]),
])
for name, old, label in (
    ("RepositoryIndexReader", "content.getBytes(StandardCharsets.UTF_8)", "encode-index"),
    ("RepositorySiteReader", "payload.content().getBytes(StandardCharsets.UTF_8)", "encode-site"),
    ("ResolutionLockCodec", "text.getBytes(StandardCharsets.UTF_8)", "encode-lock-xml"),
):
    expr = old.split(".getBytes", 1)[0]
    edit(name, [(old, f'ContentProbe.encode("{label}", {expr})')])

(package / "ContentProbe.java").write_text("""package guru.interlis.repository;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;

final class ContentProbe {
    private static final ThreadMXBean THREAD = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final LinkedHashMap<String, long[]> TOTALS = new LinkedHashMap<>();
    static String shaSite = "sha.other";

    static {
        THREAD.setThreadCpuTimeEnabled(true);
        THREAD.setThreadAllocatedMemoryEnabled(true);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> TOTALS.forEach((name, v) ->
                System.err.printf("CONTENT,%s,%d,%d,%d,%d,%d%n", name, v[0], v[1], v[2], v[3], v[4]))));
    }

    record Stamp(long wall, long cpu, long allocation) { }

    static Stamp start() {
        return new Stamp(System.nanoTime(), THREAD.getCurrentThreadCpuTime(),
                THREAD.getCurrentThreadAllocatedBytes());
    }

    static void end(String name, Stamp stamp, int bytes) {
        long allocation = THREAD.getCurrentThreadAllocatedBytes() - stamp.allocation;
        long cpu = THREAD.getCurrentThreadCpuTime() - stamp.cpu;
        long wall = System.nanoTime() - stamp.wall;
        long[] total = TOTALS.computeIfAbsent(name, ignored -> new long[5]);
        total[0]++;
        total[1] += bytes;
        total[2] += allocation;
        total[3] += cpu;
        total[4] += wall;
    }

    static boolean matches(String site, ContentDigest digest, byte[] bytes) {
        shaSite = site;
        try {
            return digest.matches(bytes);
        } finally {
            shaSite = "sha.other";
        }
    }

    static ContentDigest sha(String site, byte[] bytes) {
        shaSite = site;
        try {
            return ContentDigest.sha256(bytes);
        } finally {
            shaSite = "sha.other";
        }
    }

    static String decode(String site, byte[] bytes) throws CharacterCodingException {
        var probe = start();
        var text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        end(site, probe, bytes.length);
        return text;
    }

    static byte[] encode(String site, String text) {
        var probe = start();
        var bytes = text.getBytes(StandardCharsets.UTF_8);
        end(site, probe, bytes.length);
        return bytes;
    }
}
""")
classes = args.output / "classes"
options = [
    "--add-modules=jdk.management",
    f"--add-reads={module}=java.management",
    f"--add-reads={module}=jdk.management",
]
subprocess.run(["javac", "--module-path", str(args.distribution / "lib"), *options,
                "--patch-module", f"{module}={args.output / 'src'}", "-d", str(classes),
                *map(str, sorted(package.glob("*.java")))], check=True)
launcher = args.output / "interlis-compiler"
java_options = " ".join([*options, f'--patch-module={module}="{classes}"'])
product = args.distribution / "bin/interlis-compiler"
launcher.write_text(f'#!/bin/sh\nexport JAVA_TOOL_OPTIONS={shlex.quote(java_options)}\n'
                    f'exec {shlex.quote(str(product))} "$@"\n')
launcher.chmod(0o755)
