package guru.interlis.repository;

import guru.interlis.source.SourceId;
import java.util.Objects;
import java.util.Optional;

/** Typed host IO failure with a credential-free message. */
public final class SourceLoadException extends RuntimeException {
    private final Reason reason;
    private final SourceId source;

    /**
     * Creates a load failure without a known source identity.
     *
     * @param reason non-null failure category
     * @param safeMessage credential-free explanation
     * @param cause underlying failure, or null when unavailable
     */
    public SourceLoadException(Reason reason, String safeMessage, Throwable cause) {
        this(reason, safeMessage, cause, null);
    }

    /**
     * Creates a load failure with the source identity available to the host.
     *
     * @param reason non-null failure category
     * @param safeMessage credential-free explanation
     * @param cause underlying failure, or null when unavailable
     * @param source host-canonical source identity, or null when unavailable
     */
    public SourceLoadException(Reason reason, String safeMessage, Throwable cause, SourceId source) {
        super(safeMessage, cause);
        this.reason = Objects.requireNonNull(reason, "reason");
        this.source = source;
    }

    /**
     * Returns the {@code reason} value.
     *
     * @return the value
     */
    public Reason reason() {
        return reason;
    }

    /** Returns the source identity when the host could resolve it. */
    public Optional<SourceId> source() {
        return Optional.ofNullable(source);
    }

    public enum Reason {
        /** The {@code NOT_FOUND} constant. */
        NOT_FOUND,
        /** The {@code ACCESS_DENIED} constant. */
        ACCESS_DENIED,
        /** The {@code IO_FAILURE} constant. */
        IO_FAILURE,
        /** The {@code TOO_LARGE} constant. */
        TOO_LARGE,
        /** The {@code INVALID_ENCODING} constant. */
        INVALID_ENCODING,
        /** The {@code OFFLINE} constant. */
        OFFLINE,
        /** The {@code REDIRECT_LIMIT} constant. */
        REDIRECT_LIMIT,
        /** The {@code TIMEOUT} constant. */
        TIMEOUT
    }
}
