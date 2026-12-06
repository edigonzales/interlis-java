package guru.interlis.validation;

import guru.interlis.model.AlignmentType;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.CollectionKind;
import guru.interlis.model.CollectionType;
import guru.interlis.model.CoordinateType;
import guru.interlis.model.EnumerationType;
import guru.interlis.model.FormattedType;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.OidType;
import guru.interlis.model.StructureValueType;
import guru.interlis.model.TypeDescriptor;
import guru.interlis.model.TypeKind;
import guru.interlis.model.SymbolId;
import guru.interlis.transfer.AttributeSlot;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferValue;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Function;

final class ValueSemantics {
    private final ValidationPlan plan;
    private final boolean partial;
    private final LanguageVersion language;
    private final Runnable visit;
    private final BiFunction<TransferValue.Reference, TypeDescriptor, Optional<StableIdentity>> reference;
    private final Function<String, StableIdentity> oid;

    ValueSemantics(ValidationPlan plan, boolean partial, LanguageVersion language, Runnable visit,
                   BiFunction<TransferValue.Reference, TypeDescriptor, Optional<StableIdentity>> reference,
                   Function<String, StableIdentity> oid) {
        this.plan = plan;
        this.partial = partial;
        this.language = language;
        this.visit = visit;
        this.reference = reference;
        this.oid = oid;
    }

    static ValueSemantics local(ValidationPlan plan, boolean partial, Runnable visit) {
        return new ValueSemantics(plan, partial, LanguageVersion.ILI24, visit, (ignored, type) -> Optional.empty(),
                value -> new StableIdentity("", value));
    }

    sealed interface Result permits Known, Gap { }

    record Known(CanonicalKey key) implements Result { }

    enum Gap implements Result { UNDEFINED, MISSING_CONTEXT, INVALID_VALUE, UNSUPPORTED }

    Result key(EvaluationResult result, TypeDescriptor type) {
        return switch (result) {
            case EvaluationResult.UndefinedByData ignored -> Gap.UNDEFINED;
            case EvaluationResult.BlockedByViolation ignored -> Gap.INVALID_VALUE;
            case EvaluationResult.MissingContext ignored -> Gap.MISSING_CONTEXT;
            case EvaluationResult.KnownNumber number -> encode(number.value().asValue(), type);
            case EvaluationResult.Unsupported _, EvaluationResult.KnownObjects _ -> Gap.UNSUPPORTED;
            case EvaluationResult.Known known -> encode(known.value(), type);
        };
    }

    Result existenceKey(EvaluationResult result, TypeDescriptor type) {
        if (type instanceof EnumerationType && result instanceof EvaluationResult.Known known
                && known.value() instanceof TransferValue.Enumeration enumeration) {
            // The bound source and target have already passed compiler compatibility checks.
            visit.run();
            var out = new Output();
            var issue = writeEnumeration(out, type, enumeration, false);
            return issue == null ? new Known(out.finish()) : issue;
        }
        return key(result, type);
    }

    CanonicalKey tuple(List<CanonicalKey> keys) {
        var out = new Output();
        out.number(keys.size());
        keys.forEach(out::key);
        return out.finish();
    }

    CanonicalKey coordinate(TransferGeometry.Coordinate coordinate) {
        var out = new Output();
        writeCoordinate(out, coordinate);
        return out.finish();
    }

    private Result scalar(TransferValue value, TypeDescriptor type) {
        visit.run();
        if (value == TransferValue.Undefined.INSTANCE) {
            return Gap.UNDEFINED;
        }
        if (value instanceof TransferValue.Malformed) {
            return Gap.INVALID_VALUE;
        }
        if (type == null) {
            return Gap.UNSUPPORTED;
        }
        var out = new Output();
        var gap = switch (type.kind()) {
            case BOOLEAN -> value instanceof TransferValue.BooleanValue bool
                    ? out.primitive(1, bool.value() ? 1 : 0) : Gap.INVALID_VALUE;
            case TEXT -> value instanceof TransferValue.Text text
                    ? out.taggedText(2, text.value()) : Gap.INVALID_VALUE;
            case NUMERIC -> value instanceof TransferValue.NumberValue number
                    ? writeNumber(out, number.exactValue()) : Gap.INVALID_VALUE;
            case ENUMERATION, ALIGNMENT -> value instanceof TransferValue.Enumeration enumeration
                    ? writeEnumeration(out, type, enumeration, true) : Gap.INVALID_VALUE;
            case COORDINATE -> writeCoordinateValue(out, (CoordinateType) type, value);
            case STRUCTURE_VALUE, COLLECTION -> Gap.INVALID_VALUE;
            case REFERENCE, OBJECT_ARGUMENT -> value instanceof TransferValue.Reference ref
                    ? writeReference(out, ref, type) : Gap.UNSUPPORTED;
            case FORMATTED -> value instanceof TransferValue.Text text
                    ? writeFormatted(out, (FormattedType) type, text.value()) : Gap.INVALID_VALUE;
            case OID -> value instanceof TransferValue.Oid id ? writeOid(out, (OidType) type, id) : Gap.INVALID_VALUE;
            case CLASS_VALUE -> value instanceof TransferValue.ClassName name
                    ? out.taggedText(11, name.name().toString()) : Gap.INVALID_VALUE;
            case ATTRIBUTE_PATH -> value instanceof TransferValue.AttributePath path
                    ? out.taggedText(12, path.name().toString()) : Gap.INVALID_VALUE;
            default -> Gap.UNSUPPORTED;
        };
        return gap == null ? new Known(out.finish()) : gap;
    }

    private static Gap writeNumber(Output out, BigDecimal number) {
        ScalarRules.requireNumericBudget(number);
        var normalized = number.stripTrailingZeros();
        out.tag(3);
        out.number(normalized.scale());
        out.bytes(normalized.unscaledValue().toByteArray());
        return null;
    }

    private Gap writeEnumeration(Output out, TypeDescriptor type, TransferValue.Enumeration value,
                                 boolean includeDomain) {
        out.tag(4);
        var path = value.path();
        if (type instanceof EnumerationType enumeration) {
            var spelling = String.join(".", path);
            var member = enumeration.values().stream().filter(item -> item.path().equals(spelling)).findFirst();
            if (member.isEmpty()) {
                return Gap.INVALID_VALUE;
            }
            var canonical = plan.canonicalEnumeration(enumeration);
            if (!canonical.id().equals(enumeration.id())) {
                var order = member.orElseThrow().order();
                var equivalent = canonical.values().stream().filter(item -> item.order() == order).findFirst();
                if (equivalent.isEmpty()) {
                    return Gap.UNSUPPORTED;
                }
                path = List.of(equivalent.orElseThrow().path().split("\\."));
            }
            while (canonical.baseType().isPresent()) {
                visit.run();
                var base = plan.effectiveType(canonical.baseType().orElseThrow()).orElse(null);
                if (!(base instanceof EnumerationType parent)) {
                    return Gap.UNSUPPORTED;
                }
                canonical = plan.canonicalEnumeration(parent);
            }
            out.text(includeDomain ? canonical.id().value() : "");
        } else {
            out.text(((AlignmentType) type).alignment().name());
        }
        out.number(path.size());
        path.forEach(out::text);
        return null;
    }

    private Gap writeFormatted(Output out, FormattedType type, String value) {
        if (type.predefined().isEmpty()) {
            var parsed = FormatRules.parse(plan, type, value, visit);
            if (parsed.isEmpty()) {
                return Gap.INVALID_VALUE;
            }
            out.tag(15);
            var parts = parsed.orElseThrow();
            out.number(parts.size());
            parts.forEach(part -> out.text(part.stripTrailingZeros().toString()));
            return null;
        }
        var kind = type.predefined().orElseThrow();
        if (type.parts().size() != (kind == guru.interlis.model.TemporalKind.DATETIME ? 11 : 5)) {
            return Gap.UNSUPPORTED;
        }
        try {
            var parsed = TemporalRules.parse(value, kind, language);
            out.tag(13);
            out.text(kind.name());
            out.text(parsed.toString());
            return null;
        } catch (java.time.DateTimeException invalid) {
            return Gap.INVALID_VALUE;
        }
    }

    private Gap writeCoordinateValue(Output out, CoordinateType type, TransferValue value) {
        if (!type.multiCoordinate()) {
            return value instanceof TransferGeometry.Coordinate coordinate
                    && type.dimensions() == coordinate.ordinates().size()
                    ? writeCoordinate(out, coordinate) : Gap.INVALID_VALUE;
        }
        if (!(value instanceof TransferGeometry.MultiCoordinate multi)) {
            return Gap.INVALID_VALUE;
        }
        var positions = new TreeSet<CanonicalKey>();
        for (var coordinate : multi.coordinates()) {
            visit.run();
            if (type.dimensions() != coordinate.ordinates().size()) {
                return Gap.INVALID_VALUE;
            }
            positions.add(coordinate(coordinate));
        }
        out.tag(14);
        out.number(positions.size());
        positions.forEach(out::key);
        return null;
    }

    private Gap writeCoordinate(Output out, TransferGeometry.Coordinate coordinate) {
        out.tag(5);
        out.number(coordinate.ordinates().size());
        for (var ordinate : coordinate.ordinates()) {
            visit.run();
            writeNumber(out, ordinate.exactValue());
        }
        return null;
    }

    private Result encode(TransferValue value, TypeDescriptor type) {
        if (!(value instanceof TransferValue.Structured || value instanceof TransferValue.Repeated)
                || !(type instanceof StructureValueType || type instanceof CollectionType)) {
            return scalar(value, type);
        }
        var pending = new ArrayDeque<KeyFrame>();
        Result result = begin(value, type, pending);
        while (!pending.isEmpty()) {
            var frame = pending.peek();
            if (result != null) frame.add(result);
            var next = frame.next();
            if (next == null) {
                pending.pop();
                result = frame.finish();
            } else {
                result = begin(next.value(), next.type(), pending);
            }
        }
        return result;
    }

    private Result begin(TransferValue value, TypeDescriptor type, ArrayDeque<KeyFrame> pending) {
        if (type instanceof StructureValueType structureType && value instanceof TransferValue.Structured structure) {
            visit.run();
            var descriptor = plan.transferPlan().object(structure.type()).orElse(null);
            var rules = plan.object(structure.type());
            if (descriptor == null || rules == null) return Gap.MISSING_CONTEXT;
            if (!plan.assignable(structureType, rules)) return Gap.INVALID_VALUE;
            var base = descriptor;
            while (base.baseType().isPresent()) {
                visit.run();
                base = plan.transferPlan().object(base.baseType().orElseThrow()).orElseThrow();
            }
            var fields = descriptor.slots().stream().filter(AttributeSlot.class::isInstance)
                    .map(AttributeSlot.class::cast).filter(slot -> !slot.attribute().transientAttribute()).toList();
            pending.push(new StructureKey(structure, base.name().canonical().symbol().value(), fields));
            return null;
        }
        if (type instanceof CollectionType collectionType && value instanceof TransferValue.Repeated collection) {
            visit.run();
            if (collection.kind() != collectionType.collectionKind()) return Gap.INVALID_VALUE;
            var element = plan.effectiveType(collectionType.elementType()).orElse(null);
            pending.push(new CollectionKey(collection, element));
            return null;
        }
        return scalar(value, type);
    }

    private record KeyItem(TransferValue value, TypeDescriptor type) { }

    private abstract static class KeyFrame {
        final Output out = new Output();
        Gap gap;

        abstract KeyItem next();
        abstract void add(Result result);

        Result finish() {
            return gap == null ? new Known(out.finish()) : gap;
        }
    }

    private final class StructureKey extends KeyFrame {
        private final TransferValue.Structured structure;
        private final Iterator<AttributeSlot> fields;

        StructureKey(TransferValue.Structured structure, String base, List<AttributeSlot> fields) {
            this.structure = structure;
            this.fields = fields.iterator();
            out.tag(6);
            out.text(base);
            out.number(fields.size());
        }

        @Override KeyItem next() {
            if (gap != null) return null;
            while (fields.hasNext()) {
                visit.run();
                var field = fields.next();
                out.text(canonicalSlot(field.attribute()).value());
                var context = new EvaluationFrame(plan, structure, partial, visit);
                var result = ExpressionEvaluator.attribute(context, structure, field.symbol().symbol());
                if (result instanceof EvaluationResult.UndefinedByData) {
                    out.tag(0);
                    continue;
                }
                if (!(result instanceof EvaluationResult.Known known)) {
                    gap = switch (result) {
                        case EvaluationResult.MissingContext ignored -> Gap.MISSING_CONTEXT;
                        case EvaluationResult.BlockedByViolation ignored -> Gap.INVALID_VALUE;
                        default -> Gap.UNSUPPORTED;
                    };
                    return null;
                }
                return new KeyItem(known.value(), plan.effectiveType(field.effectiveType().type()).orElse(null));
            }
            return null;
        }

        @Override void add(Result result) {
            switch (result) {
                case Known known -> {
                    out.tag(1);
                    out.key(known.key());
                }
                case Gap problem -> gap = problem;
            }
        }
    }

    private static final class CollectionKey extends KeyFrame {
        private final Iterator<TransferValue> values;
        private final TypeDescriptor element;
        private final ArrayList<CanonicalKey> sorted;

        CollectionKey(TransferValue.Repeated collection, TypeDescriptor element) {
            values = collection.values().iterator();
            this.element = element;
            sorted = collection.kind() == CollectionKind.BAG ? new ArrayList<>() : null;
            out.tag(sorted == null ? 8 : 7);
            out.number(collection.values().size());
        }

        @Override KeyItem next() {
            return gap == null && values.hasNext() ? new KeyItem(values.next(), element) : null;
        }

        @Override void add(Result result) {
            if (result instanceof Gap problem && problem != Gap.UNDEFINED) {
                gap = problem;
                return;
            }
            var key = result instanceof Known known ? known.key() : new CanonicalKey(new byte[]{0});
            if (sorted == null) out.key(key);
            else sorted.add(key);
        }

        @Override Result finish() {
            if (gap == null && sorted != null) {
                sorted.sort(CanonicalKey::compareTo);
                sorted.forEach(out::key);
            }
            return super.finish();
        }
    }

    private SymbolId canonicalSlot(AttributeSymbol attribute) {
        while (attribute.overrides().isPresent()) {
            visit.run();
            attribute = (AttributeSymbol) plan.symbol(attribute.overrides().orElseThrow()).orElseThrow();
        }
        return plan.canonical(attribute.id());
    }

    private Gap writeReference(Output out, TransferValue.Reference value, TypeDescriptor type) {
        var target = reference.apply(value, type);
        if (target.isEmpty()) {
            return Gap.MISSING_CONTEXT;
        }
        out.tag(9);
        out.text(target.orElseThrow().namespace());
        out.text(target.orElseThrow().value());
        return null;
    }

    private Gap writeOid(Output out, OidType type, TransferValue.Oid id) {
        final StableIdentity identity;
        try {
            identity = oid.apply(id.lexeme());
        } catch (ValidationStreamException invalidNamespace) {
            return Gap.INVALID_VALUE;
        }
        if (id.lexeme().indexOf(':') >= 0 && identity.namespace().isEmpty()) {
            return Gap.MISSING_CONTEXT;
        }
        var validity = new ArrayList<ValidationCode>(1);
        boolean supported = OidRules.check(plan, type, id.lexeme(), (code, args) -> validity.add(code));
        if (!validity.isEmpty()) {
            return Gap.INVALID_VALUE;
        }
        if (!supported) {
            return Gap.UNSUPPORTED;
        }
        out.tag(10);
        out.text(identity.namespace());
        out.text(type.oidKind().name());
        if (type.oidKind() == guru.interlis.model.OidKind.NUMERIC) {
            return writeNumber(out, new BigDecimal(identity.value()));
        }
        out.text(identity.value());
        return null;
    }

    private static final class Output {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final DataOutputStream stream = new DataOutputStream(bytes);

        private void tag(int value) {
            bytes.write(value);
        }

        private Gap primitive(int tag, int value) {
            tag(tag);
            tag(value);
            return null;
        }

        private Gap taggedText(int tag, String value) {
            tag(tag);
            text(value);
            return null;
        }

        private void number(int value) {
            try {
                stream.writeInt(value);
            } catch (IOException impossible) {
                throw new AssertionError(impossible);
            }
        }


        private void text(String value) {
            number(value.length());
            try {
                stream.writeChars(value);
            } catch (IOException impossible) {
                throw new AssertionError(impossible);
            }
        }

        private void bytes(byte[] value) {
            number(value.length);
            bytes.write(value, 0, value.length);
        }

        private void key(CanonicalKey value) {
            bytes(value.bytes());
        }

        private CanonicalKey finish() {
            return new CanonicalKey(bytes.toByteArray());
        }
    }
}
