package guru.interlis.compiler;

import guru.interlis.compiler.query.LanguageQueries;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.CollectionType;
import guru.interlis.model.CoordinateType;
import guru.interlis.model.DomainSymbol;
import guru.interlis.model.EnumerationType;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.NumericType;
import guru.interlis.model.TextType;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import guru.interlis.syntax.BinaryExpressionSyntax;
import guru.interlis.syntax.FragmentKind;
import guru.interlis.syntax.ParseMode;
import guru.interlis.syntax.ParseOptions;
import guru.interlis.syntax.SyntaxServices;
import guru.interlis.syntax.SyntaxSnapshot;
import guru.interlis.syntax.ViewDeclarationSyntax;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static guru.interlis.compiler.CompilerTestSupport.request;
import static guru.interlis.compiler.CompilerTestSupport.source;
import static guru.interlis.execution.CancellationToken.none;
import static org.junit.jupiter.api.Assertions.*;

class GrammarContractTest {
    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void fixedOperatorsKeepTheirSpelling(LanguageVersion version) {
        var service = SyntaxServices.create();
        for (String operator : List.of("==", "<>", "!=", "<=", ">=", "->", ">>",
                version == LanguageVersion.ILI24 ? "=>" : "==")) {
            var template = switch (operator) {
                case "->" -> "a%s b";
                case ">>" -> "%s a";
                case "<>" -> "a %s 2";
                default -> "a %s b";
            };
            var kind = operator.equals("->") ? FragmentKind.OBJECT_PATH : FragmentKind.EXPRESSION;
            var compact = source("memory:/expression.ili", template.formatted(operator));
            var good = service.parseFragment(compact, compact.range(0, compact.length()),
                    kind, version, none());
            assertTrue(good.consumedEntireFragment(), operator);
            assertTrue(good.diagnostics().isEmpty(), good.diagnostics()::toString);
            for (String separator : List.of(" ", "/* 🧭 */", "!! line\r\n")) {
                var split = source("memory:/expression.ili",
                        template.formatted(operator.substring(0, 1) + separator + operator.substring(1)));
                var bad = service.parseFragment(split, split.range(0, split.length()),
                        kind, version, none());
                assertFalse(bad.diagnostics().isEmpty(), split::text);
            }
        }
        String roles = "TOPIC T=CLASS A=END A; CLASS B=END B; "
                + "ASSOCIATION Link=a -- {1} A; b -- {*} B; END Link; END T;";
        accepted(model(version, roles));
        for (String op : List.of("- -", "- < >", "- < # >")) {
            rejected(model(version, roles.replace("a --", "a " + op)));
        }
        rejected(model(version, roles.replace("a --", "a() --")));
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void restrictionsUseSemicolons(LanguageVersion version) {
        String definitions = "STRUCTURE Base (ABSTRACT)=END Base; STRUCTURE A EXTENDS Base=END A; "
                + "STRUCTURE B EXTENDS Base=END B; CLASS C=END C; CLASS D=END D; ";
        for (String type : List.of("LIST OF Base RESTRICTION (A;B)", "CLASS RESTRICTION (C;D)",
                "STRUCTURE RESTRICTION (A;B)", "ATTRIBUTE RESTRICTION (TEXT*7;TEXT*8)")) {
            String body = "TOPIC T=" + definitions + "CLASS Holder=value:" + type + "; END Holder; END T;";
            accepted(model(version, body));
            rejected(model(version, body.replace(type, type.replace(';', ','))));
        }
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void closingNameHasBothOriginalLocations(LanguageVersion version) {
        String body = "STRUCTURE Shape=value:TEXT; END Shape; DOMAIN Next=TEXT;";
        accepted(model(version, body));
        for (String badBody : List.of(body.replace("END Shape;", "END Wrong;"),
                "TOPIC T=CLASS A=END A; CLASS B=END B;"
                        + " ASSOCIATION Link=a--{1}A;b--{*}B; END Wrong; END T;",
                body)) {
            var bad = model(version, badBody, badBody.equals(body) ? "Wrong" : "M");
            var snapshot = parse(bad, ParseMode.EDITOR);
            var diagnostic = snapshot.diagnostics().getFirst();
            assertEquals("Wrong", bad.slice(diagnostic.primaryRange().orElseThrow()));
            assertEquals(List.of(badBody.equals(body) ? "M" : badBody.startsWith("TOPIC") ? "Link" : "Shape"),
                    diagnostic.relatedLocations().stream().map(location -> bad.slice(location.range())).toList());
            rejected(bad);
        }
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void classAndStructureSectionsHaveOneOrder(LanguageVersion version) {
        for (String kind : List.of("CLASS", "STRUCTURE")) {
            String open = "TOPIC T=" + kind + " C=";
            String close = " END C; CLASS Next=value:TEXT; END Next; END T;";
            accepted(model(version, open + "ATTRIBUTE a:BOOLEAN; MANDATORY CONSTRAINT a;" + close));
            for (String body : List.of("a:BOOLEAN; MANDATORY CONSTRAINT a; b:TEXT;",
                    "ATTRIBUTE a:BOOLEAN; ATTRIBUTE b:TEXT;",
                    "PARAMETER p:TEXT; ATTRIBUTE b:TEXT;", "PARAMETER p:TEXT; PARAMETER q:TEXT;")) {
                rejected(model(version, open + body + close));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void numericAndCollectionProductions(LanguageVersion version) {
        var graph = accepted(model(version, "DOMAIN Interval = -7.00..+7.00; Scale (ABSTRACT) = NUMERIC;"))
                .schema().semanticGraph();
        var interval = graph.symbols().stream().filter(DomainSymbol.class::isInstance).map(DomainSymbol.class::cast)
                .filter(domain -> domain.name().value().equals("Interval")).findFirst().orElseThrow();
        var range = assertInstanceOf(NumericType.class, graph.type(interval.typeId()).orElseThrow()).range();
        assertEquals("-7.00", range.minimum().orElseThrow().lexeme());
        assertEquals("+7.00", range.maximum().orElseThrow().lexeme());
        rejected(model(version, "DOMAIN Interval = NUMERIC -7.00..+7.00;"));
        String body = "TOPIC T=CLASS C=value: %s; END C; END T;";
        for (String kind : List.of("LIST", "BAG")) {
            var scalar = model(version, body.formatted(kind + " OF TEXT*7"));
            if (version == LanguageVersion.ILI24) {
                var scalarGraph = accepted(scalar).schema().semanticGraph();
                var value = scalarGraph.symbols().stream().filter(AttributeSymbol.class::isInstance)
                        .map(AttributeSymbol.class::cast).filter(attribute -> attribute.name().value().equals("value"))
                        .findFirst().orElseThrow();
                var type = assertInstanceOf(CollectionType.class, scalarGraph.type(value.declaredType()).orElseThrow());
                assertEquals(kind, type.collectionKind().name());
                assertEquals(7, assertInstanceOf(TextType.class,
                        scalarGraph.type(type.elementType()).orElseThrow()).maxLength().orElseThrow());
            } else {
                var errors = rejected(scalar).analysis().diagnostics();
                assertEquals(1, errors.size(), errors::toString);
                assertEquals("TEXT*7", scalar.slice(errors.getFirst().primaryRange().orElseThrow()));
            }
            rejected(model(version, "TOPIC T=STRUCTURE S=END S; CLASS C=value: "
                    + kind + " OF TEXT RESTRICTION (S); END C; END T;"));
            rejected(model(version, body.formatted(kind + " OF " + kind + " OF TEXT*7")));
        }
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void constraintHeadsAndArgumentsFollowTheirProductions(LanguageVersion version) {
        String prefix = "TOPIC T=CLASS C=a:BOOLEAN; b:TEXT; ";
        String call = "INTERLIS.objectCount(ALL)>=0;";
        String suffix = " END C; END T;";
        accepted(model(version, prefix + "UNIQUE a,b; MANDATORY CONSTRAINT DEFINED(THIS); "
                + "SET CONSTRAINT WHERE a: " + call + suffix));
        var mistakenKey = model(version, prefix + "UNIQUE a == \"x\";" + suffix);
        var error = rejected(mistakenKey).analysis().diagnostics().getFirst();
        assertEquals("ILI-SYN-0002", error.code().value());
        assertEquals("==", mistakenKey.slice(error.primaryRange().orElseThrow()));
        for (String bad : List.of("UNIQUE a,b:;",
                "MANDATORY CONSTRAINT (BASKET) a;", "MANDATORY CONSTRAINT DEFINED(ALL);",
                "SET CONSTRAINT INTERLIS: " + call, "SET CONSTRAINT WHERE a: Marked: " + call)) {
            rejected(model(version, prefix + bad + suffix));
        }
        var named = model(version, prefix + "SET CONSTRAINT (BASKET) Marked: WHERE a: " + call + suffix);
        if (version == LanguageVersion.ILI24) accepted(named);
        else rejected(named);
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void expressionAndCommentRangesReferToTheOriginalSource(LanguageVersion version) {
        String comment = "/* 🧭 !! */ nested opener /* is in the line comment\r\n /* nested */\r\n */";
        String body = comment + "\r\nDOMAIN Next=TEXT;";
        var good = model(version, body);
        var parsed = parse(good, ParseMode.STRICT);
        assertTrue(parsed.diagnostics().isEmpty(), parsed.diagnostics()::toString);
        assertEquals(good.text(), parsed.reconstruct());
        assertEquals(comment, good.slice(parsed.trivia().stream().filter(t -> t.text().startsWith("/*"))
                .findFirst().orElseThrow().range()));
        accepted(good);

        var bad = model(version, "/* !! */\r\n DOMAIN Next=TEXT;");
        rejected(bad);
        var expression = source("memory:/expression.ili", "🧭\r\na OR b OR a");
        var fragment = SyntaxServices.create().parseFragment(expression, expression.range(4, expression.length()),
                FragmentKind.EXPRESSION, version, none());
        var root = assertInstanceOf(BinaryExpressionSyntax.class, fragment.root());
        assertEquals("a OR b", expression.slice(root.left().range()));
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void identifiersKeepTheFullSourceRangeAtTheLengthLimit(LanguageVersion version) {
        String limit = "a".repeat(255);
        accepted(model(version, "DOMAIN " + limit + "=TEXT;"));
        var tooLong = model(version, "DOMAIN " + limit + "a=TEXT;");
        var diagnostic = parse(tooLong, ParseMode.STRICT).diagnostics().getFirst();
        assertEquals(limit + "a", tooLong.slice(diagnostic.primaryRange().orElseThrow()));
        rejected(tooLong);
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void enumerationModifiersBelongToTheWholeTree(LanguageVersion version) {
        var good = model(version, "DOMAIN E=(local(foo,bar),UUIDOID,normal) ORDERED;");
        var graph = accepted(good).schema().semanticGraph();
        var enumType = graph.types().stream().filter(EnumerationType.class::isInstance)
                .map(EnumerationType.class::cast).filter(type -> type.values().size() == 5)
                .findFirst().orElseThrow();
        assertTrue(enumType.ordered());
        assertEquals(List.of("local", "local.foo", "local.bar", "UUIDOID", "normal"),
                enumType.values().stream().map(value -> value.path()).toList());
        for (String item : List.of("local(foo) ORDERED", "local(foo) CIRCULAR", "LOCAL.foo", "BASKET(foo)")) {
            rejected(model(version, "DOMAIN E=(" + item + ",normal);"));
        }
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void viewFormationsRequireTheirBasesAndInspectionPath(LanguageVersion version) {
        String prefix = "TOPIC T=STRUCTURE S=value:TEXT; END S; CLASS A=items:BAG OF S; "
                + "flag:BOOLEAN; END A; CLASS B=flag:BOOLEAN; END B; ";
        String suffix = " CLASS Next=value:TEXT; END Next; END T;";
        for (String kind : List.of("JOIN", "UNION")) {
            accepted(model(version, prefix + "VIEW V " + kind + " OF A,B; = END V;" + suffix));
            rejected(model(version, prefix + "VIEW V " + kind + " OF A; = END V;" + suffix));
        }
        String inspection = "VIEW V INSPECTION OF part~A->items; = END V;";
        var good = model(version, prefix + inspection + suffix);
        accepted(good);
        var snapshot = parse(good, ParseMode.STRICT);
        var topic = assertInstanceOf(guru.interlis.syntax.TopicSyntax.class,
                snapshot.root().models().getFirst().members().getFirst());
        var view = topic.members().stream().filter(ViewDeclarationSyntax.class::isInstance)
                .map(ViewDeclarationSyntax.class::cast).findFirst().orElseThrow();
        assertEquals("items", good.slice(view.formation().orElseThrow().paths().getFirst().range()));
        for (String malformed : List.of(inspection.replace("->items", ""),
                inspection.replace("->items", "->"), inspection.replace("->items", "->items->"),
                "VIEW V INSPECTION; = END V;")) {
            var bad = model(version, prefix + malformed + suffix);
            for (var mode : ParseMode.values()) {
                var damaged = parse(bad, mode);
                assertEquals(";", bad.slice(damaged.diagnostics().getFirst().primaryRange().orElseThrow()));
                assertEquals(bad.text(), damaged.reconstruct());
            }
            var analysis = rejected(bad).analysis();
            int name = bad.text().indexOf("CLASS Next") + "CLASS ".length();
            assertTrue(LanguageQueries.create().symbolAt(analysis, bad.range(name, name), none()).known().isPresent());
        }
        var shortAssignment = model(version,
                prefix + "VIEW V PROJECTION OF A; = value:=A->flag AND A->flag; END V;" + suffix);
        if (version == LanguageVersion.ILI23) rejected(shortAssignment);
        else accepted(shortAssignment);
        accepted(model(version, prefix + "VIEW V PROJECTION OF A; = value:=A->flag; END V;" + suffix));
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void coordinateReferenceSystemRequiresTheVersionedProduction(LanguageVersion version) {
        String axes = "DOMAIN Position=COORD 0..10,0..10";
        var coded = model(version, axes + " REFSYS \"EPSG:2056\";");
        if (version == LanguageVersion.ILI24) {
            var graph = accepted(coded).schema().semanticGraph();
            var coordinate = graph.types().stream().filter(CoordinateType.class::isInstance)
                    .map(CoordinateType.class::cast).filter(type -> type.referenceSystem().isPresent())
                    .findFirst().orElseThrow();
            assertEquals(2, coordinate.dimensions());
            assertEquals("EPSG:2056", coordinate.referenceSystem().orElseThrow());
        } else {
            rejected(coded);
        }
        for (String value : List.of("EPSG:-1", "Aucun")) {
            rejected(model(version, axes + " REFSYS \"" + value + "\";"));
        }
        rejected(model(version, "DOMAIN Position=COORD 0..10 REFSYS \"EPSG:2056\";"));
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void lineFormStructureHasAnUnqualifiedOriginalName(LanguageVersion version) {
        String declarations = "STRUCTURE Seg EXTENDS INTERLIS.LineSegment=tag:TEXT; END Seg; "
                + "LINE FORM Curve: %s; DOMAIN Next=TEXT;";
        var simple = model(version, declarations.formatted("Seg"));
        accepted(source(simple.id().value(), simple.text().replace("MODEL M", "CONTRACTED MODEL M")));
        var qualified = model(version, declarations.formatted("M.Seg"));
        var bad = source(qualified.id().value(), qualified.text().replace("MODEL M", "CONTRACTED MODEL M"));
        var parsed = parse(bad, ParseMode.EDITOR);
        assertEquals(".", bad.slice(parsed.diagnostics().getFirst().primaryRange().orElseThrow()));
        rejected(bad);
    }

    @ParameterizedTest
    @EnumSource(LanguageVersion.class)
    void editedCommentsKeepRevisionAndNeighbourNavigation(LanguageVersion version) {
        var engine = CompilerEngines.create();
        AnalysisSnapshot previous = null;
        int revision = 16;
        for (String contents : List.of("🧭", "🧭" + Character.MIN_HIGH_SURROGATE, "🧭")) {
            var original = model(version, "/* " + contents + " */\r\nDOMAIN Neighbour=TEXT;");
            var source = new SourceText(original.id(), new SourceRevision(++revision), original.text());
            var input = request(List.of("M"), Map.of(source.id(), source), List.of(), CompilerOptions.defaults());
            var fresh = engine.analyze(input, none());
            var reused = engine.analyze(input, previous == null ? AnalysisReuse.none()
                    : new AnalysisReuse(Optional.of(previous), previous.syntaxSnapshots()), none());
            assertEquals(fresh.diagnostics(), reused.diagnostics());
            int neighbour = source.text().indexOf("Neighbour");
            for (var analysis : List.of(fresh, reused)) {
                var hit = LanguageQueries.create().symbolAt(analysis, source.range(neighbour, neighbour), none())
                        .known().orElseThrow();
                var domain = assertInstanceOf(DomainSymbol.class,
                        analysis.semanticGraph().symbol(hit.symbol()).orElseThrow());
                assertEquals("Neighbour", domain.name().value());
                assertEquals(source.range(neighbour, neighbour + "Neighbour".length()),
                        domain.header().nameRange().orElseThrow());
            }
            assertEquals(source.text(), reused.syntaxSnapshots().get(source.id()).reconstruct());
            if (revision == 18) {
                var error = reused.diagnostics().getFirst();
                assertEquals("ILI-SYN-0001", error.code().value());
                int offset = source.text().indexOf(Character.MIN_HIGH_SURROGATE);
                assertEquals(source.range(offset, offset + 1), error.primaryRange().orElseThrow());
                rejected(source);
            } else {
                assertTrue(reused.diagnostics().isEmpty(), reused.diagnostics()::toString);
            }
            previous = reused;
        }
    }

    private static SourceText model(LanguageVersion version, String body) {
        return model(version, body, "M");
    }

    private static SourceText model(LanguageVersion version, String body, String endName) {
        return source("memory:/grammar.ili", "INTERLIS " + version.literal() + "; MODEL M AT \"x\" VERSION \"1\" = "
                + body + " END " + endName + ".");
    }

    private static SyntaxSnapshot parse(SourceText source, ParseMode mode) {
        return SyntaxServices.create().parse(source, ParseOptions.defaults(mode), none());
    }

    private static CompilationOutcome compile(SourceText source) {
        return CompilerEngines.create().compile(request(List.of("M"), Map.of(source.id(), source),
                List.of(), CompilerOptions.defaults()), none());
    }

    private static CompilationOutcome.Succeeded accepted(SourceText source) {
        var result = compile(source);
        return assertInstanceOf(CompilationOutcome.Succeeded.class, result, () -> source.text() + "\n" + result);
    }

    private static CompilationOutcome.Rejected rejected(SourceText source) {
        var result = compile(source);
        var rejected = assertInstanceOf(CompilationOutcome.Rejected.class, result, source::text);
        assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), rejected.rejection().reasons(),
                () -> source.text() + "\n" + rejected.analysis().diagnostics());
        return rejected;
    }
}
