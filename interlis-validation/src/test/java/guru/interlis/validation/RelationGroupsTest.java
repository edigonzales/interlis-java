package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.SymbolId;
import guru.interlis.transfer.RoleSlot;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import static guru.interlis.validation.DatasetRuleTestSupport.plan;
import static guru.interlis.validation.DatasetRuleTestSupport.type;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RelationGroupsTest {
    private static final ValidationPlan PLAN = plan("""
            CLASS A = END A;
            CLASS B = END B;
            CLASS C = END C;
            ASSOCIATION Triple =
              left -- {0..*} A;
              middle -- {0..*} B;
              right -- {0..*} C;
            END Triple;
            ASSOCIATION AnotherTriple =
              nextLeft -- {0..*} A;
              nextMiddle -- {0..*} B;
              nextRight -- {0..*} C;
            END AnotherTriple;
            """);

    @Test
    void groupsTernaryCounterpartsAndCountsTargetsOnce() {
        try (var store = new InMemoryValidationStorage(100, 10_000)) {
            var groups = new RelationGroups(store, PLAN);
            var role = roles("Triple").getFirst();
            var a = new ObjectHandle(1);
            var b = new ObjectHandle(2);
            var c = new ObjectHandle(3);
            var d = new ObjectHandle(4);
            groups.observe(role, List.of(a, b), c);
            groups.observe(role, List.of(a, b), c);
            groups.observe(role, List.of(a, b), d);
            groups.observe(role, List.of(a, c), b);
            groups.expect(role, List.of(a, d));
            var observed = new ArrayList<RelationGroups.Group>();
            groups.groups(CancellationToken.none(), observed::add);
            assertEquals(List.of(new RelationGroups.Group(role, List.of(a, b), 2, true),
                    new RelationGroups.Group(role, List.of(a, c), 1, true),
                    new RelationGroups.Group(role, List.of(a, d), 0, true)), observed);
        }
    }

    @Test
    void scansRolesInLengthAndCodeUnitOrder() {
        var ordered = new ArrayList<>(roles("Triple"));
        ordered.addAll(roles("AnotherTriple"));
        ordered.sort(Comparator.comparing(RelationGroupsTest::legacyRolePrefix, Arrays::compareUnsigned));
        try (var store = new InMemoryValidationStorage(100, 10_000)) {
            var groups = new RelationGroups(store, PLAN);
            var counterpart = new ObjectHandle(1);
            for (var role : ordered.reversed()) {
                groups.expect(role, List.of(counterpart));
            }
            var observed = new ArrayList<SymbolId>();
            groups.groups(CancellationToken.none(), group -> observed.add(group.role()));
            assertEquals(ordered, observed);
        }
    }

    @Test
    void rejectsAStoredRoleOrdinalOutsideThePlan() {
        try (var store = new InMemoryValidationStorage(100, 10_000)) {
            var groups = new RelationGroups(store, PLAN);
            var key = RelationGroups.tupleKey((byte) 0, Integer.MAX_VALUE, List.of(new ObjectHandle(1)), Long.BYTES)
                    .putLong(0).array();
            store.table(StorageArea.RULE_KEYS).put(key, new byte[0]);
            assertThrows(UncheckedIOException.class, () -> groups.groups(CancellationToken.none(), group -> {}));
        }
    }

    @Test
    void rejectsACounterpartCountThatExceedsTheStoredTuple() {
        try (var store = new InMemoryValidationStorage(100, 10_000)) {
            var groups = new RelationGroups(store, PLAN);
            var role = roles("Triple").getFirst();
            var key = RelationGroups.tupleKey((byte) 0, PLAN.storedSymbolId(role), List.of(), Long.BYTES)
                    .putLong(0);
            key.putInt(1 + Integer.BYTES, Integer.MAX_VALUE);
            store.table(StorageArea.RULE_KEYS).put(key.array(), new byte[0]);
            assertThrows(UncheckedIOException.class, () -> groups.groups(CancellationToken.none(), group -> {}));
        }
    }

    private static List<SymbolId> roles(String association) {
        return PLAN.transferPlan().object(type(PLAN, association)).orElseThrow().slots().stream()
                .filter(RoleSlot.class::isInstance).map(RoleSlot.class::cast)
                .map(slot -> slot.role().id()).toList();
    }

    private static byte[] legacyRolePrefix(SymbolId role) {
        String name = role.value();
        var prefix = ByteBuffer.allocate(Integer.BYTES + Character.BYTES * name.length()).putInt(name.length());
        for (int i = 0; i < name.length(); i++) {
            prefix.putChar(name.charAt(i));
        }
        return prefix.array();
    }
}
