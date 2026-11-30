package guru.interlis.validation.mvstore;

/**
 * Cache configuration for a disposable MVStore.
 *
 * @param cacheMiB MVStore cache size in MiB
 * @param writeBufferKiB MVStore write buffer size in KiB
 */
public record MvStoreOptions(int cacheMiB, int writeBufferKiB) {
    public MvStoreOptions {
        if (cacheMiB < 1 || writeBufferKiB < 1 || writeBufferKiB > Integer.MAX_VALUE / 1024) {
            throw new IllegalArgumentException("MVStore sizes must be positive and representable");
        }
    }

    /** Returns the standard cache and write buffer configuration. */
    public static MvStoreOptions defaults() {
        return new MvStoreOptions(64, 1_024);
    }
}
