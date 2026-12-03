package guru.interlis.db;

import guru.interlis.db.DbMapping.Column;
import guru.interlis.db.DbMapping.Kind;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.transfer.TransferGeometry.MultiCoordinate;
import guru.interlis.transfer.TransferGeometry.MultiPolyline;
import guru.interlis.transfer.TransferGeometry.MultiSurface;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteOpenMode;

import guru.interlis.transfer.TransferValue.Binary;
import guru.interlis.transfer.TransferValue.NumberValue;
import guru.interlis.transfer.TransferValue.Text;
import guru.interlis.transfer.TransferValue.XmlFragment;
import guru.interlis.xtf24.Xtf24Limits;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

import static guru.interlis.db.Ili2dbLayout.BASKET;
import static guru.interlis.db.Ili2dbLayout.CLASSNAME;
import static guru.interlis.db.Ili2dbLayout.DATASET;
import static guru.interlis.db.Ili2dbLayout.ID_COLUMN;
import static guru.interlis.db.Ili2dbLayout.KEY_OBJECT;
import static guru.interlis.db.Ili2dbLayout.SEQUENCE;
import static guru.interlis.db.Ili2dbLayout.T_ID;

/** One JDBC connection and transaction against an existing ili2db schema. */
final class Database implements AutoCloseable {
    // The database CLI uses the same one-mebiunit scalar allowance in both XTF profiles.
    private static final int BLACKBOX_TEXT_LIMIT = Xtf24Limits.defaults().maxScalarCodeUnits();
    private static final int BLACKBOX_BINARY_LIMIT = BLACKBOX_TEXT_LIMIT / 4 * 3;
    private static final DateTimeFormatter MILLISECOND_TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.ROOT);
    private static final DateTimeFormatter MILLISECOND_TIMESTAMP =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS", Locale.ROOT);

    private final Connection connection;
    private final String schema;
    private final String postgisSchema;
    private final boolean importing;
    private record GeometryColumn(String table, String name) { }

    private final Set<GeometryColumn> indexedGeometry = new HashSet<>();
    private String rowIdColumn = T_ID;
    private PreparedStatement allocateId;
    private boolean active = true;

    private Database(Connection connection, String schema, String postgisSchema, boolean importing) {
        this.connection = connection;
        this.schema = schema;
        this.postgisSchema = postgisSchema;
        this.importing = importing;
    }

    static Database openGeoPackage(Path path, boolean importing) throws SQLException {
        var config = new SQLiteConfig();
        config.setReadOnly(!importing);
        config.resetOpenMode(SQLiteOpenMode.CREATE);
        config.setBusyTimeout(5000);
        config.enforceForeignKeys(true);
        return open(DriverManager.getConnection("jdbc:sqlite:" + path.toUri(), config.toProperties()),
                "main", true, importing, Connection.TRANSACTION_READ_COMMITTED);
    }

    static Database openPostgres(String url, String schema, String user, String password, boolean importing)
            throws SQLException {
        return openPostgres(url, schema, user, password, importing, Connection.TRANSACTION_REPEATABLE_READ);
    }

    static Database openPostgres(String url, String schema, String user, String password, boolean importing,
                                 int isolation) throws SQLException {
        var properties = new Properties();
        properties.setProperty("user", user);
        if (password != null) {
            properties.setProperty("password", password);
        }
        properties.setProperty("connectTimeout", "10");
        return open(DriverManager.getConnection(url, properties), schema, false, importing, isolation);
    }

    private static Database open(Connection connection, String schema, boolean gpkg, boolean importing, int isolation)
            throws SQLException {
        try {
            if (gpkg) {
                try (var statement = connection.createStatement()) {
                    try (var rows = statement.executeQuery("PRAGMA application_id")) {
                        if (!rows.next() || switch (rows.getInt(1)) {
                            case 0x47503130, 0x47503131, 0x47504B47 -> false; // GP10, GP11, GPKG
                            default -> true;
                        }) {
                            throw new DbException("Expected a GeoPackage database");
                        }
                    }
                    statement.execute(importing ? "BEGIN IMMEDIATE" : "BEGIN");
                }
                return new Database(connection, schema, null, importing);
            }
            connection.setTransactionIsolation(isolation);
            connection.setReadOnly(!importing);
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement();
                 var rows = statement.executeQuery("""
                         SELECT n.nspname FROM pg_catalog.pg_extension e
                         JOIN pg_catalog.pg_namespace n ON n.oid = e.extnamespace
                         WHERE e.extname = 'postgis'
                         """)) {
                if (!rows.next()) {
                    throw new DbException("PostGIS extension is required");
                }
                return new Database(connection, schema, rows.getString(1), importing);
            }
        } catch (SQLException | RuntimeException failure) {
            try {
                connection.close();
            } catch (SQLException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    Connection connection() {
        return connection;
    }

    String schema() {
        return schema;
    }

    boolean gpkg() {
        return postgisSchema == null;
    }

    boolean importing() {
        return importing;
    }

    String postgisObject(String name) {
        return qualified(postgisSchema, name);
    }

    String table(String name) {
        return qualified(schema, name);
    }

    String technicalTable(String name) {
        return table(Ili2dbLayout.tableName(name, gpkg()));
    }

    void setRowIdColumn(String name) {
        rowIdColumn = name;
    }

    String rowIdColumn() {
        return rowIdColumn;
    }

    String rowId() {
        return quote(rowIdColumn);
    }

    static String quote(String name) {
        return "\"" + name.replace("\"", "\"\"") + "\"";
    }

    private static String qualified(String schema, String name) {
        return quote(schema) + "." + quote(name);
    }

    String jsonParameter() { return gpkg() ? "?" : "CAST(? AS jsonb)"; }

    String jsonProjection(String field) {
        String text = gpkg() ? field : "CAST(" + field + " AS text)";
        return "CASE WHEN length(" + text + ") > " + DbJsonStructure.MAX_CODE_UNITS + " THEN '' ELSE " + text + " END";
    }

    String binaryProjection(String field) {
        int limit = BLACKBOX_BINARY_LIMIT + 1;
        if (!gpkg()) return "substring(" + field + ", 1, " + limit + ")";
        return "CASE WHEN length(" + field + ") >= " + limit + " THEN substr(" + field
                + ", 1, " + limit + ") ELSE " + field + " END";
    }

    Binary readBinary(ResultSet rows, int index, String context) throws SQLException {
        var stored = gpkg() ? rows.getObject(index) : rows.getBytes(index);
        if (stored == null) return null;
        if (!(stored instanceof byte[] bytes)) throw new DbException("Expected binary SQL value at " + context);
        if (bytes.length > BLACKBOX_BINARY_LIMIT) throw new DbException("Oversized BLACKBOX BINARY at " + context);
        return new Binary(bytes);
    }

    String xmlProjection(String field) {
        if (!gpkg()) return "substring(CAST(" + field + " AS text), 1, " + (BLACKBOX_TEXT_LIMIT + 1) + ")";
        // Slicing bytes also preserves embedded NULs for the XTF writer to diagnose.
        String bytes = "CAST(" + field + " AS BLOB)";
        int limit = BLACKBOX_TEXT_LIMIT * 3 + 1;
        return "CASE WHEN length(" + bytes + ") >= " + limit + " THEN CAST(substr(" + bytes
                + ", 1, " + limit + ") AS TEXT) ELSE " + field + " END";
    }

    XmlFragment readXml(ResultSet rows, int index, String context) throws SQLException {
        String value = rows.getString(index);
        if (value == null) return null;
        if (value.length() > BLACKBOX_TEXT_LIMIT) throw new DbException("Oversized BLACKBOX XML at " + context);
        return new XmlFragment(value);
    }

    void bindXml(PreparedStatement statement, int index, XmlFragment value) throws SQLException {
        if (gpkg()) statement.setString(index, value.xml());
        else statement.setObject(index, value.xml(), Types.OTHER);
    }

    void bindUuid(PreparedStatement statement, int index, UUID value) throws SQLException {
        if (gpkg()) statement.setString(index, value.toString());
        else statement.setObject(index, value);
    }

    Text readDate(ResultSet rows, int index, String context) throws SQLException {
        String value = rows.getString(index);
        return value == null ? null : new Text(date(value, context).toString());
    }

    void bindDate(PreparedStatement statement, int index, Text value, String context) throws SQLException {
        var date = date(value.value(), context);
        if (gpkg()) statement.setString(index, date.toString());
        else statement.setObject(index, date);
    }

    static String temporalArrayElement(Kind kind, String value, String context) {
        return switch (kind) {
            case DATE -> date(value, context).toString();
            case TIME -> MILLISECOND_TIME.format(time(value, context));
            case DATETIME -> MILLISECOND_TIMESTAMP.format(timestamp(value.replace(' ', 'T'), context));
            default -> throw new IllegalArgumentException("Expected a temporal array element");
        };
    }

    private static LocalDate date(String value, String context) {
        try {
            var date = LocalDate.parse(value);
            if (value.length() == 10 && date.getYear() > 0) return date;
        } catch (DateTimeParseException failure) {
            throw new DbException("Invalid SQL date at " + context, failure);
        }
        throw new DbException("Invalid SQL date at " + context);
    }

    Text readTime(ResultSet rows, int index, String context) throws SQLException {
        String value = rows.getString(index);
        return value == null ? null : new Text(MILLISECOND_TIME.format(time(value, context)));
    }

    void bindTime(PreparedStatement statement, int index, Text value, String context) throws SQLException {
        var time = time(value.value(), context);
        if (gpkg()) statement.setString(index, MILLISECOND_TIME.format(time));
        else statement.setObject(index, time);
    }

    private static LocalTime time(String value, String context) {
        try {
            var time = LocalTime.parse(value);
            if (value.length() >= 8 && time.getNano() % 1_000_000 == 0) return time;
        } catch (DateTimeParseException failure) {
            throw new DbException("Invalid SQL time at " + context, failure);
        }
        throw new DbException("Expected a time with millisecond precision at " + context);
    }

    Text readTimestamp(ResultSet rows, int index, String context) throws SQLException {
        String value = rows.getString(index);
        if (value == null) return null;
        if (gpkg()) {
            if (!value.endsWith("Z")) throw new DbException("Expected a GeoPackage datetime ending in Z at " + context);
            value = value.substring(0, value.length() - 1);
        } else {
            value = value.replace(' ', 'T');
        }
        return new Text(MILLISECOND_TIMESTAMP.format(timestamp(value, context)));
    }

    void bindTimestamp(PreparedStatement statement, int index, Text value, String context) throws SQLException {
        var timestamp = timestamp(value.value(), context);
        if (gpkg()) statement.setString(index, MILLISECOND_TIMESTAMP.format(timestamp) + "Z");
        else statement.setObject(index, timestamp);
    }

    private static LocalDateTime timestamp(String value, String context) {
        try {
            var timestamp = LocalDateTime.parse(value);
            if (value.length() >= 19 && timestamp.getYear() > 0 && timestamp.getYear() <= 9999
                    && timestamp.getNano() % 1_000_000 == 0) return timestamp;
        } catch (DateTimeParseException failure) {
            throw new DbException("Invalid SQL datetime at " + context, failure);
        }
        throw new DbException("Expected a datetime with millisecond precision at " + context);
    }

    NumberValue readDecimal(ResultSet rows, int index, String context) throws SQLException {
        if (!gpkg()) {
            var value = rows.getBigDecimal(index);
            return value == null ? null : new NumberValue(value.toPlainString(), value);
        }
        var stored = rows.getObject(index);
        if (stored == null) return null;
        if (!(stored instanceof Number numeric) || !Double.isFinite(numeric.doubleValue())) {
            throw new DbException("Invalid GeoPackage DOUBLE at " + context);
        }
        var value = BigDecimal.valueOf(numeric.doubleValue());
        return new NumberValue(value.toPlainString(), value);
    }

    void bindDecimal(PreparedStatement statement, int index, NumberValue number, String context) throws SQLException {
        if (!gpkg()) {
            statement.setBigDecimal(index, number.exactValue());
            return;
        }
        var value = number.exactValue();
        double stored = value.doubleValue();
        if (!Double.isFinite(stored) || (stored == 0 && value.signum() != 0)) {
            throw new DbException("Value exceeds the GeoPackage DOUBLE encoding of " + context);
        }
        statement.setDouble(index, stored);
    }

    List<?> readArray(ResultSet rows, int index, DbArray binding, String context) throws SQLException {
        if (gpkg()) return binding.readJson(rows.getString(index), context);
        var array = rows.getArray(index);
        if (array == null) return List.of();
        try {
            if (!(array.getArray() instanceof Object[] values)
                    || values.getClass().getComponentType().isArray()) {
                throw new DbException("Expected a one-dimensional PostgreSQL array at " + context);
            }
            DbArray.checkCount(values.length, context);
            return Arrays.asList(values);
        } finally {
            array.free();
        }
    }

    void bindArray(PreparedStatement statement, int index, DbArray binding, List<Object> values, String context)
            throws SQLException {
        if (gpkg()) {
            statement.setString(index, values.isEmpty() ? null : binding.writeJson(values, context));
        } else if (values.isEmpty()) {
            statement.setNull(index, Types.ARRAY);
        } else {
            var array = connection.createArrayOf(binding.pgElementType(), values.toArray());
            try {
                // PostgreSQL JDBC encodes the parameter during setArray.
                statement.setArray(index, array);
            } finally {
                array.free();
            }
        }
    }

    String referenceArrayJoin(String field) {
        return gpkg()
                ? " JOIN json_each(" + field + ") element ON element.type = 'text'"
                    + " AND element.value = CAST(CAST(element.value AS INTEGER) AS TEXT)"
                : " JOIN LATERAL unnest(" + field + ") element(id) ON TRUE";
    }

    String referenceArrayElement() {
        return gpkg() ? "CAST(element.value AS INTEGER)" : "element.id";
    }

    Column geometryStorage(String table, Column column, boolean referenceEpsgHeader) throws SQLException {
        int srsId = geometrySrs(table, column);
        boolean acceptsEpsgHeader = gpkg() && referenceEpsgHeader && srsId != column.epsgCode()
                && unambiguousEpsgHeader(srsId, column.epsgCode());
        return column.withSrsId(srsId, acceptsEpsgHeader);
    }

    private boolean unambiguousEpsgHeader(int srsId, int epsgCode) throws SQLException {
        // ili2gpkg 5.5.2 can put the EPSG code in the header even when the catalog uses a local key.
        // The local row must be the only registration for that EPSG, and the header key must be unused.
        String sql = "SELECT srs_id FROM main.gpkg_spatial_ref_sys WHERE srs_id = ?"
                + " OR (organization = 'EPSG' AND organization_coordsys_id = ?)";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setInt(1, epsgCode);
            statement.setInt(2, epsgCode);
            try (var rows = statement.executeQuery()) {
                return rows.next() && rows.getInt(1) == srsId && !rows.next();
            }
        }
    }

    private int geometrySrs(String table, Column column) throws SQLException {
        if (gpkg()) {
            return geoPackageSrs(table, column);
        }
        String sql = """
                SELECT g.srid FROM %s g JOIN %s s ON s.srid = g.srid
                WHERE g.f_table_schema = ? AND g.f_table_name = ? AND g.f_geometry_column = ?
                AND g.type = ? AND g.coord_dimension = ? AND g.srid = ?
                AND s.auth_name = 'EPSG' AND s.auth_srid = ?
                """.formatted(postgisObject("geometry_columns"), postgisObject("spatial_ref_sys"));
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, schema);
            statement.setString(2, table);
            statement.setString(3, column.name());
            statement.setString(4, column.geometryType());
            statement.setInt(5, column.dimensions());
            statement.setInt(6, column.epsgCode());
            statement.setInt(7, column.epsgCode());
            try (var rows = statement.executeQuery()) {
                if (rows.next()) {
                    return rows.getInt(1);
                }
            }
        }
        throw unsupportedGeometry(table, column);
    }

    private int geoPackageSrs(String table, Column column) throws SQLException {
        String sql = """
                SELECT g.srs_id FROM main.gpkg_geometry_columns g
                JOIN main.gpkg_spatial_ref_sys s ON s.srs_id = g.srs_id
                JOIN main.gpkg_contents c ON c.table_name = g.table_name
                WHERE g.table_name = ? AND g.column_name = ? AND c.data_type = 'features'
                AND g.geometry_type_name = ? AND g.z = ? AND g.m = 0
                AND s.organization = 'EPSG' AND s.organization_coordsys_id = ?
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, table);
            statement.setString(2, column.name());
            statement.setString(3, column.geometryType());
            statement.setInt(4, column.dimensions() - 2);
            statement.setInt(5, column.epsgCode());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw unsupportedGeometry(table, column);
                }
                return rows.getInt(1);
            }
        }
    }

    void checkGeometryTable(String table, List<Column> columns) throws SQLException {
        if (!gpkg() || columns.isEmpty()) return;
        // In the ili2gpkg multi-column layout, the contents row describes the first physical geometry column.
        String sql = """
                SELECT c.srs_id = g.srs_id FROM main.gpkg_contents c
                JOIN main.gpkg_geometry_columns g ON g.table_name = c.table_name
                JOIN pragma_table_info(?) p ON p.name = g.column_name
                WHERE c.table_name = ? ORDER BY p.cid LIMIT 1
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, table);
            statement.setString(2, table);
            try (var rows = statement.executeQuery()) {
                if (!rows.next() || !rows.getBoolean(1)) {
                    throw new DbException("GeoPackage contents SRS differs from the first geometry column in " + table);
                }
            }
        }
        if (!importing) return;
        var indexed = GeoPackageRtree.indexedColumns(connection, table, rowIdColumn, columns.stream().map(Column::name).toList());
        if (!indexed.isEmpty() && indexedGeometry.isEmpty()) GeoPackageRtree.register(connection);
        for (var column : columns) {
            if (indexed.contains(column.name())) indexedGeometry.add(new GeometryColumn(table, column.name()));
        }
    }

    private static DbException unsupportedGeometry(String table, Column column) {
        return new DbException("Expected an EPSG:" + column.epsgCode() + " " + column.dimensions() + "D " + column.geometryType()
                + " column at " + table + "." + column.name());
    }

    String geometryProjection(String field, Column column) {
        if (gpkg()) {
            // Bound the bytes sent to JDBC even when a database contains a malformed geometry.
            return "CASE WHEN length(" + field + ") > " + GeometryBinary.maxGeoPackageSize(column.kind(), column.dimensions())
                    + " OR typeof(" + field + ") NOT IN ('null', 'blob') THEN X'' ELSE " + field + " END";
        }
        // Read one byte past the limit so the codec can reject oversized values.
        return "pg_catalog.substr(" + postgisObject("st_asbinary") + "(" + field + "), 1, "
                + (GeometryBinary.maxWkbSize(column.kind(), column.dimensions()) + 1) + ")";
    }

    String geometryParameter() {
        return gpkg() ? "?" : postgisObject("st_geomfromwkb") + "(?, ?)";
    }

    TransferGeometry readGeometry(ResultSet rows, int index, Column column) throws SQLException {
        byte[] bytes = rows.getBytes(index);
        try {
            if (bytes == null) {
                return null;
            }
            var geometry = GeometryBinary.decode(bytes, gpkg(), column.srsId(), column.kind(), column.dimensions(),
                    column.legacyEpsgHeader() ? column.epsgCode() : 0, column.geometryEncoding());
            // The reference exporter omits attributes stored as empty collections.
            boolean empty = switch (geometry) {
                case MultiCoordinate multi -> multi.coordinates().isEmpty();
                case MultiPolyline multi -> multi.lines().isEmpty();
                case MultiSurface multi -> multi.surfaces().isEmpty();
                default -> false;
            };
            return empty ? null : geometry;
        } catch (DbException failure) {
            throw invalidGeometry(column, failure);
        }
    }

    int bindGeometry(PreparedStatement statement, int index, String table, Column column, TransferGeometry value)
            throws SQLException {
        byte[] bytes;
        try {
            if (value != null && column.geometryEncoding() == DbMapping.GeometryEncoding.LINEAR) {
                value = new ArcStroker(column.strokeTolerance(), column.kind()).stroke(value);
            }
            bytes = value == null ? null : indexedGeometry.contains(new GeometryColumn(table, column.name()))
                    ? GeometryBinary.encodeIndexedGeoPackage(value, column.srsId(), column.kind(), column.dimensions(),
                            column.geometryEncoding())
                    : GeometryBinary.encode(value, gpkg(), column.srsId(), column.kind(), column.dimensions(),
                            column.geometryEncoding());
        } catch (DbException failure) {
            throw invalidGeometry(column, failure);
        }
        statement.setBytes(index++, bytes);
        if (!gpkg()) {
            statement.setInt(index++, column.srsId());
        }
        return index;
    }

    private static DbException invalidGeometry(Column column, DbException failure) {
        return new DbException("Invalid geometry at " + column.slot().name().declared() + ": " + failure.getMessage(),
                failure);
    }

    long nextId() throws SQLException {
        if (allocateId == null) {
            allocateId = prepareAllocator();
        }
        try (var rows = allocateId.executeQuery()) {
            if (rows.next()) {
                return rows.getLong(1);
            }
        }
        throw new DbException("GeoPackage T_KEY_OBJECT has an invalid or exhausted T_Id counter");
    }

    private PreparedStatement prepareAllocator() throws SQLException {
        if (!gpkg()) {
            var statement = connection.prepareStatement("SELECT pg_catalog.nextval(CAST(? AS pg_catalog.regclass))");
            statement.setString(1, technicalTable(SEQUENCE));
            return statement;
        }
        String counter = technicalTable(KEY_OBJECT);
        long highestStoredId = highestGeoPackageId();
        try (var statement = connection.createStatement()) {
            // ili2gpkg creates the counter row on the first import into a fresh schema.
            statement.executeUpdate("""
                    INSERT INTO %1$s
                        (T_Key, T_LastUniqueId, T_CreateDate, T_LastChange, T_User)
                    SELECT '%2$s', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'interlis-db'
                    WHERE NOT EXISTS (SELECT 1 FROM %1$s WHERE T_Key = '%2$s')
                        AND NOT EXISTS (SELECT 1 FROM %3$s)
                        AND NOT EXISTS (SELECT 1 FROM %4$s)
                    """.formatted(counter, ID_COLUMN, technicalTable(DATASET), technicalTable(BASKET)));
        }
        try (var statement = connection.prepareStatement("UPDATE " + counter
                + " SET T_LastUniqueId = ? WHERE T_Key = ? AND typeof(T_LastUniqueId) = 'integer'"
                + " AND T_LastUniqueId >= 0 AND T_LastUniqueId < ?")) {
            statement.setLong(1, highestStoredId);
            statement.setString(2, ID_COLUMN);
            statement.setLong(3, highestStoredId);
            statement.executeUpdate();
        }
        return connection.prepareStatement("""
                UPDATE %s SET T_LastUniqueId = T_LastUniqueId + 1,
                    T_LastChange = CURRENT_TIMESTAMP, T_User = 'interlis-db'
                WHERE T_Key = '%s' AND typeof(T_LastUniqueId) = 'integer'
                    AND T_LastUniqueId >= 0 AND T_LastUniqueId < 9223372036854775807
                RETURNING T_LastUniqueId
                """.formatted(counter, ID_COLUMN));
    }

    private long highestGeoPackageId() throws SQLException {
        // SQLite assigns an omitted INTEGER PRIMARY KEY per table. Advance the ili2db counter
        // past rows inserted directly in SQL before reserving IDs in this write transaction.
        var tables = new HashSet<String>();
        String sql = """
                SELECT DISTINCT s.name FROM sqlite_schema s
                JOIN %s c ON lower(c.sqlname) = lower(s.name)
                JOIN pragma_table_info(s.name) p ON p.name = ? COLLATE NOCASE AND p.pk = 1
                WHERE s.type = 'table'
                """.formatted(technicalTable(CLASSNAME));
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, rowIdColumn);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) tables.add(table(rows.getString(1)));
            }
        }
        tables.add(technicalTable(BASKET));
        tables.add(technicalTable(DATASET));
        long highest = 0;
        try (var statement = connection.createStatement()) {
            for (String table : tables) {
                try (var rows = statement.executeQuery("SELECT MAX(" + rowId() + ") FROM " + table)) {
                    if (rows.next()) highest = Math.max(highest, rows.getLong(1));
                }
            }
        }
        return highest;
    }

    void commit() throws SQLException {
        if (gpkg()) {
            try (var statement = connection.createStatement()) {
                statement.execute("COMMIT");
            }
        } else {
            connection.commit();
        }
        active = false;
    }

    @Override
    public void close() throws SQLException {
        try (connection) {
            if (active) {
                if (gpkg()) {
                    try (var statement = connection.createStatement()) {
                        statement.execute("ROLLBACK");
                    }
                } else {
                    connection.rollback();
                }
            }
            if (allocateId != null) {
                allocateId.close();
            }
        }
    }
}
