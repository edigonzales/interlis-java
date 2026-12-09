package guru.interlis.compiler;

import guru.interlis.diagnostics.Diagnostic;
import guru.interlis.diagnostics.Phase;
import guru.interlis.execution.CancellationReason;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.CardinalityUpper;
import guru.interlis.model.CollectionType;
import guru.interlis.model.CoordinateType;
import guru.interlis.model.DomainSymbol;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.NumericType;
import guru.interlis.model.PathExpression;
import guru.interlis.model.PathStep;
import guru.interlis.model.TextKind;
import guru.interlis.model.TextType;
import guru.interlis.source.SourceText;
import guru.interlis.syntax.DomainDeclarationSyntax;
import guru.interlis.syntax.ErrorSyntax;
import guru.interlis.syntax.ParseMode;
import guru.interlis.syntax.ParseOptions;
import guru.interlis.syntax.SyntaxServices;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static guru.interlis.compiler.CompilerTestSupport.request;
import static guru.interlis.compiler.CompilerTestSupport.source;
import static guru.interlis.execution.CancellationToken.none;
import static org.junit.jupiter.api.Assertions.*;

class SyntaxBoundsContractTest {
    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void textLengthsHaveAnExactPublishedValueOrASourceError(LanguageVersion version) {
        for (String type : List.of("TEXT", "MTEXT")) {
            for (int length : List.of(1, Integer.MAX_VALUE)) {
                var graph = accepted(model(version, "DOMAIN D=" + type + "*" + length + ";")).schema().semanticGraph();
                var domain = graph.symbols().stream().filter(DomainSymbol.class::isInstance)
                        .map(DomainSymbol.class::cast).filter(d -> d.name().value().equals("D")).findFirst().orElseThrow();
                var text = assertInstanceOf(TextType.class, graph.type(domain.typeId()).orElseThrow());
                assertEquals(length, text.maxLength().orElseThrow());
                assertEquals(TextKind.valueOf(type), text.textKind());
            }
            assertTrue(rejected(model(version, "DOMAIN D=" + type + "*0;")).analysis().requestDiagnostics().stream()
                    .anyMatch(diagnostic -> diagnostic.arguments().toString().contains("TEXT_LENGTH")));
            assertTypeError(model(version, "DOMAIN D=" + type + "*2147483648;"), "2147483648", false);
            assertTypeError(model(version, "DOMAIN D=" + type + "*;"), ";", true);
        }
        String restriction = "FUNCTION f(p: ATTRIBUTE RESTRICTION (MANDATORY TEXT*%s)): BOOLEAN;";
        accepted(model(version, restriction.formatted("7")));
        var missing = model(version, restriction.formatted(""));
        assertParsingError(missing, ")");
        rejected(missing);
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void descendingCardinalityIsRejectedAndLargeBoundsAreExact(LanguageVersion version) {
        String collections = "STRUCTURE S=label:TEXT; END S; STRUCTURE B=items:LIST {%s} OF S; END B;";
        for (String upper : List.of("3", "9223372036854775808")) {
            var graph = accepted(model(version, collections.formatted("2.." + upper))).schema().semanticGraph();
            var items = graph.symbols().stream().filter(AttributeSymbol.class::isInstance)
                    .map(AttributeSymbol.class::cast).filter(a -> a.name().value().equals("items")).findFirst().orElseThrow();
            var type = assertInstanceOf(CollectionType.class, graph.type(items.declaredType()).orElseThrow());
            assertEquals(BigInteger.TWO, type.cardinality().lower());
            assertEquals(new CardinalityUpper.Finite(new BigInteger(upper)), type.cardinality().upper());
        }
        for (String form : List.of(collections, "TOPIC T=CLASS A=END A; CLASS B=END B; "
                + "ASSOCIATION Link=a--{%s}A;b--{*}B; END Link; END T;",
                "TOPIC T=CLASS A=END A; CLASS B=END B; "
                        + "ASSOCIATION Link=OID AS INTERLIS.UUIDOID; a--{*}A;b--{*}B; CARDINALITY={%s}; END Link; END T;")) {
            accepted(model(version, form.formatted("2..3")));
            var invalid = model(version, form.formatted("2..1"));
            assertParsingError(invalid, "1");
            rejected(invalid);
        }
        for (String body : List.of(collections.formatted("2.."), collections.formatted("..1"))) {
            rejected(model(version, body));
        }
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void axisSelectorsAndRotationRejectOverflowsAndKeepTheirValidValues(LanguageVersion version) {
        String coordinates = "DOMAIN P=COORD 0..10,0..10";
        for (String index : List.of("0", "2147483647", "2147483648")) {
            for (String body : List.of(coordinates + ",ROTATION " + index + "->2;",
                    coordinates + "; D=0..10<P[" + index + "]>;")) {
                var malformed = model(version, body);
                if (index.equals("2147483648")) assertParsingError(malformed, index);
                rejected(malformed);
            }
        }
        for (String body : List.of(coordinates + ",ROTATION 1->;", coordinates + "; D=0..10<P[]>;")) {
            assertParsingError(model(version, body), body.endsWith("->;") ? ";" : "]");
            rejected(model(version, body));
        }
        var graph = accepted(model(version, coordinates + ",ROTATION 1->2; D=0..10<P[2]>;"))
                .schema().semanticGraph();
        var p = graph.symbols().stream().filter(DomainSymbol.class::isInstance).map(DomainSymbol.class::cast)
                .filter(d -> d.name().value().equals("P")).findFirst().orElseThrow();
        var d = graph.symbols().stream().filter(DomainSymbol.class::isInstance).map(DomainSymbol.class::cast)
                .filter(domain -> domain.name().value().equals("D")).findFirst().orElseThrow();
        var position = assertInstanceOf(CoordinateType.class, graph.type(p.typeId()).orElseThrow());
        assertEquals(new CoordinateType.Rotation(1, 2), position.rotation().orElseThrow());
        var numeric = assertInstanceOf(NumericType.class, graph.type(d.typeId()).orElseThrow());
        var reference = numeric.range().referenceSystem().orElseThrow();
        assertEquals(2, reference.axis().orElseThrow());
        assertEquals(p.id(), reference.target());
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void listIndexUsesTheExactIntegerAndTheDeclaredBounds(LanguageVersion version) {
        String body = "TOPIC T=STRUCTURE S=flag:BOOLEAN; END S; CLASS A=items:LIST {2..2147483648} OF S; "
                + "MANDATORY CONSTRAINT items[%s]->flag; END A; END T;";
        var graph = accepted(model(version, body.formatted("2147483648"))).schema().semanticGraph();
        var index = graph.expressions().stream().filter(PathExpression.class::isInstance).map(PathExpression.class::cast)
                .flatMap(path -> path.path().steps().stream()).filter(PathStep.IndexStep.class::isInstance)
                .map(PathStep.IndexStep.class::cast).findFirst().orElseThrow();
        assertEquals(new BigInteger("2147483648"), index.index().position().orElseThrow());
        rejected(model(version, body.formatted("0")));
        rejected(model(version, body.formatted("2147483649")));
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void incompleteExponentDoesNotBecomeADomainAndExistingBudgetsStillApply(LanguageVersion version) {
        var malformed = model(version, "DOMAIN D=0.7e+..0.9e2; Next=TEXT*7;");
        assertParsingError(malformed, "0.7e+");
        var analysis = rejected(malformed).analysis();
        var names = analysis.semanticGraph().symbols().stream().filter(DomainSymbol.class::isInstance)
                .map(d -> d.name().value()).toList();
        assertTrue(names.containsAll(List.of("D", "Next")), names::toString);
        assertFalse(names.contains("e"), names::toString);
        var graph = accepted(model(version, "DOMAIN D=0.7e+1..0.9e2;")).schema().semanticGraph();
        var domain = graph.symbols().stream().filter(DomainSymbol.class::isInstance).map(DomainSymbol.class::cast)
                .filter(d -> d.name().value().equals("D")).findFirst().orElseThrow();
        var range = assertInstanceOf(NumericType.class, graph.type(domain.typeId()).orElseThrow()).range();
        assertEquals(new BigDecimal("7"), range.minimum().orElseThrow().exactValue());
        assertEquals(new BigDecimal("9E+1"), range.maximum().orElseThrow().exactValue());

        String oversizedInteger = "9".repeat(AnalysisBudget.defaults().maxNumericLiteralDigits() + 1);
        for (String body : List.of("DOMAIN D=0.7e2147483648..0.9e2;", "DOMAIN D=TEXT*" + oversizedInteger + ";",
                "STRUCTURE S=END S; STRUCTURE B=items:LIST {" + oversizedInteger + "} OF S; END B;")) {
            var input = model(version, body);
            for (var mode : ParseMode.values()) {
                var syntax = SyntaxServices.create().parse(input, ParseOptions.defaults(mode), none());
                assertTrue(syntax.coverage().budgetExceeded());
                assertEquals("ILI-INF-0002", syntax.diagnostics().getFirst().code().value());
            }
            assertEquals(CancellationReason.RESOURCE_LIMIT, assertInstanceOf(CompilationOutcome.Cancelled.class,
                    compile(input)).reason());
        }
    }

    private static void assertTypeError(SourceText source, String primary, boolean missing) {
        for (var mode : ParseMode.values()) {
            var parsed = SyntaxServices.create().parse(source, ParseOptions.defaults(mode), none());
            var domain = assertInstanceOf(DomainDeclarationSyntax.class, parsed.root().models().getFirst().members().getFirst());
            var type = assertInstanceOf(ErrorSyntax.class, domain.type());
            assertEquals(missing ? "" : primary, source.slice(type.range()));
            assertTrue(type.synthetic());
            var cause = parsed.diagnostics().stream().filter(d -> d.id().equals(type.diagnosticId())).findFirst().orElseThrow();
            assertEquals(primary, source.slice(cause.primaryRange().orElseThrow()));
        }
        rejected(source);
    }

    private static void assertParsingError(SourceText source, String primary) {
        for (var mode : ParseMode.values()) {
            var parsed = SyntaxServices.create().parse(source, ParseOptions.defaults(mode), none());
            assertEquals(source.text(), parsed.reconstruct());
            var spans = parsed.diagnostics().stream().filter(d -> d.phase() == Phase.PARSING)
                    .map(Diagnostic::primaryRange).flatMap(java.util.Optional::stream).map(source::slice).toList();
            assertTrue(spans.contains(primary), () -> source.text() + "\n" + parsed.diagnostics());
        }
    }

    private static SourceText model(LanguageVersion version, String body) {
        return source("memory:/M.ili", "INTERLIS " + version.literal() + "; CONTRACTED MODEL M AT \"x\" VERSION \"1\" = " + body + " END M.");
    }

    private static CompilationOutcome compile(SourceText source) {
        return CompilerEngines.create().compile(request(List.of("M"), Map.of(source.id(), source), List.of(),
                CompilerOptions.defaults()), none());
    }

    private static CompilationOutcome.Succeeded accepted(SourceText source) {
        return assertInstanceOf(CompilationOutcome.Succeeded.class, compile(source), source::text);
    }

    private static CompilationOutcome.Rejected rejected(SourceText source) {
        var result = assertInstanceOf(CompilationOutcome.Rejected.class, compile(source), source::text);
        assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), result.rejection().reasons(),
                () -> source.text() + "\n" + result.analysis().requestDiagnostics());
        return result;
    }
}
