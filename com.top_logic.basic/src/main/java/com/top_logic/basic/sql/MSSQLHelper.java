/*
 * SPDX-FileCopyrightText: 2004 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sql;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.text.Format;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;


/**
 * Database Helper for Microsoft SQL Server.
 * 
 * @author    <a href="mailto:kha@top-logic.com">kha</a>
 */
public class MSSQLHelper extends DBHelper {

	private static final int DATETIME = -151;

	/**
	 * Configuration options for {@link MSSQLHelper}.
	 */
	public interface Config extends DBHelper.Config {

		/**
		 * @see #getEnableRowVersioning()
		 */
		String ENABLE_ROW_VERSIONING = "enable-row-versioning";

		/**
		 * Whether to switch on the database option <code>READ_COMMITTED_SNAPSHOT</code> at startup,
		 * if it is off.
		 * 
		 * <p>
		 * With this option, a reader sees the last committed state of a row that another transaction
		 * is changing. Without it, the reader waits until that transaction has ended.
		 * </p>
		 * 
		 * <p>
		 * Switching the option on requires that the database user is member of the role
		 * <code>db_owner</code> and that no other connection to the database is open. If the option
		 * is off and is not switched on, the log contains the command an administrator has to execute
		 * once.
		 * </p>
		 */
		@Name(ENABLE_ROW_VERSIONING)
		@BooleanDefault(true)
		boolean getEnableRowVersioning();
	}

	/**
	 * Creates a {@link MSSQLHelper} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public MSSQLHelper(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * Ensures that readers see the last committed state instead of waiting for writing transactions.
	 * 
	 * <p>
	 * A failure is logged, but does not prevent the application from starting: Without row
	 * versioning, readers wait, but read nothing wrong.
	 * </p>
	 * 
	 * @see Config#getEnableRowVersioning()
	 */
	@Override
	public void prepareDatabase(PooledConnection connection) throws SQLException {
		String enableCommand = enableRowVersioningCommand(connection.getCatalog());
		try {
			if (isRowVersioningEnabled(connection)) {
				return;
			}
			if (!((Config) getConfig()).getEnableRowVersioning()) {
				Logger.warn("The database option READ_COMMITTED_SNAPSHOT is off and the configuration option '"
					+ Config.ENABLE_ROW_VERSIONING + "' prevents switching it on. " + administratorHint(enableCommand),
					MSSQLHelper.class);
				return;
			}
			enableRowVersioning(connection, enableCommand);
			Logger.info("Switched on the database option READ_COMMITTED_SNAPSHOT.", MSSQLHelper.class);
		} catch (SQLException ex) {
			Logger.error("Failed to switch on the database option READ_COMMITTED_SNAPSHOT. "
				+ administratorHint(enableCommand) + " Cause: " + ex.getMessage(), ex, MSSQLHelper.class);
		}
	}

	private static boolean isRowVersioningEnabled(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery(
					"SELECT is_read_committed_snapshot_on FROM sys.databases WHERE database_id = DB_ID()")) {
			return result.next() && result.getBoolean(1);
		}
	}

	/**
	 * Executes the given command outside of a transaction, as MS SQL Server requires it.
	 * 
	 * <p>
	 * MS SQL Server refuses the command while there is another connection to the database, even if
	 * that connection is idle.
	 * </p>
	 */
	private static void enableRowVersioning(PooledConnection connection, String enableCommand) throws SQLException {
		// The pooled connection itself does not allow to change its auto-commit state.
		Connection dbConnection = connection.unwrap(Connection.class);
		boolean autoCommitBefore = dbConnection.getAutoCommit();
		dbConnection.setAutoCommit(true);
		try (Statement statement = dbConnection.createStatement()) {
			// Fail instead of waiting until all other connections are closed.
			statement.execute(enableCommand + " WITH NO_WAIT");
		} finally {
			dbConnection.setAutoCommit(autoCommitBefore);
		}
	}

	private static String enableRowVersioningCommand(String databaseName) {
		return "ALTER DATABASE [" + databaseName.replace("]", "]]") + "] SET READ_COMMITTED_SNAPSHOT ON";
	}

	private static String administratorHint(String enableCommand) {
		return "Until it is on, reading requests wait for writing transactions. "
			+ "An administrator must execute the following command once, while the application is "
			+ "stopped and no other connection to the database is open: "
			+ enableCommand + ";";
	}

    @Override
    protected void appendBooleanType(Appendable result, boolean mandatory) throws IOException {
    	if (mandatory) {
    		result.append("BIT");
    	} else {
    		result.append("TINYINT");
    	}
    }
    
    @Override
    protected void appendFloatType(Appendable result, boolean mandatory) throws IOException {
    	result.append("FLOAT(24)");
    }
    
    @Override
    protected void appendDoubleType(Appendable result, boolean mandatory) throws IOException {
    	result.append("FLOAT(53)");  
    }
    
	@Override
	public boolean supportsUnicodeSupplementaryCharacters() {
		return false;
	}

    @Override
    protected void appendCharType(Appendable result, boolean mandatory, boolean binary, boolean castContext) throws IOException {
    	result.append(binary ? "CHAR" : "NCHAR");
    	size(result, 1);
    	
		if (!castContext) {
			appendCollationDefinition(result, binary);
		}
    }
    
    @Override
    protected void appendStringType(Appendable result, String columnName, long size, boolean mandatory, boolean binary, boolean castContext) throws IOException {
    	if (binary) {
    		result.append("VARCHAR");
    		if (size > 0 && size <= 8000) {
    			size(result, size);
    		} else {
    			result.append("(max)");
    		}
    	} else {
    		result.append("NVARCHAR");
    		if (size > 0 && size <= 4000) {
    			size(result, size);
    		} else {
    			result.append("(max)");
    		}
    	}
		if (!castContext) {
			appendCollationDefinition(result, binary);
		}
    }
    
	private void appendCollationDefinition(Appendable result, boolean binary) throws IOException {
		if (binary) {
    		result.append(" COLLATE Latin1_General_BIN2");
    	} else {
    		result.append(" COLLATE Latin1_General_CI_AS");
    	}
    }
    
    @Override
    protected void appendClobType(Appendable result, String columnName, long size, boolean mandatory, boolean binary, boolean castContext) throws IOException {
    	appendStringType(result, columnName, size, mandatory, binary, castContext);
    }
    
    @Override
    protected void appendDateType(Appendable result, boolean mandatory) throws IOException {
    	// Since MSSQL 2008:
    	//
    	// result.append("DATE");
    	appendDateTimeType(result, mandatory);
    }
    
    @Override
    public DBType analyzeSqlType(int sqlType, String sqlTypeName, int size, int scale) {
    	switch (sqlType) {
    	case Types.REAL: 
    	case Types.DOUBLE: 
    	case Types.FLOAT: 
			if (size <= 24) {
				return DBType.FLOAT;
			} else {
				return DBType.DOUBLE;
			}
		
		default:
			return super.analyzeSqlType(sqlType, sqlTypeName, size, scale);
    	}
    }
    
    @Override
    public boolean analyzeSqlTypeBinary(int sqlType, String sqlTypeName, int size, int octetSize) {
    	switch (sqlType) {
    	case Types.NCHAR:
    	case Types.NVARCHAR:
    		return false;
    	case Types.CHAR: 
    		return sqlTypeName.toUpperCase().equals("CHAR");
    	case Types.VARCHAR: 
    		return sqlTypeName.toUpperCase().startsWith("VARCHAR");
    	}
    	return super.analyzeSqlTypeBinary(sqlType, sqlTypeName, size, octetSize);
    }
    
    @Override
    protected void internalAppendCollatedExpression(Appendable buffer, String sqlExpression, CollationHint collationHint) throws IOException {
    	super.internalAppendCollatedExpression(buffer, sqlExpression, collationHint);
    	switch (collationHint) {
    	case NONE: 
    		break;
    	case BINARY:
    		appendCollationDefinition(buffer, true);
    		break;
    	case NATURAL:
    		appendCollationDefinition(buffer, false);
    		break;
    	}
    }
    
	@Override
	protected void internalAppendCastExpression(Appendable buffer, String sqlExpression, DBType dbType, long size,
			int precision, boolean binary) throws IOException {
		super.internalAppendCastExpression(buffer, sqlExpression, dbType, size, precision, binary);
		switch (dbType) {
			case CHAR:
			case STRING:
			case CLOB:
				appendCollationDefinition(buffer, binary);
				break;
			default:
				// Only a text has a collation.
		}
	}

    /**
     * Care about some types special for MS-SQLServer.
     */
    @Override
	protected String internalGetDBType(int sqlType, boolean binary) {
        switch (sqlType) {
            case Types.BIT:             return "BIT";
			case Types.BOOLEAN:
				throw new UnreachableAssertion(
					"Type BOOLEAN depends on 'mandatory'. It is processed in appendBooleanType");
            case Types.TINYINT:         return "TINYINT";
            case Types.SMALLINT:        return "SMALLINT";
            case Types.INTEGER:         return "INTEGER";
            case Types.BIGINT:          return "BIGINT";
            case Types.FLOAT:           return "FLOAT(24)";
            case Types.REAL:            return "REAL";   
            case Types.DOUBLE:          return "FLOAT(53)";  
            case Types.NUMERIC:         return "DECIMAL";
            case Types.DECIMAL:         return "DECIMAL";
            case Types.NCHAR:           /* Intentional fall-through */
            case Types.CHAR:
            case Types.NVARCHAR:        /* Intentional fall-through */
            case Types.VARCHAR:
            case Types.LONGNVARCHAR:    /* Intentional fall-through */
            case Types.LONGVARCHAR:     return binary ? "VARCHAR" : "NVARCHAR";
            case Types.NCLOB:           /* Intentional fall-through */
            case Types.CLOB:            return binary ? "TEXT" : "NTEXT";
            case Types.DATE:            return "DATETIME";
            case Types.TIME:            return "DATETIME";
            case Types.TIMESTAMP:       return "DATETIME";
            case Types.BINARY:          return "BINARY";
            case Types.VARBINARY:       return "VARBINARY(MAX)";
            case Types.LONGVARBINARY:   return "VARBINARY(MAX)";
            case Types.BLOB:            return "VARBINARY(MAX)";
            default: 
            	throw new IllegalArgumentException("Undefined SQL type '" + sqlType + "'.");
        }
    }

    /**
     * Return if some type needs a size.
     * 
     * This implemtantion currently was tested with <i>MySQL</i> and MSSQL.
     * 
     * @param   sqlType a type as defined in java.sql.Types
     * @return  true when size is needed.
     */
    @Override
	public boolean noSize(DBType sqlType) {

        switch (sqlType) {
			case BOOLEAN:
			case BYTE:
			case SHORT:
			case INT:
			case LONG:
			case ID:
			case CLOB:
			case DATE:
			case TIME:
			case FLOAT:
			case DOUBLE:
			case DATETIME:
				return true;
			case BLOB:
			case CHAR:
			case DECIMAL:
			case STRING:
				return false;
        }
		return super.noSize(sqlType);
    }
    
	@Override
	public void onUpdate(Appendable buffer, DBConstraintType onDelete) throws IOException {
		if (onDelete == DBConstraintType.RESTRICT) {
			// This is the default and cannot explicitly be given as option.
			return;
		}

		super.onUpdate(buffer, onDelete);
	}

	@Override
	protected String toSql(DBConstraintType constraintType) {
		switch (constraintType) {
			case RESTRICT:
				return "NO ACTION";
			default:
				return super.toSql(constraintType);
		}
	}

    /** 
     * Indicates whether <code>setObject()</code> will allow null-values.
     * 
     * The driver 
     */
    @Override
	public boolean supportNullInSetObject() {
        return false;    // let's hope for the best
    }
    /**
     * Ignore the given table name as reseververd for System usage.
     * 
     * This is a woraround for drivers not implementing {@link DatabaseMetaData#getTables(java.lang.String, java.lang.String, java.lang.String, java.lang.String[])} 
     * correcty. (as of now MSSQL)
     */
	@Override
	public boolean isSystemTable(String aTableName) {
        if ("dtproperties".equals(aTableName)) {
            return true;
        }
        return super.isSystemTable(aTableName);
	}
    
    /** 
     * Return true when there is a chance that a retry of statemets will succeed.
     * 
     * @param sqlX the Exception for an SQLStatement we may retry.
     */
	@Override
	public boolean canRetry(SQLException sqlX) {
        String theState = sqlX.getSQLState();
        int errorCode = sqlX.getErrorCode();
		if ("HY010".equals(theState) // Invalid state, the Connection object is closed.
         || "08S01".equals(theState) // I/O Error: Stream 1 attempting to read when no request has been sent
         || (errorCode == 1205) // Deadlock
         || (theState == null) //MSSQL driver does not use state or error code in case of closed connection 
        ) {
            return true;
        }
		Logger.info("Can not retry code:" + errorCode 
                              + " state:" + theState, sqlX, this);
		return false;
	}
    
	/**
	 * MS SQL Server drops a primary key by the name of its constraint.
	 */
	@Override
	public String dropPrimaryKey(String tableName, String constraintName) {
		return alterTable(tableName) + "DROP CONSTRAINT " + columnRef(constraintName);
	}

	/**
	 * MS SQL Server renames a table with the stored procedure <code>sp_rename</code>.
	 */
	@Override
	public String renameTable(String tableName, String newName) {
		return "EXEC sp_rename " + columnRef(tableName) + ", " + columnRef(newName);
	}

    /**
     * Overwritten to get the correct MSSQL drop index statement.
	 */
	@Override
	public void appendDropIndex(Appendable sql, String idxName, String tableName) throws IOException {
		sql.append("DROP INDEX ");
		sql.append(tableRef(tableName));
		sql.append('.');
		sql.append(columnRef(idxName));
	}
    
	@Override
	public String forUpdate1() {
		return " WITH (UPDLOCK)";
	}
	
	@Override
	protected boolean internalPing(Connection connection) throws SQLException {
		return internalPing(connection, "SELECT " + fnNow());
	}

	@Override
	public String getDatabaseName() {
		return "SQL Server";
	}

	@Override
	public int getMaxNameLength() {
		return 128;
	}

	/**
	 * @implNote Limit of a nonclustered index since <i>SQL Server 2016</i>, see "Maximum capacity
	 *           specifications for SQL Server". An index with larger columns can be created, but
	 *           storing a longer value fails.
	 */
	@Override
	protected long defaultMaxIndexSize() {
		return 1700;
	}

	@Override
	protected int getBytesPerCharacter(boolean binary) {
		return binary ? 1 : 2;
	}

	@Override
	public String columnRef(String columnName) {
		StringBuilder b = new StringBuilder(columnName.length() + 2);
		b.append('"');
		b.append(columnName);
		b.append('"');
		return b.toString();
	}

	/**
	 * @implNote Skipping rows (<code>OFFSET ... FETCH</code>) requires an <code>ORDER BY</code>
	 *           clause in <i>MS SQL Server</i>. A statement without order would be invalid, if it
	 *           used this syntax.
	 */
	@Override
	public boolean supportsLimitStart() {
		return false;
	}

	@Override
	public boolean supportsLimitStop() {
		return true;
	}

	@Override
	public StringBuilder limitColumns(StringBuilder sql, int startRow, int stopRow) {
		if (stopRow >= 0) {
			sql.append("TOP (");
			sql.append(stopRow);
			sql.append(") ");
		}
		return sql;
	}

	/**
	 * @implNote <code>LEN</code> ignores trailing blanks in <i>MS SQL Server</i>. Each Java
	 *           character occupies two bytes in an <code>NVARCHAR</code> value.
	 */
	@Override
	public String fnStringLength(String expr) {
		return "(DATALENGTH(CAST(" + expr + " AS NVARCHAR(MAX))) / 2)";
	}

	/**
	 * @implNote The comparison of two texts ignores trailing blanks in <i>MS SQL Server</i>, even
	 *           with a binary collation.
	 */
	@Override
	public String fnExactText(String expr) {
		return "CAST(" + expr + " AS VARBINARY(MAX))";
	}

	@Override
	protected Format getBlobFormat() {
		return MSSQLBlobFormat.INSTANCE;
	}

	@Override
	protected Format getBooleanFormat() {
		return BooleanAsBitFormat.INSTANCE;
	}

	@Override
	protected DBType fromProprietarySqlType(int sqlType) {
		switch (sqlType) {
			case DATETIME:
				return DBType.DATETIME;
		}
		return super.fromProprietarySqlType(sqlType);
	}

	@Override
	protected Format getLiteralFormat(DBType dbType) {
		switch (dbType) {
			case BYTE:
				return MSSQLByteFormat.INSTANCE;
			default:
				return super.getLiteralFormat(dbType);
		}
	}

	@Override
	protected Format getDateTimeFormat() {
		return dateFormat("''yyyy-MM-dd'T'HH:mm:ss.SSS''");
	}

	@Override
	protected void internalEscape(Appendable out, String str) throws IOException {
		// Need transformation to convert char to nvarchar
		// https://docs.microsoft.com/en-us/sql/t-sql/data-types/nchar-and-nvarchar-transact-sql
		out.append('N');
		super.internalEscape(out, str);
	}

	@Override
	public String fnCurrDate() {
		// Using {fn CURRDATE()} leads to:
		/* Bei der Konvertierung eines char-Datentyps in einen datetime-Datentyp liegt der
		 * datetime-Wert außerhalb des gültigen Bereichs. */
		return "CAST(GETDATE() AS DATETIME)";
	}

	@Override
	public void appendChangeColumnName(Appendable result, String tableName, DBType sqlType, String columnName, String newName,
			long size, int precision, boolean mandatory, boolean binary) throws IOException {
		result.append("EXEC sp_rename ");
		result.append(columnRef(tableName + "." + columnName));
		result.append(", ");
		result.append(columnRef(newName));
		result.append(", 'COLUMN'");
	}

	/**
	 * @implNote MS SQL Server does not change the type of a column that is part of an index
	 *           (error 5074). Therefore, the indexes containing the column are dropped before and
	 *           re-created with their original definition after changing the type. The index
	 *           definitions are read from the system catalog. Indexes backing a primary key or
	 *           unique constraint are not handled, changing the type of such a column still fails.
	 *           Since DDL statements are transactional in MS SQL Server, a failure rolls back all
	 *           changes.
	 *
	 * @see com.top_logic.basic.sql.DBHelper#appendChangeColumnType(java.lang.Appendable,
	 *      String, com.top_logic.basic.sql.DBType, java.lang.String, String, long, int,
	 *      boolean, boolean)
	 */
	@Override
	public void appendChangeColumnType(Appendable result, String tableName, DBType sqlType, String columnName, String newName,
			long size, int precision, boolean mandatory, boolean binary) throws IOException {
		String indexColumns =
			"FROM sys.index_columns ic JOIN sys.columns c ON c.object_id = ic.object_id AND c.column_id = ic.column_id "
				+ "WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id ";
		String indexes =
			"FROM sys.indexes i "
				+ "WHERE i.object_id = OBJECT_ID(" + escapeToString(tableRef(tableName)) + ") "
				+ "AND i.type IN (1, 2) AND i.is_primary_key = 0 AND i.is_unique_constraint = 0 "
				+ "AND EXISTS (SELECT 1 " + indexColumns + "AND c.name = " + escapeToString(columnName) + ") ";
		String indexTable =
			"QUOTENAME(OBJECT_SCHEMA_NAME(i.object_id)) + N'.' + QUOTENAME(OBJECT_NAME(i.object_id))";

		result.append("DECLARE @tl_drop NVARCHAR(MAX); ");
		result.append("DECLARE @tl_create NVARCHAR(MAX); ");

		result.append("SET @tl_drop = (SELECT N'DROP INDEX ' + QUOTENAME(i.name) + N' ON ' + ");
		result.append(indexTable);
		result.append(" + N'; ' ");
		result.append(indexes);
		result.append("FOR XML PATH(''), TYPE).value('.', 'NVARCHAR(MAX)'); ");

		result.append("SET @tl_create = (SELECT N'CREATE ' ");
		result.append("+ CASE WHEN i.is_unique = 1 THEN N'UNIQUE ' ELSE N'' END ");
		result.append("+ i.type_desc COLLATE DATABASE_DEFAULT + N' INDEX ' + QUOTENAME(i.name) + N' ON ' + ");
		result.append(indexTable);
		result.append(" + N' (' + STUFF((SELECT N', ' + QUOTENAME(c.name) ");
		result.append("+ CASE WHEN ic.is_descending_key = 1 THEN N' DESC' ELSE N'' END ");
		result.append(indexColumns);
		result.append("AND ic.is_included_column = 0 ORDER BY ic.key_ordinal ");
		result.append("FOR XML PATH(''), TYPE).value('.', 'NVARCHAR(MAX)'), 1, 2, N'') + N')' ");
		result.append("+ ISNULL(N' INCLUDE (' + STUFF((SELECT N', ' + QUOTENAME(c.name) ");
		result.append(indexColumns);
		result.append("AND ic.is_included_column = 1 ORDER BY ic.index_column_id ");
		result.append("FOR XML PATH(''), TYPE).value('.', 'NVARCHAR(MAX)'), 1, 2, N'') + N')', N'') ");
		result.append("+ ISNULL(N' WHERE ' + i.filter_definition, N'') + N'; ' ");
		result.append(indexes);
		result.append("ORDER BY i.type ");
		result.append("FOR XML PATH(''), TYPE).value('.', 'NVARCHAR(MAX)'); ");

		result.append("IF @tl_drop IS NOT NULL EXEC sp_executesql @tl_drop; ");
		result.append(alterTable(tableName));
		result.append("ALTER COLUMN ");
		result.append(columnRef(columnName));
		result.append(" ");
		appendDBType(result, sqlType, columnName, size, precision, mandatory, binary);
		result.append("; ");
		result.append("IF @tl_create IS NOT NULL EXEC sp_executesql @tl_create;");
	}

	/**
	 * The given value as SQL string literal.
	 */
	private String escapeToString(String value) throws IOException {
		StringBuilder result = new StringBuilder();
		internalEscape(result, value);
		return result.toString();
	}

	@Override
	public void appendChangeMandatory(Appendable result, String tableName, DBType sqlType, String columnName, String newName,
			long size, int precision, boolean mandatory, boolean binary) throws IOException {
		result.append(alterTable(tableName));
		result.append("ALTER COLUMN ");
		result.append(columnRef(columnName));
		result.append(" ");
		appendDBType(result, sqlType, columnName, size, precision, mandatory, binary);
	}

	@Override
	public boolean supportsTransactionalDDL() {
		return true;
	}

}
