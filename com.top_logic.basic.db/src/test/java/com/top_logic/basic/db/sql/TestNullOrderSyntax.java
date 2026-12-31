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
import com.top_logic.basic.sql.CollationHint;
import com.top_logic.basic.sql.DB2Helper;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.H2Helper;
import com.top_logic.basic.sql.MSSQLHelper;
import com.top_logic.basic.sql.MySQLHelper;
import com.top_logic.basic.sql.Oracle12Helper;
import com.top_logic.basic.sql.PostgreSQLHelper;

/**
 * Tests the SQL generated for the {@link SQLOrder#getNullOrder()} and a {@link SQLLimit} in the
 * dialects of the supported databases.
 */
@SuppressWarnings("javadoc")
public class TestNullOrderSyntax extends BasicTestCase {

	public void testMSSQL() {
		assertOrder(MSSQLHelper.Config.class, MSSQLHelper.class, "", "", "TOP (5) ");
	}

	public void testH2() {
		assertOrder(H2Helper.Config.class, H2Helper.class, "", " LIMIT 5");
	}

	public void testMySQL() {
		assertOrder(MySQLHelper.Config.class, MySQLHelper.class, "", " LIMIT 5");
	}

	public void testPostgreSQL() {
		assertOrder(PostgreSQLHelper.Config.class, PostgreSQLHelper.class, "", " LIMIT 5");
	}

	public void testOracle() {
		assertOrder(Oracle12Helper.Config.class, Oracle12Helper.class, "SELECT * FROM (", ") WHERE ROWNUM <= 5");
		assertOrder(Oracle12Helper.Config.class, Oracle12Helper.class, "SELECT * FROM (", ") WHERE ROWNUM <= 0");
	}

	public void testDB2() {
		assertOrder(DB2Helper.Config.class, DB2Helper.class, "", " FETCH FIRST 5 ROWS ONLY");
	}

	private static void assertOrder(Class<? extends DBHelper.Config> configType,
			Class<? extends DBHelper> dialectClass, String prefix, String suffix) {
		assertOrder(configType, dialectClass, prefix, suffix, "");
	}

	/**
	 * @param prefix
	 *        The expected text before the statement.
	 * @param suffix
	 *        The expected text at the end of the statement. The number is the limit.
	 * @param columnPrefix
	 *        The expected text before the first column.
	 */
	private static void assertOrder(Class<? extends DBHelper.Config> configType,
			Class<? extends DBHelper> dialectClass, String prefix, String suffix, String columnPrefix) {
		DBHelper.Config config = TypedConfiguration.newConfigItem(configType);
		config.setImplementationClass(dialectClass);
		DBHelper dialect = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);

		int limit = suffix.endsWith("0") ? 0 : 5;
		String a = dialect.columnRef("A");
		assertEquals(
			prefix + "SELECT " + columnPrefix + a + " FROM " + dialect.tableRef("TAB") + " ORDER BY "
				+ "CASE WHEN ((" + a + ") IS NULL) THEN 1 ELSE 0 END ASC, " + a + " DESC, "
				+ "CASE WHEN ((" + a + ") IS NULL) THEN 0 ELSE 1 END ASC, " + a + " ASC, "
				+ a + " ASC, " + dialect.columnRef("B") + " DESC" + suffix,
			query(parameters(),
				copy(select(false, columns(columnDef("A")), table("TAB"), SQLBoolean.TRUE,
					orders(
						order(true, NullOrder.LAST, CollationHint.NONE, column("A")),
						order(false, NullOrder.FIRST, CollationHint.NONE, column("A")),
						order(false, column("A")),
						// Nothing to separate.
						order(true, NullOrder.LAST, CollationHint.NONE, notNullColumn(NO_TABLE_ALIAS, "B"))),
					limit(literalInteger(0), literalInteger(limit))))).toSql(dialect).toString());
	}

	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestNullOrderSyntax.class));
	}

}
