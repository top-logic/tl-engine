/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sql;

import java.sql.Types;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

/**
 * Test of {@link OracleHelper#analyzeSqlType(int, String, int, int)}.
 *
 * <p>
 * The types are those reported by the driver for a column. The test needs no database.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestOracleColumnTypes extends TestCase {

	private static final String NUMBER = "NUMBER";

	private final DBHelper _sql = DBHelper.createDefaultInstance(Oracle12Helper.class);

	/** The type of a column with an integer type is the one it was created with. */
	public void testIntegerTypes() {
		assertCreatedType(DBType.BOOLEAN);
		assertCreatedType(DBType.BYTE);
		assertCreatedType(DBType.SHORT);
		assertCreatedType(DBType.INT);
		assertCreatedType(DBType.LONG);
	}

	private void assertCreatedType(DBType type) {
		StringBuilder definition = new StringBuilder();
		_sql.appendDBType(definition, type, "C", 0, 0, true, false);
		String sql = definition.toString();
		String prefix = NUMBER + "(";
		assertTrue(sql, sql.startsWith(prefix));
		int size = Integer.parseInt(sql.substring(prefix.length(), sql.indexOf(')')));

		assertNumber(type, size, 0);
	}

	public void testDecimal() {
		assertNumber(DBType.DECIMAL, 7, 2);
		assertNumber(DBType.DECIMAL, 38, 0);
	}

	/** A number without precision and scale is reported with a negative scale. */
	public void testNumberWithoutPrecision() {
		assertEquals(DBType.DOUBLE, _sql.analyzeSqlType(Types.NUMERIC, NUMBER, 0, -127));
	}

	private void assertNumber(DBType expected, int size, int scale) {
		assertEquals(expected, _sql.analyzeSqlType(Types.NUMERIC, NUMBER, size, scale));
		assertEquals(expected, _sql.analyzeSqlType(Types.DECIMAL, NUMBER, size, scale));
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(TestOracleColumnTypes.class);
	}

}
