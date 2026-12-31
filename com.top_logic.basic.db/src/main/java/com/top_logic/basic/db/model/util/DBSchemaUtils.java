/*
 * SPDX-FileCopyrightText: 2010 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.model.util;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.DebugHelper;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.col.MappedIterable;
import com.top_logic.basic.col.Mapping;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBColumnRef;
import com.top_logic.basic.db.model.DBForeignKey;
import com.top_logic.basic.db.model.DBIndex;
import com.top_logic.basic.db.model.DBNamedPart;
import com.top_logic.basic.db.model.DBPrimary;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBSchemaPart;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.SchemaExtraction.ExtractionError;
import com.top_logic.basic.db.sql.SQLFactory;
import com.top_logic.basic.db.sql.SQLStatement;
import com.top_logic.basic.db.sql.SQLTable;
import com.top_logic.basic.io.WrappedIOException;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.DatabaseContent;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLLoader;

/**
 * Utility methods for the {@link DBSchema} model hierarchy.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class DBSchemaUtils {

	/**
	 * Prefix of the name of the temporary table created by
	 * {@link #rebuildTable(Log, PooledConnection, DBTable, DBTable)}.
	 */
	public static final String REBUILD_TABLE_PREFIX = "TL_REBUILD_";

	/**
	 * Minimal size reported by the {@link DatabaseMetaData} for a string column without size limit:
	 * the maximal number of characters, if two bytes are used for each of them.
	 */
	private static final long UNLIMITED_STRING_SIZE = Integer.MAX_VALUE / 2;

	/** Number of decimal digits of the largest {@link DBType#BYTE} value. */
	private static final int BYTE_DIGITS = 3;

	/** Number of decimal digits of the largest {@link DBType#SHORT} value. */
	private static final int SHORT_DIGITS = 5;

	/** Number of decimal digits of the largest {@link DBType#INT} value. */
	private static final int INT_DIGITS = 10;

	/** Number of decimal digits of the largest {@link DBType#LONG} value. */
	private static final int LONG_DIGITS = 19;
	
	/**
	 * {@link Mapping} of {@link DBForeignKey}s to the {@link DBTable} of the target index .
	 */
	public static final Mapping<DBForeignKey, DBTable> FOREIGN_KEY_TABLE = new Mapping<>() {
		@Override
		public DBTable map(DBForeignKey input) {
			return input.getTargetTable();
		}
	};

	/**
	 * {@link Mapping} of {@link DBTable} to all its dependencies (tables that
	 * are referenced in {@link DBForeignKey}s.
	 */
	public static final Mapping<DBTable, Iterable<DBTable>> TABLE_DEPENDENCIES = new Mapping<>() {
		@Override
		public Iterable<DBTable> map(final DBTable input) {
			return new MappedIterable<>(FOREIGN_KEY_TABLE, input.getForeignKeys());
		}
	};

	/**
	 * Sort the given tables topologically according to their dependencies.
	 * 
	 * @param inputTables
	 *        The tables to sort.
	 * @return The tables in topological order. Data can be inserted in that
	 *         order without violating foreign key constraints.
	 * 
	 * @throws IllegalArgumentException
	 *         If there are cyclic foreign key constraints in the given tables.
	 */
	public static List<DBTable> sortTopologically(Collection<DBTable> inputTables) {
		return CollectionUtil.topsort(TABLE_DEPENDENCIES, inputTables, true);
	}

	/**
	 * Test, whether a table with the same name as the given one exists in the given database.
	 * 
	 * @param db
	 *        Connection of the database to test in.
	 * @param table
	 *        The {@link DBTable} testing existence of.
	 * @return Whether the given table exists.
	 * @throws SQLException
	 *         If access to the database fails.
	 */
	public static boolean exists(PooledConnection db, DBTable table) throws SQLException {
		return exists(db, table.getDBName());
	}

	/**
	 * Test, whether a table with the same name as the given one exists in the given database.
	 * 
	 * @param db
	 *        Connection of the database to test in.
	 * @param tableName
	 *        Database table name.
	 * @return Whether the given table exists.
	 * @throws SQLException
	 *         If access to the database fails.
	 */
	public static boolean exists(PooledConnection db, String tableName) throws SQLException {
		return existingTableName(db, db.getSQLDialect(), tableName) != null;
	}

	/**
	 * The name under which the database catalog knows the table with the given name.
	 * 
	 * <p>
	 * The lookup uses the {@link DatabaseMetaData} instead of a statement that fails for a missing
	 * table: in some databases (e.g. <i>PostgreSQL</i>), a failing statement aborts the whole
	 * transaction.
	 * </p>
	 * 
	 * @param connection
	 *        Connection of the database to look in.
	 * @param sqlDialect
	 *        The SQL dialect of the database.
	 * @param tableName
	 *        Database table name as used in statements created by the given dialect.
	 * @return The table name as reported by the catalog, or <code>null</code> if no such table
	 *         exists.
	 * @throws SQLException
	 *         If access to the database fails.
	 */
	public static String existingTableName(Connection connection, DBHelper sqlDialect, String tableName)
			throws SQLException {
		DatabaseMetaData metaData = connection.getMetaData();
		String catalog = connection.getCatalog();
		String schema = sqlDialect.getCurrentSchema(connection);
		String metaDataName = sqlDialect.tablePattern(tableName);

		// Note: The table name argument is a pattern in which '_' matches any character. Instead of
		// escaping, which not all drivers support, the result is filtered for the given name.
		try (ResultSet tables = metaData.getTables(catalog, schema, metaDataName, null)) {
			while (tables.next()) {
				String name = tables.getString("TABLE_NAME");
				if (metaDataName.equalsIgnoreCase(name)) {
					return name;
				}
			}
		}
		return null;
	}

	/**
	 * The names of the columns the given table has in the database.
	 * 
	 * <p>
	 * The lookup uses the {@link DatabaseMetaData}, see
	 * {@link #existingTableName(Connection, DBHelper, String)}.
	 * </p>
	 * 
	 * @param connection
	 *        Connection of the database to look in.
	 * @param sqlDialect
	 *        The SQL dialect of the database.
	 * @param tableName
	 *        Database table name as used in statements created by the given dialect.
	 * @return The column names as reported by the catalog, in a set that ignores the case. Empty, if
	 *         no such table exists.
	 * @throws SQLException
	 *         If access to the database fails.
	 */
	public static Set<String> existingColumns(Connection connection, DBHelper sqlDialect, String tableName)
			throws SQLException {
		Set<String> result = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		String metaDataName = sqlDialect.tablePattern(tableName);
		try (ResultSet columns = connection.getMetaData().getColumns(connection.getCatalog(),
			sqlDialect.getCurrentSchema(connection), metaDataName, "%")) {
			while (columns.next()) {
				// Note: The table name argument is a pattern in which '_' matches any character.
				if (metaDataName.equalsIgnoreCase(columns.getString("TABLE_NAME"))) {
					result.add(columns.getString("COLUMN_NAME"));
				}
			}
		}
		return result;
	}

	/**
	 * Whether the foreign key with the given name exists in the given table.
	 * 
	 * <p>
	 * The lookup uses the {@link DatabaseMetaData}, see
	 * {@link #existingTableName(Connection, DBHelper, String)}.
	 * </p>
	 * 
	 * @param connection
	 *        Connection of the database to look in.
	 * @param sqlDialect
	 *        The SQL dialect of the database.
	 * @param tableName
	 *        Database name of the table defining the foreign key.
	 * @param foreignKeyName
	 *        Database name of the foreign key constraint.
	 * @return Whether the table exists and defines the given foreign key.
	 * @throws SQLException
	 *         If access to the database fails.
	 */
	public static boolean existsForeignKey(Connection connection, DBHelper sqlDialect, String tableName,
			String foreignKeyName) throws SQLException {
		String existingTable = existingTableName(connection, sqlDialect, tableName);
		if (existingTable == null) {
			return false;
		}

		DatabaseMetaData metaData = connection.getMetaData();
		String catalog = connection.getCatalog();
		String schema = sqlDialect.getCurrentSchema(connection);
		try (ResultSet keys = metaData.getImportedKeys(catalog, schema, existingTable)) {
			while (keys.next()) {
				if (foreignKeyName.equalsIgnoreCase(keys.getString("FK_NAME"))) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Drop a table with the given name.
	 * 
	 * @param pool
	 *        The database to drop the table in.
	 * @param tableName
	 *        The name of the table to be dropped.
	 * @return Whether the table was dropped successfully, <code>false</code>, e.g. if the table to
	 *         drop did not exist.
	 */
	public static boolean dropTable(ConnectionPool pool, String tableName) {
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			boolean success = tryDropTable(connection, tableName);

			// Note: MSSQL supports transactional schema modifications.
			connection.commit();
			return success;
		} catch (SQLException ex) {
			logFailure(ex, "Cannot drop table '" + tableName + "'.");
			return false;
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Drop a table with the given name.
	 * 
	 * <p>
	 * The change is not committed, the caller owning the connection commits it.
	 * </p>
	 * 
	 * @param connection
	 *        Connection to the database to drop the table in.
	 * @param tableName
	 *        The name of the table to be dropped.
	 * @return Whether the table was dropped successfully, <code>false</code>, e.g. if the table to
	 *         drop did not exist.
	 */
	public static boolean tryDropTable(PooledConnection connection, String tableName) {
		try (Statement statement = connection.createStatement()) {
			return tryDropTable(connection.getSQLDialect(), statement, tableName);
		} catch (SQLException ex) {
			logFailure(ex, "Cannot drop table '" + tableName + "'.");
			return false;
		}
	}

	/**
	 * Drop a table with the given name.
	 * 
	 * <p>
	 * The change is not committed, the caller owning the connection commits it.
	 * </p>
	 * 
	 * @param connection
	 *        Connection to the database to drop the table in.
	 * @param tableName
	 *        The name of the table to be dropped.
	 */
	public static void dropTable(PooledConnection connection, String tableName) throws SQLException {
		DBHelper sqlDialect = connection.getSQLDialect();
		try (Statement statement = connection.createStatement()) {
			statement.execute(dropTableStatement(sqlDialect, tableName));
		}
	}

	/**
	 * Drop all tables of the given schema from the given database.
	 * 
	 * @param pool
	 *        The database to drop the tables in.
	 * @param schema
	 *        The schema whose tables should be dropped.
	 * @return Whether all tables have been dropped successfully, <code>false</code>, e.g. if some
	 *         tables to drop did not exist.
	 * 
	 * @see #dropTables(PooledConnection, DBSchema)
	 */
	public static boolean dropTables(ConnectionPool pool, DBSchema schema) {
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			boolean success = dropTables(connection, schema);

			// Note: MSSQL supports transactional schema modifications.
			connection.commit();
			return success;
		} catch (SQLException ex) {
			logFailure(ex, "Cannot drop tables.");
			return false;
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Drop all tables of the given schema from the given database and recreates them. This can be
	 * used instead of clearing the tables, if the tables may currently have a different layout.
	 * 
	 * @param pool
	 *        The database to drop the table in.
	 * @param schema
	 *        The schema whose tables should be dropped.
	 * 
	 * @see #recreateTables(PooledConnection, DBSchema)
	 */
	public static void recreateTables(ConnectionPool pool, DBSchema schema) throws SQLException {
		dropTables(pool, schema);
		createTables(pool, schema);
	}

	/**
	 * Drop all tables of the given schema from the given connection and recreates them. This can be
	 * used instead of clearing the tables, if the tables may currently have a different layout.
	 * 
	 * <p>
	 * The change is not committed, the caller owning the connection commits it.
	 * </p>
	 * 
	 * @param connection
	 *        The connection to the database to drop the table in.
	 * @param schema
	 *        The schema whose tables should be dropped.
	 * 
	 * @see #recreateTables(ConnectionPool, DBSchema)
	 */
	public static void recreateTables(PooledConnection connection, DBSchema schema) throws SQLException {
		dropTables(connection, schema);
		create(connection, schema);
	}

	/**
	 * Drop all tables of the given schema from the given database.
	 * 
	 * <p>
	 * The change is not committed, the caller owning the connection commits it.
	 * </p>
	 * 
	 * @param connection
	 *        {@link PooledConnection} to the database to drop the table in.
	 * @param schema
	 *        The schema whose tables should be dropped.
	 * @return Whether all tables have been dropped successfully, <code>false</code>, e.g. if some
	 *         tables to drop did not exist.
	 * 
	 * @see #dropTables(ConnectionPool, DBSchema)
	 */
	public static boolean dropTables(PooledConnection connection, DBSchema schema) throws SQLException {
		boolean success = true;
		DBHelper sqlDialect = connection.getSQLDialect();
		try (Statement statement = connection.createStatement()) {
			List<DBTable> tables = new ArrayList<>(schema.getTables());

			// Drop in reverse order to increase the chance to drop tables with foreign keys
			// referencing each other.
			Collections.reverse(tables);

			// First delete foreign keys to prevent failures due to deletion order (where a
			// referenced table is deleted before the referencing table).
			for (DBTable table : tables) {
				for (DBForeignKey foreignKey : table.getForeignKeys()) {
					if (!tryDropForeignKey(sqlDialect, statement, foreignKey)) {
						success = false;
					}
				}
			}
			for (DBTable table : tables) {
				if (!tryDropTable(sqlDialect, statement, table.getDBName())) {
					success = false;
				}
			}
		}
		return success;
	}

	/**
	 * Deletes all rows from all tables of the given schema in the given database.
	 * 
	 * @param pool
	 *        The database to clear the tables in.
	 * @param schema
	 *        The schema whose tables should be cleared.
	 * @return Whether all existing tables have been cleared successfully.
	 * 
	 * @see #clearTables(PooledConnection, DBSchema)
	 */
	public static boolean clearTables(ConnectionPool pool, DBSchema schema) {
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			boolean success = clearTables(connection, schema);
			connection.commit();
			return success;
		} catch (SQLException ex) {
			logFailure(ex, "Cannot clear tables.");
			return false;
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Deletes all rows from all tables of the given schema.
	 * 
	 * <p>
	 * The tables are cleared with <code>DELETE</code> statements in reverse foreign key order
	 * (see {@link #sortTopologically(Collection)}), so that rows of a referencing table are deleted
	 * before the rows they reference. A table of the schema that does not exist in the database is
	 * skipped.
	 * </p>
	 * 
	 * <p>
	 * The change is not committed, the caller owning the connection commits it.
	 * </p>
	 * 
	 * @param connection
	 *        {@link PooledConnection} to the database to clear the tables in.
	 * @param schema
	 *        The schema whose tables should be cleared.
	 * @return Whether all existing tables have been cleared successfully.
	 * 
	 * @see #clearTables(ConnectionPool, DBSchema)
	 */
	public static boolean clearTables(PooledConnection connection, DBSchema schema) throws SQLException {
		boolean success = true;
		DBHelper sqlDialect = connection.getSQLDialect();
		try (Statement statement = connection.createStatement()) {
			List<DBTable> tables = sortTopologically(schema.getTables());
			Collections.reverse(tables);

			for (DBTable table : tables) {
				String tableName = table.getDBName();

				// Note: A failing statement must be avoided, since it aborts the whole transaction in
				// some databases.
				if (existingTableName(connection, sqlDialect, tableName) == null) {
					continue;
				}
				if (!tryExecute(sqlDialect, statement, "DELETE FROM " + sqlDialect.tableRef(tableName),
					"Cannot clear table '" + tableName + "'.")) {
					success = false;
				}
			}
		}
		return success;
	}

	private static boolean tryDropForeignKey(DBHelper sqlDialect, Statement statement, DBForeignKey foreignKey)
			throws SQLException {
		String foreignKeyName = CreateStatementBuilder.qName(sqlDialect, foreignKey);
		String tableName = foreignKey.getTable().getDBName();
		Connection connection = statement.getConnection();

		// Note: A failing statement must be avoided, since it aborts the whole transaction in some
		// databases.
		if (!existsForeignKey(connection, sqlDialect, tableName, foreignKeyName)) {
			// Table may not yet exist.
			Logger.info("Foreign key '" + foreignKeyName + "' on table '" + tableName
				+ "' does not exist, nothing to drop.", DBSchemaUtils.class);
			return false;
		}

		return tryExecute(sqlDialect, statement, sqlDialect.dropForeignKey(tableName, foreignKeyName),
			"Cannot drop foreign key '" + foreignKeyName + "' on table '" + tableName + "'.");
	}

	private static boolean tryDropTable(DBHelper sqlDialect, Statement statement, String tableName)
			throws SQLException {
		Connection connection = statement.getConnection();

		// Note: A failing statement must be avoided, since it aborts the whole transaction in some
		// databases.
		if (existingTableName(connection, sqlDialect, tableName) == null) {
			// Table may not yet exist.
			Logger.info("Table '" + tableName + "' does not exist, nothing to drop.", DBSchemaUtils.class);
			return false;
		}

		return tryExecute(sqlDialect, statement, dropTableStatement(sqlDialect, tableName),
			"Cannot drop table '" + tableName + "'.");
	}

	private static String dropTableStatement(DBHelper sqlDialect, String tableName) {
		return "DROP TABLE " + sqlDialect.tableRef(tableName);
	}

	/**
	 * Executes the given SQL statement protected by a savepoint, so that a failure does not abort
	 * the transaction of the caller.
	 * 
	 * @return Whether the statement was executed successfully.
	 */
	private static boolean tryExecute(DBHelper sqlDialect, Statement statement, String sql, String failureMessage)
			throws SQLException {
		Connection connection = statement.getConnection();
		Savepoint savePoint = sqlDialect.setSavepoint(connection);
		try {
			statement.execute(sql);
		} catch (SQLException ex) {
			sqlDialect.rollback(connection, savePoint);
			logFailure(ex, failureMessage);
			return false;
		} finally {
			sqlDialect.releaseSavepoint(connection, savePoint);
		}
		return true;
	}

	private static void logFailure(SQLException ex, String message) {
		if (Logger.isDebugEnabled(DBSchemaUtils.class)) {
			// Full stack trace.
			Logger.info(message, ex, DBSchemaUtils.class);
		} else {
			// Only single line info.
			Logger.info(DebugHelper.fullMessage(message, ex), DBSchemaUtils.class);
		}
	}

	/**
	 * Compares the tables of a database with their definitions.
	 * 
	 * <p>
	 * One error is reported for each table that is missing or that has differences, see
	 * {@link #checkCompatible(Protocol, DBHelper, DBTable, DBTable, boolean)}. A table that exists
	 * only in the database is not reported.
	 * </p>
	 * 
	 * @param log
	 *        {@link Protocol} to which differences are reported.
	 * @param connection
	 *        Connection to the database with the tables to check.
	 * @param referenceSchema
	 *        The definitions of the expected tables.
	 * @param strict
	 *        Whether to report a column type that the database may have chosen in place of the
	 *        defined one, see {@link #checkCompatible(Protocol, DBHelper, DBTable, DBTable, boolean)}.
	 * @throws SQLException
	 *         If access to the database fails.
	 */
	public static void checkCompatible(Protocol log, PooledConnection connection, DBSchema referenceSchema,
			boolean strict) throws SQLException {
		DBSchema existingSchema = DBSchemaFactory.createDBSchema();
		for (DBTable referenceTable : referenceSchema.getTables()) {
			DBTable existingTable;
			try {
				existingTable = extractTable(connection, existingSchema, referenceTable.getDBName());
			} catch (ExtractionError | IllegalArgumentException ex) {
				// E.g. an index over an expression, or a column of a type not used by the application.
				log.error("Table '" + referenceTable.getDBName() + "' cannot be analyzed: " + ex.getMessage());
				continue;
			}
			checkTable(log, connection.getSQLDialect(), referenceTable, existingTable, strict);
		}
	}

	/**
	 * Creates the primary keys that the tables of a database do not have, although they are defined.
	 * 
	 * <p>
	 * A primary key with other columns is not changed. A table whose rows would violate the key is
	 * not changed either, but reported as warning.
	 * </p>
	 * 
	 * @param log
	 *        The {@link Log} to report the changes to.
	 * @param connection
	 *        Connection to the database with the tables to adapt.
	 * @param referenceSchema
	 *        The definitions of the tables.
	 * @return Whether a table was changed.
	 * @throws SQLException
	 *         If access to the database fails.
	 */
	public static boolean restorePrimaryKeys(Log log, PooledConnection connection, DBSchema referenceSchema)
			throws SQLException {
		boolean changed = false;
		DBSchema existingSchema = DBSchemaFactory.createDBSchema();
		DBSchema schemaWithoutKeys = TypedConfiguration.copy(referenceSchema);
		for (DBTable referenceTable : referenceSchema.getTables()) {
			DBTable existingTable;
			try {
				existingTable = extractTable(connection, existingSchema, referenceTable.getDBName());
			} catch (ExtractionError | IllegalArgumentException ex) {
				// Reported by the comparison of the table with its definition.
				continue;
			}
			List<String> key = keyColumns(referenceTable);
			if (existingTable == null || key.isEmpty() || !keyColumns(existingTable).isEmpty() || key.stream()
				.anyMatch(column -> findByDBName(existingTable.getColumns(), column) == null)) {
				continue;
			}
			long duplicates = countDuplicates(connection, referenceTable.getDBName(), key);
			if (duplicates > 0) {
				log.info("The table '" + referenceTable.getDBName() + "' has no primary key. It cannot be created, since "
					+ duplicates + " values of the columns " + key + " are not unique.", Log.WARN);
				continue;
			}
			DBTable withoutKey = schemaWithoutKeys.getTable(referenceTable.getName());
			withoutKey.setPrimaryKey(null);
			changed |= alignKeys(log, connection, withoutKey, referenceTable);
		}
		return changed;
	}

	private static long countDuplicates(PooledConnection connection, String tableName, List<String> columns)
			throws SQLException {
		DBHelper sqlDialect = connection.getSQLDialect();
		String columnList = columns.stream().map(sqlDialect::columnRef).collect(Collectors.joining(", "));
		String sql = "SELECT COUNT(*) FROM (SELECT " + columnList + " FROM " + sqlDialect.tableRef(tableName)
			+ " GROUP BY " + columnList + " HAVING COUNT(*) > 1) d";
		try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
			result.next();
			return result.getLong(1);
		}
	}

	/**
	 * Compares the tables of one {@link DBSchema} with their definitions in a reference
	 * {@link DBSchema}.
	 * 
	 * <p>
	 * One error is reported for each table that is missing or that has differences, see
	 * {@link #checkCompatible(Protocol, DBHelper, DBTable, DBTable, boolean)}. A table that exists
	 * only in the existing schema is not reported.
	 * </p>
	 * 
	 * @param log
	 *        {@link Protocol} to which differences are reported.
	 * @param sqlDialect
	 *        The SQL dialect of the database the existing schema was extracted from.
	 * @param referenceSchema
	 *        The definitions of the expected tables.
	 * @param existingSchema
	 *        The tables extracted from a database, see {@link SchemaExtraction}.
	 * @param strict
	 *        Whether to report a column type that the database may have chosen in place of the
	 *        defined one, see {@link #checkCompatible(Protocol, DBHelper, DBTable, DBTable, boolean)}.
	 */
	public static void checkCompatible(Protocol log, DBHelper sqlDialect, DBSchema referenceSchema,
			DBSchema existingSchema, boolean strict) {
		for (DBTable referenceTable : referenceSchema.getTables()) {
			checkTable(log, sqlDialect, referenceTable,
				findByDBName(existingSchema.getTables(), referenceTable.getDBName()), strict);
		}
	}

	private static void checkTable(Protocol log, DBHelper sqlDialect, DBTable referenceTable, DBTable existingTable,
			boolean strict) {
		String tableName = referenceTable.getDBName();
		if (existingTable == null) {
			log.error("Table '" + tableName + "' is missing.");
			return;
		}
		BufferingProtocol differences = new BufferingProtocol();
		checkCompatible(differences, sqlDialect, referenceTable, existingTable, strict);
		if (differences.hasErrors()) {
			log.error("Table '" + tableName + "' differs from its definition: "
				+ String.join(" ", differences.getErrors()));
		}
	}

	/**
	 * Checks, whether an existing table can be used in place of its definition.
	 * 
	 * <p>
	 * One error is reported for each difference:
	 * </p>
	 * 
	 * <ul>
	 * <li>a missing column,</li>
	 * <li>a column that cannot store all values of its definition,</li>
	 * <li>an additional column that is mandatory,</li>
	 * <li>a primary key with other columns or another column order,</li>
	 * <li>an index without an existing index with the same columns in the same order and the same
	 * uniqueness.</li>
	 * </ul>
	 * 
	 * <p>
	 * Names are compared ignoring their case. The name of an index is not compared, since it has no
	 * influence on its function. Additional nullable columns and additional indexes are not
	 * reported.
	 * </p>
	 * 
	 * @param log
	 *        {@link Protocol} to which differences are reported. The messages do not name the table.
	 * @param sqlDialect
	 *        The SQL dialect of the database the existing table was extracted from.
	 * @param referenceTable
	 *        The definition of the table.
	 * @param existingTable
	 *        The table extracted from a database, see {@link SchemaExtraction}.
	 * @param strict
	 *        Whether to report a column type that the database may have chosen in place of the
	 *        defined one because it has no such type, e.g. a larger number type.
	 */
	public static void checkCompatible(Protocol log, DBHelper sqlDialect, DBTable referenceTable,
			DBTable existingTable, boolean strict) {
		List<String> referenceKey = keyColumns(referenceTable);
		List<String> existingKey = keyColumns(existingTable);

		for (DBColumn referenceColumn : referenceTable.getColumns()) {
			DBColumn existingColumn = findByDBName(existingTable.getColumns(), referenceColumn.getDBName());
			if (existingColumn == null) {
				log.error("Column '" + referenceColumn.getDBName() + "' is missing.");
				continue;
			}
			checkCompatible(log, sqlDialect, referenceColumn, existingColumn, strict);

			// Note: The columns of a primary key are implicitly mandatory.
			if (existingColumn.isMandatory() && !referenceColumn.isMandatory()
				&& !containsIgnoreCase(referenceKey, referenceColumn.getDBName())) {
				log.error("Column '" + referenceColumn.getDBName() + "' is mandatory, but defined as optional.");
			}
		}

		for (DBColumn existingColumn : existingTable.getColumns()) {
			if (existingColumn.isMandatory()
				&& findByDBName(referenceTable.getColumns(), existingColumn.getDBName()) == null) {
				log.error("Additional column '" + existingColumn.getDBName() + "' is mandatory.");
			}
		}

		if (!sameNamesIgnoreCase(referenceKey, existingKey)) {
			log.error("Primary key has the columns " + existingKey + " instead of " + referenceKey + ".");
		}

		for (DBIndex referenceIndex : referenceTable.getIndices()) {
			if (!hasIndex(existingTable, existingKey, referenceIndex)) {
				log.error((referenceIndex.isUnique() ? "Unique index '" : "Index '")
					+ CreateStatementBuilder.qName(sqlDialect, referenceIndex) + "' with the columns "
					+ columnDBNames(referenceIndex) + " is missing.");
			}
		}
	}

	private static boolean hasIndex(DBTable existingTable, List<String> existingKey, DBIndex referenceIndex) {
		List<String> columns = columnDBNames(referenceIndex);
		for (DBIndex candidate : existingTable.getIndices()) {
			if (candidate.isUnique() == referenceIndex.isUnique()
				&& sameNamesIgnoreCase(columnDBNames(candidate), columns)) {
				return true;
			}
		}
		// The index of the primary key is not part of the extracted indexes.
		return sameNamesIgnoreCase(existingKey, columns);
	}

	private static List<String> keyColumns(DBTable table) {
		DBPrimary primaryKey = table.getPrimaryKey();
		return primaryKey == null ? Collections.emptyList() : columnDBNames(primaryKey);
	}

	private static <T extends DBNamedPart> T findByDBName(Collection<T> parts, String dbName) {
		for (T part : parts) {
			if (part.getDBName().equalsIgnoreCase(dbName)) {
				return part;
			}
		}
		return null;
	}

	private static boolean containsIgnoreCase(List<String> names, String name) {
		return names.stream().anyMatch(name::equalsIgnoreCase);
	}

	/**
	 * Checks, whether an existing column can store all values of its definition.
	 * 
	 * <p>
	 * The type, the binary modifier, the size of a string and the size and precision of a decimal
	 * number are compared.
	 * </p>
	 * 
	 * @param log
	 *        {@link Protocol} to which differences are reported. The messages do not name the table.
	 * @param sqlDialect
	 *        The SQL dialect of the database the existing column was extracted from.
	 * @param referenceColumn
	 *        The definition of the column.
	 * @param existingColumn
	 *        The column extracted from a database, see {@link SchemaExtraction}.
	 * @param strict
	 *        See {@link #checkCompatible(Protocol, DBHelper, DBTable, DBTable, boolean)}.
	 */
	public static void checkCompatible(Protocol log, DBHelper sqlDialect, DBColumn referenceColumn,
			DBColumn existingColumn, boolean strict) {
		String columnName = referenceColumn.getDBName();
		DBType type = referenceColumn.getType();
		DBType existingType = existingColumn.getType();
		if (!canStore(sqlDialect, referenceColumn, existingColumn, strict)) {
			log.error("Column '" + columnName + "' has the type " + existingType + " instead of " + type + ".");
			return;
		}

		// Note: The database representation of an identifier is not configurable.
		if (type != DBType.ID && type.binaryParam && existingColumn.isBinary() && !referenceColumn.isBinary()) {
			log.error("Column '" + columnName + "' is binary, but defined as non-binary.");
		}

		if (type == DBType.STRING && existingType == DBType.STRING) {
			long existingSize = sqlDialect.analyzeStringSize(existingColumn.getSize(), referenceColumn.isBinary());
			checkNotSmaller(log, columnName, "size", referenceColumn.getSize(), existingSize);
		}
		if (type == DBType.DECIMAL && existingType == DBType.DECIMAL) {
			checkNotSmaller(log, columnName, "size", referenceColumn.getSize(), existingColumn.getSize());
			checkNotSmaller(log, columnName, "precision", referenceColumn.getPrecision(),
				existingColumn.getPrecision());
		}
	}

	private static void checkNotSmaller(Protocol log, String columnName, String property, long expected,
			long existing) {
		if (existing < expected) {
			log.error("Column '" + columnName + "' has the " + property + " " + existing + " instead of " + expected
				+ ".");
		}
	}

	/**
	 * Whether the type of the given existing column can store the values of the given reference
	 * column.
	 * 
	 * <p>
	 * A database without a type of its own for a {@link DBType} creates a column of another type and
	 * reports that type, e.g. a number for a {@link DBType#BOOLEAN}, or a double for a
	 * {@link DBType#FLOAT}.
	 * </p>
	 */
	private static boolean canStore(DBHelper sqlDialect, DBColumn referenceColumn, DBColumn existingColumn,
			boolean strict) {
		DBType type = referenceColumn.getType();
		DBType existingType = existingColumn.getType();
		if (type == existingType) {
			return true;
		}
		switch (type) {
			case ID:
				return IdentifierUtil.SHORT_IDS
					? existingType == DBType.LONG || !strict && isInteger(existingColumn, LONG_DIGITS)
					: existingType == DBType.STRING;
			case BOOLEAN:
				return existingType == DBType.BYTE || !strict && (existingType == DBType.SHORT
					|| existingType == DBType.INT || existingType == DBType.LONG || existingType == DBType.DECIMAL
					|| existingType == DBType.CHAR);
			case BYTE:
				return !strict && (existingType == DBType.SHORT || existingType == DBType.INT
					|| existingType == DBType.LONG || isInteger(existingColumn, BYTE_DIGITS));
			case SHORT:
				return !strict && (existingType == DBType.INT || existingType == DBType.LONG
					|| isInteger(existingColumn, SHORT_DIGITS));
			case INT:
				return !strict && (existingType == DBType.LONG || isInteger(existingColumn, INT_DIGITS));
			case LONG:
				return !strict && isInteger(existingColumn, LONG_DIGITS);
			case FLOAT:
				return !strict && existingType == DBType.DOUBLE;
			case DECIMAL:
				return existingType == reportedDecimalType(sqlDialect, referenceColumn)
					|| !strict && (existingType == DBType.DOUBLE
						|| referenceColumn.getPrecision() <= 0
							&& canStoreDigits(existingType, referenceColumn.getSize()));
			case DATE:
			case TIME:
				return existingType == DBType.DATETIME;
			case STRING:
				return existingType == DBType.CLOB;
			case CLOB:
				// E.g. PostgreSQL reports its type for unlimited text as string.
				return existingType == DBType.STRING && existingColumn.getSize() >= UNLIMITED_STRING_SIZE;
			default:
				return false;
		}
	}

	/** Whether the given column is a decimal number without fraction that has the given number of digits. */
	private static boolean isInteger(DBColumn column, int digits) {
		return column.getType() == DBType.DECIMAL && column.getPrecision() == 0 && column.getSize() >= digits;
	}

	/**
	 * The type that the database reports for a column created for the given {@link DBType#DECIMAL}
	 * column.
	 * 
	 * <p>
	 * E.g. Oracle has a single number type, a decimal number without fraction is reported as
	 * {@link DBType#INT}.
	 * </p>
	 */
	private static DBType reportedDecimalType(DBHelper sqlDialect, DBColumn column) {
		return sqlDialect.analyzeSqlType(Types.DECIMAL, "DECIMAL", (int) column.getSize(), column.getPrecision());
	}

	/** Whether the given integer type can store all numbers with the given number of digits. */
	private static boolean canStoreDigits(DBType type, long digits) {
		switch (type) {
			case BYTE:
				return digits < BYTE_DIGITS;
			case SHORT:
				return digits < SHORT_DIGITS;
			case INT:
				return digits < INT_DIGITS;
			case LONG:
				return true;
			default:
				return false;
		}
	}

	/**
	 * Extract the schema of the given database.
	 * 
	 * @param pool
	 *        The database to extract the schema from.
	 * @return The extracted {@link DBSchema}.
	 * @throws SQLException
	 *         If extraction fails.
	 */
	public static DBSchema extractSchema(ConnectionPool pool) throws SQLException {
		DBSchema analyzedSchema = DBSchemaFactory.createDBSchema();
		
		PooledConnection connection = pool.borrowReadConnection();
		try {
			DatabaseMetaData metaData = connection.getMetaData();
			SchemaExtraction extraction = new SchemaExtraction(metaData, pool.getSQLDialect());
			extraction.addTables(analyzedSchema);
		} finally {
			pool.releaseReadConnection(connection);
		}
		
		return analyzedSchema;
	}

	/**
	 * Extract the schema of the given table from the given database.
	 * 
	 * @param pool
	 *        The database to extract the schema from.
	 * @param tableName
	 *        The name of the table to extract its schema.
	 * @return The extracted {@link DBSchema} that contains only the extracted
	 *         table.
	 * @throws SQLException
	 *         If extraction fails.
	 */
	public static DBSchema extractTable(ConnectionPool pool, String tableName) throws SQLException {
		DBSchema analyzedSchema = DBSchemaFactory.createDBSchema();
		extractTable(pool, analyzedSchema, tableName);
		return analyzedSchema;
	}

	/**
	 * Extract the schema of the given table from the given database.
	 * 
	 * @param pool
	 *        The database to extract the schema from.
	 * @param analyzedSchema
	 *        The {@link DBSchema} to add the extracted table to.
	 * @param tableName
	 *        The name of the table to extract its schema.
	 * @return The extracted table, nor <code>null</code> if no such table exists.
	 * @throws SQLException
	 *         If extraction fails.
	 */
	public static DBTable extractTable(ConnectionPool pool, DBSchema analyzedSchema, String tableName) throws SQLException {
		PooledConnection connection = pool.borrowReadConnection();
		try {
			return extractTable(connection, analyzedSchema, tableName);
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Extract the schema of the given table through the given connection.
	 * 
	 * <p>
	 * The table is read in the transaction of the given connection. Code that has modified the
	 * schema on a connection without committing must read the schema through that connection: a
	 * second connection may wait for the locks of the open transaction without end.
	 * </p>
	 * 
	 * @param connection
	 *        The connection to read the schema with.
	 * @param analyzedSchema
	 *        The {@link DBSchema} to add the extracted table to.
	 * @param tableName
	 *        The name of the table to extract its schema.
	 * @return The extracted table, or <code>null</code> if no such table exists.
	 * @throws SQLException
	 *         If extraction fails.
	 */
	public static DBTable extractTable(PooledConnection connection, DBSchema analyzedSchema, String tableName)
			throws SQLException {
		if (!exists(connection, tableName)) {
			return null;
		}
		SchemaExtraction extraction = new SchemaExtraction(connection.getMetaData(), connection.getSQLDialect());
		return extraction.addTable(analyzedSchema, tableName);
	}

	/**
	 * Creates all table of the given schema in the given database.
	 * 
	 * @param pool
	 *        The database to create tables in.
	 * @param schema
	 *        The schema whose tables should be created.
	 * @throws SQLException
	 *         If table creation fails.
	 */
	public static void createTables(ConnectionPool pool, DBSchema schema) throws SQLException {
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			create(connection, schema);

			// Note: MSSQL supports transactional schema modifications.
			connection.commit();
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Creates the given {@link DBSchemaPart} in the given database.
	 * 
	 * <p>
	 * The change is not committed, the caller owning the connection commits it.
	 * </p>
	 * 
	 * @param connection
	 *        {@link PooledConnection} to the database to create tables in.
	 * @param part
	 *        The schema part to create.
	 * @throws SQLException
	 *         If table creation fails.
	 */
	public static void create(PooledConnection connection, DBSchemaPart part) throws SQLException {
		DBHelper sqlDialect = connection.getSQLDialect();
		String sql = part.toSQL(sqlDialect);
		try {
			new SQLLoader(connection).executeSQL(sql);
		} catch (IOException ex) {
			throw new UnreachableAssertion("Reading from string must not fail.", ex);
		}
	}

	/**
	 * Translates the given declaration into a DDL SQL statement.
	 * 
	 * @param sqlDialect
	 *        The SQL dialect to use.
	 * @param part
	 *        The schema, table, or index definition.
	 * @return A DDL statement in the given SQL dialect.
	 */
	public static String toSQL(DBHelper sqlDialect, DBSchemaPart part) {
		StringBuilder sqlBuffer = new StringBuilder();
		toSQL(sqlBuffer, sqlDialect, part);
		return sqlBuffer.toString();
	}

	/**
	 * Creates create statements for all parts of the given {@link DBSchema}.
	 * 
	 * @param out
	 *        The buffer to which statements are written.
	 * @param sqlDialect
	 *        The SQL dialect in which create statements are produced.
	 * @param schema
	 *        The {@link DBSchema} for which create statements are produced.
	 * 
	 * @throws WrappedIOException
	 *         If writing to the given {@link Appendable} fails.
	 */
	public static void toSQL(Appendable out, DBHelper sqlDialect, DBSchemaPart schema) throws WrappedIOException {
		new CreateStatementBuilder(sqlDialect, out).createSQL(schema);
	}

	/**
	 * Creates the given {@link DBSchema} in the given database.
	 * 
	 * <p>
	 * The change is not committed, the caller owning the connection commits it.
	 * </p>
	 * 
	 * @param connection
	 *        {@link PooledConnection} to the database to create tables in.
	 * @param schema
	 *        The schema to create parts from.
	 * @param checkExistence
	 *        if <code>true</code> and a table already exists, the table is skipped.
	 * @throws SQLException
	 *         If table creation fails.
	 */
	public static void createTables(PooledConnection connection, DBSchema schema, boolean checkExistence)
			throws SQLException {
		for (DBTable table : schema.getTables()) {
			if (checkExistence && exists(connection, table)) {
				// table already exists
				continue;
			}

			create(connection, table);
		}
	}
	
	/**
	 * Adapts the primary key and the indexes of an existing table to a target definition.
	 *
	 * <p>
	 * Shortcut for {@link #alignTable(Log, PooledConnection, DBTable, DBTable, Collection, Map)}
	 * without column changes.
	 * </p>
	 *
	 * @param log
	 *        The {@link Log} to report the changes to.
	 * @param connection
	 *        The connection to the database containing the table.
	 * @param current
	 *        The definition the existing table was created from, part of a {@link DBSchema}.
	 * @param target
	 *        The target definition of the table with the same name, part of a {@link DBSchema}.
	 * @return Whether the table was changed.
	 * @throws SQLException
	 *         If the database access fails.
	 */
	public static boolean alignKeys(Log log, PooledConnection connection, DBTable current, DBTable target)
			throws SQLException {
		return alignTable(log, connection, current, target, Collections.emptyList(), Collections.emptyMap());
	}

	/**
	 * Adapts the primary key and the complete set of indexes of an existing table to a target
	 * definition.
	 *
	 * <p>
	 * In addition to {@link #alignKeys(Log, PooledConnection, DBTable, DBTable)}, which converts the
	 * primary key and the indexes of the same name, the indexes that exist only in the current
	 * definition are dropped, and the indexes that exist only in the target definition are created.
	 * An index to create is skipped, if the database already holds it (by its name, or by its
	 * columns and uniqueness under another name).
	 * </p>
	 *
	 * <p>
	 * A unique index of the target definition can only be created, if the rows of the table do not
	 * violate it; otherwise the database access fails.
	 * </p>
	 *
	 * @param log
	 *        The {@link Log} to report the changes to.
	 * @param connection
	 *        The connection to the database containing the table.
	 * @param current
	 *        The definition the existing table was created from, part of a {@link DBSchema}.
	 * @param target
	 *        The target definition of the table with the same name, part of a {@link DBSchema}.
	 * @return Whether the table was changed.
	 * @throws SQLException
	 *         If the database access fails.
	 */
	public static boolean alignIndexes(Log log, PooledConnection connection, DBTable current, DBTable target)
			throws SQLException {
		boolean changed = alignKeys(log, connection, current, target);

		List<DBIndex> removedIndexes = new ArrayList<>();
		for (DBIndex currentIndex : current.getIndices()) {
			if (target.getIndex(currentIndex.getName()) == null) {
				removedIndexes.add(currentIndex);
			}
		}
		List<DBIndex> addedIndexes = new ArrayList<>();
		for (DBIndex targetIndex : target.getIndices()) {
			if (current.getIndex(targetIndex.getName()) == null) {
				addedIndexes.add(targetIndex);
			}
		}
		if (removedIndexes.isEmpty() && addedIndexes.isEmpty()) {
			return changed;
		}

		DBHelper sqlDialect = connection.getSQLDialect();
		String tableName = target.getDBName();
		DBTable existing = extractTable(connection, tableName);
		for (DBIndex currentIndex : removedIndexes) {
			if (dropExistingIndex(log, connection, existing, currentIndex)) {
				log.info("Dropped index '" + currentIndex.getName() + "' of table '" + tableName + "'.");
				changed = true;
			}
		}
		if (!removedIndexes.isEmpty()) {
			existing = extractTable(connection, tableName);
		}
		for (DBIndex targetIndex : addedIndexes) {
			if (existingIndex(sqlDialect, existing, targetIndex) != null) {
				continue;
			}
			executeSQL(connection, toSQL(sqlDialect, targetIndex));
			log.info("Created index '" + targetIndex.getName() + "' of table '" + tableName + "' with columns "
				+ columnNames(targetIndex) + ".");
			changed = true;
		}
		return changed;
	}

	/**
	 * Adapts the primary key, the indexes and the given columns of an existing table to a target
	 * definition.
	 *
	 * <p>
	 * The primary key is replaced, if its columns differ from the primary key of the target
	 * definition. An index of the current definition is dropped and created in its target form, if
	 * the target definition has an index with the same name but other columns, column order,
	 * uniqueness or compression. An index of the current definition that only exists there is kept,
	 * unless it contains a dropped column. Indexes that exist only in the target definition are not
	 * created. An index to drop is looked up in the database by its name and, if not found, by its
	 * columns in the same order and its uniqueness, so that an index the database holds under
	 * another name is dropped as well. An index missing in the database is not dropped, but reported
	 * as warning.
	 * </p>
	 *
	 * <p>
	 * The given columns are dropped, after the primary key and the indexes containing them have been
	 * dropped. The given columns of the target definition are added and filled for the existing
	 * rows, before the primary key and the indexes are created. A mandatory column is added as
	 * nullable column and declared mandatory after it has been filled. Other differences in the
	 * columns of the definitions are not considered.
	 * </p>
	 *
	 * <p>
	 * If the database cannot change the primary key of the table in place (see
	 * {@link DBHelper#canChangePrimaryKey(boolean)}), the table is rebuilt, see
	 * {@link #rebuildTable(Log, PooledConnection, DBTable, DBTable, Map)}.
	 * </p>
	 *
	 * @param log
	 *        The {@link Log} to report the changes to.
	 * @param connection
	 *        The connection to the database containing the table.
	 * @param current
	 *        The definition the existing table was created from, part of a {@link DBSchema}.
	 * @param target
	 *        The target definition of the table with the same name, part of a {@link DBSchema}.
	 * @param dropColumns
	 *        Database names of the columns of the current definition to drop.
	 * @param addColumns
	 *        Database names of the columns of the target definition to add, mapped to the SQL
	 *        expression computing the value of an existing row. The expression may reference the
	 *        other columns of the row.
	 * @return Whether the table was changed.
	 * @throws SQLException
	 *         If the database access fails.
	 */
	public static boolean alignTable(Log log, PooledConnection connection, DBTable current, DBTable target,
			Collection<String> dropColumns, Map<String, String> addColumns) throws SQLException {
		DBHelper sqlDialect = connection.getSQLDialect();
		boolean primaryKeyChanged = !columnNames(current.getPrimaryKey()).equals(columnNames(target.getPrimaryKey()));
		List<DBIndex> changedIndexes = new ArrayList<>();
		List<DBIndex> droppedIndexes = new ArrayList<>();
		for (DBIndex currentIndex : current.getIndices()) {
			DBIndex targetIndex = target.getIndex(currentIndex.getName());
			if (targetIndex != null) {
				if (!sameIndex(currentIndex, targetIndex)) {
					changedIndexes.add(currentIndex);
				}
			} else if (containsAny(currentIndex, dropColumns)) {
				droppedIndexes.add(currentIndex);
			}
		}
		if (!primaryKeyChanged && changedIndexes.isEmpty() && droppedIndexes.isEmpty() && dropColumns.isEmpty()
			&& addColumns.isEmpty()) {
			return false;
		}

		if (primaryKeyChanged && !sqlDialect.canChangePrimaryKey(current.getPKeyStorage())) {
			rebuildTable(log, connection, current, target, addColumns);
			return true;
		}

		String tableName = target.getDBName();
		DBTable existing = extractTable(connection, tableName);
		for (DBIndex currentIndex : changedIndexes) {
			dropExistingIndex(log, connection, existing, currentIndex);
		}
		for (DBIndex currentIndex : droppedIndexes) {
			if (dropExistingIndex(log, connection, existing, currentIndex)) {
				log.info("Dropped index '" + currentIndex.getName() + "' of table '" + tableName + "'.");
			}
		}
		if (primaryKeyChanged) {
			DBPrimary existingKey = existing.getPrimaryKey();
			String constraintName = existingKey == null ? null : existingKey.getName();
			if (constraintName != null) {
				execute(connection, sqlDialect.dropPrimaryKey(tableName, constraintName));
			}
		}

		for (String column : dropColumns) {
			executeStatement(connection, SQLFactory.dropColumn(SQLFactory.table(tableName), column));
			log.info("Dropped column '" + column + "' of table '" + tableName + "'.");
		}
		for (Entry<String, String> entry : addColumns.entrySet()) {
			DBColumn column = target.getColumn(entry.getKey());
			if (column == null) {
				throw new IllegalArgumentException(
					"No column '" + entry.getKey() + "' in the target definition of table '" + tableName + "'.");
			}
			SQLTable table = SQLFactory.table(tableName);
			executeStatement(connection, SQLFactory.addColumn(table, column).setMandatory(false));
			int rows = executeUpdate(connection, "UPDATE " + sqlDialect.tableRef(tableName) + " SET "
				+ sqlDialect.columnRef(column.getDBName()) + " = " + entry.getValue());
			if (column.isMandatory()) {
				executeStatement(connection,
					SQLFactory.modifyColumnMandatory(table, column));
			}
			log.info("Added column '" + column.getDBName() + "' to table '" + tableName + "', filled " + rows
				+ " rows.");
		}

		if (primaryKeyChanged) {
			DBPrimary targetKey = target.getPrimaryKey();
			if (targetKey != null) {
				execute(connection, sqlDialect.addPrimaryKey(tableName, columnDBNames(targetKey)));
			}
			log.info("Changed primary key of table '" + tableName + "' from " + columnNames(current.getPrimaryKey())
				+ " to " + columnNames(targetKey) + ".");
		}
		for (DBIndex currentIndex : changedIndexes) {
			DBIndex targetIndex = target.getIndex(currentIndex.getName());
			executeSQL(connection, toSQL(sqlDialect, targetIndex));
			log.info("Changed index '" + targetIndex.getName() + "' of table '" + tableName + "' from "
				+ columnNames(currentIndex) + " to " + columnNames(targetIndex) + ".");
		}
		return true;
	}

	/**
	 * Rebuilds an existing table in a target definition, keeping its rows.
	 *
	 * <p>
	 * Shortcut for {@link #rebuildTable(Log, PooledConnection, DBTable, DBTable, Map)} without
	 * added columns.
	 * </p>
	 *
	 * @param log
	 *        The {@link Log} to report the changes to.
	 * @param connection
	 *        The connection to the database containing the table.
	 * @param current
	 *        The definition the existing table was created from, part of a {@link DBSchema}.
	 * @param target
	 *        The target definition of the table with the same name, part of a {@link DBSchema}.
	 * @throws SQLException
	 *         If the database access fails, or the name used for the temporary table is already
	 *         taken.
	 */
	public static void rebuildTable(Log log, PooledConnection connection, DBTable current, DBTable target)
			throws SQLException {
		rebuildTable(log, connection, current, target, Collections.emptyMap());
	}

	/**
	 * Rebuilds an existing table in a target definition, keeping its rows.
	 *
	 * <p>
	 * The rows are copied to a table created in the target definition, which replaces the existing
	 * table. The copy contains the columns of the target definition that exist in the current
	 * definition and the given added columns; columns of the current definition missing in the
	 * target definition are dropped. All indexes of the target definition are created, as well as
	 * the indexes of the current definition that the target definition does not have and whose
	 * columns all exist in the target definition. Other database objects bound to the existing table
	 * (e.g. grants, or indexes not declared in the current definition) are dropped with it.
	 * </p>
	 *
	 * @param log
	 *        The {@link Log} to report the changes to.
	 * @param connection
	 *        The connection to the database containing the table.
	 * @param current
	 *        The definition the existing table was created from, part of a {@link DBSchema}.
	 * @param target
	 *        The target definition of the table with the same name, part of a {@link DBSchema}.
	 * @param addColumns
	 *        Database names of the columns of the target definition missing in the current
	 *        definition, mapped to the SQL expression computing the value of an existing row.
	 * @throws SQLException
	 *         If the database access fails, or the name used for the temporary table is already
	 *         taken (e.g. by an aborted rebuild, whose rows must then be recovered manually).
	 */
	public static void rebuildTable(Log log, PooledConnection connection, DBTable current, DBTable target,
			Map<String, String> addColumns) throws SQLException {
		DBHelper sqlDialect = connection.getSQLDialect();
		String tableName = target.getDBName();
		String tmpName = REBUILD_TABLE_PREFIX + Integer.toHexString(tableName.hashCode()).toUpperCase();
		if (exists(connection, tmpName)) {
			throw new SQLException("Cannot rebuild table '" + tableName + "', temporary table '" + tmpName
				+ "' already exists.");
		}

		DBSchema tmpSchema = newDBSchema();
		DBTable tmpTable = TypedConfiguration.copy(target);
		tmpTable.setName(tmpName);
		tmpTable.setExplicitDBName(tmpName);
		tmpTable.getIndices().clear();
		tmpTable.getForeignKeys().clear();
		tmpSchema.getTables().add(tmpTable);
		executeSQL(connection, toSQL(sqlDialect, tmpTable));

		StringBuilder columns = new StringBuilder();
		StringBuilder values = new StringBuilder();
		for (DBColumn column : target.getColumns()) {
			String columnName = column.getDBName();
			String value;
			if (addColumns.containsKey(columnName)) {
				value = addColumns.get(columnName);
			} else if (current.getColumn(columnName) != null) {
				value = sqlDialect.columnRef(columnName);
			} else {
				continue;
			}
			if (columns.length() > 0) {
				columns.append(", ");
				values.append(", ");
			}
			columns.append(sqlDialect.columnRef(columnName));
			values.append(value);
		}
		int rows = executeUpdate(connection,
			"INSERT INTO " + sqlDialect.tableRef(tmpName) + " (" + columns + ") SELECT " + values + " FROM "
				+ sqlDialect.tableRef(tableName));
		execute(connection, "DROP TABLE " + sqlDialect.tableRef(tableName));
		execute(connection, sqlDialect.renameTable(tmpName, tableName));

		for (DBIndex index : target.getIndices()) {
			executeSQL(connection, toSQL(sqlDialect, index));
		}
		for (DBIndex index : current.getIndices()) {
			if (target.getIndex(index.getName()) == null && allColumnsIn(index, target)) {
				executeSQL(connection, toSQL(sqlDialect, index));
			}
		}
		log.info("Rebuilt table '" + tableName + "' with " + rows + " rows, changed primary key from "
			+ columnNames(current.getPrimaryKey()) + " to " + columnNames(target.getPrimaryKey()) + ".");
	}

	/**
	 * Drops the index of the given existing table that implements the given index of its table
	 * definition.
	 *
	 * <p>
	 * The index is looked up by the name the definition gives it (see
	 * {@link CreateStatementBuilder#qName(DBHelper, com.top_logic.basic.db.model.DBTablePart)}). If
	 * the table has no index with that name, an index with the same columns in the same order and
	 * the same uniqueness is dropped instead, unless its name is the one of another index of the
	 * definition. If the table has no matching index either, nothing is dropped and a warning is
	 * logged.
	 * </p>
	 *
	 * @param log
	 *        The {@link Log} to report a missing index to.
	 * @param connection
	 *        The connection to the database containing the table.
	 * @param existing
	 *        The table as extracted from the database, see {@link SchemaExtraction}.
	 * @param index
	 *        The index of the definition the existing table was created from.
	 * @return Whether an index was dropped.
	 * @throws SQLException
	 *         If the database access fails.
	 */
	private static boolean dropExistingIndex(Log log, PooledConnection connection, DBTable existing, DBIndex index)
			throws SQLException {
		DBHelper sqlDialect = connection.getSQLDialect();
		String tableName = index.getTable().getDBName();
		String expectedName = CreateStatementBuilder.qName(sqlDialect, index);
		DBIndex existingIndex = existingIndex(sqlDialect, existing, index);
		if (existingIndex == null) {
			log.info("Index '" + expectedName + "' with columns " + columnDBNames(index) + " does not exist in table '"
				+ tableName + "', not dropped.", Log.WARN);
			return false;
		}
		String existingName = existingIndex.getName();
		execute(connection, sqlDialect.dropIndex(existingName, tableName));
		if (!existingName.equalsIgnoreCase(expectedName)) {
			log.info("Dropped index '" + existingName + "' of table '" + tableName + "' in place of index '"
				+ expectedName + "' with the same columns " + columnDBNames(index) + ".");
		}
		return true;
	}

	/**
	 * The index of the given existing table that implements the given index of its table
	 * definition.
	 *
	 * @see #dropExistingIndex(Log, PooledConnection, DBTable, DBIndex)
	 */
	private static DBIndex existingIndex(DBHelper sqlDialect, DBTable existing, DBIndex index) {
		String expectedName = CreateStatementBuilder.qName(sqlDialect, index);
		for (DBIndex candidate : existing.getIndices()) {
			if (candidate.getName().equalsIgnoreCase(expectedName)) {
				return candidate;
			}
		}
		List<String> columns = columnDBNames(index);
		candidates:
		for (DBIndex candidate : existing.getIndices()) {
			if (candidate.isUnique() != index.isUnique() || !sameNamesIgnoreCase(columnDBNames(candidate), columns)) {
				continue;
			}
			for (DBIndex declared : index.getTable().getIndices()) {
				if (candidate.getName().equalsIgnoreCase(CreateStatementBuilder.qName(sqlDialect, declared))) {
					continue candidates;
				}
			}
			return candidate;
		}
		return null;
	}

	private static boolean sameNamesIgnoreCase(List<String> names1, List<String> names2) {
		if (names1.size() != names2.size()) {
			return false;
		}
		for (int n = 0, cnt = names1.size(); n < cnt; n++) {
			if (!names1.get(n).equalsIgnoreCase(names2.get(n))) {
				return false;
			}
		}
		return true;
	}

	private static boolean containsAny(DBIndex index, Collection<String> columns) {
		for (DBColumn column : index.getColumns()) {
			if (columns.contains(column.getDBName())) {
				return true;
			}
		}
		return false;
	}

	private static boolean allColumnsIn(DBIndex index, DBTable table) {
		for (DBColumn column : index.getColumns()) {
			if (table.getColumn(column.getName()) == null) {
				return false;
			}
		}
		return true;
	}

	private static void executeStatement(PooledConnection connection, SQLStatement statement) throws SQLException {
		SQLFactory.query(statement).toSql(connection.getSQLDialect()).executeUpdate(connection);
	}

	private static boolean sameIndex(DBIndex index1, DBIndex index2) {
		return columnNames(index1).equals(columnNames(index2))
			&& index1.isUnique() == index2.isUnique()
			&& index1.getCompress() == index2.getCompress();
	}

	private static List<String> columnNames(DBIndex index) {
		if (index == null) {
			return Collections.emptyList();
		}
		List<String> result = new ArrayList<>();
		for (DBColumnRef ref : index.getColumnRefs()) {
			result.add(ref.getName());
		}
		return result;
	}

	private static List<String> columnDBNames(DBIndex index) {
		List<String> result = new ArrayList<>();
		for (DBColumn column : index.getColumns()) {
			result.add(column.getDBName());
		}
		return result;
	}

	private static DBTable extractTable(PooledConnection connection, String tableName) throws SQLException {
		SchemaExtraction extraction = new SchemaExtraction(connection.getMetaData(), connection.getSQLDialect());
		return extraction.addTable(DBSchemaFactory.createDBSchema(), tableName);
	}

	private static void execute(PooledConnection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute(sql);
		}
	}

	private static int executeUpdate(PooledConnection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			return statement.executeUpdate(sql);
		}
	}

	private static void executeSQL(PooledConnection connection, String script) throws SQLException {
		try {
			new SQLLoader(connection).executeSQL(script);
		} catch (IOException ex) {
			throw new UnreachableAssertion("Reading from string must not fail.", ex);
		}
	}

	/**
	 * Creates a new empty {@link DBSchema}.
	 */
	public static DBSchema newDBSchema() {
		return TypedConfiguration.newConfigItem(DBSchema.class);
	}

	/**
	 * Fetches the data for the tables in the given {@link DBSchema} from the given connection.
	 * 
	 * @param connection
	 *        The connection to access the database.
	 * @param schema
	 *        The schema defining the tables to fetch data from.
	 * @return Mapping from the table name to the table contents.
	 * @throws SQLException
	 *         When connection to database fails, or one of the described tables does not exist.
	 */
	public static Map<String, DatabaseContent> getData(PooledConnection connection, DBSchema schema)
			throws SQLException {
		Map<String, DatabaseContent> contents = new HashMap<>();
		try (Statement stmt = connection.createStatement()) {
			DBHelper sqlDialect = connection.getSQLDialect();
			for (DBTable table : schema.getTables()) {
				DatabaseContent tableContent = sqlDialect.fetchTableContent(stmt, table.getDBName());
				contents.put(tableContent.getTableName(), tableContent);
			}
		}
		return contents;
	}

}
