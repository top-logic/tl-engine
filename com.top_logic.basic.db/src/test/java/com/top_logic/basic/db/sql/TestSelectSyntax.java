/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.util.Arrays;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.sql.DB2Helper;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.H2Helper;
import com.top_logic.basic.sql.MSSQLHelper;
import com.top_logic.basic.sql.MySQLHelper;
import com.top_logic.basic.sql.Oracle12Helper;
import com.top_logic.basic.sql.PostgreSQLHelper;

/**
 * Tests the SQL generated for a {@link SQLSelect} with a {@link SQLSelect#getLimit() limit}, with
 * {@link SQLSelect#getGroupBy() groups}, and with aggregating {@link SQLFun functions} in the dialects of
 * the supported databases.
 */
@SuppressWarnings("javadoc")
public class TestSelectSyntax extends BasicTestCase {

	private DBHelper _h2;

	private DBHelper _mySQL;

	private DBHelper _postgreSQL;

	private DBHelper _msSQL;

	private DBHelper _oracle;

	private DBHelper _db2;

	private DBHelper[] _all;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_h2 = dialect(H2Helper.Config.class, H2Helper.class);
		_mySQL = dialect(MySQLHelper.Config.class, MySQLHelper.class);
		_postgreSQL = dialect(PostgreSQLHelper.Config.class, PostgreSQLHelper.class);
		_msSQL = dialect(MSSQLHelper.Config.class, MSSQLHelper.class);
		_oracle = dialect(Oracle12Helper.Config.class, Oracle12Helper.class);
		_db2 = dialect(DB2Helper.Config.class, DB2Helper.class);
		_all = new DBHelper[] { _h2, _mySQL, _postgreSQL, _msSQL, _oracle, _db2 };
	}

	/** The first rows are requested. */
	public void testHead() {
		String select = "SELECT A FROM TAB ORDER BY A ASC";
		SQLSelect head = ordered(false, 0, 5);

		assertSQL(select + " LIMIT 5", head, _h2, _mySQL, _postgreSQL);
		assertSQL("SELECT TOP (5) A FROM TAB ORDER BY A ASC", head, _msSQL);
		assertSQL("SELECT * FROM (" + select + ") WHERE ROWNUM <= 5", head, _oracle);
		assertSQL(select + " FETCH FIRST 5 ROWS ONLY", head, _db2);
	}

	/** No row is requested. */
	public void testEmptyHead() {
		SQLSelect empty = ordered(false, 0, 0);

		assertSQL("SELECT A FROM TAB ORDER BY A ASC LIMIT 0", empty, _h2, _mySQL, _postgreSQL);
		assertSQL("SELECT TOP (0) A FROM TAB ORDER BY A ASC", empty, _msSQL);
	}

	/** A database that cannot skip rows delivers all rows up to the requested ones. */
	public void testRange() {
		SQLSelect range = ordered(false, 3, 5);

		assertSQL("SELECT A FROM TAB ORDER BY A ASC LIMIT 2 OFFSET 3", range, _h2, _postgreSQL);
		assertSQL("SELECT TOP (5) A FROM TAB ORDER BY A ASC", range, _msSQL);
		assertTrue(_postgreSQL.supportsLimitStart());
		assertFalse(_msSQL.supportsLimitStart());
		for (DBHelper dialect : _all) {
			assertTrue(dialect.supportsLimitStop());
		}
	}

	/** Only the first rows are skipped. */
	public void testTail() {
		SQLSelect tail = ordered(false, 3, -1);

		assertSQL("SELECT A FROM TAB ORDER BY A ASC OFFSET 3", tail, _postgreSQL);
		assertSQL("SELECT A FROM TAB ORDER BY A ASC", tail, _msSQL);
	}

	/** The limit applies to the distinct rows. */
	public void testDistinctHead() {
		SQLSelect distinct = ordered(true, 0, 5);

		assertSQL("SELECT DISTINCT A FROM TAB ORDER BY A ASC LIMIT 5", distinct, _h2, _mySQL, _postgreSQL);
		assertSQL("SELECT DISTINCT TOP (5) A FROM TAB ORDER BY A ASC", distinct, _msSQL);
	}

	/** An ordered sub-query is only valid in MS SQL Server, because it has a limit. */
	public void testLimitInSubQuery() {
		SQLSelect outer = select(columns(columnDef(column("s", "A"))), subQuery(ordered(false, 0, 5), "s"));

		assertSQL("SELECT s.A FROM (SELECT A FROM TAB ORDER BY A ASC LIMIT 5) s", outer, _h2, _mySQL, _postgreSQL);
		assertSQL("SELECT s.A FROM (SELECT TOP (5) A FROM TAB ORDER BY A ASC) s", outer, _msSQL);
	}

	/** The order and the limit of a union are those of the enclosing statement. */
	public void testLimitOfUnion() {
		SQLUnion union = union(Arrays.asList(
			select(columns(columnDef("A")), table("TAB")),
			select(columns(columnDef("A")), table("TAB"))));
		SQLSelect outer = select(false, columns(columnDef(column("u", "A"))), subQuery(union, "u"), SQLBoolean.TRUE,
			orders(order(false, column("u", "A"))), limit(literalInteger(0), literalInteger(5)));

		String from = "u.A FROM ((SELECT A FROM TAB) UNION (SELECT A FROM TAB)) u ORDER BY u.A ASC";
		assertSQL("SELECT " + from + " LIMIT 5", outer, _h2, _mySQL, _postgreSQL);
		assertSQL("SELECT TOP (5) " + from, outer, _msSQL);
	}

	public void testAggregation() {
		SQLSelect select = select(
			columns(
				columnDef(count(column("A")), "c"),
				columnDef(sum(column("A")), "s"),
				columnDef(avg(column("A")), "a")),
			table("TAB"));

		assertSQL("SELECT count(A) AS c, sum(A) AS s, avg(A) AS a FROM TAB", select, _all);
	}

	/** The sum of integers is computed in a type that is large enough. */
	public void testSumOfIntegers() {
		SQLSelect select = select(
			columns(columnDef(sum(cast(column("A"), DBType.DECIMAL, 31, 0, false)), "s")), table("TAB"));

		assertSQL("SELECT sum(CAST(A AS DECIMAL(31,0))) AS s FROM TAB", select, _all);
	}

	public void testGroupBy() {
		SQLSelect select = select(
			columns(columnDef(column("B")), columnDef(min(column("A")), "m")),
			table("TAB"),
			eqSQL(column("A"), literalInteger(1)),
			orders(order(false, column("B"))));
		select.setGroupBy(expressions(column("B"), column("C")));

		assertSQL("SELECT B, min(A) AS m FROM TAB WHERE A = ? GROUP BY B, C ORDER BY B ASC", select,
			_all);
	}

	/** Texts are grouped by their exact characters. */
	public void testGroupByExactText() {
		SQLSelect select = select(columns(columnDef(min(column("A")), "m")), table("TAB"));
		select.setGroupBy(expressions(exactText(column("B"))));

		String start = "SELECT min(A) AS m FROM TAB GROUP BY ";
		assertSQL(start + "CAST(B AS VARCHAR)", select, _h2);
		assertSQL(start + "CAST(B AS BINARY)", select, _mySQL);
		assertSQL(start + "B COLLATE C ", select, _postgreSQL);
		assertSQL(start + "CAST(B AS VARBINARY(MAX))", select, _msSQL);
		assertSQL(start + "STANDARD_HASH(B,'SHA256')", select, _oracle);
	}

	/** The groups are visited by the analysis of a statement. */
	public void testVisitGroupBy() {
		SQLSelect select = select(columns(columnDef(min(column("A")), "m")), table("TAB"));
		select.setGroupBy(expressions(column("B")));

		List<String> names = ColumnReferenceCollector.columnReferences(select).stream()
			.map(SQLColumnReference::getColumnName).toList();
		assertEquals(Arrays.asList("A", "B"), names);
	}

	private static SQLSelect ordered(boolean distinct, int startRow, int stopRow) {
		return select(distinct, columns(columnDef("A")), table("TAB"), SQLBoolean.TRUE,
			orders(order(false, column("A"))), limit(literalInteger(startRow), literalInteger(stopRow)));
	}

	/**
	 * @param expected
	 *        The SQL without quotes around names.
	 */
	private static void assertSQL(String expected, SQLSelect select, DBHelper... dialects) {
		for (DBHelper dialect : dialects) {
			String sql = query(parameters(), copy(select)).toSql(dialect).toString();
			assertEquals(dialect.getClass().getSimpleName(), expected,
				sql.replaceAll("[\"`\\[](\\w+)[\"`\\]]", "$1"));
		}
	}

	private static DBHelper dialect(Class<? extends DBHelper.Config> configType,
			Class<? extends DBHelper> dialectClass) {
		DBHelper.Config config = TypedConfiguration.newConfigItem(configType);
		config.setImplementationClass(dialectClass);
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestSelectSyntax.class));
	}

}
