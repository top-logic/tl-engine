/*
 * SPDX-FileCopyrightText: 2004 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sql;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.text.Format;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;

/** This class helps using DB2.
 * <p>
 *  It helps working around this _small_ differences in these drivers.
 *  
 * </p>
 * @author  Klaus Halfmann
 */
public class DB2Helper extends DBHelper  
{

	/**
	 * The unit in which the length of a text is measured: an UTF-16 code unit is a Java character.
	 */
	private static final String SIZE_CHECK_UNIT = "CODEUNITS16";

	/**
	 * Number of bytes reserved for each character of a non-binary string column.
	 */
	private static final int BYTES_PER_CHARACTER = 4;

	/**
	 * Number of bytes reserved for the length and the null indicator of the columns in an index.
	 */
	private static final int INDEX_OVERHEAD = 16;

	/**
	 * Configuration options for {@link DB2Helper}.
	 */
	public interface Config extends DBHelper.Config {
		// No additional properties, just to be able to configure different application-wide
		// defaults.
	}

	/**
	 * Creates a {@link DB2Helper} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DB2Helper(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * DB2 has no per-column collation; case-insensitivity depends on the database's collating
	 * sequence (see {@link #internalCheck(Statement)}).
	 * </p>
	 */
	@Override
	public boolean supportsColumnCollation() {
		return false;
	}

	/**
	 * Verifies that the DB2 database uses a case-insensitive collating sequence, since DB2 cannot
	 * apply a case-insensitive collation per column. Logs an error otherwise.
	 */
	@Override
	protected void internalCheck(Statement statement) throws SQLException {
		// DB2 has no per-column collation; the database itself must use a case-insensitive
		// collating sequence, otherwise non-binary string columns are compared case-sensitively.
		try (ResultSet result =
			statement.executeQuery("SELECT VALUE FROM SYSIBMADM.DBCFG WHERE NAME = 'coll_seq'")) {
			String collation = result.next() ? result.getString(1) : null;
			if (collation == null || !isCaseInsensitiveCollation(collation)) {
				Logger.error(
					"DB2 database is not configured with a case-insensitive collating sequence (coll_seq='"
						+ collation + "'). Non-binary string columns will be compared case-sensitively.",
					DB2Helper.class);
			}
		}
	}

	private boolean isCaseInsensitiveCollation(String collSeq) {
		// A locale-sensitive CLDR/UCA collating sequence is case-insensitive at primary or secondary
		// strength (suffix _S1 / _S2); tertiary or higher (_S3 / _S4) is case-sensitive. Byte-order
		// sequences (IDENTITY / IDENTITY_16BIT / SYSTEM) are always case-sensitive. This is a
		// heuristic and must be verified against the actual DB2 catalog values in QA.
		String value = collSeq.toUpperCase();
		boolean localeSensitive = value.contains("CLDR") || value.contains("UCA");
		boolean caseSensitiveStrength = value.endsWith("_S3") || value.endsWith("_S4");
		return localeSensitive && !caseSensitiveStrength;
	}

    /** We use a Sequence based on the table name.
     */
    @Override
	public long prepareSerial(String tableName,
                              Connection con) throws SQLException {
        long        result  = 0;
        Statement   stm     = null;
        ResultSet   res     = null;
        try {
            stm = con.createStatement();
            res = stm.executeQuery("VALUES NEXTVAL FOR SEQ_" + tableName);
            if (res.next()) {
                result = res.getLong(1);
            }
        }
        finally {
            if (res != null) {
                res.close();
            }
            if (stm != null) {
                stm.close();
            }
        }
        return result;
    }

    /** Call this Function to get the serial number after doing the
     *  actual insert.
     */
    @Override
	public long postcareSerial(long id, Statement stm)
        throws SQLException
    {
        return id;  
    }

	@Override
	protected void appendBooleanType(Appendable result, boolean mandatory) throws IOException {
		result.append(internalGetDBType(Types.BOOLEAN, false)).append("(1)");
	}

	@Override
	public void internalSetFromJava(PreparedStatement pstm, Object val, int col, DBType dbtype) throws SQLException {
		switch (dbtype) {
			case LONG:
				setLongFromJava(pstm, val, col);
				break;
			default:
				super.internalSetFromJava(pstm, val, col, dbtype);
		}
	}

	@Override
	protected void appendStringType(Appendable result, String columnName, long size, boolean mandatory, boolean binary, boolean castContext)
			throws IOException {
		if (!binary) {
			long actualSize = varcharColumnSize(size);
			super.appendStringType(result, columnName, actualSize, mandatory, binary, castContext);
			if (!castContext) {
				result.append(' ');
				appendSizeCheck(result, columnName, size);
			}
		} else {
			super.appendStringType(result, columnName, size, mandatory, binary, castContext);
		}
	}

	/**
	 * Appends the constraint limiting the number of characters in a non-binary string column.
	 *
	 * @see #varcharColumnSize(long)
	 */
	private void appendSizeCheck(Appendable result, String columnName, long size) throws IOException {
		result.append("CHECK (");
		result.append(fnStringLength(columnRef(columnName)));
		result.append("<=");
		result.append(Long.toString(size));
		result.append(')');
	}

	@Override
	public String fnStringLength(String expr) {
		return "CHAR_LENGTH(" + expr + ", " + SIZE_CHECK_UNIT + ")";
	}

	/**
	 * @implNote The comparison of two texts ignores trailing blanks in <i>DB2</i>.
	 */
	@Override
	public String fnExactText(String expr) {
		return "HEX(" + expr + ")";
	}

	/**
	 * @implNote A non-binary string column has a check constraint that limits the number of its
	 *           characters. Since a column type cannot contain a constraint when it is changed, a
	 *           compound statement is created that drops the size constraint of the column, changes
	 *           the type, and adds the size constraint of the changed type. The size constraint has
	 *           a name generated by the database, therefore it is looked up in the catalog.
	 */
	@Override
	public void appendChangeColumnType(Appendable result, String tableName, DBType sqlType, String columnName,
			String newName, long size, int precision, boolean mandatory, boolean binary) throws IOException {
		StringBuilder setType = new StringBuilder();
		setType.append(alterTable(tableName));
		setType.append("ALTER COLUMN ");
		setType.append(columnRef(columnName));
		setType.append(" SET DATA TYPE ");
		internalAppendDBType(setType, sqlType, size, precision, mandatory, binary, true, columnName);

		result.append("BEGIN ");
		result.append("DECLARE tl_drop VARCHAR(4000); ");
		result.append("SET tl_drop = (SELECT LISTAGG(' DROP CHECK \"' || c.CONSTNAME || '\"') ");
		result.append("FROM SYSCAT.CHECKS c JOIN SYSCAT.COLCHECKS cc ON cc.CONSTNAME = c.CONSTNAME ");
		result.append("AND cc.TABSCHEMA = c.TABSCHEMA AND cc.TABNAME = c.TABNAME ");
		result.append("WHERE c.TABSCHEMA = CURRENT SCHEMA AND c.TABNAME = UPPER(");
		escape(result, tableName);
		result.append(") AND cc.COLNAME = UPPER(");
		escape(result, columnName);
		result.append(") AND c.TEXT LIKE '%" + SIZE_CHECK_UNIT + "%'); ");
		result.append("IF tl_drop IS NOT NULL THEN EXECUTE IMMEDIATE ");
		escape(result, alterTable(tableName));
		result.append(" || tl_drop; END IF; ");
		appendExecuteImmediate(result, setType);
		if (!binary && adjustType(sqlType, size, precision, mandatory, binary) == DBType.STRING) {
			StringBuilder addCheck = new StringBuilder();
			addCheck.append(alterTable(tableName));
			addCheck.append("ADD ");
			appendSizeCheck(addCheck, columnName, size);
			appendExecuteImmediate(result, addCheck);
		}
		result.append("END");
	}

	private void appendExecuteImmediate(Appendable result, CharSequence sql) throws IOException {
		result.append("EXECUTE IMMEDIATE ");
		escape(result, sql.toString());
		result.append("; ");
	}

	private long varcharColumnSize(long size) {
		/* Size in database is byte size not character size. If unicode char needs more than one
		 * byte, the size is not enough. */
		long actualSize = BYTES_PER_CHARACTER * size;
		return actualSize;
	}

	@Override
	public long analyzeStringSize(long reportedSize, boolean binary) {
		return binary ? reportedSize : reportedSize / BYTES_PER_CHARACTER;
	}

	@Override
	protected void appendFloatType(Appendable result, boolean mandatory) throws IOException {
		result.append(internalGetDBType(Types.FLOAT, false));
	}

	@Override
	public String fromNoTable() {
		return " FROM SYSIBM.SYSDUMMY1";
	}

	@Override
	public String fnNow() {
		/* 3 means precision in milliseconds (0: seconds, 1: 1/10 seconds, ...) */
		return "current_timestamp(3)";
	}

	@Override
	public boolean supportsLimitStart() {
		return false;
	}

	@Override
	public boolean supportsLimitStop() {
		return true;
	}

	@Override
	protected void internalAppendCollatedExpression(Appendable buffer, String sqlExpression, CollationHint collationHint)
			throws IOException {
		switch (collationHint) {
			case NATURAL:
				buffer.append("COLLATION_KEY_BIT(").append(sqlExpression).append(",'CLDR181_LDE')");
				break;
			case BINARY:
				// DB2 must be configured to sort binary by default
			case NONE:
			default:
				super.internalAppendCollatedExpression(buffer, sqlExpression, collationHint);
		}
	}

	@Override
	public StringBuilder limitLast(StringBuilder sql, int startRow, int stopRow) {
		if (stopRow != -1) {
			return sql.append(" FETCH FIRST ").append(stopRow).append(" ROWS ONLY");
		} else {
			return sql;
		}
	}

	@Override
	public boolean canRetry(SQLException sqlX) {
		String sqlState = sqlX.getSQLState();
		if (sqlState.startsWith("08")) {
			// some problem with connection
			return true;
		}
		if (sqlState.startsWith("40")) {
			// problem during rollback of transaction
			return true;
		}
		return super.canRetry(sqlX);
	}
	
	@Override
	public boolean allowParameterColumn() {
		return false;
	}

	@Override
	public String getTruncateTableStatement(String tableName) {
		return super.getTruncateTableStatement(tableName) + " IMMEDIATE";
	}

	@Override
	public String forUpdate2() {
		return " FOR UPDATE WITH RR USE AND KEEP EXCLUSIVE LOCKS";
	}

	@Override
	public String getDatabaseName() {
		return "Db2";
	}

	@Override
	public int getMaxNameLength() {
		return 128;
	}

	/**
	 * @implNote A quarter of the page size including the overhead of the columns, see "SQL and XML
	 *           limits" of the <i>Db2</i> documentation. The default page size is 4 KB, a database
	 *           with 32 KB pages has a limit of 8192 bytes.
	 */
	@Override
	protected long defaultMaxIndexSize() {
		return 1024 - INDEX_OVERHEAD;
	}

	@Override
	protected int getBytesPerCharacter(boolean binary) {
		return binary ? 1 : BYTES_PER_CHARACTER;
	}

	@Override
	public String nullSpec() {
		return "DEFAULT NULL";
	}

	@Override
	public String renameTable(String tableName, String newName) {
		return "RENAME TABLE " + tableRef(tableName) + " TO " + tableRef(newName);
	}

	@Override
	public String tablePattern(String tableName) {
		return tableName.toUpperCase();
	}

	@Override
	public DBType analyzeSqlType(int sqlType, String sqlTypeName, int size, int scale) {
		switch (sqlType) {
			case Types.REAL:
				return DBType.FLOAT;
			default:
				return super.analyzeSqlType(sqlType, sqlTypeName, size, scale);
		}
	}

	@Override
	protected Format getBlobFormat() {
		return DB2BlobFormat.INSTANCE;
	}

	@Override
	protected Format getDateTimeFormat() {
		return dateFormat("'TIMESTAMP ('''yyyy-MM-dd-HH.mm.ss.SSS000'')");
	}

	@Override
	public boolean supportsTransactionalDDL() {
		return true;
	}

}
