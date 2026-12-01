package guru.interlis.validation;

/**
 * Retained logical entries and accounted key and value bytes.
 *
 * @param entries number of logical entries, counting each object key once
 * @param bytes bytes of all retained keys and values, including any additional physical payload keys
 */
public record StorageUsage(long entries, long bytes) {
    public StorageUsage {
        if (entries < 0 || bytes < 0) {
            throw new IllegalArgumentException("Storage usage must be non-negative");
        }
    }
}
