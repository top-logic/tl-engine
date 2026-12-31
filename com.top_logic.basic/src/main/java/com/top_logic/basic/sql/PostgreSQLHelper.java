/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sql;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.sql.Types;
import java.text.FieldPosition;
import java.text.Format;
import java.text.ParsePosition;

import org.postgresql.jdbc.AutoSave;
import org.postgresql.jdbc.PgConnection;
import org.postgresql.util.PGTime;
import org.postgresql.util.PGTimestamp;
import org.postgresql.util.PSQLState;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.io.binary.BinaryData;

/**
 * {@link DBHelper} for the <i>PostgreSQL</i> database engine.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class PostgreSQLHelper extends DBHelper {

	private static Character CHAR_NULL_PLACEHOLDER = '#';

	private static final Format BOOLEAN_FORMAT = new Format() {

		@Override
		public StringBuffer format(Object obj, StringBuffer toAppendTo, FieldPosition pos) {
			if (obj == null) {
				toAppendTo.append("NULL");
				return toAppendTo;
			}

			if (obj instanceof Boolean) {
				toAppendTo.append(((Boolean) obj).booleanValue() ? "TRUE" : "FALSE");
				return toAppendTo;
			}

			if (obj instanceof Number) {
				toAppendTo.append(((Number) obj).intValue() != 0 ? "TRUE" : "FALSE");
				return toAppendTo;
			}

			String value = obj.toString();
			toAppendTo.append(value.equalsIgnoreCase("true") ? "TRUE" : "FALSE");
			return toAppendTo;
		}

		@Override
		public Object parseObject(String source, ParsePosition pos) {
			throw new UnsupportedOperationException();
		}

	};

	/**
	 * Creates a new {@link PostgreSQLHelper}.
	 */
	public PostgreSQLHelper(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public String nullSpec() {
		return "";
	}

	@Override
	protected String internalGetDBType(int sqlType, boolean binary) {
		switch (sqlType) {
			case Types.TINYINT:
				return "SMALLINT";

			case Types.BLOB:
				return "BYTEA";
		}

		return super.internalGetDBType(sqlType, binary);
	}
	
	@Override
	protected Format getBooleanFormat() {
		return BOOLEAN_FORMAT;
	}

	@Override
	protected void appendFloatType(Appendable result, boolean mandatory) throws IOException {
		result.append("REAL");
	}

	@Override
	protected void appendDoubleType(Appendable result, boolean mandatory) throws IOException {
		result.append("DOUBLE PRECISION");
	}

	@Override
	protected void appendClobType(Appendable result, String columnName, long size, boolean mandatory, boolean binary,
			boolean castContext) throws IOException {
		// According to https://github.com/pgjdbc/pgjdbc/issues/458, PostgreSQL does not support
		// CLOB types.
		result.append("TEXT");
		if (!castContext) {
			appendCollationDefinition(result, binary);
		}
	}

	@Override
	public String getClobValue(ResultSet result, int index) throws SQLException {
		// According to https://github.com/pgjdbc/pgjdbc/issues/458, PostgreSQL does not support
		// CLOB types.
		return result.getString(index);
	}

	@Override
	protected void internalCheck(Statement statement) throws SQLException {
		if (!Driver.autosaveAlways(statement.getConnection())) {
			Logger.info("PostgreSQL connection does not use autosave mode 'always', statements that may fail"
				+ " are protected by explicit savepoints.", PostgreSQLHelper.class);
		}

		checkCaseInsensitiveCollationSupport(statement);
	}

	/**
	 * Sets a savepoint, unless the driver already protects each statement.
	 *
	 * <p>
	 * In <i>PostgreSQL</i>, a failing statement aborts the whole transaction: all following
	 * statements fail and the commit acts as rollback. With the driver option
	 * <code>autosave=always</code>, the driver sets a savepoint before each statement and rolls
	 * back to it on failure, an additional savepoint is not necessary. With
	 * <code>autosave=never</code> or <code>autosave=conservative</code> (which only rolls back
	 * for failures of cached statements), a statement whose failure is tolerated must be protected
	 * by an explicit savepoint.
	 * </p>
	 *
	 * <p>
	 * Each savepoint creates a sub-transaction on the server. Therefore, only code that tolerates a
	 * failing statement should set one.
	 * </p>
	 *
	 * @return The new savepoint, or <code>null</code> if none is required, because the driver
	 *         protects each statement or the connection is in auto-commit mode.
	 */
	@Override
	public Savepoint setSavepoint(Connection connection) throws SQLException {
		if (connection.getAutoCommit()) {
			// Each statement is its own transaction, there is nothing to protect.
			return null;
		}
		if (Driver.autosaveAlways(connection)) {
			return null;
		}
		return connection.setSavepoint();
	}

	@Override
	public void rollback(Connection connection, Savepoint savePoint) throws SQLException {
		if (savePoint == null) {
			return;
		}
		connection.rollback(savePoint);
	}

	@Override
	public void releaseSavepoint(Connection connection, Savepoint savePoint) throws SQLException {
		if (savePoint == null) {
			return;
		}
		connection.releaseSavepoint(savePoint);
	}

	/**
	 * Verifies that the server can provide the case-insensitive collation used for non-binary string
	 * columns: a nondeterministic ICU collation requires <i>PostgreSQL</i> 12+ built with ICU
	 * support. Logs an error otherwise.
	 */
	private void checkCaseInsensitiveCollationSupport(Statement statement) throws SQLException {
		try (ResultSet result = statement.executeQuery("SELECT current_setting('server_version_num')")) {
			String versionValue = result.next() ? result.getString(1) : null;
			int versionNum;
			try {
				versionNum = versionValue == null ? 0 : Integer.parseInt(versionValue.trim());
			} catch (NumberFormatException ex) {
				Logger.error("Cannot determine PostgreSQL version from server_version_num='" + versionValue
					+ "'; skipping the case-insensitive collation support check.", ex, PostgreSQLHelper.class);
				return;
			}
			if (versionNum < 120000) {
				Logger.error("PostgreSQL " + versionNum
					+ " does not support nondeterministic ICU collations (requires 12+); non-binary string columns"
					+ " cannot be made case-insensitive.", PostgreSQLHelper.class);
				return;
			}
		}
		try (ResultSet result = statement.executeQuery("SELECT 1 FROM pg_collation WHERE collprovider = 'i' LIMIT 1")) {
			if (!result.next()) {
				Logger.error("PostgreSQL has no ICU collations available; the case-insensitive collation \""
					+ CI_COLLATION + "\" for non-binary string columns cannot be created.", PostgreSQLHelper.class);
			}
		}
	}

	@Override
	protected void setClob(PreparedStatement pstm, int col, int length, Reader reader) throws SQLException {
		pstm.setCharacterStream(col, reader, length);
	}

	@Override
	protected void setClob(PreparedStatement pstm, int col, Reader reader) throws SQLException {
		pstm.setCharacterStream(col, reader);
	}

	@Override
	protected void setClob(PreparedStatement pstm, int col, Clob clob) throws SQLException {
		pstm.setClob(col, clob);
	}

	@Override
	protected void internalSetNull(PreparedStatement pstm, int col, DBType dbtype) throws SQLException {
		switch (dbtype) {
			case BLOB:
				pstm.setNull(col, Types.VARBINARY);
				break;
			case CLOB:
				pstm.setNull(col, Types.VARCHAR);
				break;
			default:
				super.internalSetNull(pstm, col, dbtype);
		}
	}

	@Override
	protected void setBlob(PreparedStatement pstm, int col, InputStream stream, long size) throws SQLException {
		pstm.setBinaryStream(col, stream, size);
	}

	@Override
	protected void setBlob(PreparedStatement pstm, int col, InputStream stream) throws SQLException {
		pstm.setBinaryStream(col, stream);
	}

	@Override
	protected void appendCharType(Appendable result, boolean mandatory, boolean binary, boolean castContext)
			throws IOException {
		super.appendCharType(result, mandatory, binary, castContext);

		if (!castContext) {
			appendCollationDefinition(result, binary);
		}
	}

	@Override
	protected void appendStringType(Appendable result, String columnName, long size, boolean mandatory, boolean binary,
			boolean castContext) throws IOException {
		super.appendStringType(result, columnName, size, mandatory, binary, castContext);

		if (!castContext) {
			appendCollationDefinition(result, binary);
		}
	}

	@Override
	protected void internalAppendCollatedExpression(Appendable buffer, String sqlExpression,
			CollationHint collationHint) throws IOException {
		switch (collationHint) {
			case NONE:
				super.internalAppendCollatedExpression(buffer, sqlExpression, collationHint);
				break;
			case BINARY:
				super.internalAppendCollatedExpression(buffer, sqlExpression, collationHint);
				buffer.append(" COLLATE \"C\" ");
				break;
			case NATURAL:
				super.internalAppendCollatedExpression(buffer, sqlExpression, collationHint);
				buffer.append(" COLLATE \"" + CI_COLLATION + "\" ");
				break;
		}
	}

	@Override
	protected void internalAppendCastExpression(Appendable buffer, String sqlExpression, DBType dbType, long size,
			int precision, boolean binary) throws IOException {
		super.internalAppendCastExpression(buffer, sqlExpression, dbType, size, precision, binary);

		if (dbType == DBType.STRING) {
			appendCollationDefinition(buffer, binary);
		}
	}

	/** Name of the case-insensitive (nondeterministic ICU) collation created by this dialect. */
	public static final String CI_COLLATION = "tl_ci";

	/** Number of bytes reserved for the header and the alignment of an index entry. */
	private static final int INDEX_OVERHEAD = 24;

	private void appendCollationDefinition(Appendable result, boolean binary) throws IOException {
		if (binary) {
			result.append(" COLLATE \"C\"");
		} else {
			result.append(" COLLATE \"" + CI_COLLATION + "\"");
		}
	}

	@Override
	public void prepareDatabase(PooledConnection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute(
				"CREATE COLLATION IF NOT EXISTS \"" + CI_COLLATION
					+ "\" (provider = icu, locale = 'und-u-ks-level2', deterministic = false)");
		}
	}

	@Override
	public String forUpdate2() {
		return " FOR UPDATE";
	}

	@Override
	public String getCurrentSchema(Connection connection) throws SQLException {
		return connection.getSchema();
	}


	@Override
	public boolean supportsAnalyzeTable() {
		return true;
	}

	@Override
	public void analyzeTable(Statement stmt, String tableName) throws SQLException {
		stmt.execute("ANALYZE " + tableRef(tableName));
	}

	/**
	 * @implNote <code>CHAR_LENGTH</code> counts a supplementary character as one character in
	 *           <i>PostgreSQL</i>, therefore the number of these characters is added. A regular
	 *           expression cannot be evaluated with the case-insensitive collation of the string
	 *           columns.
	 */
	@Override
	public String fnStringLength(String expr) {
		return "(CHAR_LENGTH(" + expr + ") + CHAR_LENGTH(REGEXP_REPLACE((" + expr
			+ ") COLLATE \"C\", '[^\\U00010000-\\U0010FFFF]', '', 'g')))";
	}

	@Override
	public String getDatabaseName() {
		return "PostgreSQL";
	}

	/**
	 * @implNote The server truncates longer names without an error, see <code>NAMEDATALEN</code> in
	 *           "Lexical Structure" of the <i>PostgreSQL</i> documentation.
	 */
	@Override
	public int getMaxNameLength() {
		return 63;
	}

	/**
	 * @implNote An entry of a <code>btree</code> index is limited to a third of a page, which are 2704
	 *           bytes for the default page size of 8 KB. This includes the header of the entry and the
	 *           alignment of its columns. The server compresses long values before it checks the limit,
	 *           which is not reliable for the longest value of a column.
	 */
	@Override
	protected long defaultMaxIndexSize() {
		return 2704 - INDEX_OVERHEAD;
	}

	/**
	 * @implNote Binary columns differ only in their collation.
	 */
	@Override
	protected int getBytesPerCharacter(boolean binary) {
		return 4;
	}

	@Override
	public String columnRef(String columnName) {
		StringBuilder b = new StringBuilder(columnName.length() + 2);

		b.append('"');
		b.append(columnName);
		b.append('"');

		return b.toString();
	}

	@Override
	public String tableRef(String tableName) {
		StringBuilder b = new StringBuilder(tableName.length() + 2);

		b.append('"');
		b.append(tableName);
		b.append('"');

		return b.toString();
	}

	@Override
	protected void setTimeFromJava(PreparedStatement pstm, Object val, int col) throws SQLException {
		Time time;

		if (Driver.isDriverTime(val)) {
			time = (Time) val;
		} else if (val instanceof Time) {
			time = Driver.newTime(((Time) val).getTime());
		} else if (val instanceof java.util.Date) {
			long timeStamp = ((java.util.Date) val).getTime();
			time = Driver.newTime(timeStamp);
		} else {
			throw new SQLException("Dont know how to convert a " + val.getClass() + " to a "
				+ Time.class.getName());
		}

		setTime(pstm, col, time);
	}

	@Override
	protected void setTimestampFromJava(PreparedStatement pstm, Object val, int col) throws SQLException {
		Timestamp timeStamp;
		if (Driver.isDriverTimestamp(val)) {
			timeStamp = (Timestamp) val;
		} else if (val instanceof Timestamp) {
			/**
			 * Facing error with type Timestamp: column type is timestamp without time zone but
			 * expression is of type time without time zone.
			 * 
			 * Using a PGTimestamp sets the local variable oid which apparently results in the
			 * correct behavior when setTimestamp is invoked on the PgPreparedStatement.
			 */
			timeStamp = Driver.newTimestamp(((Timestamp) val).getTime());
		} else if (val instanceof java.util.Date) {
			/**
			 * Facing error with type Timestamp: column type is timestamp without time zone but
			 * expression is of type time without time zone.
			 * 
			 * Using a PGTimestamp sets the local variable oid which apparently results in the
			 * correct behavior when setTimestamp is invoked on the PgPreparedStatement.
			 */
			timeStamp = Driver.newTimestamp(((java.util.Date) val).getTime());
		} else {
			throw new SQLException("Dont know how to convert a " + val.getClass() + " to a "
				+ Timestamp.class.getName());
		}

		setTimestamp(pstm, col, timeStamp);
	}

	@Override
	public Object mapToJava(ResultSet res, int col, DBType dbtype) throws SQLException {
		Object result;

		switch (dbtype) {
			case BOOLEAN:
				result = res.getBoolean(col) ? Boolean.TRUE : Boolean.FALSE;
				if (res.wasNull())
					result = null;
				return result;
			default:
				result = super.mapToJava(res, col, dbtype);
		}

		return result;
	}

	/**
	 * {@link Format} to create a {@link DBType#BLOB} literal from a <code>byte[]</code>.
	 */
	@Override
	protected Format getBlobFormat() {
		return PostgreSQLBlobFormat.INSTANCE;
	}

	@Override
	public BinaryData getBlobValue(ResultSet result, int index) throws SQLException {
		byte[] bytes = result.getBytes(index);
		if (bytes == null) {
			return null;
		}
		
		return new AbstractBinaryData() {
			@Override
			public String getName() {
				return "BLOB";
			}

			@Override
			public InputStream getStream() throws IOException {
				return new ByteArrayInputStream(bytes);
			}

			@Override
			public long getSize() {
				return bytes.length;
			}

			@Override
			public String getContentType() {
				return CONTENT_TYPE_OCTET_STREAM;
			}
		};
	}

	@Override
	public Object getNullPlaceholder(DBType type) {
		switch (type) {
			case CHAR:
				return CHAR_NULL_PLACEHOLDER;
			default:
				return super.getNullPlaceholder(type);
		}

	}

	@Override
	public void appendLikeCaseInsensitive(Appendable sql) throws IOException {
		sql.append("ILIKE");
	}

	@Override
	public void appendLikeCollation(Appendable buffer) throws IOException {
		// Non-binary columns use a nondeterministic collation, which PostgreSQL rejects for LIKE;
		// force a deterministic collation for pattern matching.
		buffer.append(" COLLATE \"C\"");
	}

	/**
	 * <i>PostgreSQL</i> drops a primary key by the name of its constraint.
	 */
	@Override
	public String dropPrimaryKey(String tableName, String constraintName) {
		return alterTable(tableName) + "DROP CONSTRAINT " + columnRef(constraintName);
	}

	@Override
	public void appendDropIndex(Appendable sql, String idxName, String tableName) throws IOException {
		sql.append("DROP INDEX ");
		sql.append(columnRef(idxName));
	}

	/**
	 * @see <a href="https://www.postgresql.org/docs/9.4/errcodes-appendix.html">Postgresql error
	 *      codes</a>
	 */
	@Override
	public boolean canRetry(SQLException sqlX) {
		if (Driver.canRetry(sqlX.getSQLState())) {
			return true;
		}

		return super.canRetry(sqlX);
	}

	@Override
	public void appendChangeColumnName(Appendable result, String tableName, DBType sqlType, String columnName, String newName,
			long size, int precision, boolean mandatory, boolean binary) throws IOException {
		result.append(alterTable(tableName));
		result.append("RENAME COLUMN ");
		result.append(columnRef(columnName));
		result.append(" TO ");
		result.append(columnRef(newName));
	}

	@Override
	public void appendChangeColumnType(Appendable result, String tableName, DBType sqlType, String columnName, String newName,
			long size, int precision, boolean mandatory, boolean binary) throws IOException {
		result.append(alterTable(tableName));
		result.append("ALTER COLUMN ");
		result.append(columnRef(columnName));
		result.append(" TYPE ");
		internalAppendDBType(result, sqlType, size, precision, mandatory, binary, binary, newName);
	}

	@Override
	public void appendChangeMandatory(Appendable result, String tableName, DBType sqlType, String columnName, String newName,
			long size, int precision, boolean mandatory, boolean binary) throws IOException {
		result.append(alterTable(tableName));
		result.append("ALTER COLUMN ");
		result.append(columnRef(columnName));
		result.append(mandatory ? " SET NOT NULL" : " DROP NOT NULL");
	}

	/**
	 * Access to the classes of the <i>PostgreSQL</i> JDBC driver.
	 * 
	 * <p>
	 * The driver is an optional dependency that is only available in an application using
	 * <i>PostgreSQL</i>. The bytecode verifier loads a class, when a value of this class is used as
	 * a value of its JDBC super type (e.g. a {@link PGTime} as {@link Time}). Using the driver
	 * classes this way directly in {@link PostgreSQLHelper} prevents loading the helper without the
	 * driver (e.g. when the options for the SQL dialect are computed). This class is only loaded
	 * when the driver is actually used.
	 * </p>
	 */
	private static final class Driver {

		static boolean canRetry(String sqlState) {
			return PSQLState.CONNECTION_DOES_NOT_EXIST.getState().equals(sqlState)
				|| PSQLState.DEADLOCK_DETECTED.getState().equals(sqlState);
		}

		/**
		 * Whether the driver rolls back to a savepoint after each failing statement.
		 *
		 * <p>
		 * {@link AutoSave#CONSERVATIVE} only rolls back for failures of cached statements, not for
		 * a failure such as a missing table.
		 * </p>
		 */
		static boolean autosaveAlways(Connection connection) throws SQLException {
			return connection.unwrap(PgConnection.class).getAutosave() == AutoSave.ALWAYS;
		}

		static boolean isDriverTime(Object value) {
			return value instanceof PGTime;
		}

		static Time newTime(long time) {
			return new PGTime(time);
		}

		static boolean isDriverTimestamp(Object value) {
			return value instanceof PGTimestamp;
		}

		static Timestamp newTimestamp(long time) {
			return new PGTimestamp(time);
		}

	}

	@Override
	public boolean supportsLimitStart() {
		return true;
	}

	@Override
	public boolean supportsLimitStop() {
		return true;
	}

	@Override
	public StringBuilder limitLast(StringBuilder sql, int startRow, int stopRow) {
		if (stopRow >= 0) {
			sql.append(" LIMIT ");
			sql.append(stopRow - startRow);
		}
		if (startRow > 0) {
			sql.append(" OFFSET ");
			sql.append(startRow);
		}
		return sql;
	}

	@Override
	public boolean supportsTransactionalDDL() {
		return true;
	}

}
