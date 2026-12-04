import guru.interlis.compiler.AnalysisReuse;
import guru.interlis.compiler.AnalysisSnapshot;
import guru.interlis.compiler.CompilationRequest;
import guru.interlis.compiler.CompilerEngines;
import guru.interlis.compiler.CompilerOptions;
import guru.interlis.compiler.ModelSelector;
import guru.interlis.compiler.SourceSet;
import guru.interlis.execution.CancellationToken;
import guru.interlis.model.Origin;
import guru.interlis.model.Symbol;
import guru.interlis.model.SymbolId;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Focused Java API counterprobe using the already resolved IlisMeta16 fixture. */
class DeclarationIndexStudy {
    public static void main(String[] args) throws Exception {
        String text = Files.readString(Path.of(args[0]));
        var initial = request(text, 1);
        String mode = args[1];
        var request = switch (mode) {
            case "fresh", "unchanged" -> initial;
            case "edited" -> request(text + "\n!! edited\n", 2);
            default -> throw new IllegalArgumentException(mode);
        };
        int warmups = Integer.parseInt(args[2]);
        int runs = Integer.parseInt(args[3]);
        var engine = CompilerEngines.create();
        var token = CancellationToken.none();
        var thread = ManagementFactory.getThreadMXBean();
        thread.setThreadCpuTimeEnabled(true);
        var reuse = AnalysisReuse.none();
        List<SymbolId> expected = null;
        if (!mode.equals("fresh")) {
            var previous = engine.analyze(initial, token);
            expected = declaredIds(previous);
            reuse = new AnalysisReuse(Optional.of(previous), previous.syntaxSnapshots());
        }
        var source = request.sources().sources().keySet().iterator().next();
        System.out.println("mode,trial,warmup,wallNanos,threadCpuNanos,declared");
        for (int trial = 1; trial <= warmups + runs; trial++) {
            long start = System.nanoTime();
            long cpu = thread.getCurrentThreadCpuTime();
            var result = engine.analyze(request, reuse, token);
            cpu = thread.getCurrentThreadCpuTime() - cpu;
            long wall = System.nanoTime() - start;
            var ids = declaredIds(result);
            if (expected == null) {
                expected = ids;
            }
            if (!expected.equals(ids) || !result.requestDiagnostics().isEmpty()
                    || result.semanticGraph().rootModels().size() != 1) {
                throw new AssertionError(result.requestDiagnostics());
            }
            if (!mode.equals("fresh")) {
                boolean sameSyntax = result.syntaxSnapshots().get(source) == reuse.previousSyntax().get(source);
                if (sameSyntax != mode.equals("unchanged")) {
                    throw new AssertionError("Unexpected syntax reuse in " + mode);
                }
            }
            System.out.printf("%s,%d,%s,%d,%d,%d%n", mode, trial, trial <= warmups, wall, cpu, ids.size());
        }
    }

    private static CompilationRequest request(String text, long revision) {
        var source = new SourceText(new SourceId("memory:/IlisMeta16.ili"), new SourceRevision(revision), text);
        return new CompilationRequest(List.of(new ModelSelector.BySource(source.id())),
                SourceSet.of(Map.of(source.id(), source)), CompilerOptions.defaults());
    }

    private static List<SymbolId> declaredIds(AnalysisSnapshot snapshot) {
        return snapshot.semanticGraph().symbols().stream()
                .filter(symbol -> symbol.origin() instanceof Origin.DeclaredOrigin)
                .map(Symbol::id).toList();
    }
}
