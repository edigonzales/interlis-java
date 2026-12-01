package guru.interlis.validation;

import com.sun.management.ThreadMXBean;
import guru.interlis.compiler.CompilationOutcome;
import guru.interlis.compiler.CompilationRequest;
import guru.interlis.compiler.CompilerEngines;
import guru.interlis.compiler.CompilerOptions;
import guru.interlis.compiler.ModelSelector;
import guru.interlis.compiler.SourceSet;
import guru.interlis.execution.CancellationToken;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.SymbolRef;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferPlanner;
import guru.interlis.transfer.TransferPlanningResult;
import guru.interlis.transfer.TransferValue;

import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

class ValidatorLocalAllocationProbe {
    private static final CancellationToken RUN = CancellationToken.none();
    private static final int WARMUP = 12_000;
    private static final int MEASURED = 24_000;

    // Make every prepared tree escape, including the trees that are replaced by the next operation.
    private static volatile TransferEvent.ObjectEvent prepared;

    public static void main(String[] args) {
        String variant = args[0];
        int segments = Integer.parseInt(args[1]);
        if (variant.startsWith("coverage-") ? segments != 0 : !List.of(8, 64, 512).contains(segments)) {
            throw new IllegalArgumentException("Unexpected probe size " + segments);
        }
        var source = new SourceText(new SourceId("memory:LocalProbe.ili"), new SourceRevision(1), """
                INTERLIS 2.4;
                MODEL LocalProbe (en) AT "https://example.org/validator-benchmark" VERSION "1" =
                  DOMAIN Position = COORD 0.00..1000.00, 0.00..1000.00;
                  TOPIC Data =
                    STRUCTURE Detail =
                      trace : POLYLINE WITH (STRAIGHTS, ARCS) VERTEX Position;
                    END Detail;
                    CLASS Item =
                      detail : Detail;
                      number : MANDATORY 0.00 .. 100.00;
                      label : MANDATORY TEXT*20;
                      MANDATORY CONSTRAINT number > 0.00;
                    END Item;
                  END Data;
                END LocalProbe.
                """);
        var request = new CompilationRequest(List.of(new ModelSelector.ByName("LocalProbe", Optional.empty(),
                Optional.empty())), SourceSet.of(Map.of(source.id(), source)), CompilerOptions.defaults());
        var outcome = CompilerEngines.create().compile(request, RUN);
        if (!(outcome instanceof CompilationOutcome.Succeeded compiled)) {
            throw new IllegalStateException(outcome.toString());
        }
        var schema = compiled.schema();
        var transfer = ((TransferPlanningResult.Ready) TransferPlanner.plan(schema)).plan();
        var plan = ((ValidationPlanningResult.Ready) ValidationPlanner.plan(transfer)).plan();
        Function<String, SymbolRef> symbol = name -> schema.queries()
                .findQualifiedName(QualifiedName.of(("LocalProbe.Data" + name).split("\\."))).getFirst();
        var basketId = new TransferIdentity.BasketId("basket", TransferIdentity.IdOrigin.SOURCE);
        var basket = new TransferEvent.StartBasket(basketId, symbol.apply(""), List.of(), TransferEvent.BasketKind.FULL,
                TransferEvent.Consistency.COMPLETE, Optional.empty(), Optional.empty(), Optional.empty(), List.of());
        var identity = new TransferIdentity(basketId, Optional.empty(),
                Optional.of(new TransferIdentity.TransferId("item", TransferIdentity.IdOrigin.SOURCE)),
                Optional.empty(), Optional.empty());
        var fields = new LinkedHashMap<SymbolRef, TransferValue>();
        fields.put(symbol.apply(".Item.number"), variant.equals("coverage-damaged")
                ? new TransferValue.Invalid("abc", "Invalid decimal", 1, 1) : number("17.00"));
        fields.put(symbol.apply(".Item.label"), new TransferValue.Text("a sample"));
        if (segments > 0) {
            var detail = new TransferValue.Structured(symbol.apply(".Detail"),
                    Map.of(symbol.apply(".Detail.trace"), geometry(variant, segments)));
            fields.put(symbol.apply(".Item.detail"), detail);
        }
        var object = new TransferObject(identity, new TransferValue.Structured(symbol.apply(".Item"), fields));
        var event = new TransferEvent.ObjectEvent(object, Optional.empty(), TransferEvent.Consistency.COMPLETE);
        var options = ValidationOptions.defaults();
        var allocations = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!allocations.isThreadAllocatedMemoryEnabled()) allocations.setThreadAllocatedMemoryEnabled(true);

        Runnable operation;
        ValidationSession session;
        if (variant.startsWith("coverage-")) {
            if (!List.of("coverage-valid", "coverage-damaged").contains(variant)) {
                throw new IllegalArgumentException("Unexpected coverage variant " + variant);
            }
            session = LocalValidator.session(plan, options.withNumericRounding(false));
            session.accept(new TransferEvent.StartTransfer(Optional.empty(), Optional.empty(), Optional.empty(), List.of()), RUN);
            session.accept(basket, RUN);
            operation = () -> session.accept(event, RUN);
        } else {
            session = null;
            var context = ValidationSession.BasketContext.of(basket, plan);
            operation = () -> prepared = NumericRounding.prepare(event, plan, context, options, RUN);
        }
        for (int i = 0; i < WARMUP; i++) operation.run();
        long before = allocations.getCurrentThreadAllocatedBytes();
        long start = System.nanoTime();
        for (int i = 0; i < MEASURED; i++) operation.run();
        long elapsed = System.nanoTime() - start;
        long allocated = allocations.getCurrentThreadAllocatedBytes() - before;

        long checksum;
        if (session == null) {
            var detail = (TransferValue.Structured) prepared.object().data().values().get(symbol.apply(".Item.detail"));
            var trace = detail.values().get(symbol.apply(".Detail.trace"));
            var line = trace instanceof TransferValue.InvalidGeometry damage
                    ? (TransferGeometry.Polyline) damage.parts().getFirst().value()
                    : (TransferGeometry.Polyline) trace;
            var part = line.parts().getFirst();
            var ordinates = part.segments().get(segments / 2 - 1).end().ordinates();
            String rounded = variant.equals("sparse") || variant.equals("dense") ? "1.24" : "1.23";
            if (part.segments().size() != segments || !ordinates.get(1).lexeme().equals(rounded)
                    || (trace instanceof TransferValue.InvalidGeometry) != variant.equals("damaged")) {
                throw new IllegalStateException("Unexpected rounded value " + trace);
            }
            checksum = prepared.object().data().toString().hashCode();
        } else {
            try (session) {
                session.accept(new TransferEvent.EndBasket(basketId), RUN);
                session.accept(new TransferEvent.EndTransfer(), RUN);
                var report = session.finish();
                long expectedViolations = variant.equals("coverage-damaged") ? WARMUP + MEASURED : 0;
                if (report.inspectedObjects() != WARMUP + MEASURED || report.detectedViolations() != expectedViolations) {
                    throw new IllegalStateException(report.toString());
                }
                checksum = report.coverage().checked().stream().mapToLong(ValidationCoverage.RuleCount::occurrences).sum();
                long checkedPerObject = variant.equals("coverage-damaged") ? 4 : 6;
                long constraints = report.coverage().constraints().stream()
                        .mapToLong(ValidationCoverage.ConstraintCount::occurrences).sum();
                if (checksum != checkedPerObject * (WARMUP + MEASURED) || constraints != WARMUP + MEASURED) {
                    throw new IllegalStateException("Unexpected local coverage " + report.coverage());
                }
            }
        }
        System.out.printf("%s\t%d\t%d\t%d\t%d\t%d\t%d%n", variant, segments, WARMUP, MEASURED, elapsed, allocated, checksum);
    }

    private static TransferValue geometry(String variant, int size) {
        if (!List.of("unchanged", "sparse", "dense", "damaged").contains(variant)) {
            throw new IllegalArgumentException("Unexpected rounding variant " + variant);
        }
        var segments = new ArrayList<TransferGeometry.Segment>();
        for (int i = 1; i <= size; i++) {
            var end = position(i, variant.equals("dense") || variant.equals("sparse") && i == size / 2 ? "1.235" : "1.23");
            segments.add(i % 3 != 0 ? new TransferGeometry.Straight(end)
                    : new TransferGeometry.Arc(position(i, "2.005"), end, Optional.empty()));
        }
        var line = new TransferGeometry.Polyline(List.of(new TransferGeometry.CurvePart(position(0, "1.23"), segments)));
        if (!variant.equals("damaged")) return line;
        return new TransferValue.InvalidGeometry(List.of(
                new TransferValue.InvalidGeometry.Part(List.of(), line),
                new TransferValue.InvalidGeometry.Part(List.of(new TransferValue.InvalidGeometry.Step(
                        TransferValue.InvalidGeometry.Kind.AXIS, 1)), new TransferValue.Invalid("abc", "Invalid axis", 1, 1))));
    }

    private static TransferGeometry.Coordinate position(int x, String y) {
        return new TransferGeometry.Coordinate(List.of(number(Integer.toString(x)), number(y)));
    }

    private static TransferValue.NumberValue number(String lexeme) {
        return new TransferValue.NumberValue(lexeme, new BigDecimal(lexeme));
    }
}
