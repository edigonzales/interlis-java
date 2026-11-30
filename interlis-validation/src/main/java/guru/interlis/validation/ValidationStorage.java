package guru.interlis.validation;

/** Single-caller byte storage for one validation run. The host owns its lifetime. */
public interface ValidationStorage extends AutoCloseable {
    ValidationTable table(StorageArea area);

    /** Returns this run's non-null table of independently readable object headers and payloads. */
    ValidationObjectTable objects();

    /** Flushes pending writes or throws a failure before the run can publish a report. */
    void checkpoint();
    StorageUsage usage();
    @Override
    void close();
}
