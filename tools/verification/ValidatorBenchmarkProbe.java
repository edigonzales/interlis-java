import com.sun.management.ThreadMXBean;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import guru.interlis.compiler.CompilationOutcome;
import guru.interlis.compiler.CompilationRequest;
import guru.interlis.compiler.CompilerEngines;
import guru.interlis.compiler.CompilerOptions;
import guru.interlis.compiler.ModelSelector;
import guru.interlis.compiler.SourceSet;
import guru.interlis.execution.CancellationToken;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import guru.interlis.transfer.TransferPlanner;
import guru.interlis.transfer.TransferPlanningResult;
import guru.interlis.validation.LocalValidator;
import guru.interlis.validation.ValidationOptions;
import guru.interlis.validation.ValidationPlanner;
import guru.interlis.validation.ValidationPlanningResult;
import guru.interlis.validation.ValidationReport;
import guru.interlis.xtf23.Xtf23Reader;
import guru.interlis.xtf24.Xtf24Reader;
import jdk.jfr.consumer.RecordingFile;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

class ValidatorBenchmarkProbe {
    public static void main(String[] args) throws Exception {
        if (args[0].equals("jfr")) {
            for (int i = 1; i < args.length; i++) summarize(Path.of(args[i]));
            return;
        }
        if (args[0].equals("reports")) {
            if (!verifyReports(Path.of(args[1]))) System.exit(1);
            return;
        }
        if (args[0].equals("controls")) {
            verifyControls(Path.of(args[1]), args.length == 2 || args[2].equals("B C"));
            return;
        }
        if (args[0].equals("pairs")) {
            if (!summarizePairs(Path.of(args[1]), args[2], 2, 20, List.of())) System.exit(1);
            return;
        }
        if (args[0].equals("targeted-pairs")) {
            int scored = Integer.parseInt(args[2]);
            if (scored != 4 && scored != 20) throw new IllegalArgumentException("Expected 4 or 20 scored pairs");
            var selected = Files.readAllLines(Path.of(args[3]));
            if (selected.isEmpty()) throw new IllegalArgumentException("No selected benchmark cells");
            summarizePairs(Path.of(args[1]), "targeted", scored == 4 ? 1 : 2, scored, selected);
            return;
        }
        if (args[0].equals("singlepass-pairs")) {
            if (!summarizeSinglepassPairs(Path.of(args[1]))) System.exit(1);
            return;
        }
        var token = CancellationToken.none();
        var xtf = Path.of(args[1]);
        var model = "Scalar" + args[0];
        var ili = xtf.resolveSibling("models").resolve(model + ".ili");
        var id = new SourceId(ili.toUri().toString());
        var source = new SourceText(id, new SourceRevision(1), Files.readString(ili));
        var selector = new ModelSelector.ByName(model, Optional.empty(), Optional.empty());
        var request = new CompilationRequest(List.of(selector), SourceSet.of(Map.of(id, source)),
                CompilerOptions.defaults());
        var compilation = CompilerEngines.create().compile(request, token);
        if (!(compilation instanceof CompilationOutcome.Succeeded succeeded)) {
            throw new IllegalStateException(compilation.toString());
        }
        var transfer = ((TransferPlanningResult.Ready) TransferPlanner.plan(succeeded.schema())).plan();
        var validation = ((ValidationPlanningResult.Ready) ValidationPlanner.plan(transfer)).plan();
        var allocations = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!allocations.isThreadAllocatedMemoryEnabled()) allocations.setThreadAllocatedMemoryEnabled(true);
        var options = ValidationOptions.defaults();
        ValidationReport report;
        long before = allocations.getCurrentThreadAllocatedBytes();
        long start = System.nanoTime();
        try (var file = Files.newInputStream(xtf);
             var reader = args[0].equals("23") ? new Xtf23Reader(transfer, file) : new Xtf24Reader(transfer, file)) {
            report = LocalValidator.validate(validation, reader, options, token);
        }
        long elapsed = System.nanoTime() - start;
        long allocated = allocations.getCurrentThreadAllocatedBytes() - before;
        if (report.inspectedObjects() != 60_036 || report.inspectedBaskets() != 3
                || report.detectedViolations() != 0 || !report.coverage().unsupportedValues().isEmpty()
                || !report.coverage().missingRuntimeContext().isEmpty()
                || !report.coverage().incompleteContext().isEmpty()) {
            throw new IllegalStateException(report.toString());
        }
        long checked = report.coverage().checked().stream().mapToLong(rule -> rule.occurrences()).sum();
        if (args.length == 3) Files.writeString(Path.of(args[2]), report.toString());
        System.out.printf("%s\t%d\t%d\t%d\t%d\t%d%n",
                args[0], elapsed, allocated, report.inspectedObjects(), report.detectedViolations(), checked);
    }

    private static void verifyControls(Path directory, boolean paired) throws Exception {
        for (var kind : List.of("scalar-23", "scalar-24", "area", "surface")) {
            var baseline = readReport(directory.resolve(kind + "-B.json"));
            if (paired) {
                var candidate = readReport(directory.resolve(kind + "-C.json"));
                baseline.remove("version");
                candidate.remove("version");
                if (!baseline.equals(candidate)) {
                    throw new IllegalStateException(kind + " B/C reports differ");
                }
            }
            var diagnostics = baseline.getAsJsonArray("diagnostics");
            var codes = diagnostics.asList().stream()
                    .map(value -> value.getAsJsonObject().get("code").getAsString()).toList();
            long objects = kind.startsWith("scalar") ? 60_036 : 2;
            var expected = switch (kind) {
                case "scalar-23", "scalar-24" -> List.of("REFERENCE_TARGET_MISSING", "DATASET_UNIQUE_DUPLICATE");
                case "area" -> java.util.Collections.nCopies(4, "GEOMETRY_AREA_OVERLAP");
                case "surface" -> List.of("SET_CONSTRAINT_FALSE");
                default -> throw new IllegalStateException(kind);
            };
            if (!baseline.get("completed").getAsBoolean() || baseline.get("objects").getAsLong() != objects
                    || baseline.get("violations").getAsLong() != expected.size() || !expected.equals(codes)
                    || kind.equals("surface") && !diagnostics.get(0).getAsJsonObject().getAsJsonObject("geometryEvidence")
                            .get("code").getAsString().equals("GEOMETRY_AREA_OVERLAP")) {
                throw new IllegalStateException(kind + " unexpected report: " + baseline);
            }
            System.out.println(kind + " " + codes);
        }
    }

    private static boolean verifyReports(Path directory) throws Exception {
        System.out.println("workload\tbackend\tpair\tlane\tcommit\tseconds\trss_bytes\texit\tobjects"
                + "\tviolations\tcompleted\tvalid\tobjects_per_second");
        boolean allValid = true;
        var expectedReports = new HashMap<List<String>, JsonObject>();
        var rows = Files.readAllLines(directory.resolve("timing.tsv"));
        if (rows.size() <= 1) throw new IllegalArgumentException("No measurements in " + directory);
        for (var row : rows.subList(1, rows.size())) {
            var fields = row.split("\t", -1);
            var path = directory.resolve(fields[0] + "-" + fields[1])
                    .resolve(fields[2] + "-" + fields[3]).resolve("report.json");
            long objects = 0;
            long violations = 0;
            boolean completed = false;
            double seconds = 0;
            boolean valid;
            try {
                var report = readReport(path);
                completed = report.get("completed").getAsBoolean();
                objects = report.get("objects").getAsLong();
                violations = report.get("violations").getAsLong();
                seconds = Double.parseDouble(fields[5]);
                String status = switch (fields[9]) {
                    case "0" -> "passed";
                    case "5" -> "incomplete";
                    default -> "rejected";
                };
                report.remove("version");
                var expected = expectedReports.putIfAbsent(List.of(fields[0], fields[12]), report);
                valid = completed && Double.isFinite(seconds) && seconds > 0 && Long.parseLong(fields[6]) > 0
                        && Boolean.parseBoolean(fields[8]) && fields[7].equals(fields[9])
                        && fields[9].equals(report.get("exitCode").getAsString())
                        && status.equals(report.get("status").getAsString())
                        && Long.parseLong(fields[10]) == objects && Long.parseLong(fields[11]) == violations
                        && examplesMatch(report, fields[12])
                        && (!fields[0].equals("p2-reference-24") || referenceInputsMatch(report, fields[12]))
                        && (expected == null || expected.equals(report));
            } catch (java.io.IOException | RuntimeException exception) {
                System.err.println(path + ": " + exception);
                valid = false;
            }
            if (!valid) System.err.println("Unexpected run at " + path);
            allValid &= valid;
            System.out.printf(Locale.ROOT, "%s\t%d\t%d\t%b\t%b\t%.2f%n",
                    String.join("\t", List.of(fields).subList(0, 8)), objects, violations, completed, valid,
                    seconds > 0 ? objects / seconds : 0);
        }
        return allValid;
    }

    private static boolean summarizePairs(Path runs, String mode, int warmups, int scored,
                                          List<String> selected) throws java.io.IOException {
        boolean targeted = mode.equals("targeted");
        boolean geologyRss = mode.equals("geology-rss");
        boolean p2 = mode.equals("p2-main");
        boolean p3 = mode.equals("p3-main");
        boolean p4 = mode.equals("p4-main");
        var cells = new LinkedHashMap<List<String>, Sample[][]>();
        for (var row : Files.readAllLines(runs).stream().skip(1).toList()) {
            var fields = row.split("\t", -1);
            var key = List.of(fields[0], fields[1]);
            var cell = cells.computeIfAbsent(key, ignored -> new Sample[warmups + scored][2]);
            int pair = Integer.parseInt(fields[2]) - 1;
            int lane = switch (fields[3]) {
                case "B" -> 0;
                case "C" -> 1;
                default -> throw new IllegalArgumentException("Unexpected measurement lane " + fields[3]);
            };
            if (pair < 0 || pair >= cell.length || cell[pair][lane] != null || !fields[11].equals("true")) {
                throw new IllegalArgumentException("Invalid paired run " + row);
            }
            int firstLane = pair % 2;
            if (lane != firstLane && cell[pair][firstLane] == null
                    || targeted && pair > 0 && (cell[pair - 1][0] == null || cell[pair - 1][1] == null)) {
                throw new IllegalArgumentException("Unexpected lane order in " + row);
            }
            cell[pair][lane] = new Sample(Double.parseDouble(fields[5]), Long.parseLong(fields[6]) / 1048576.0);
        }
        int expectedCells = targeted ? selected.size() : geologyRss ? 1 : p4 ? 31 : p2 || p3 ? 23 : 20;
        if (cells.size() != expectedCells || geologyRss && !cells.containsKey(List.of("so-geology", "mvstore"))) {
            throw new IllegalArgumentException("Expected " + expectedCells + " cells, got " + cells.keySet());
        }
        if ((p2 || p3 || p4) && !cells.keySet().stream().allMatch(cell -> isP2Cell(cell) || p4 && isAreaCell(cell))) {
            throw new IllegalArgumentException("Unexpected workload/backend cells: " + cells.keySet());
        }
        if (targeted) {
            if (!cells.keySet().stream().map(cell -> String.join("/", cell)).allMatch(selected::contains)) {
                throw new IllegalArgumentException("Measurements do not match selection: " + cells.keySet());
            }
            System.out.println("| Workload / storage | Baseline time s | Candidate time s | Time R [L, U]"
                    + " | Baseline peak RSS MiB | Candidate peak RSS MiB | RSS R [L, U] |");
            System.out.println("| --- | ---: | ---: | ---: | ---: | ---: | ---: |");
        } else {
            System.out.println("| Workload / storage | Baseline time s | Candidate time s | Time R [L, U] | Time decision"
                    + " | Baseline peak RSS MiB | Candidate peak RSS MiB | RSS R [L, U] | RSS decision |");
            System.out.println("| --- | ---: | ---: | ---: | --- | ---: | ---: | ---: | --- |");
        }
        boolean passed = true;
        for (var entry : cells.entrySet()) {
            var name = entry.getKey();
            var cell = entry.getValue();
            for (var pair : cell) {
                if (pair[0] == null || pair[1] == null) {
                    throw new IllegalArgumentException("Missing sample in " + name);
                }
            }
            var time = comparison(cell, Sample::seconds, warmups);
            var rss = comparison(cell, Sample::rssMiB, warmups);
            if (targeted) {
                System.out.printf(Locale.ROOT, "| %s | %s | %s | %s | %s | %s | %s |%n",
                        String.join(" / ", name), time.baseline(), time.candidate(), time.fullInterval(),
                        rss.baseline(), rss.candidate(), rss.fullInterval());
                continue;
            }
            String workload = name.getFirst();
            boolean filePool = name.get(1).equals("file-pool");
            double timeTarget = 1;
            double upperTarget = 1;
            if (p4 && isSyntheticArea(workload)) {
                timeTarget = 0.85;
                upperTarget = 0.95;
            } else if (p2 && !filePool && List.of("unique-four-23", "unique-composite-24", "p2-reference-24")
                    .contains(workload)) {
                timeTarget = 0.85;
                upperTarget = 0.95;
            } else if (!p2 && !p3 && !p4 && !filePool && workload.equals("unique-four-23")) {
                timeTarget = 0.65;
                upperTarget = 0.75;
            } else if (!p2 && !p3 && !p4 && (workload.equals("unique-text-23") || workload.equals("unique-composite-24"))) {
                timeTarget = 0.80;
                upperTarget = 0.90;
            }
            boolean timePass = time.ratio() <= timeTarget && time.upper() <= upperTarget;
            boolean rssProven = rss.ratio() <= 1 && rss.upper() <= 1;
            String timeDecision = timePass ? "Passed" : time.lower() > 1 ? "Regression"
                    : (p2 || p4) && time.upper() > 1 ? "Inconclusive"
                    : timeTarget < 1 ? "Target missed" : "Inconclusive";
            String rssDecision = rssProven ? "Passed" : rss.lower() > 1 ? "Regression"
                    : rss.ratio() > 1 ? "Open" : p2 || p3 || p4 ? "Inconclusive (check retention)" : "Inconclusive";
            passed &= geologyRss ? rssProven : timePass && (p4 ? rssProven : rss.ratio() <= 1);
            System.out.printf(Locale.ROOT, "| %s | %s | %s | %s | %s | %s | %s | %s | %s |%n",
                    String.join(" / ", name), time.baseline(), time.candidate(), time.interval(), timeDecision,
                    rss.baseline(), rss.candidate(), rss.interval(), rssDecision);
        }
        return passed;
    }

    private static boolean summarizeSinglepassPairs(Path runs) throws java.io.IOException {
        var cells = new LinkedHashMap<String, Sample[][]>();
        for (var row : Files.readAllLines(runs).stream().skip(1).toList()) {
            var fields = row.split("\t", -1);
            String version = fields[3];
            int pair = Integer.parseInt(fields[0]) - 1;
            int lane = switch (fields[1]) {
                case "B" -> 0;
                case "C" -> 1;
                default -> throw new IllegalArgumentException("Unexpected measurement lane " + fields[1]);
            };
            long nanos = Long.parseLong(fields[4]);
            var cell = cells.computeIfAbsent(version, ignored -> new Sample[22][2]);
            if (pair < 0 || pair >= cell.length || cell[pair][lane] != null
                    || lane != pair % 2 && cell[pair][pair % 2] == null
                    || nanos <= 0 || Long.parseLong(fields[5]) <= 0
                    || !fields[6].equals("60036") || !fields[7].equals("0") || !fields[8].equals("1740108")) {
                throw new IllegalArgumentException("Invalid Singlepass run " + row);
            }
            cell[pair][lane] = new Sample(nanos / 1e9, 0);
        }
        if (!cells.keySet().equals(java.util.Set.of("23", "24"))) {
            throw new IllegalArgumentException("Expected both XTF versions, got " + cells.keySet());
        }
        System.out.println("| XTF | Baseline time s | Candidate time s | Time R [L, U] | Time decision |");
        System.out.println("| --- | ---: | ---: | ---: | --- |");
        boolean passed = true;
        for (var entry : cells.entrySet()) {
            for (var pair : entry.getValue()) {
                if (pair[0] == null || pair[1] == null) {
                    throw new IllegalArgumentException("Missing Singlepass sample for XTF " + entry.getKey());
                }
            }
            var time = comparison(entry.getValue(), Sample::seconds, 2);
            boolean timePass = time.ratio() <= 1 && time.upper() <= 1;
            passed &= timePass;
            System.out.printf(Locale.ROOT, "| %s | %s | %s | %s | %s |%n",
                    entry.getKey(), time.baseline(), time.candidate(), time.interval(),
                    timePass ? "Passed" : time.lower() > 1 ? "Regression" : "Inconclusive");
        }
        return passed;
    }

    private static boolean isP2Cell(List<String> cell) {
        String backend = cell.get(1);
        boolean memory = backend.equals("memory");
        boolean mvstore = backend.equals("mvstore");
        boolean filePool = backend.equals("file-pool");
        return switch (cell.getFirst()) {
            case "scalar-23", "scalar-24", "geometry", "unique-four-23", "p2-reference-24" ->
                    memory || mvstore || filePool;
            case "so-buildings", "so-geology" -> mvstore || filePool;
            case "unique-text-23", "unique-composite-24" -> memory || mvstore;
            default -> false;
        };
    }

    private static boolean isAreaCell(List<String> cell) {
        var backend = cell.get(1);
        if (isSyntheticArea(cell.getFirst())) return backend.equals("memory") || backend.equals("mvstore");
        return cell.getFirst().equals("fff-ag-complete") && (backend.equals("mvstore") || backend.equals("file-pool"));
    }

    private static boolean isSyntheticArea(String workload) {
        return switch (workload) {
            case "area-23", "area-24", "without-gaps-24" -> true;
            default -> false;
        };
    }

    private static Comparison comparison(Sample[][] cell, java.util.function.ToDoubleFunction<Sample> metric,
                                         int warmups) {
        int count = cell.length - warmups;
        var baseline = new double[count];
        var candidate = new double[count];
        var ratios = new double[count];
        for (int i = 0; i < count; i++) {
            baseline[i] = metric.applyAsDouble(cell[i + warmups][0]);
            candidate[i] = metric.applyAsDouble(cell[i + warmups][1]);
            ratios[i] = Math.log(candidate[i] / baseline[i]);
        }
        double mean = Arrays.stream(ratios).average().orElseThrow();
        double squares = Arrays.stream(ratios).map(z -> (z - mean) * (z - mean)).sum();
        double critical = count == 4 ? 3.182446305284263 : 2.093024054408263;
        double margin = critical * Math.sqrt(squares / (count - 1) / count);
        return new Comparison(Math.exp(mean), Math.exp(mean - margin), Math.exp(mean + margin),
                spread(baseline), spread(candidate));
    }

    private static String spread(double[] values) {
        Arrays.sort(values);
        int middle = values.length / 2;
        double median = (values[middle - 1] + values[middle]) / 2;
        return String.format(Locale.ROOT, "%.2f [%.2f, %.2f]", median, values[0], values[values.length - 1]);
    }

    private record Sample(double seconds, double rssMiB) { }

    private record Comparison(double ratio, double lower, double upper, String baseline, String candidate) {
        String interval() {
            return String.format(Locale.ROOT, "%.9f [%.9f, %.9f]", ratio, lower, upper);
        }

        String fullInterval() {
            return ratio + " [" + lower + ", " + upper + "]";
        }
    }

    private static JsonObject readReport(Path path) throws java.io.IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    private static boolean referenceInputsMatch(JsonObject report, String variant) {
        var inputs = report.getAsJsonArray("inputs");
        if (inputs.size() != 2 || !report.get("scope").getAsString().equals("supplied-dataset")) return false;
        var east = variant.isEmpty() ? "/sector-east.xtf" : "/sector-east-damaged.xtf";
        for (int i = 0; i < inputs.size(); i++) {
            var input = inputs.get(i).getAsJsonObject();
            if (!input.get("path").getAsString().endsWith(i == 0 ? east : "/sector-west.xtf")
                    || !input.get("role").getAsString().equals("primary")
                    || !input.get("format").getAsString().equals("xtf24")) return false;
        }
        return true;
    }

    private static boolean examplesMatch(JsonObject report, String variant) {
        var diagnostics = report.getAsJsonArray("diagnostics");
        var unchecked = report.getAsJsonArray("unchecked");
        boolean truncated = report.get("diagnosticsTruncated").getAsBoolean();
        switch (variant) {
            case "":
                return diagnostics.isEmpty() && unchecked.isEmpty() && !truncated;
            case "fff-ag-complete":
                return diagnostics.isEmpty() && !truncated && unchecked.size() == 1
                        && unchecked.get(0).getAsString().equals("NO_VIOLATION_IN_AVAILABLE_SCOPE predefined:ILI23:METAOBJECT.NameUnique");
            case "mixed":
                return diagnostics.size() == 3 && !truncated
                        && malformed(diagnostics.get(0).getAsJsonObject(), "basket-1", "item-1", "/sample", "abc", 18, "mixed.xtf", 0)
                        && malformed(diagnostics.get(1).getAsJsonObject(), "basket-2", "item-20001", "/enabled", "maybe", 20032, "mixed.xtf", 0)
                        && malformed(diagnostics.get(2).getAsJsonObject(), "basket-3", "item-59999", "/choice", "dark..red", 60044, "mixed.xtf", 0);
            case "frequent", "p2-frequent-24":
                if (diagnostics.size() != 16 || !truncated) return false;
                for (int i = 0; i < diagnostics.size(); i++) {
                    int item = 2 * (i + 1);
                    if (!malformed(diagnostics.get(i).getAsJsonObject(), "basket-1", "item-" + item,
                            "/sample", "abc", item + 17, "frequent.xtf", 0)) return false;
                }
                return true;
            case "area-damaged":
                return diagnostics.size() == 2 && !truncated
                        && malformed(diagnostics.get(0).getAsJsonObject(), "b", "1", "/shape/RING[1]/LINE[1]", "false", 16, "area-damaged.xtf", 1)
                        && malformed(diagnostics.get(1).getAsJsonObject(), "b", "1", "/shape/RING[1]/LINE[1]", "abc", 23, "area-damaged.xtf", 2)
                        && unchecked.asList().stream().anyMatch(gap -> gap.getAsString().startsWith("UNDETERMINED "));
            case "few-errors":
                return diagnostics.size() == 3 && !truncated
                        && malformed(diagnostics.get(0).getAsJsonObject(), "basket", "o8", "/number", "invalid", 10, "few-errors.xtf", 0)
                        && malformed(diagnostics.get(1).getAsJsonObject(), "basket", "o8", "/active", "invalid", 10, "few-errors.xtf", 0)
                        && duplicate(diagnostics.get(2).getAsJsonObject(), "o7", "o9")
                        && unchecked.asList().stream().anyMatch(gap -> gap.getAsString().startsWith("UNDETERMINED "));
            case "frequent-errors":
                if (diagnostics.size() != 16 || !truncated
                        || unchecked.asList().stream().noneMatch(gap -> gap.getAsString().startsWith("UNDETERMINED "))) return false;
                for (int i = 0; i < diagnostics.size(); i++) {
                    int item = 10 * i;
                    if (!malformed(diagnostics.get(i).getAsJsonObject(), "basket", "o" + item,
                            "/number", "invalid", item + 2, "frequent-errors.xtf", 0)) return false;
                }
                return true;
            case "duplicate":
                return diagnostics.size() == 1 && !truncated && unchecked.isEmpty()
                        && duplicate(diagnostics.get(0).getAsJsonObject(), "entry-1", "entry-2");
            case "p2-reference-damaged":
                return diagnostics.size() == 3 && !truncated && unchecked.size() == 2
                        && unchecked.get(0).getAsString().startsWith("INCOMPLETE_CONTEXT ")
                        && unchecked.get(1).getAsString().equals("Incomplete context for VALUE_RANGE")
                        && malformed(diagnostics.get(0).getAsJsonObject(), "sector-east-1", "verification-0",
                                "/expected", "unreadable", 1806, "sector-east-damaged.xtf", 0)
                        && referenceFinding(diagnostics.get(1).getAsJsonObject(), "REFERENCE_TARGET_MISSING",
                                "observation-0", "/pointer/target")
                        && referenceFinding(diagnostics.get(2).getAsJsonObject(), "MANDATORY_CONSTRAINT_FALSE",
                                "verification-1", "");
            default:
                throw new IllegalArgumentException("Unknown damaged input " + variant);
        }
    }

    private static boolean referenceFinding(JsonObject diagnostic, String code, String tid, String path) {
        var location = diagnostic.getAsJsonObject("location");
        return diagnostic.get("code").getAsString().equals(code)
                && location.get("source").getAsString().endsWith("/sector-east-damaged.xtf")
                && location.get("bid").getAsString().equals("sector-east-1")
                && location.get("tid").getAsString().equals(tid)
                && location.get("path").getAsString().equals(path);
    }

    private static boolean duplicate(JsonObject diagnostic, String subject, String witness) {
        return diagnostic.get("code").getAsString().equals("DATASET_UNIQUE_DUPLICATE")
                && diagnostic.getAsJsonObject("location").get("tid").getAsString().equals(subject)
                && diagnostic.getAsJsonArray("relatedLocations").get(0).getAsJsonObject()
                       .get("tid").getAsString().equals(witness);
    }

    private static boolean malformed(JsonObject diagnostic, String basket, String object, String path,
                                     String lexeme, int line, String input, int axis) {
        var location = diagnostic.getAsJsonObject("location");
        var actualPath = location.get("path").getAsString();
        boolean pathMatches = axis == 0 ? path.equals(actualPath)
                : actualPath.startsWith(path) && actualPath.endsWith("/AXIS[" + axis + "]");
        return diagnostic.get("code").getAsString().equals("MALFORMED_TRANSFER_VALUE")
                && diagnostic.getAsJsonArray("arguments").contains(new JsonPrimitive(lexeme))
                && location.get("bid").getAsString().equals(basket)
                && location.get("tid").getAsString().equals(object)
                && pathMatches && location.get("input").getAsString().endsWith("/" + input)
                && location.get("line").getAsInt() == line && location.get("column").getAsInt() > 0;
    }

    private static void summarize(Path file) throws Exception {
        long allocated = 0;
        long heap = 0;
        long committedHeap = 0;
        long postGcHeap = 0;
        long collections = 0;
        long pauseNanos = 0;
        long gcCpuNanos = 0;
        long exceptions = 0;
        try (var recording = new RecordingFile(file)) {
            while (recording.hasMoreEvents()) {
                var event = recording.readEvent();
                switch (event.getEventType().getName()) {
                    case "jdk.ObjectAllocationSample" -> allocated += event.getLong("weight");
                    case "jdk.GCHeapSummary" -> {
                        long used = event.getLong("heapUsed");
                        heap = Math.max(heap, used);
                        committedHeap = Math.max(committedHeap, event.getLong("heapSpace.committedSize"));
                        if (event.getString("when").equals("After GC")) postGcHeap = Math.max(postGcHeap, used);
                    }
                    case "jdk.GarbageCollection" -> {
                        collections++;
                        pauseNanos += event.getDuration("sumOfPauses").toNanos();
                    }
                    case "jdk.GCCPUTime" -> gcCpuNanos += event.getDuration("userTime").toNanos()
                            + event.getDuration("systemTime").toNanos();
                    case "jdk.ExceptionStatistics" -> exceptions = Math.max(exceptions, event.getLong("throwables"));
                    default -> { }
                }
            }
        }
        long objects = readReport(file.resolveSibling("report.json")).get("objects").getAsLong();
        System.out.printf(Locale.ROOT, "%s/%s\t%d\t%d\t%.2f\t%d\t%d\t%d\t%d\t%d\t%d\t%d%n",
                file.getParent().getParent().getFileName(), file.getParent().getFileName(), objects, allocated,
                (double) allocated / objects, heap, collections, pauseNanos, gcCpuNanos, exceptions,
                committedHeap, postGcHeap);
    }
}
