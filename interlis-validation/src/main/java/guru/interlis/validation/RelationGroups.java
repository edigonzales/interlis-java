package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.SymbolId;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** Stores ordered counterpart tuples and their distinct observed targets in the backend. */
final class RelationGroups {
    private final ValidationTable table;
    private final ValidationPlan plan;

    RelationGroups(ValidationStorage storage, ValidationPlan plan) {
        this.table = storage.table(StorageArea.RULE_KEYS);
        this.plan = plan;
    }

    void observe(SymbolId role, List<ObjectHandle> counterparts, ObjectHandle target) {
        table.putIfAbsent(key(role, counterparts, target.ordinal()), new byte[0]);
    }

    void expect(SymbolId role, List<ObjectHandle> counterparts) {
        table.putIfAbsent(key(role, counterparts, 0), new byte[0]);
    }

    void markIncomplete(SymbolId role, List<ObjectHandle> counterparts) {
        table.putIfAbsent(key(role, counterparts, -1), new byte[0]);
    }

    void groups(CancellationToken cancellation, Consumer<Group> consumer) {
        try (var cursor = table.scan(new byte[]{0}, Optional.of(new byte[]{1}))) {
            GroupKey current = null;
            long targets = 0;
            boolean complete = true;
            for (var next = cursor.next(); next.isPresent(); next = cursor.next()) {
                cancellation.throwIfCancellationRequested();
                var key = ByteBuffer.wrap(next.orElseThrow().key());
                key.get();
                var role = readRole(key, plan);
                var counterparts = readCounterparts(key, Long.BYTES);
                if (key.remaining() != Long.BYTES) {
                    throw new UncheckedIOException(new IOException("Invalid stored relation target"));
                }
                var group = new GroupKey(role, List.copyOf(counterparts));
                if (!group.equals(current)) {
                    if (current != null) {
                        consumer.accept(new Group(current.role(), current.counterparts(), targets, complete));
                    }
                    current = group;
                    targets = 0;
                    complete = true;
                }
                long target = key.getLong();
                if (target == -1) {
                    complete = false;
                } else if (target != 0) {
                    targets = Math.incrementExact(targets);
                }
            }
            if (current != null) {
                consumer.accept(new Group(current.role(), current.counterparts(), targets, complete));
            }
        }
    }

    private byte[] key(SymbolId role, List<ObjectHandle> counterparts, long target) {
        return tupleKey((byte) 0, plan.storedSymbolId(role), counterparts, Long.BYTES).putLong(target).array();
    }

    static ByteBuffer tupleKey(byte tag, int role, List<ObjectHandle> counterparts, int suffixBytes) {
        int size = Math.addExact(Math.addExact(1 + 2 * Integer.BYTES, suffixBytes),
                Math.multiplyExact(Long.BYTES, counterparts.size()));
        var key = ByteBuffer.allocate(size).put(tag).putInt(role).putInt(counterparts.size());
        for (var counterpart : counterparts) {
            key.putLong(counterpart.ordinal());
        }
        return key;
    }

    static SymbolId readRole(ByteBuffer key, ValidationPlan plan) {
        try {
            return plan.storedSymbol(key.getInt()).symbol();
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read stored relation role", failure);
        }
    }

    static List<ObjectHandle> readCounterparts(ByteBuffer key, int suffixBytes) {
        int arity = key.getInt();
        int available = key.remaining() - suffixBytes;
        if (arity < 0 || available < 0 || arity > available / Long.BYTES) {
            throw new UncheckedIOException(new IOException("Invalid stored relation tuple length"));
        }
        var counterparts = new ArrayList<ObjectHandle>(arity);
        for (int i = 0; i < arity; i++) {
            counterparts.add(new ObjectHandle(key.getLong()));
        }
        return counterparts;
    }

    private record GroupKey(SymbolId role, List<ObjectHandle> counterparts) { }

    record Group(SymbolId role, List<ObjectHandle> counterparts, long targets, boolean complete) { }
}
