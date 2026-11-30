package guru.interlis.validator.cli;

import com.sun.management.ThreadMXBean;
import guru.interlis.execution.CancellationToken;
import guru.interlis.source.SourceId;
import guru.interlis.transfer.TransferPlan;
import guru.interlis.transfer.TransferPlanner;
import guru.interlis.transfer.TransferPlanningResult;
import guru.interlis.validation.*;
import guru.interlis.validation.jts.JtsGeometryEngine;
import guru.interlis.validation.mvstore.FilePoolValidationStorage;
import guru.interlis.validation.mvstore.MvStoreOptions;
import guru.interlis.validation.mvstore.MvStoreValidationStorage;
import guru.interlis.xtf23.Xtf23ReadLimits;
import guru.interlis.xtf23.Xtf23Reader;
import guru.interlis.xtf24.Xtf24Reader;
import jdk.jfr.Recording;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.ToLongFunction;

import static guru.interlis.validator.cli.ValidatorOptions.Budget.*;

/** Coverage and storage probes run outside the launcher timings, against its installed JARs. */
public final class ValidatorStoreProbe {
    private static final CancellationToken TOKEN = CancellationToken.none();
    private static final long MIB = 1024L * 1024;
    private static volatile Object lastResult;

    private ValidatorStoreProbe() { }

    public static void main(String[] args) throws Exception {
        run("coverage", args, null);
    }

    /** Hooks for an untimed probe of one concrete storage layout. */
    public interface StorageObservation {
        ValidationStorage wrap(ValidationStorage storage);
        void measure(String stage, Path temp) throws Exception;
        void inspect(ValidationPlan plan);
    }

    public static void run(String mode, String[] args, StorageObservation observation) throws Exception {
        if (args.length < 5 || !args[0].equals(mode)) {
            throw new IllegalArgumentException("Expected " + mode + " OBJECTS VIOLATIONS PROBE_TEMP LAUNCHER_ARGS...");
        }
        var expectedObjects = Long.parseLong(args[1]);
        var expectedViolations = Long.parseLong(args[2]);
        var temp = Path.of(args[3]).toAbsolutePath();
        var cli = ValidatorOptions.parse(Arrays.asList(args).subList(4, args.length));
        if (!cli.has("--offline")) throw new IllegalArgumentException("Probes require the offline launcher option");
        Files.createDirectories(temp);
        try (var contents = Files.list(temp)) {
            if (contents.findAny().isPresent()) throw new IllegalArgumentException("Probe temp directory must be empty");
        }
        var inputs = new ArrayList<ValidationInput>();
        addInputs(inputs, cli.primary(), InputRole.PRIMARY);
        addInputs(inputs, cli.reference(), InputRole.REFERENCE);
        var prepared = compile(cli, inputs);
        var plan = prepared.validation();
        var transfer = prepared.transfer();
        var coverage = new ActiveCoverage(plan);
        var limits = DatasetLimits.defaults();
        var defaults = ValidationOptions.defaults();
        var local = new ValidationOptions(cli.maxDiagnostics(), defaults.maxNestedDepth(),
                cli.budgets().getOrDefault(OBJECT_WORK, defaults.maxValuesPerObject()), defaults.numericRounding());
        var dataset = new DatasetOptions(local, new DatasetLimits(limits.maxInputs(), limits.maxBaskets(),
                limits.maxObjects(), limits.maxRecordBytes(), limits.maxRelationWork(),
                cli.budgets().getOrDefault(CONSTRAINT_WORK, limits.maxConstraintWork()), limits.maxKeyBytes()),
                cli.has("--partial") ? DatasetScope.PARTIAL_DATASET : DatasetScope.SUPPLIED_DATASET);
        var xmlLimit = new Xtf23ReadLimits(cli.budgets().getOrDefault(XTF23_OBJECT_EVENTS,
                Xtf23ReadLimits.defaults().maxObjectEvents()));
        var backend = open(cli.storage(), temp);
        try (var storage = observation == null ? backend : observation.wrap(backend);
             var run = DatasetValidator.session(plan, dataset, storage)) {
            for (var input : inputs) {
                var source = new SourceId(input.path().toUri().toString());
                try (var stream = Files.newInputStream(input.path());
                     var reader = input.header().xtf23()
                             ? new Xtf23Reader(transfer, stream, Optional.of(source), xmlLimit)
                             : new Xtf24Reader(transfer, stream, Optional.of(source));
                     var observed = coverage.observe(reader, transfer, input.role(), !cli.models().isEmpty())) {
                    run.readInput(new InputDescriptor(new InputId(source.value()), input.role()), observed, TOKEN);
                }
            }
            if (observation != null) observation.measure("ingest", temp);
            var report = observation == null ? run.finish(TOKEN) : finish(run);
            if (observation != null) observation.measure("finish", temp);
            var gaps = coverage.gaps(report.coverage(), dataset.scope());
            if (report.inspectedObjects() != expectedObjects || report.detectedViolations() != expectedViolations) {
                throw new IllegalStateException(report.toString());
            }
            if (expectedViolations == 0 && dataset.scope() == DatasetScope.SUPPLIED_DATASET && !gaps.isEmpty()) {
                throw new IllegalStateException("Unexpected unchecked rules: " + gaps);
            }
            System.out.println("report\t" + report);
            System.out.println("unchecked\t" + gaps);
            if (observation != null) observation.inspect(plan);
        }
        try (var contents = Files.list(temp)) {
            if (contents.findAny().isPresent()) throw new IllegalStateException("Validation store cleanup failed");
        }
    }

    private static void addInputs(List<ValidationInput> inputs, List<Path> paths, InputRole role) throws Exception {
        for (var supplied : paths) {
            var path = supplied.toAbsolutePath().normalize();
            inputs.add(new ValidationInput(path, role, XtfHeaderProbe.inspect(path, TOKEN)));
        }
    }

    private static ValidationReport finish(DatasetValidationSession run) throws Exception {
        var trace = System.getProperty("validator.probe.trace");
        if (trace == null) return run.finish(TOKEN);
        var methods = System.getProperty("validator.probe.methods");
        if (methods == null || methods.isBlank()) throw new IllegalArgumentException("Missing JFR method filter");
        try (var recording = new Recording()) {
            recording.enable("jdk.MethodTrace").with("filter", methods).withoutThreshold().withStackTrace();
            recording.start();
            var report = run.finish(TOKEN);
            recording.stop();
            recording.dump(Path.of(trace));
            return report;
        }
    }

    private record PreparedPlans(TransferPlan transfer, ValidationPlan validation) { }

    private static PreparedPlans compile(ValidatorOptions options, List<ValidationInput> inputs)
            throws ValidatorCommand.Failure {
        var models = ModelPreparation.prepare(options, inputs, Path.of("").toAbsolutePath(), TOKEN);
        var transfer = ((TransferPlanningResult.Ready) TransferPlanner.plan(models.schema())).plan();
        var primary = transfer.models().stream()
                .filter(model -> models.primaryModels().contains(model.name().declared().toString()))
                .map(model -> model.symbol()).toList();
        var areaComponents = options.budgets().get(AREA_COMPONENTS);
        var geometry = areaComponents == null ? JtsGeometryEngine.standard()
                : JtsGeometryEngine.withAreaComponentLimit(areaComponents);
        var bindings = RuntimeBindings.empty().withGeometry(geometry);
        var validation = ((ValidationPlanningResult.Ready) ValidationPlanner.plan(transfer, ValidationProfile.DATASET,
                bindings, primary)).plan();
        return new PreparedPlans(transfer, validation);
    }

    private static ValidationStorage open(ValidatorOptions.Storage backend, Path temp) {
        var disk = MvStoreOptions.defaults(4_096 * MIB);
        return switch (backend) {
            case MEMORY -> new InMemoryValidationStorage(1_000_000, 256 * MIB);
            case MVSTORE -> MvStoreValidationStorage.open(temp, disk);
            case FILE_POOL -> FilePoolValidationStorage.open(temp, disk);
        };
    }

    public static <K, T> void allocation(String label, List<K> handles, Function<K, T> read,
                                         ToLongFunction<T> consume) {
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        int warmup = 5_000;
        int measured = 10_000;
        consume(handles, read, consume, warmup);
        long before = bean.getCurrentThreadAllocatedBytes();
        long checksum = consume(handles, read, consume, measured);
        long allocated = bean.getCurrentThreadAllocatedBytes() - before;
        System.out.printf("allocation\t%s\t%d\t%d\t%d\t%d%n", label, warmup, measured, allocated, checksum);
    }

    private static <K, T> long consume(List<K> handles, Function<K, T> read,
                                    ToLongFunction<T> consume, int count) {
        long checksum = 0;
        for (int i = 0; i < count; i++) {
            var result = read.apply(handles.get(i % handles.size()));
            checksum += consume.applyAsLong(result);
            lastResult = result;
        }
        return checksum;
    }
}
