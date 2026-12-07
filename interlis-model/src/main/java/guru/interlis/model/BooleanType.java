package guru.interlis.model;

import java.util.List;
import java.util.Objects;

/**
 * BOOLEAN value.
 *
 * @param id stable identifier
 * @param origin origin information
 */
public record BooleanType(TypeId id, Origin origin) implements TypeDescriptor {
    /** Creates a validated instance. */
    public BooleanType {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(origin, "origin");
    }

    /** Returns the immutable value lexemes in language order. */
    public List<String> values() {
        return List.of("false", "true");
    }

    @Override
    public TypeKind kind() {
        return TypeKind.BOOLEAN;
    }
}
