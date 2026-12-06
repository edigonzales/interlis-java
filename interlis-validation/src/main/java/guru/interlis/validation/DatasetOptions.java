package guru.interlis.validation;

import java.util.Objects;

/** Non-null configuration for local checks and the delivery scope. */
public record DatasetOptions(ValidationOptions localOptions, DatasetScope scope) {
    public DatasetOptions {
        Objects.requireNonNull(localOptions, "localOptions");
        Objects.requireNonNull(scope, "scope");
    }

    /** Checks the supplied delivery with the standard local options. */
    public static DatasetOptions defaults() {
        return new DatasetOptions(ValidationOptions.defaults(), DatasetScope.SUPPLIED_DATASET);
    }
}
