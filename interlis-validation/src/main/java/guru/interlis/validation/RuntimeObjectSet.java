package guru.interlis.validation;

import java.util.OptionalLong;

/** Immutable scope of repeatable object-set queries. */
@FunctionalInterface
interface RuntimeObjectSet {
    OptionalLong count();

    default java.util.Optional<GeometryEngine.Source> geometries(GeometrySelection paths, GeometrySelection.Availability availability) {
        return java.util.Optional.empty();
    }

    default GeometryEngine.Check checkAreaGroups(GeometrySelection paths, GeometryEngine engine,
                                                 GeometryEngine.Control control, GeometrySelection.Availability availability) {
        return GeometryEngine.Check.MISSING_PARAMETERS;
    }
}
