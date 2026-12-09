package guru.interlis.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Ordered semantic object/attribute path.
 *
 * @param steps immutable non-empty list of steps in evaluation order
 * @param values immutable values for the corresponding steps, in the same
 *               order; empty for paths supplied through the steps-only constructor
 */
public record ObjectPath(List<PathStep> steps, List<StepValue> values) {
    /** Creates a path without explicit intermediate values. */
    public ObjectPath(List<PathStep> steps) {
        this(steps, List.of());
    }

    /** Creates a validated instance. */
    public ObjectPath {
        steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
        values = List.copyOf(values);
        if (!values.isEmpty() && values.size() != steps.size()) {
            throw new IllegalArgumentException("intermediate values must match the steps");
        }
        if (steps.isEmpty()) {
            throw new IllegalArgumentException("object path must not be empty");
        }
    }
    /**
     * The bound value entering and leaving one step. IDs belong to the
     * enclosing snapshot. Empty types denote an unavailable input or result
     * in a partial path. Cardinality is the effect per input, empty when
     * unresolved. Earlier multiplicity is retained in the bound result type
     * where the language represents it as a set.
     */
    public record StepValue(Optional<TypeId> inputType, Optional<TypeId> outputType,
                            Optional<Cardinality> cardinality) {
        public StepValue {
            Objects.requireNonNull(inputType, "inputType");
            Objects.requireNonNull(outputType, "outputType");
            Objects.requireNonNull(cardinality, "cardinality");
        }

        /** Creates the facts of a successfully bound step. */
        public StepValue(TypeId inputType, TypeId outputType, Cardinality cardinality) {
            this(Optional.of(inputType), Optional.of(outputType), Optional.of(cardinality));
        }
    }
}
