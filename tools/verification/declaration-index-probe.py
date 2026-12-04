#!/usr/bin/env python3
"""Build a temporary patch module measuring DeclarationIndexer.index()."""
import argparse
from pathlib import Path
import subprocess


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("source", type=Path)
parser.add_argument("lib", type=Path)
parser.add_argument("output", type=Path)
args = parser.parse_args()
package = args.output / "src/guru/interlis/compiler/internal"
package.mkdir(parents=True, exist_ok=True)
source = args.source.read_text()


def before(anchor, addition):
    global source
    if source.count(anchor) != 1:
        raise ValueError(f"Expected one occurrence of {anchor!r}")
    source = source.replace(anchor, addition + "\n" + anchor)


before("        previousAnalysis.ifPresent", """        var measure = IndexProbe.start();
        try {""")
end = source.index("\n    }\n", source.index("        previousAnalysis.ifPresent"))
source = source[:end] + """
        } finally {
            IndexProbe.end(measure, declarationOrder, previous.size());
        }""" + source[end:]
before("        var counts=new HashMap<Anchor,Integer>();", "        IndexProbe.reconciliations++;")
before("        var newChildren=new LinkedHashMap<SymbolId,List<DeclInfo>>();", """
        IndexProbe.recreated += declarations.size();
        IndexProbe.rebuilds++;""")
(package / args.source.name).write_text(source)
(package / "IndexProbe.java").write_text("""package guru.interlis.compiler.internal;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;

final class IndexProbe {
    private static final ThreadMXBean THREAD = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    static int reconciliations, recreated, rebuilds;

    static {
        THREAD.setThreadAllocatedMemoryEnabled(true);
        THREAD.setThreadCpuTimeEnabled(true);
    }

    record Stamp(long wall, long cpu, long bytes) {}

    static Stamp start() {
        reconciliations = recreated = rebuilds = 0;
        return new Stamp(System.nanoTime(), THREAD.getCurrentThreadCpuTime(),
                THREAD.getCurrentThreadAllocatedBytes());
    }

    static void end(Stamp start, int original, int previous) {
        long bytes = THREAD.getCurrentThreadAllocatedBytes() - start.bytes();
        long cpu = THREAD.getCurrentThreadCpuTime() - start.cpu();
        long wall = System.nanoTime() - start.wall();
        System.err.printf("INDEX,%d,%d,%d,%d,%d,%d,%d,%d%n",
                original, recreated, rebuilds, reconciliations, previous, bytes, cpu, wall);
    }
}
""")
subprocess.run(
    ["javac", "--module-path", str(args.lib), "--add-modules", "jdk.management",
     "--add-reads", "guru.interlis.compiler=java.management",
     "--add-reads", "guru.interlis.compiler=jdk.management",
     "--patch-module", f"guru.interlis.compiler={args.output / 'src'}",
     "-d", str(args.output / "classes"), str(package / args.source.name),
     str(package / "IndexProbe.java")],
    check=True,
)
