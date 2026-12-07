package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.DomainReferenceType;
import guru.interlis.model.DomainSymbol;
import guru.interlis.model.FunctionSymbol;
import guru.interlis.model.ParameterSymbol;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static guru.interlis.compiler.CompilerTestSupport.parse;
import static guru.interlis.compiler.CompilerTestSupport.request;
import static guru.interlis.compiler.CompilerTestSupport.source;
import static org.junit.jupiter.api.Assertions.*;

class FinalDomainMandatoryContractTest {
    @Test
    void attributesCanAddMandatoryAndSignaturesInheritTheDomainRequirement() {
        for (String version : List.of("2.3", "2.4")) {
            var result = assertInstanceOf(CompilationOutcome.Succeeded.class, compile(model(version, """
                    DOMAIN Required (FINAL) = MANDATORY TEXT*10;
                    PARAMETER loose: Wide; required: Required; explicit: MANDATORY Required;
                    FUNCTION looseCall(value: Wide): Wide;
                    FUNCTION requiredCall(value: Required): Required;
                    STRUCTURE S = field: MANDATORY Wide; END S;
                    TOPIC T = CLASS C =
                      field: MANDATORY Wide;
                      optionalField: Wide;
                      MANDATORY CONSTRAINT DEFINED(looseCall(UNDEFINED)) AND DEFINED(requiredCall(field));
                    END C; END T;
                    """)));
            var graph = result.schema().semanticGraph();
            var wide = graph.symbols().stream().filter(DomainSymbol.class::isInstance)
                    .map(DomainSymbol.class::cast).filter(d -> d.name().value().equals("Wide")).findFirst().orElseThrow();
            assertFalse(wide.mandatory());
            var attributes = graph.symbols().stream().filter(AttributeSymbol.class::isInstance)
                    .map(AttributeSymbol.class::cast)
                    .filter(a -> graph.type(a.declaredType()).orElseThrow() instanceof DomainReferenceType reference
                            && reference.targetDomain().equals(wide.id())).toList();
            assertEquals(List.of("field", "field", "optionalField"),
                    attributes.stream().map(a -> a.name().value()).toList());
            assertEquals(List.of(true, true, false), attributes.stream().map(AttributeSymbol::mandatory).toList());
            var parameters = graph.symbols().stream().filter(ParameterSymbol.class::isInstance)
                    .map(ParameterSymbol.class::cast).filter(p -> Set.of("loose", "required", "explicit")
                            .contains(p.name().value())).toList();
            assertEquals(List.of(false, true, true), parameters.stream().map(ParameterSymbol::mandatory).toList());
            var functions = graph.symbols().stream().filter(FunctionSymbol.class::isInstance)
                    .map(FunctionSymbol.class::cast).filter(f -> f.name().value().endsWith("Call")).toList();
            assertEquals(List.of(false, true), functions.stream().map(f -> f.parameters().getFirst().mandatory()).toList());
            assertEquals(List.of(false, true), functions.stream().map(FunctionSymbol::returnMandatory).toList());
        }
    }

    @Test
    void optionalFinalDomainCannotBeMadeMandatoryInASignature() {
        for (String version : List.of("2.3", "2.4")) {
            for (String declaration : List.of("PARAMETER runtime: MANDATORY Wide;",
                    "TOPIC Signs = CLASS Sign EXTENDS INTERLIS.SIGN = PARAMETER setting: MANDATORY Wide; END Sign; END Signs;",
                    "FUNCTION test(first: TEXT; second: MANDATORY Wide): BOOLEAN;",
                    "FUNCTION test(value: TEXT): MANDATORY Wide;")) {
                var source = model(version, declaration);
                var rejected = assertInstanceOf(CompilationOutcome.Rejected.class, compile(source), source.text());
                assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), rejected.rejection().reasons());
                var diagnostics = rejected.analysis().requestDiagnostics();
                assertEquals(1, diagnostics.size(), diagnostics.toString());
                var diagnostic = diagnostics.getFirst();
                assertEquals("ILI-SEM-0010", diagnostic.code().value());
                assertTrue(diagnostic.arguments().toString().contains("MANDATORY_FINAL_DOMAIN"));
                var range = diagnostic.primaryRange().orElseThrow();
                assertEquals(source.revision(), range.revision());
                assertEquals("Wide", source.slice(range));
                assertEquals(source.text().lastIndexOf("Wide"), range.startOffset());
            }
        }
    }

    @Test
    void changingAnImportedDomainToFinalRechecksUnchangedSignatures() {
        for (String version : List.of("2.3", "2.4")) {
            var use = source("memory:/survey.ili", """
                    INTERLIS %s;
                    CONTRACTED MODEL Survey AT "https://example.org" VERSION "1" =
                      IMPORTS Base;
                      FUNCTION accepts(value: MANDATORY Base.Wide): BOOLEAN;
                    END Survey.
                    """.formatted(version));
            var base = source("memory:/base.ili", """
                    INTERLIS %s;
                    MODEL Base AT "https://example.org" VERSION "1" =
                      DOMAIN Wide = TEXT*10;
                    END Base.
                    """.formatted(version));
            var engine = CompilerEngines.create();
            var token = CancellationToken.none();
            var before = assertInstanceOf(CompilationOutcome.Succeeded.class,
                    engine.compile(request(parse(use), parse(base), CompilerOptions.defaults()), token));
            var revisedBase = new SourceText(base.id(), new SourceRevision(2),
                    base.text().replace("Wide =", "Wide (FINAL) ="));
            var input = request(parse(use), parse(revisedBase), CompilerOptions.defaults());
            var fresh = assertInstanceOf(CompilationOutcome.Rejected.class, engine.compile(input, token));
            var reused = assertInstanceOf(CompilationOutcome.Rejected.class, engine.compile(input,
                    new AnalysisReuse(Optional.of(before.analysis()), before.analysis().syntaxSnapshots()), token));
            assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), reused.rejection().reasons());
            assertEquals(fresh.analysis().requestDiagnostics(), reused.analysis().requestDiagnostics());
            var diagnostics = reused.analysis().requestDiagnostics();
            assertEquals(1, diagnostics.size(), diagnostics.toString());
            assertTrue(diagnostics.getFirst().arguments().toString().contains("MANDATORY_FINAL_DOMAIN"));
            var range = diagnostics.getFirst().primaryRange().orElseThrow();
            assertEquals(use.revision(), range.revision());
            assertEquals("Base.Wide", use.slice(range));
            assertTrue(before.analysis().requestDiagnostics().isEmpty());
        }
    }

    private static SourceText model(String version, String body) {
        return source("memory:/final-domain.ili", """
                INTERLIS %s;
                CONTRACTED MODEL M AT "https://example.org" VERSION "1" =
                  DOMAIN Wide (FINAL) = TEXT*10;
                  %s
                END M.
                """.formatted(version, body));
    }

    private static CompilationOutcome compile(SourceText source) {
        return CompilerEngines.create().compile(request(List.of("M"),
                Map.of(source.id(), source), List.of(), CompilerOptions.defaults()), CancellationToken.none());
    }
}
