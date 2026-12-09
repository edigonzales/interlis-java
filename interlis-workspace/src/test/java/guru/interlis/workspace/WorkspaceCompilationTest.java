package guru.interlis.workspace;

import guru.interlis.compiler.CompilationOutcome;
import guru.interlis.compiler.CompilerEngines;
import guru.interlis.compiler.ModelSelector;
import guru.interlis.compiler.RejectionReason;
import guru.interlis.compiler.query.LanguageQueries;
import guru.interlis.execution.CancellationReason;
import guru.interlis.execution.CancellationToken;
import guru.interlis.execution.RunContextFactory;
import guru.interlis.source.SourceId;
import guru.interlis.syntax.ParseMode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceCompilationTest {
    @Test
    void malformedTypesAndFormationsKeepTheirWorkspaceSourceAndNeighbour() {
        for (String version : List.of("2.3", "2.4")) {
            for (String body : List.of("DOMAIN Broken=TEXT*2147483648;",
                    "STRUCTURE S=END S; STRUCTURE B=items:LIST {2..1} OF S; END B;",
                    "STRUCTURE S EXTENDS INTERLIS.LineSegment=END S; LINE FORM Curve:M.S;",
                    "STRUCTURE S EXTENDS INTERLIS.LineSegment=END S; LINE FORM Curve (ABSTRACT):S;",
                    "TOPIC T=CLASS A=END A; VIEW V INSPECTION OF A->; = END V; END T;",
                    "TOPIC T=CLASS A=END A; VIEW V INSPECTION; = END V; END T;")) {
                try (var workspace = WorkspaceTestSupport.workspace()) {
                    var source = WorkspaceTestSupport.add(workspace, "memory:/root.ili", "INTERLIS " + version
                            + "; CONTRACTED MODEL M AT \"x\" VERSION \"1\" = " + body + " DOMAIN Next=TEXT*7; END M.");
                    var request = new WorkspaceCompileRequest(workspace.currentRevision(),
                            List.of(new ModelSelector.BySource(source.id())));
                    var result = assertInstanceOf(CompilationOutcome.Rejected.class,
                            workspace.compile(request, RunContextFactory.defaults().createRoot(), CancellationToken.none()), body);
                    assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), result.rejection().reasons());
                    assertTrue(result.analysis().requestDiagnostics().stream().flatMap(d -> d.primaryRange().stream())
                            .anyMatch(range -> range.source().equals(source.id()) && range.revision().equals(source.revision())));
                    int next = source.text().indexOf("Next");
                    var hit = LanguageQueries.create().symbolAt(result.analysis(), source.range(next, next), CancellationToken.none())
                            .known().orElseThrow();
                    assertEquals("Next", result.analysis().semanticGraph().symbol(hit.symbol()).orElseThrow().name().value());
                }
            }
        }
    }

    @Test
    void detachedSyntaxHintsRequireTheCapturedRevisionAndParseMode() {
        var id = new SourceId("memory:/root.ili");
        var token = CancellationToken.none();
        var roots = List.<ModelSelector>of(new ModelSelector.BySource(id));
        var text = "INTERLIS 2.4; MODEL Root AT \"x\" VERSION \"1\" = END Root.";
        try (var workspace = Workspaces.create(CompilerEngines.create(), WorkspaceConfiguration.defaults())) {
            WorkspaceTestSupport.add(workspace, id.value(), text);
            var request = new AnalysisRequest(workspace.currentRevision(), roots);
            var initial = workspace.capture(request, ParseMode.STRICT, Map.of(), token);
            var hints = initial.reuse().previousSyntax();
            assertSame(hints.get(id), workspace.capture(request, ParseMode.STRICT, hints, token)
                    .reuse().previousSyntax().get(id));
            assertEquals(ParseMode.EDITOR, workspace.capture(request, ParseMode.EDITOR, hints, token)
                    .reuse().previousSyntax().get(id).mode());

            workspace.update(new SourceUpdate(id, new SourceExpectation.At(workspace.source(id).orElseThrow().revision()),
                    new SourceChange.Replace(text.replace("Root", "Replacement"))));
            var changed = workspace.capture(new AnalysisRequest(workspace.currentRevision(), roots), ParseMode.STRICT, hints, token);
            assertEquals("Replacement", changed.resolution().rootLocations().getFirst().modelName());
            assertNotEquals(hints.get(id).source().revision(), changed.reuse().previousSyntax().get(id).source().revision());
            assertEquals(0, workspace.metrics().acceptedAnalyses());
        }
    }

    @Test
    void capturedCompilationReportsItsActualStrictInputsAndEarlyCancellation() {
        var id = new SourceId("memory:/root.ili");
        try (var workspace = Workspaces.create(CompilerEngines.create(), WorkspaceConfiguration.defaults())) {
            workspace.update(new SourceUpdate(id, new SourceExpectation.Absent(), new SourceChange.Replace(
                    "INTERLIS 2.4; MODEL Root AT \"x\" VERSION \"1\" = END Root.")));
            var request = new WorkspaceCompileRequest(workspace.currentRevision(), List.of(new ModelSelector.BySource(id)));
            var contexts = RunContextFactory.defaults();
            var captured = workspace.compileCaptured(request, contexts.createRoot(), CancellationToken.none());
            var success = assertInstanceOf(CompilationOutcome.Succeeded.class, captured.outcome());
            var input = captured.capture().orElseThrow();
            assertEquals(input.request().sources().sources().get(id), success.analysis().syntaxSnapshot(id).orElseThrow().source());
            assertEquals(ParseMode.STRICT, input.reuse().previousSyntax().get(id).mode());
            assertEquals("Root", input.resolution().rootLocations().getFirst().modelName());
            var cancelled = workspace.compileCaptured(request, contexts.createRoot(),
                    CancellationToken.requested(CancellationReason.USER_REQUESTED));
            assertInstanceOf(CompilationOutcome.Cancelled.class, cancelled.outcome());
            assertTrue(cancelled.capture().isEmpty());
        }
    }
}
