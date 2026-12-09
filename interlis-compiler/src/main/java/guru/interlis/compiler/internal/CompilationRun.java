package guru.interlis.compiler.internal;

import guru.interlis.compiler.AnalysisSnapshot;
import guru.interlis.compiler.CompilationFingerprint;
import guru.interlis.compiler.CompilationRequest;
import guru.interlis.compiler.SourceSet;
import guru.interlis.diagnostics.Diagnostic;
import guru.interlis.diagnostics.DiagnosticArgument;
import guru.interlis.diagnostics.DiagnosticCode;
import guru.interlis.diagnostics.DiagnosticDraft;
import guru.interlis.diagnostics.DiagnosticId;
import guru.interlis.diagnostics.Phase;
import guru.interlis.diagnostics.Severity;
import guru.interlis.execution.CancellationToken;
import guru.interlis.execution.OperationCancelledException;
import guru.interlis.execution.PhaseStatus;
import guru.interlis.execution.RunLifecycle;
import guru.interlis.model.SnapshotId;
import guru.interlis.model.LanguageVersion;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceText;
import guru.interlis.syntax.ParseMode;
import guru.interlis.syntax.ParseOptions;
import guru.interlis.syntax.SyntaxServices;
import guru.interlis.syntax.SyntaxSnapshot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** One run-local compiler execution; mutable state is never published. */
final class CompilationRun {
    private static final int SUPPORTED_LANGUAGE_COUNT = LanguageVersion.values().length;

    private final CompilationRequest request;
    private final Map<SourceId, SyntaxSnapshot> previousSyntax;
    private final Optional<AnalysisSnapshot> previousAnalysis;
    private final DefaultCompilerEngine.SnapshotFactory snapshotFactory;
    private final CancellationToken token;
    private final DiagnosticCollector collector;
    private final Map<SourceId, SyntaxSnapshot> syntax = new LinkedHashMap<>();
    CompilationRun(CompilationRequest request, Map<SourceId, SyntaxSnapshot> previousSyntax,
                   Optional<AnalysisSnapshot> previousAnalysis, DefaultCompilerEngine.SnapshotFactory snapshotFactory,
                   CancellationToken token) {
        this.request = Objects.requireNonNull(request, "request");
        this.previousSyntax = Objects.requireNonNull(previousSyntax, "previousSyntax");
        this.previousAnalysis = Objects.requireNonNull(previousAnalysis, "previousAnalysis");
        this.snapshotFactory = Objects.requireNonNull(snapshotFactory, "snapshotFactory");
        this.token = Objects.requireNonNull(token, "token");
        this.collector = new DiagnosticCollector(guru.interlis.diagnostics.DiagnosticCatalog.initial(),
                request.options().budget().maxDiagnostics());
    }

    RunOutput execute(ParseMode mode, RunLifecycle lifecycle) {
        SourceSet sourceSet = request.sources();
        var resolutionDiagnostics = verifySourceSet(sourceSet, lifecycle);
        parseSources(sourceSet, mode, lifecycle);
        token.throwIfCancellationRequested();
        IndexedDeclarations declarations = new DeclarationIndexer().index(List.copyOf(syntax.values()), previousAnalysis, token);
        var overlays = new OverlayBindings(declarations,request.options().overlays(),sourceSet.translations(),collector,token,request.options().budget());
        ModelIndex modelIndex = new ModelIndex(declarations, syntax);
        RootSelection roots;
        Closure closure;
        var indexPhase = lifecycle.beginPhase(Phase.DECLARATION_INDEXING,
                new guru.interlis.execution.RunEvent.PhaseMetadata(declarations.models().size()));
        PhaseStatus indexStatus = PhaseStatus.FAILED;
        try {
            token.throwIfCancellationRequested();
            RootSelector rootSelector = new RootSelector();
            roots = rootSelector.select(request.roots(), sourceSet.rootResolutions(), modelIndex, collector);
            ImportBinder importBinder = new ImportBinder();
            closure = importBinder.bind(roots.roots(), modelIndex, sourceSet, collector,overlays);
            if (roots.roots().isEmpty()) {
                closure = new Closure(List.of(), List.of(), java.util.Set.of(), List.of(),
                        closure.diagnostics(), new java.util.LinkedHashSet<>(closure.reasons()));
            }
            checkAllowedLanguages(closure);
            indexStatus = PhaseStatus.SUCCEEDED;
        } catch (OperationCancelledException | AnalysisBudgetExceededException cancelled) {
            indexStatus = PhaseStatus.CANCELLED;
            throw cancelled;
        } finally {
            indexPhase.finish(indexStatus);
        }

        CompilationFingerprint fingerprint = request.fingerprint();
        SnapshotId snapshotId = new SnapshotId("snap-" + Fingerprints.sha256(fingerprint.value()+"|snapshot-v2|"+mode+"|"
                +previousAnalysis.map(a->a.snapshotId().value()).orElse("none")));
        token.throwIfCancellationRequested();

        Map<SourceId, java.util.Set<String>> syntaxUnsupported = new LinkedHashMap<>();
        for (var entry : syntax.entrySet()) {
            token.throwIfCancellationRequested();
            var snapshot = entry.getValue();
            var unsupportedFeatures = snapshot.coverage().unsupportedFeatures();
            if (unsupportedFeatures.isEmpty()) continue;
            var unmatched = new java.util.LinkedHashSet<>(unsupportedFeatures);
            var nodes = new java.util.ArrayDeque<guru.interlis.syntax.SyntaxNode>();
            nodes.add(snapshot.root());
            while (!nodes.isEmpty()) {
                token.throwIfCancellationRequested();
                var node = nodes.removeFirst();
                switch (node) {
                    case guru.interlis.syntax.UnsupportedDeclarationSyntax unsupported -> unmatched.remove(unsupported.featureId());
                    case guru.interlis.syntax.UnsupportedTypeSyntax unsupported -> unmatched.remove(unsupported.featureId());
                    case guru.interlis.syntax.UnsupportedExpressionSyntax unsupported -> unmatched.remove(unsupported.featureId());
                    default -> { }
                }
                nodes.addAll(node.children());
            }
            if (!unmatched.isEmpty()) syntaxUnsupported.put(entry.getKey(), unmatched);
        }
        GraphBuilder builder = new GraphBuilder(declarations, sourceSet, closure, collector,
                snapshotId, syntaxUnsupported, token, request.options().budget(),overlays);
        var bindingPhase = lifecycle.beginPhase(Phase.BINDING,
                new guru.interlis.execution.RunEvent.PhaseMetadata(declarations.all().size()));
        GraphBuilder.GraphResult graphResult;
        PhaseStatus bindingStatus = PhaseStatus.FAILED;
        try {
            token.throwIfCancellationRequested();
            graphResult = builder.build();
            bindingStatus = PhaseStatus.SUCCEEDED;
        } catch (OperationCancelledException | AnalysisBudgetExceededException cancelled) {
            bindingStatus = PhaseStatus.CANCELLED;
            throw cancelled;
        } finally {
            bindingPhase.finish(bindingStatus);
        }
        token.throwIfCancellationRequested();
        List<Diagnostic> diagnostics = collector.freeze();
        var syntaxSources = RequestDiagnosticSelector.syntaxSources(closure, request, token);
        var requestDiagnostics = RequestDiagnosticSelector.select(diagnostics, closure, roots, syntaxSources, token);
        var coverage = AnalysisCoverageBuilder.build(closure, syntaxSources, syntax, requestDiagnostics,
                resolutionDiagnostics, graphResult, token);
        AnalysisSnapshot analysis = snapshotFactory.create(snapshotId, graphResult.graph(),
                revisions(sourceSet), syntax, diagnostics, requestDiagnostics, coverage,
                fingerprint, request.provenance());
        return new RunOutput(analysis, closure, roots);
    }

    private void checkAllowedLanguages(Closure closure) {
        var allowed = request.options().allowedLanguages();
        if (allowed.size() == SUPPORTED_LANGUAGE_COUNT) return;
        var versions = allowed.stream().map(LanguageVersion::literal).sorted().toList();
        for (var source : closure.sources()) {
            token.throwIfCancellationRequested();
            var header = syntax.get(source).language();
            if (header.version().isPresent() && !allowed.contains(header.version().orElseThrow())) {
                collector.emit(DiagnosticDraft.of(new DiagnosticCode("ILI-RES-0016"),
                                Severity.ERROR, Phase.SOURCE_RESOLUTION, "diagnostic.resolution.languageExcluded")
                        .at(header.headerRange().orElseThrow())
                        .argument(new DiagnosticArgument.TextArgument("actual", header.version().orElseThrow().literal()))
                        .argument(new DiagnosticArgument.IdentifierListArgument("allowed", versions)));
            }
        }
    }

    private Set<DiagnosticId> verifySourceSet(SourceSet sourceSet, RunLifecycle lifecycle) {
        var phase = lifecycle.beginPhase(Phase.SOURCE_RESOLUTION,
                new guru.interlis.execution.RunEvent.PhaseMetadata(sourceSet.sources().size()));
        PhaseStatus status = PhaseStatus.FAILED;
        try {
            token.throwIfCancellationRequested();
            long total = 0;
            for (SourceText text : sourceSet.sources().values()) {
                total = Math.addExact(total, text.length());
            }
            if (total > request.options().budget().maxTotalSourceUtf16Length()) {
                throw new AnalysisBudgetExceededException("maxTotalSourceUtf16Length",
                        request.options().budget().maxTotalSourceUtf16Length());
            }
            new SourceSetVerifier().verify(sourceSet, collector);
            var importedDiagnostics = Set.copyOf(collector.importAll(sourceSet.resolutionDiagnostics()).values());
            status = PhaseStatus.SUCCEEDED;
            return importedDiagnostics;
        } catch (OperationCancelledException | AnalysisBudgetExceededException cancelled) {
            status = PhaseStatus.CANCELLED;
            throw cancelled;
        } finally {
            phase.finish(status);
        }
    }

    private void parseSources(SourceSet sourceSet, ParseMode mode, RunLifecycle lifecycle) {
        var phase = lifecycle.beginPhase(Phase.LEXING,
                new guru.interlis.execution.RunEvent.PhaseMetadata(sourceSet.sources().size()));
        PhaseStatus status = PhaseStatus.FAILED;
        try {
            token.throwIfCancellationRequested();
            List<SourceId> ids = new ArrayList<>(sourceSet.sources().keySet());
            ids.sort(Comparator.comparing(SourceId::value));
            var options = new ParseOptions(mode, java.util.Optional.empty(), request.options().budget());
            var batch = SyntaxServices.batch(options, token);
            for (SourceId id : ids) {
                var snapshot = batch.prepare(sourceSet.sources().get(id), previousSyntax.get(id));
                syntax.put(id, snapshot);
                collector.importAll(snapshot.diagnostics());
            }
            status = PhaseStatus.SUCCEEDED;
        } catch (OperationCancelledException | AnalysisBudgetExceededException cancelled) {
            status = PhaseStatus.CANCELLED;
            throw cancelled;
        } finally {
            phase.finish(status);
        }
    }

    private Map<SourceId, guru.interlis.source.SourceRevision> revisions(SourceSet sourceSet) {
        Map<SourceId, guru.interlis.source.SourceRevision> result = new LinkedHashMap<>();
        sourceSet.sources().forEach((id, text) -> result.put(id, text.revision()));
        return result;
    }

    DiagnosticCollector collector() {
        return collector;
    }
}
