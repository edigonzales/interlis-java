"""Attach a temporary read() timing probe to an installed CLI distribution."""
import os
from pathlib import Path
import shlex
import subprocess
import sys

reader, distro, out = map(lambda arg: Path(arg).resolve(), sys.argv[1:])
package = out / "src/guru/interlis/repository"
package.mkdir(parents=True)
source = reader.read_text()
signature = "    public RepositoryIndex read(IndexPayload payload, RepositoryBase base) {"
assert source.count(signature) == 1
source = source.replace(signature, signature + """
        var thread = Probe.THREAD;
        long bytes = thread.getCurrentThreadAllocatedBytes();
        long cpu = thread.getCurrentThreadCpuTime();
        long start = System.nanoTime();
        var index = readIndex(payload, base);
        long wall = System.nanoTime() - start;
        cpu = thread.getCurrentThreadCpuTime() - cpu;
        bytes = thread.getCurrentThreadAllocatedBytes() - bytes;
        Probe.add(new Probe.Sample(payload.content().length(), index.models().size(), wall, cpu, bytes));
        return index;
    }

    private RepositoryIndex readIndex(IndexPayload payload, RepositoryBase base) {""")
(package / reader.name).write_text(source)
(package / "Probe.java").write_text("""
package guru.interlis.repository;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class Probe {
    static final ThreadMXBean THREAD = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final List<Sample> SAMPLES = Collections.synchronizedList(new ArrayList<>());

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            synchronized (SAMPLES) {
                for (Sample s : SAMPLES) {
                    System.err.printf("INDEX,%d,%d,%d,%d,%d%n",
                            s.chars(), s.models(), s.wall(), s.cpu(), s.bytes());
                }
            }
        }));
    }

    record Sample(int chars, int models, long wall, long cpu, long bytes) {}

    static void add(Sample sample) {
        SAMPLES.add(sample);
    }
}
""")
module = "guru.interlis.repository"
classes = out / "classes"
options = ["--add-modules=jdk.management",
           f"--add-reads={module}=java.management", f"--add-reads={module}=jdk.management"]
subprocess.run([str(Path(os.environ["JAVA_HOME"]) / "bin/javac"),
                "--module-path", str(distro / "lib"), *options,
                "--patch-module", f"{module}={out / 'src'}", "-d", str(classes),
                str(package / reader.name), str(package / "Probe.java")], check=True)
launcher = out / "interlis-compiler"
args = " ".join([*options, f'--patch-module={module}="{classes}"'])
launcher.write_text(f'#!/bin/sh\nexport JAVA_TOOL_OPTIONS={shlex.quote(args)}\n'
                    f'exec {shlex.quote(str(distro / "bin/interlis-compiler"))} "$@"\n')
launcher.chmod(0o755)
