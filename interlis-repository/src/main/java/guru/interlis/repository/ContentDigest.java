package guru.interlis.repository;

import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Digest identifying exact loaded bytes.
 *
 * @param algorithm digest algorithm; currently only {@code sha256}
 * @param value lowercase hexadecimal digest
 */
public record ContentDigest(String algorithm, String value) {
    private static final Pattern SHA256_HEX = Pattern.compile("[0-9a-f]{64}");

    /** Creates a validated instance. */
    public ContentDigest {
        Objects.requireNonNull(algorithm, "algorithm");
        Objects.requireNonNull(value, "value");
        if (!"sha256".equals(algorithm)) {
            throw new IllegalArgumentException("unsupported digest algorithm");
        }
        if (!SHA256_HEX.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid sha256 digest");
        }
    }

    /**
     * Computes the digest of exact bytes.
     *
     * @param bytes content bytes
     * @return sha256 digest
     */
    public static ContentDigest sha256(byte[] bytes) {
        return new ContentDigest("sha256", sha256Hex(bytes));
    }

    /**
     * Checks exact bytes against this digest.
     *
     * @param bytes content bytes
     * @return true if the bytes match
     */
    public boolean matches(byte[] bytes) {
        return value.equals(sha256Hex(bytes));
    }

    private static String sha256Hex(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        return HexFormat.of().formatHex(guru.interlis.source.Sha256.digest(bytes));
    }
}
