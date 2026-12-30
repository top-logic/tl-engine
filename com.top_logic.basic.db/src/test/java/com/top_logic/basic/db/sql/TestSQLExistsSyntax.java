/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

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
 * Tests the SQL generated for {@link SQLExists} in the dialects of the supported databases.
 */
@SuppressWarnings("javadoc")
public class TestSQLExistsSyntax extends BasicTestCase {

	public void testMSSQL() {
		assertExists(MSSQLHelper.Config.class, MSSQLHelper.class);
	}

	public void testH2() {
		assertExists(H2Helper.Config.class, H2Helper.class);
	}

	public void testMySQL() {
		assertExists(MySQLHelper.Config.class, MySQLHelper.class);
	}

	public void testPostgreSQL() {
		assertExists(PostgreSQLHelper.Config.class, PostgreSQLHelper.class);
	}

	public void testOracle() {
		assertExists(Oracle12Helper.Config.class, Oracle12Helper.class);
	}

	public void testDB2() {
		assertExists(DB2Helper.Config.class, DB2Helper.class);
	}

	private static void assertExists(Class<? extends DBHelper.Config> configType,
			Class<? extends DBHelper> dialectClass) {
		DBHelper dialect = dialect(configType, dialectClass);

		String t = dialect.tableRef("t");
		String s = dialect.tableRef("s");
		String a = dialect.columnRef("A");
		String b = dialect.columnRef("B");

		assertEquals(
			"SELECT " + t + "." + a + " FROM " + dialect.tableRef("TAB") + " " + t
				+ " WHERE NOT (EXISTS (SELECT " + s + "." + a + " FROM " + dialect.tableRef("SUB") + " " + s
				+ " WHERE (" + s + "." + a + " = " + t + "." + a + ") AND (" + s + "." + b + " = ?)))",
			query(
				parameters(parameterDef(DBType.LONG, "p")),
				select(
					columns(columnDef(column("t", "A"))),
					table("TAB", "t"),
					not(exists(subSelect(eqSQL(column("s", "B"), parameter(DBType.LONG, "p")))))))
						.toSql(dialect).toString());
	}

	private static SQLSelect subSelect(SQLExpression filter) {
		return select(
			columns(columnDef(column("s", "A"))),
			table("SUB", "s"),
			and(eqSQL(column("s", "A"), column("t", "A")), filter));
	}

	/**
	 * A set parameter within the sub-query prevents creating a statement before its value is known.
	 */
	public void testSetParameterInSubQuery() {
		assertBindsSetParameter(exists(subSelect(inSetParameter("s"))));
	}

	/**
	 * Same as {@link #testSetParameterInSubQuery()} for a sub-query that provides the values of a
	 * set.
	 */
	public void testSetParameterInSelectedSet() {
		assertBindsSetParameter(inSetSelect(column("t", "A"), subSelect(inSetParameter("s"))));
	}

	/**
	 * Same as {@link #testSetParameterInSubQuery()} for the argument of a function.
	 */
	public void testSetParameterInFunction() {
		assertBindsSetParameter(function(SQLFun.isTrue, inSetParameter("t")));
	}

	private static SQLExpression inSetParameter(String table) {
		return inSet(column(table, "B"), setParameter("p", DBType.INT));
	}

	private static void assertBindsSetParameter(SQLExpression filter) {
		CompiledStatement statement = query(
			parameters(setParameterDef("p", DBType.INT)),
			select(
				columns(columnDef(column("t", "A"))),
				table("TAB", "t"),
				filter))
					.toSql(dialect(H2Helper.Config.class, H2Helper.class));

		assertContains("\"B\" IN (1, 2)", statement.bind(Arrays.asList(1, 2)).toString());
	}

	/**
	 * Tuples are also replaced within the sub-query, if they are not supported by the database.
	 */
	public void testTupleInSubQuery() {
		SQLQuery<SQLSelect> query = query(
			select(
				columns(columnDef(column("t", "A"))),
				table("TAB", "t"),
				exists(subSelect(
					eqSQL(tuple(column("s", "A"), column("s", "B")), tuple(column("t", "A"), column("t", "B")))))));
		String sql = query.toSql(dialect(MSSQLHelper.Config.class, MSSQLHelper.class)).toString();
		assertFalse(sql, sql.contains(","));
	}

	/**
	 * The columns used in the sub-query are not skipped, when a statement is analyzed.
	 */
	public void testCollectColumns() {
		SQLExpression expr = not(exists(subSelect(literalTrueLogical())));

		List<String> columns = ColumnReferenceCollector.columnReferences(expr).stream()
			.map(c -> c.getTableAlias() + "." + c.getColumnName()).collect(Collectors.toList());
		assertEquals(set("s.A", "t.A"), toSet(columns));
	}

	private static DBHelper dialect(Class<? extends DBHelper.Config> configType,
			Class<? extends DBHelper> dialectClass) {
		DBHelper.Config config = TypedConfiguration.newConfigItem(configType);
		config.setImplementationClass(dialectClass);
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestSQLExistsSyntax.class));
	}

}
