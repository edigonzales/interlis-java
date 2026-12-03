package guru.interlis.workspace;

import guru.interlis.compiler.CompilationOutcome;
import guru.interlis.compiler.CompilerEngines;
import guru.interlis.compiler.ModelSelector;
import guru.interlis.execution.CancellationReason;
import guru.interlis.execution.CancellationToken;
import guru.interlis.execution.RunContextFactory;
import guru.interlis.source.SourceId;
import guru.interlis.syntax.ParseMode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceCompilationTest {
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
