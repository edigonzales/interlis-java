package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Component names belong to their actual declaration/navigation namespace. */
class RoleNamespaceContractTest {
    private static CompilationOutcome compile(String version,String classes,String associations) {
        var source=CompilerTestSupport.source("memory:/role-namespaces",model(version, classes, associations));
        return CompilerEngines.create().compile(CompilerTestSupport.request(List.of("F"),Map.of(source.id(),source),List.of(),CompilerOptions.defaults()),CancellationToken.none());
    }
    private static String model(String version, String classes, String associations) {
        return "INTERLIS " + version + ";MODEL F AT \"x\" VERSION \"1\"=TOPIC T=OID AS INTERLIS.UUIDOID;"
                + classes + associations + "END T;END F.";
    }
    @Test void unrelatedClassAndOwnTargetAttributesDoNotPolluteTheOppositeNavigationNamespace() {
        for(var version:List.of("2.3","2.4"))for(var classes:List.of("CLASS A=a:TEXT;END A;CLASS B=END B;", "CLASS A=END A;CLASS B=END B;CLASS U=b:TEXT;END U;")) {
            var result=compile(version,classes,"ASSOCIATION Link=a--A;b--B;END Link;");
            assertInstanceOf(CompilationOutcome.Succeeded.class,result,()->result instanceof CompilationOutcome.Rejected rejected?rejected.analysis().diagnostics().toString():result.toString());
        }
    }
    @Test void actualOppositeRoleAndAssociationLocalAttributeCollisionsStayRejected() {
        for(var version:List.of("2.3","2.4"))for(boolean local:List.of(false,true)) {
            var result=compile(version,local?"CLASS A=END A;CLASS B=END B;":"CLASS A=b:TEXT;END A;CLASS B=END B;",
                    local?"ASSOCIATION Link=a--A;b--B;ATTRIBUTE a:TEXT;END Link;":"ASSOCIATION Link=a--A;b--B;END Link;");
            assertInstanceOf(CompilationOutcome.Rejected.class,result);
        }
    }
    @Test void inheritanceKeepsAvailableRoleNamesWithoutRetroactivelyChangingEarlierSubclasses() {
        for(var version:List.of("2.3","2.4")) {
            assertInstanceOf(CompilationOutcome.Rejected.class,compile(version,"CLASS Base=b:TEXT;END Base;CLASS A EXTENDS Base=END A;CLASS B=END B;","ASSOCIATION Link=a--Base;b--B;END Link;"));
            String classes="CLASS Base=END Base;CLASS A EXTENDS Base=b:TEXT;END A;CLASS B=END B;";
            assertInstanceOf(CompilationOutcome.Succeeded.class,compile(version,classes,"ASSOCIATION Link=a--Base;b--B;END Link;"));
            assertInstanceOf(CompilationOutcome.Rejected.class,compile(version,"CLASS Base=END Base;CLASS B=END B;",
                    "ASSOCIATION Link=a--Base;b--B;END Link;CLASS A EXTENDS Base=b:TEXT;END A;"));
        }
    }
    @Test void duplicateIncomingRoleNamesAreRejectedWithoutLeakingToOtherTargets() {
        for(var version:List.of("2.3","2.4")) {
            String classes="CLASS A=END A;CLASS B=END B;CLASS C=END C;CLASS D=END D;";
            String associations="ASSOCIATION First=a--A;b--B;END First;ASSOCIATION Second=c--C;b--D;END Second;";
            assertInstanceOf(CompilationOutcome.Succeeded.class,compile(version,classes,associations));
            var collision=assertInstanceOf(CompilationOutcome.Rejected.class,compile(version,classes,associations.replace("c--C","c--A")));
            assertTrue(collision.analysis().diagnostics().stream().anyMatch(d->d.arguments().toString().contains("ROLE_NAMESPACE_CONFLICT")));
        }
    }
    @Test
    void independentRoleConflictsWithTheInheritedAccessAtItsClass() {
        String classes = "CLASS A = END A; CLASS B = END B; CLASS D = END D;";
        String base = "ASSOCIATION Main = src -- A; dst -- {1} B; END Main;";
        String child = "CLASS A1 EXTENDS A = END A1;";
        String other = "ASSOCIATION Other = otherSource -- A1; dst -- {1} D; END Other;";
        for (String version : List.of("2.3", "2.4")) {
            var rejected = assertInstanceOf(CompilationOutcome.Rejected.class,
                    compile(version, classes, base + child + other));
            assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), rejected.rejection().reasons());
            var diagnostic = rejected.analysis().requestDiagnostics().stream()
                    .filter(value -> value.arguments().toString().contains("ROLE_NAMESPACE_CONFLICT"))
                    .findFirst().orElseThrow();
            var range = diagnostic.primaryRange().orElseThrow();
            assertEquals("A1", model(version, classes, base + child + other)
                    .substring(range.startOffset(), range.endOffset()));
            assertEquals(1, range.revision().value());
            assertInstanceOf(CompilationOutcome.Succeeded.class,
                    compile(version, classes, base + child + other.replace("dst", "alt")));
        }
    }

    @Test
    void externalRoleDoesNotAddANameToTheOtherTopicsClass() {
        var source = CompilerTestSupport.source("memory:/external-role.ili", """
                INTERLIS 2.3;
                MODEL F AT "https://example.org" VERSION "1" =
                  TOPIC Base =
                    OID AS INTERLIS.UUIDOID;
                    CLASS Address = remoteParcel: TEXT; END Address;
                    CLASS Parcel = END Parcel;
                    ASSOCIATION Local = address -- Address; parcel -- Parcel; END Local;
                  END Base;
                  TOPIC Extension =
                    DEPENDS ON Base;
                    CLASS Plot = END Plot;
                    ASSOCIATION Remote =
                      address (EXTERNAL) -- Base.Address;
                      remoteParcel -- Plot;
                    END Remote;
                  END Extension;
                END F.
                """);
        var result = CompilerEngines.create().compile(CompilerTestSupport.request(List.of("F"),
                Map.of(source.id(), source), List.of(), CompilerOptions.defaults()), CancellationToken.none());
        assertInstanceOf(CompilationOutcome.Succeeded.class, result,
                () -> result instanceof CompilationOutcome.Rejected rejected
                        ? rejected.analysis().diagnostics().toString() : result.toString());
    }
}
