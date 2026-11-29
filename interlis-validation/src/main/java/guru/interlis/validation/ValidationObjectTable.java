package guru.interlis.validation;

import java.util.Optional;

/**
 * Object records ordered by unsigned lexicographic key comparison. Each key owns a
 * header and optionally one independently readable payload, together counted as
 * one logical entry. The store accounts for all retained keys and value bytes,
 * including any extra physical key needed to address a payload.
 */
public interface ValidationObjectTable {
    /**
     * Inserts one complete logical entry, or returns false if the key is already present.
     * All arguments are non-null and arrays are copied before retention. A failed write
     * must not leave a partially installed readable entry. New entries may not be inserted
     * while a header cursor is open.
     */
    boolean putIfAbsent(byte[] key, byte[] header, Optional<byte[]> payload);

    /** Returns a caller-owned header for the non-null key, without loading the payload. */
    Optional<byte[]> getHeader(byte[] key);

    /** Returns a caller-owned payload for the non-null key, or empty if it has none. */
    Optional<byte[]> getPayload(byte[] key);

    /**
     * Scans headers, without loading payloads, between the non-null bounds.
     * The lower bound is inclusive and the optional upper bound is exclusive.
     * Each returned key and header belongs to the caller.
     */
    EntryCursor scanHeaders(byte[] inclusiveLower, Optional<byte[]> exclusiveUpper);
}
