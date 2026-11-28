package guru.interlis.transfer;

import guru.interlis.model.CollectionKind;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.SnapshotMismatchException;
import guru.interlis.model.SymbolRef;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Immutable, owned transfer value. A containing object represents an absent value by
 * omitting its slot. Values and collection entries are nonnull. */
public sealed interface TransferValue permits TransferValue.Text, TransferValue.BooleanValue,
        TransferValue.Enumeration, TransferValue.NumberValue, TransferValue.Structured,
        TransferValue.Repeated, TransferValue.Reference, TransferValue.Binary, TransferValue.XmlFragment,
        TransferValue.Oid, TransferValue.ClassName, TransferValue.AttributePath,
        TransferValue.Undefined, TransferValue.Malformed, TransferGeometry {

    /** A supplied value that cannot be interpreted as a whole. */
    sealed interface Malformed extends TransferValue permits Invalid, InvalidReference, InvalidGeometry { }

    /**
     * Original lexical content of a supplied value whose interpretation failed.
     * Line and column are one-based source positions, or {@code -1} when unavailable.
     * The reason is a short description of the failed interpretation.
     */
    record Invalid(String lexeme, String reason, int line, int column) implements Malformed {
        public Invalid {
            Objects.requireNonNull(lexeme, "lexeme");
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank() || line < -1 || line == 0 || column < -1 || column == 0) {
                throw new IllegalArgumentException("Invalid value failure provenance");
            }
        }
    }

    /**
     * A reference whose target cannot be interpreted. Components are named by
     * the source adapter and retained in the supplied iteration order.
     */
    record InvalidReference(Map<String, Invalid> components) implements Malformed {
        public InvalidReference {
            var copy = new LinkedHashMap<String, Invalid>();
            components.forEach((name, value) -> copy.put(Objects.requireNonNull(name), Objects.requireNonNull(value)));
            if (copy.isEmpty()) {
                throw new IllegalArgumentException("Invalid reference needs a failed component");
            }
            components = Collections.unmodifiableMap(copy);
        }
    }

    /** A structurally readable geometry with one or more malformed components. The immutable parts
     * retain occurrence order and original component positions, including usable parts of
     * the geometry. The path names the semantic component of each part. */
    record InvalidGeometry(List<Part> parts) implements Malformed {
        public InvalidGeometry {
            parts = List.copyOf(parts);
            if (parts.stream().noneMatch(part -> part.value() instanceof Invalid)) {
                throw new IllegalArgumentException("Invalid geometry needs a malformed component");
            }
        }

        /**
         * A damaged or usable component at its immutable outer-to-inner relative path.
         * A polyline at a segment path holds that one segment and its supplied start.
         */
        public record Part(List<Step> path, TransferValue value) {
            public Part {
                path = List.copyOf(path);
                if (!(value instanceof Invalid || value instanceof NumberValue
                        || value instanceof TransferGeometry || value instanceof Structured)) {
                    throw new IllegalArgumentException("Expected a geometry component or line attributes");
                }
                if (!path.isEmpty() && path.getLast().kind() == Kind.SEGMENT
                        && value instanceof TransferGeometry.Polyline line
                        && (line.parts().size() != 1 || line.parts().getFirst().segments().size() != 1)) {
                    throw new IllegalArgumentException("Expected one supplied segment");
                }
            }
        }

        /** One component in the supplied geometry, using a one-based position within its parent. */
        public record Step(Kind kind, int position) {
            public Step {
                Objects.requireNonNull(kind, "kind");
                if (position < 1) {
                    throw new IllegalArgumentException("Position must be positive");
                }
            }
        }

        /** Component kinds used by the exact and damaged geometry trees. */
        public enum Kind { COORDINATE, SURFACE, RING, LINE, PART, START, SEGMENT, SUPPORT, END, AXIS, RADIUS }
    }

    /** Binary payload with content equality. The constructor and accessor copy the bytes. */
    record Binary(byte[] bytes) implements TransferValue {
        public Binary {
            bytes = bytes.clone();
        }

        @Override public byte[] bytes() { return bytes.clone(); }
        /** Returns the payload length in bytes without copying it. */
        public int size() { return bytes.length; }
        @Override public boolean equals(Object other) {
            return other instanceof Binary binary && Arrays.equals(bytes, binary.bytes);
        }
        @Override public int hashCode() { return Arrays.hashCode(bytes); }
    }

    /**
     * Serialized XML fragment, possibly empty, with the in-scope namespace
     * bindings of its containing value. Bindings also preserve the interpretation
     * of textual QNames outside child elements. Consumers must securely parse
     * the fragment before emitting it. The map is immutable, with unspecified
     * iteration order. An empty prefix denotes the default namespace.
     */
    record XmlFragment(String xml, Map<String, String> namespaceBindings) implements TransferValue {
        /** Creates a self-contained fragment without additional namespace bindings. */
        public XmlFragment(String xml) {
            this(xml, Map.of());
        }

        public XmlFragment {
            Objects.requireNonNull(xml, "xml");
            namespaceBindings = Map.copyOf(namespaceBindings);
        }
    }

    /** Exact identifier spelling of an attribute value, including any identifier space prefix. */
    record Oid(String lexeme) implements TransferValue {
        public Oid {
            if (Objects.requireNonNull(lexeme, "lexeme").isBlank()) {
                throw new IllegalArgumentException("An OID needs its lexical spelling");
            }
        }
    }

    /** Qualified declaration name in a CLASS or STRUCTURE slot.
     * The slot's type determines the declaration family and any restrictions. */
    record ClassName(QualifiedName name) implements TransferValue {
        public ClassName {
            Objects.requireNonNull(name, "name");
        }
    }

    /** Qualified owner name followed by its attribute name. */
    record AttributePath(QualifiedName name) implements TransferValue {
        public AttributePath {
            Objects.requireNonNull(name, "name");
        }
    }

    /** Exact text, including the empty string. */
    record Text(String value) implements TransferValue {
        public Text {
            Objects.requireNonNull(value, "value");
        }
    }

    /** Boolean value. */
    record BooleanValue(boolean value) implements TransferValue { }

    /** An enumeration value in root-to-leaf component order. */
    record Enumeration(List<String> path) implements TransferValue {
        public Enumeration {
            path = List.copyOf(path);
            if (path.isEmpty() || path.stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("An enumeration path needs nonblank components");
            }
        }
    }

    /** Exact decimal value and source spelling. The adapter supplies the interpretation
     * of its own numeric notation. Both components participate in value equality. */
    record NumberValue(String lexeme, BigDecimal exactValue) implements TransferValue {
        public NumberValue {
            if (Objects.requireNonNull(lexeme, "lexeme").isBlank()) {
                throw new IllegalArgumentException("A number needs its lexical spelling");
            }
            Objects.requireNonNull(exactValue, "exactValue");
        }
    }

    /** Fields of an object or a nested structure. The immutable index preserves the supplied
     * iteration order. The plan's slots define model order. The type and every slot key belong
     * to the same snapshot. Values are
     * already constructed and defensively captured, so nested values can share immutable
     * subtrees. TransferObject checks snapshot ownership across the complete object. */
    record Structured(SymbolRef type, Map<SymbolRef, TransferValue> values) implements TransferValue {
        public Structured {
            Objects.requireNonNull(type, "type");
            var copy = new LinkedHashMap<SymbolRef, TransferValue>();
            for (var field : values.entrySet()) {
                checkSlot(type, field.getKey());
                copy.put(field.getKey(), Objects.requireNonNull(field.getValue(), "value"));
            }
            values = Collections.unmodifiableMap(copy);
        }

        /** Returns a supplied value or empty for an absent slot.
         * @throws SnapshotMismatchException if the key belongs to a different snapshot
         */
        public Optional<TransferValue> value(SymbolRef slot) {
            checkSlot(type, slot);
            return Optional.ofNullable(values.get(slot));
        }

        private static void checkSlot(SymbolRef type, SymbolRef slot) {
            if (!type.snapshot().equals(slot.snapshot())) {
                throw new SnapshotMismatchException(type.snapshot(), slot.snapshot());
            }
        }
    }

    /** BAG or LIST of primitive or structured values. The supplied order and duplicates
     * are retained for both kinds. Only LIST gives that order model semantics. */
    record Repeated(CollectionKind kind, List<TransferValue> values) implements TransferValue {
        public Repeated {
            Objects.requireNonNull(kind, "kind");
            values = List.copyOf(values);
        }
    }

    /** Reference to an object identity. Basket and position are retained when supplied.
     * The external flag records the EXTERNAL reference semantics that permit a target in
     * another basket. The supplied target basket is independent of that flag. A position
     * is absolute in the ordered relation within the transfer basket and is one-based.
     * An invalid supplied order position is carried separately from an absent
     * position and leaves the target usable. The two position fields are mutually exclusive. */
    record Reference(TransferIdentity.ObjectKey target, Optional<TransferIdentity.BasketId> targetBasket,
                     boolean external, Optional<BigInteger> orderPosition,
                     Optional<Invalid> invalidOrderPosition) implements TransferValue {
        /** Creates a usable reference with a valid or absent order position. */
        public Reference(TransferIdentity.ObjectKey target, Optional<TransferIdentity.BasketId> targetBasket,
                         boolean external, Optional<BigInteger> orderPosition) {
            this(target, targetBasket, external, orderPosition, Optional.empty());
        }

        public Reference {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(targetBasket, "targetBasket");
            Objects.requireNonNull(orderPosition, "orderPosition").ifPresent(position -> {
                if (position.signum() <= 0) {
                    throw new IllegalArgumentException("A reference position must be positive");
                }
            });
            if (Objects.requireNonNull(invalidOrderPosition, "invalidOrderPosition").isPresent()
                    && orderPosition.isPresent()) {
                throw new IllegalArgumentException("A reference has only one supplied order position");
            }
        }
    }

    /** A supplied value explicitly marked undefined by the input. */
    enum Undefined implements TransferValue { INSTANCE }
}
