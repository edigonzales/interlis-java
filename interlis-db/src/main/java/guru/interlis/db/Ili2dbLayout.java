package guru.interlis.db;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Technical identifiers and constants shared by the ili2db profile. */
final class Ili2dbLayout {
    static final String PREFIX = "ch.ehi.ili2db.";
    static final String SRS_MODEL_ASSIGNMENT = PREFIX + "srsModelAssignment";
    static final String USE_EPSG_IN_NAMES = PREFIX + "useEpsgInNames";
    static final String GEOMETRY_LAYOUT = PREFIX + "geomAttrPerTable";
    static final String SINGLE_GEOMETRY = "oneGeomAttrPerTable";
    static final String MULTIPLE_GEOMETRIES = "multipleGeomAttrPerTable";
    static final String SECONDARY_TABLE_TAG = PREFIX + "secondaryTable";
    static final String INHERITANCE_TAG = PREFIX + "inheritance";
    static final String COALESCE = "coalesce";
    static final String NEW_CLASS = "newClass";
    static final String SRID_PROPERTY = "srid";
    static final String GEOMETRY_TYPE_PROPERTY = "geomType";
    static final String STROKE_ARCS = PREFIX + "StrokeArcs";
    static final String STROKE_ARCS_ENABLED = "enable";
    static final String EMBEDDED = "embedded";
    static final String SCHEMA_SENDER = "interlis-db/ili2db-5.5.2";
    static final int MAX_MODEL_CHARACTERS = 1_000_000;
    static final int LV95 = 2056;
    static final String CREATE_GEOMETRY_INDEX = "ch.ehi.sqlgen.createGeomIndex";
    static final String ENUM_ITF_CODE = PREFIX + "createEnumColAsItfCode";
    static final String ENUM_TEXT_COLUMN = PREFIX + "createEnumCols";
    static final String ENUM_BEAUTIFY = PREFIX + "beautifyEnumDispName";
    static final String ENUM_DEFINITIONS = PREFIX + "createEnumDefs";

    static final String BASKET = "T_ILI2DB_BASKET";
    static final String DATASET = "T_ILI2DB_DATASET";
    static final String IMPORT_RUN = "T_ILI2DB_IMPORT";
    static final String IMPORT_BASKET = "T_ILI2DB_IMPORT_BASKET";
    static final String INHERITANCE = "T_ILI2DB_INHERITANCE";
    static final String SETTINGS = "T_ILI2DB_SETTINGS";
    static final String TRAFO = "T_ILI2DB_TRAFO";
    static final String MODEL = "T_ILI2DB_MODEL";
    static final String CLASSNAME = "T_ILI2DB_CLASSNAME";
    static final String ATTRNAME = "T_ILI2DB_ATTRNAME";
    static final String COLUMN_PROP = "T_ILI2DB_COLUMN_PROP";
    static final String TABLE_PROP = "T_ILI2DB_TABLE_PROP";
    static final String META_ATTRS = "T_ILI2DB_META_ATTRS";
    static final String ENUM = "T_ILI2DB_ENUM";
    static final String KEY_OBJECT = "T_KEY_OBJECT";
    static final String SEQUENCE = "t_ili2db_seq";
    static final String DATASET_KEY = DATASET + "_datasetName_key";
    static final String MODEL_KEY = MODEL + "_modelName_iliversion_key";
    static final String ATTRNAME_KEY = ATTRNAME + "_ColOwner_SqlName_key";

    static final String ID_COLUMN = "T_Id";
    static final String ID_COLUMN_SETTING = PREFIX + "colName_T_ID";
    static final String BASKET_COLUMN = "T_basket";
    static final String DATASET_NAME_COLUMN = "T_datasetname";
    static final String LAST_CHANGE_COLUMN = "T_LastChange";
    static final String CREATE_DATE_COLUMN = "T_CreateDate";
    static final String USER_COLUMN = "T_User";
    static final String TYPE_COLUMN = "T_Type";
    static final String UUID_OID = "INTERLIS.UUIDOID";
    static final String STANDARD_OID = "INTERLIS.STANDARDOID";
    static final String OID_DOMAIN_PROPERTY = PREFIX + "oidDomain";
    static final String TID_COLUMN = "T_Ili_Tid";
    static final String SEQ_COLUMN = "T_Seq";
    static final String T_ID = ID_COLUMN.toLowerCase(Locale.ROOT);
    static final String T_BASKET = BASKET_COLUMN.toLowerCase(Locale.ROOT);
    static final String T_DATASET_NAME = DATASET_NAME_COLUMN.toLowerCase(Locale.ROOT);
    static final String T_LAST_CHANGE = LAST_CHANGE_COLUMN.toLowerCase(Locale.ROOT);
    static final String T_CREATE_DATE = CREATE_DATE_COLUMN.toLowerCase(Locale.ROOT);
    static final String T_USER = USER_COLUMN.toLowerCase(Locale.ROOT);
    static final String T_TYPE = TYPE_COLUMN.toLowerCase(Locale.ROOT);
    static final String T_ILI_TID = TID_COLUMN.toLowerCase(Locale.ROOT);
    static final String T_SEQ = SEQ_COLUMN.toLowerCase(Locale.ROOT);

    static final List<String> METADATA_TABLES = List.of(BASKET, DATASET, INHERITANCE, SETTINGS, TRAFO, MODEL,
            CLASSNAME, ATTRNAME, COLUMN_PROP, TABLE_PROP);
    static final Set<String> TECHNICAL_COLUMNS = Set.of(T_ID, T_BASKET, T_ILI_TID);
    private static final Set<String> GPKG_TABLES = Set.of(KEY_OBJECT.toLowerCase(Locale.ROOT), "gpkg_contents",
            "gpkg_spatial_ref_sys", "gpkg_geometry_columns", "gpkg_extensions", "gpkg_data_columns",
            "gpkg_data_column_constraints");
    private static final Set<String> PG_RELATIONS = Set.of(SEQUENCE, DATASET_KEY.toLowerCase(Locale.ROOT),
            MODEL_KEY.toLowerCase(Locale.ROOT), ATTRNAME_KEY.toLowerCase(Locale.ROOT));

    private Ili2dbLayout() { }

    enum SchemaOption {
        BASKET_COLUMN("--create-basket-col", "BasketHandling", "readWrite"),
        TID_COLUMN("--create-tid-col", "TidHandling", "property"),
        FOREIGN_KEY_INDEX("--create-fk-idx", "createForeignKeyIndex", "yes"),
        FOREIGN_KEY("--create-fk", "createForeignKey", "yes"),
        EXTERNAL_REFERENCE_TEXT("--sql-ext-ref-cols", "SqlExtRefCols", "enable"),
        SCALAR_TEXT("--sql-cols-as-text", "SqlColsAsText", "enable"),
        TYPE_DISCRIMINATOR("--create-type-discriminator", "typeDiscriminator", "always"),
        TYPE_CONSTRAINT("--create-type-constraint", "createTypeConstraint", "True"),
        DATASET_COLUMN("--create-dataset-col", "createDatasetCols", "addDatasetCol"),
        STANDARD_COLUMNS("--create-std-cols", "createStdCols", "all"),
        IMPORT_TABS("--create-import-tabs", "importTabs", "simple"),
        UNIQUE("--create-unique", "uniqueConstraints", "create"),
        NUMERIC_CHECKS("--create-num-checks", "numericCheckConstraints", "create"),
        TEXT_CHECKS("--create-text-checks", "textCheckConstraints", "create"),
        DATE_TIME_CHECKS("--create-date-time-checks", "datetimeCheckConstraints", "create"),
        MANDATORY_CHECKS("--create-mandatory-checks", "mandatoryCheckConstraints", "create"),
        META_INFO("--create-meta-info", "createMetaInfo", "True");

        final String option;
        final String tag;
        final String setting;

        SchemaOption(String option, String name, String setting) {
            this.option = option;
            this.tag = PREFIX + name;
            this.setting = setting;
        }

        static SchemaOption fromOption(String option) {
            for (var candidate : values()) {
                if (candidate.option.equals(option)) return candidate;
            }
            return null;
        }
    }

    enum AttributeTransformation {
        CATALOGUE_REFERENCE("--coalesce-catalogue-ref", "catalogueRefTrafo", COALESCE),
        MULTILINGUAL("--expand-multilingual", "multilingualTrafo", "expand"),
        LOCALISED("--expand-localised", "localisedTrafo", "expand"),
        MULTIPOINT("--coalesce-multi-point", "multiPointTrafo", COALESCE),
        MULTILINE("--coalesce-multi-line", "multiLineTrafo", COALESCE),
        MULTISURFACE("--coalesce-multi-surface", "multiSurfaceTrafo", COALESCE),
        EXPANDED_STRUCTURE("--expand-struct", "structTrafo", "expand"),
        EXPANDED_ARRAY(null, "arrayTrafo", "expand"),
        JSON_STRUCTURE("--coalesce-json", "jsonTrafo", COALESCE),
        ARRAY("--coalesce-array", "arrayTrafo", COALESCE);

        final String option;
        final String tag;
        final String setting;

        AttributeTransformation(String option, String name, String setting) {
            this.option = option;
            this.tag = PREFIX + name;
            this.setting = setting;
        }

        static AttributeTransformation fromTag(String tag, String setting) {
            for (var transformation : values()) {
                if (transformation.tag.equals(tag) && transformation.setting.equals(setting)) return transformation;
            }
            return null;
        }

        static AttributeTransformation fromOption(String option) {
            for (var transformation : values()) {
                if (option.equals(transformation.option)) return transformation;
            }
            return null;
        }
    }

    static String geometryAttribute(String attribute, int epsg, boolean multiSrs) {
        return multiSrs && epsg != 0 ? attribute + ":" + epsg : attribute;
    }

    static String secondaryClass(String attribute, String owner) {
        return attribute + "(" + owner + ")";
    }

    static String secondaryTransformation(String attribute, String owner, int epsg) {
        return secondaryClass(attribute + ":" + epsg, owner);
    }

    static int parseEpsgCode(String code, String context) {
        if (code != null && code.matches("[0-9]+")) {
            try {
                int value = Integer.parseInt(code);
                if (value > 0) return value;
            } catch (NumberFormatException invalid) {
                // Report an out-of-range code as an unsupported EPSG identifier.
            }
        }
        throw new DbException("Expected a positive EPSG code in " + context + ": " + code);
    }

    static String tableName(String name, boolean gpkg) {
        return gpkg ? name : foldedName(name);
    }

    static String foldedName(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /** The input name has already been normalized by the name allocator. */
    static boolean reservedTable(String name, boolean gpkg) {
        return name.equalsIgnoreCase(ENUM) || name.equalsIgnoreCase(META_ATTRS)
                || name.equalsIgnoreCase(IMPORT_RUN) || name.equalsIgnoreCase(IMPORT_BASKET)
                || METADATA_TABLES.stream().anyMatch(name::equalsIgnoreCase)
                || (gpkg ? GPKG_TABLES.contains(name) || name.startsWith("sqlite_") : PG_RELATIONS.contains(name));
    }
}
