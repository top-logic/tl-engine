/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

import static com.top_logic.basic.db.sql.SQLFactory.*;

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
 * Tests the SQL generated for a {@link SQLSelect#forUpdate()} statement in the dialects of the
 * supported databases.
 */
@SuppressWarnings("javadoc")
public class TestSelectForUpdateSyntax extends BasicTestCase {

	private static final String NO_HINT = "";

	private static final String NO_CLAUSE = "";

	private static final String FOR_UPDATE = " FOR UPDATE";

	public void testMSSQL() {
		assertLock(" WITH (UPDLOCK)", NO_CLAUSE, MSSQLHelper.Config.class, MSSQLHelper.class);
	}

	public void testH2() {
		assertLock(NO_HINT, FOR_UPDATE, H2Helper.Config.class, H2Helper.class);
	}

	public void testMySQL() {
		assertLock(NO_HINT, FOR_UPDATE, MySQLHelper.Config.class, MySQLHelper.class);
	}

	public void testPostgreSQL() {
		assertLock(NO_HINT, FOR_UPDATE, PostgreSQLHelper.Config.class, PostgreSQLHelper.class);
	}

	public void testOracle() {
		assertLock(NO_HINT, FOR_UPDATE, Oracle12Helper.Config.class, Oracle12Helper.class);
	}

	public void testDB2() {
		assertLock(NO_HINT, " FOR UPDATE WITH RR USE AND KEEP EXCLUSIVE LOCKS", DB2Helper.Config.class,
			DB2Helper.class);
	}

	/**
	 * @param hint
	 *        The expected text directly after the table.
	 * @param clause
	 *        The expected text at the end of the statement.
	 */
	private static void assertLock(String hint, String clause, Class<? extends DBHelper.Config> configType,
			Class<? extends DBHelper> dialectClass) {
		DBHelper.Config config = TypedConfiguration.newConfigItem(configType);
		config.setImplementationClass(dialectClass);
		DBHelper dialect = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);

		String table = dialect.tableRef("TAB");
		String alias = dialect.tableRef("t");
		String column = dialect.columnRef("A");

		assertEquals(
			"SELECT " + alias + "." + column + " FROM " + table + " " + alias + hint + " WHERE " + alias + "." + column
				+ " = ?" + clause,
			query(
				parameters(parameterDef(DBType.LONG, "a")),
				select(
					columns(columnDef(column("t", "A"))),
					table("TAB", "t"),
					eqSQL(column("t", "A"), parameter(DBType.LONG, "a"))).forUpdate()).toSql(dialect).toString());

		assertEquals(
			"SELECT " + column + " FROM " + table + hint + " WHERE " + column + " = ? ORDER BY " + column + " DESC"
				+ clause,
			query(
				parameters(parameterDef(DBType.LONG, "a")),
				select(
					columns(columnDef("A")),
					table("TAB"),
					eqSQL(column("A"), parameter(DBType.LONG, "a")),
					orders(orderDescending(column("A")))).forUpdate()).toSql(dialect).toString());
	}

	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(
			new TestSuite(TestSelectForUpdateSyntax.class));
	}

}
