package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.RoleSymbol;
import guru.interlis.model.SymbolId;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

final class RelationOrdering {
    private static final byte TAG = 1;
    private static final int ORDER_SUFFIX_BYTES = 3 * Long.BYTES + Integer.BYTES;
    private final ValidationTable entries;
    private final ValidationPlan plan;

    RelationOrdering(ValidationStorage storage, ValidationPlan plan) {
        entries = storage.table(StorageArea.RULE_KEYS);
        this.plan = plan;
    }

    void observe(RoleSymbol role, List<ObjectHandle> counterparts, long basket, ObjectHandle source,
                 ObjectHandle occurrence, Optional<BigInteger> position) {
        byte[] digits = position.map(BigInteger::toByteArray).orElseGet(() -> new byte[0]);
        int size = Math.addExact(digits.length, ORDER_SUFFIX_BYTES);
        var key = RelationGroups.tupleKey(TAG, plan.storedSymbolId(role.id()), counterparts, size)
                .putLong(basket).putInt(digits.length).put(digits).putLong(occurrence.ordinal())
                .putLong(source.ordinal());
        entries.put(key.array(), new byte[0]);
    }

    void check(CancellationToken cancellation, java.util.function.BiPredicate<Long, SymbolId> closed, RelationFindingSink findings) {
        try (var cursor = entries.scan(new byte[]{TAG}, Optional.of(new byte[]{TAG + 1}))) {
            byte[] current = null;
            BigInteger previous = BigInteger.ZERO;
            boolean complete = false;
            for (var next = cursor.next(); next.isPresent(); next = cursor.next()) {
                cancellation.throwIfCancellationRequested();
                var bytes = next.orElseThrow().key();
                var key = ByteBuffer.wrap(bytes);
                key.get();
                var role = RelationGroups.readRole(key, plan);
                var counterparts = RelationGroups.readCounterparts(key, ORDER_SUFFIX_BYTES);
                long basket = key.getLong();
                int groupLength = key.position();
                int length = key.getInt();
                if (length < 0 || length != key.remaining() - 2 * Long.BYTES) {
                    throw new UncheckedIOException(new IOException("Invalid stored order position length"));
                }
                int positionOffset = key.position();
                key.position(positionOffset + length);
                key.getLong();
                var source = new ObjectHandle(key.getLong());
                if (current == null || !Arrays.equals(bytes, 0, groupLength, current, 0, current.length)) {
                    current = Arrays.copyOf(bytes, groupLength);
                    previous = BigInteger.ZERO;
                    complete = closed.test(basket, role);
                }
                if (length == 0) {
                    complete = false;
                    findings.report(source, counterparts, role, Optional.empty(), false, List.of());
                    continue;
                }
                var position = new BigInteger(bytes, positionOffset, length);
                var expected = previous.add(BigInteger.ONE);
                if (position.equals(previous)) {
                    findings.report(source, counterparts, role, Optional.of(ValidationCode.ORDER_POSITION_DUPLICATE),
                            complete, List.of(position.toString()));
                } else if (complete && position.compareTo(expected) > 0) {
                    findings.report(source, counterparts, role, Optional.of(ValidationCode.ORDER_POSITION_GAP),
                            true, List.of(expected.toString(), position.toString()));
                } else {
                    findings.report(source, counterparts, role, Optional.empty(), complete, List.of());
                }
                previous = position;
            }
        }
    }

}
