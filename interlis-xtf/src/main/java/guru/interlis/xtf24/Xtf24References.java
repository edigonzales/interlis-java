package guru.interlis.xtf24;

import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.Invalid;
import guru.interlis.transfer.TransferValue.InvalidReference;
import guru.interlis.transfer.TransferValue.Reference;
import guru.interlis.xtf.internal.ValueLexemes;

import javax.xml.stream.XMLStreamException;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.regex.Pattern;

import static guru.interlis.xtf24.Xtf24Exception.Reason.*;
import static guru.interlis.xtf24.Xtf24Wire.ili;

final class Xtf24References {
    private static final javax.xml.namespace.QName REF = ili("ref");
    private static final javax.xml.namespace.QName ORDER_POS = ili("order_pos");
    private static final Pattern POSITION = Pattern.compile("[+]?[0-9]+");

    record Raw(String id, BigInteger position, Invalid invalidId, Invalid invalidPosition) {}

    private final Xtf24Limits limits;

    Xtf24References(Xtf24Limits limits) {
        this.limits = limits;
    }

    Raw read(Xtf24Input input) {
        var xml = input.cursor();
        for (int i = 0; i < xml.getAttributeCount(); i++) {
            var name = xml.getAttributeName(i);
            if (!name.equals(REF) && !name.equals(ORDER_POS)) {
                throw input.error(UNSUPPORTED, "Unexpected reference attribute");
            }
        }
        String id = xml.getAttributeValue(Xtf24Wire.NAMESPACE, "ref");
        if (id == null) {
            throw input.error(INVALID_WIRE, "Missing reference identity");
        }
        var invalidId = Xtf24IdentityScope.isIdentifier(id, limits.maxIdentifierCodeUnits()) ? null
                : ValueLexemes.invalid(xml.getLocation(), id, "Expected an INTERLIS XML-ID");
        String value = xml.getAttributeValue(Xtf24Wire.NAMESPACE, "order_pos");
        BigInteger position = null;
        Invalid invalidPosition = null;
        if (value != null) {
            if (value.length() > limits.maxIdentifierCodeUnits()) {
                throw input.error(LIMIT_EXCEEDED, "Reference position is too long");
            }
            if (POSITION.matcher(value).matches()) {
                position = new BigInteger(value);
            }
            if (position == null || position.signum() <= 0) {
                invalidPosition = ValueLexemes.invalid(xml.getLocation(), value, "Expected a positive reference position");
                position = null;
            }
        }
        return new Raw(id, position, invalidId, invalidPosition);
    }

    TransferValue interpret(Raw raw, boolean external, boolean ordered, boolean stable) {
        if (!ordered && (raw.position() != null || raw.invalidPosition() != null)) {
            throw Xtf24Wire.failure(INVALID_WIRE, "Reference position requires an ordered role");
        }
        if (raw.invalidId() != null) {
            var failures = new LinkedHashMap<String, Invalid>();
            failures.put("ref", raw.invalidId());
            if (raw.invalidPosition() != null) {
                failures.put("order_pos", raw.invalidPosition());
            }
            return new InvalidReference(failures);
        }
        TransferIdentity.ObjectKey key = stable ? new TransferIdentity.ObjectOid(raw.id())
                : new TransferIdentity.TransferId(raw.id(), TransferIdentity.IdOrigin.SOURCE);
        return new Reference(key, Optional.empty(), external, Optional.ofNullable(raw.position()),
                Optional.ofNullable(raw.invalidPosition()));
    }

    void write(Xtf24Output output, Reference reference, boolean external, boolean ordered, boolean stable)
            throws XMLStreamException {
        if (reference.invalidOrderPosition().isPresent()) {
            throw Xtf24Wire.failure(INVALID_WIRE, "Cannot write a malformed XTF order_pos");
        }
        if (reference.targetBasket().isPresent()) {
            throw Xtf24Wire.failure(UNSUPPORTED, "XTF 2.4 has no target basket field");
        }
        if (reference.external() != external
                || reference.target() instanceof TransferIdentity.ObjectOid != stable) {
            throw Xtf24Wire.failure(UNSUPPORTED, "Reference metadata cannot be expressed by this XTF role");
        }
        Xtf24IdentityScope.requireIdentifier(reference.target().value(), limits.maxIdentifierCodeUnits());
        output.attribute(REF, reference.target().value());
        if (reference.orderPosition().isPresent()) {
            if (!ordered) {
                throw Xtf24Wire.failure(INVALID_WIRE, "Reference position requires an ordered role");
            }
            var position = reference.orderPosition().orElseThrow();
            if (position.bitLength() > 4L * limits.maxIdentifierCodeUnits()) {
                throw Xtf24Wire.failure(LIMIT_EXCEEDED, "Reference position is too long");
            }
            String text = position.toString();
            if (text.length() > limits.maxIdentifierCodeUnits()) {
                throw Xtf24Wire.failure(LIMIT_EXCEEDED, "Reference position is too long");
            }
            output.attribute(ORDER_POS, text);
        }
    }
}
