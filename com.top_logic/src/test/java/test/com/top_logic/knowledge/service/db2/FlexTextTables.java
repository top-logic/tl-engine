/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Assert;

import com.top_logic.basic.TLID;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.sql.SQLStatement;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;

/**
 * Access to the tables of dynamic attribute values for tests of migrations that depend on the size
 * of the text column.
 */
public class FlexTextTables {

	/**
	 * Brings the given table to the layout with a small text column: texts from the size of the
	 * column on are stored in the column for long texts.
	 *
	 * @param size
	 *        The size of the text column.
	 */
	public static void narrow(ConnectionPool pool, String tableName, int size) throws SQLException {
		execute(pool, update(table(tableName),
			and(
				eqSQL(column(AbstractFlexDataManager.DATA_TYPE_DBNAME),
					literal(DBType.INT, AbstractFlexDataManager.STRING_TYPE)),
				ge(stringLength(column(AbstractFlexDataManager.VARCHAR_DATA_DBNAME)), literalInteger(size))),
			columnNames(AbstractFlexDataManager.CLOB_DATA_DBNAME, AbstractFlexDataManager.VARCHAR_DATA_DBNAME,
				AbstractFlexDataManager.DATA_TYPE_DBNAME),
			expressions(column(AbstractFlexDataManager.VARCHAR_DATA_DBNAME), literalNull(DBType.STRING),
				literal(DBType.INT, AbstractFlexDataManager.CLOB_TYPE))));
		execute(pool, modifyColumnType(table(tableName), AbstractFlexDataManager.VARCHAR_DATA_DBNAME,
			DBType.STRING, false, false, size, 0));
	}

	/**
	 * Executes the given statement in a transaction of its own.
	 *
	 * @return The number of affected rows.
	 */
	public static int execute(ConnectionPool pool, SQLStatement statement) throws SQLException {
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			int result = query(statement).toSql(connection.getSQLDialect()).executeUpdate(connection);
			connection.commit();
			return result;
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * The size of the regular text column of the given table in characters.
	 */
	public static long textColumnSize(ConnectionPool pool, String tableName) throws SQLException {
		for (DBColumn column : DBSchemaUtils
			.extractTable(pool, DBSchemaFactory.createDBSchema(), tableName).getColumns()) {
			if (AbstractFlexDataManager.VARCHAR_DATA_DBNAME.equalsIgnoreCase(column.getDBName())) {
				return pool.getSQLDialect().analyzeStringSize(column.getSize(), false);
			}
		}
		throw new AssertionError("No text column in table '" + tableName + "'.");
	}

	/**
	 * All values of all rows of the given table in the order of the primary key.
	 */
	public static List<List<Object>> rows(ConnectionPool pool, String tableName) throws SQLException {
		PooledConnection connection = pool.borrowReadConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			List<DBColumn> columns = DBSchemaUtils
				.extractTable(connection, DBSchemaFactory.createDBSchema(), tableName).getColumns();
			String query = "SELECT * FROM " + sql.tableRef(tableName) + " ORDER BY "
				+ sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + ", "
				+ sql.columnRef(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + ", "
				+ sql.columnRef(BasicTypes.REV_MAX_DB_NAME);
			List<List<Object>> result = new ArrayList<>();
			try (PreparedStatement statement = connection.prepareStatement(query);
					ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					List<Object> row = new ArrayList<>();
					for (int n = 0; n < columns.size(); n++) {
						row.add(sql.mapToJava(rows, n + 1, columns.get(n).getType()));
					}
					result.add(row);
				}
			}
			return result;
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Checks the type and the text columns of the only value of an attribute of the given object.
	 *
	 * @param dataType
	 *        The expected value of {@link AbstractFlexDataManager#DATA_TYPE}.
	 * @param varcharData
	 *        The expected value of the regular text column.
	 * @param clobData
	 *        The expected value of the column for long texts.
	 */
	public static void assertText(ConnectionPool pool, String tableName, TLID id, String attribute, byte dataType,
			String varcharData, String clobData) throws SQLException {
		PooledConnection connection = pool.borrowReadConnection();
		try (ResultSet row = query(
			select(
				columns(
					columnDef(AbstractFlexDataManager.DATA_TYPE_DBNAME),
					columnDef(AbstractFlexDataManager.VARCHAR_DATA_DBNAME),
					columnDef(AbstractFlexDataManager.CLOB_DATA_DBNAME)),
				table(tableName),
				and(
					eqSQL(column(AbstractFlexDataManager.IDENTIFIER_DBNAME), literalID(id)),
					eqSQL(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), literalString(attribute)))))
						.toSql(connection.getSQLDialect()).executeQuery(connection)) {
			Assert.assertTrue("No value.", row.next());
			Assert.assertEquals(dataType, row.getByte(1));
			Assert.assertEquals(varcharData, row.getString(2));
			Assert.assertEquals(clobData, row.getString(3));
			Assert.assertFalse("More than one value.", row.next());
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

}
