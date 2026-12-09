package guru.interlis.validation;

import com.sun.management.ThreadMXBean;
import guru.interlis.validation.mvstore.MvStoreValidationStorage;
import guru.interlis.validator.cli.ValidatorStoreProbe;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.management.ObjectName;

/** Measures memory across dataset validation steps. Use separate JVMs for explicit GC or histograms. */
public final class PhaseMemoryProbe implements ValidatorStoreProbe.StorageObservation {
    private final ThreadMXBean allocations = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private final boolean collectLive = Boolean.getBoolean("measureLive");
    private final String histograms = System.getProperty("histograms");
    private final Map<Long, Long> previousOther = new HashMap<>();
    private long lastStart;
    private long lastEnd;
    private long lastAllocated;
    private ValidationStorage backend;

    public static void main(String[] args) throws Exception {
        ValidatorStoreProbe.run("phase", args, new PhaseMemoryProbe());
    }

    @Override
    public ValidationStorage wrap(ValidationStorage store) {
        backend = store;
        return store;
    }

    @Override
    public void phase(String stage) throws Exception {
        record(stage, null);
    }

    @Override
    public void measure(String stage, Path temp) throws Exception {
        record(stage, temp);
    }

    private void record(String stage, Path temp) throws Exception {
        if (!allocations.isThreadAllocatedMemoryEnabled()) allocations.setThreadAllocatedMemoryEnabled(true);
        long now = System.nanoTime();
        if (lastStart == 0) lastStart = now;
        long current = allocations.getCurrentThreadAllocatedBytes();
        long thisThread = lastEnd == 0 ? 0 : current - lastAllocated;
        long elapsed = lastEnd == 0 ? 0 : now - lastEnd;
        var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long live = -1;
        if (collectLive) {
            System.gc();
            live = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        }
        var usage = temp == null ? new StorageUsage(0, 0) : backend.usage();
        long diskBytes = -1;
        long peakBytes = -1;
        if (temp != null) {
            try (var paths = Files.walk(temp)) {
                diskBytes = 0;
                for (var file : paths.filter(Files::isRegularFile).toList()) diskBytes += Files.size(file);
            }
            peakBytes = backend instanceof MvStoreValidationStorage mv ? mv.peakDiskBytes() : diskBytes;
        }
        var names = new StringBuilder();
        if (!collectLive) {
            long self = Thread.currentThread().threadId();
            var ids = allocations.getAllThreadIds();
            var totals = allocations.getThreadAllocatedBytes(ids);
            for (int i = 0; i < ids.length; i++) {
                long id = ids[i];
                long bytes = totals[i];
                if (id == self || bytes < 0) continue;
                Long before = previousOther.put(id, bytes);
                long delta = bytes - (before == null ? 0 : before);
                if (lastEnd != 0 && delta > 0) {
                    var info = allocations.getThreadInfo(id);
                    if (info != null) names.append(info.getThreadName()).append('=').append(delta).append(';');
                }
            }
        }
        System.out.printf("phase\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%s%n",
                stage, now - lastStart, elapsed, thisThread, heap.getUsed(), heap.getCommitted(), live,
                usage.entries(), usage.bytes(), diskBytes, peakBytes, System.currentTimeMillis(), names);
        if (histograms != null && (stage.equals("ingest") || stage.equals("finish") || stage.equals("cleanup"))) {
            var server = ManagementFactory.getPlatformMBeanServer();
            var histogram = (String) server.invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"),
                    "gcClassHistogram", new Object[] {new String[0]}, new String[] {String[].class.getName()});
            Files.writeString(Path.of(histograms).resolve(stage + "-histogram.txt"), histogram);
        }
        lastAllocated = allocations.getCurrentThreadAllocatedBytes();
        lastEnd = System.nanoTime();
    }

    @Override public void inspect(ValidationPlan plan) { }
}
