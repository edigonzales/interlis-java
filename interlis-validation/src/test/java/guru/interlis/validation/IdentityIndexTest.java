package guru.interlis.validation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IdentityIndexTest {
    @Test
    void separatesInputsAndKeepsStableCollisionsAmbiguous() {
        try (var storage = new InMemoryValidationStorage(20, 1_000)) {
            var index = new IdentityIndex(storage);
            var one = new ObjectHandle(1);
            var two = new ObjectHandle(2);
            var three = new ObjectHandle(3);
            index.addTemporary(1, "same", one);
            index.addTemporary(2, "same", two);
            index.addStable("space", "A", three);
            index.addStable("space", "A", one);
            index.addStable("space", "A\uffff", two);
            index.addStable("other", "A", two);

            assertEquals(new IdentityIndex.Found(one), index.temporaryTarget(1, "same"));
            assertEquals(new IdentityIndex.Found(two), index.temporaryTarget(2, "same"));
            assertEquals(IdentityIndex.Missing.INSTANCE, index.temporaryTarget(3, "same"));
            assertEquals(new IdentityIndex.Ambiguous(one, three), index.stableTarget("space", "A"));
            assertEquals(new IdentityIndex.Found(two), index.stableTarget("space", "A\uffff"));
            assertEquals(new IdentityIndex.Found(two), index.stableTarget("other", "A"));
        }
    }

    @Test
    void keepsTemporaryKeysCompactAndLossless() {
        var identifiers = List.of("A", "A\0", "\ud800", "\ufffd", "\ud800\udc00", "é", "\uffff", "AB", "ÿ");
        try (var storage = new InMemoryValidationStorage(20, 1_000)) {
            var index = new IdentityIndex(storage);
            for (int i = 0; i < identifiers.size(); i++) {
                index.addTemporary(1, identifiers.get(i), new ObjectHandle(i + 1));
            }
            for (int i = 0; i < identifiers.size(); i++) {
                var identifier = identifiers.get(i);
                assertEquals(new IdentityIndex.Found(new ObjectHandle(i + 1)), index.temporaryTarget(1, identifier));
                assertEquals(IdentityIndex.Missing.INSTANCE, index.temporaryTarget(2, identifier));
            }
            index.addTemporary(1, "\uffff", new ObjectHandle(20));
            assertEquals(new IdentityIndex.Ambiguous(new ObjectHandle(7), new ObjectHandle(20)),
                    index.temporaryTarget(1, "\uffff"));
            index.addTemporary(1, "ÿ", new ObjectHandle(21));
            assertEquals(new IdentityIndex.Ambiguous(new ObjectHandle(9), new ObjectHandle(21)),
                    index.temporaryTarget(1, "ÿ"));
            assertEquals(new StorageUsage(11, 251), storage.usage());
        }
    }
}
