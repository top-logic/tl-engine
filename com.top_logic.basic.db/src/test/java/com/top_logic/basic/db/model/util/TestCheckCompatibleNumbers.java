/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.model.util;

import java.sql.Types;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.H2Helper;
import com.top_logic.basic.sql.Oracle12Helper;

/**
 * Test of {@link DBSchemaUtils#checkCompatible(Protocol, DBHelper, DBColumn, DBColumn, boolean)} for
 * columns with number types.
 * 
 * <p>
 * The test needs no database.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestCheckCompatibleNumbers extends TestCase {

	private static final DBHelper ORACLE = DBHelper.createDefaultInstance(Oracle12Helper.class);

	private static final DBHelper H2 = DBHelper.createDefaultInstance(H2Helper.class);

	public void testSmallerInteger() {
		assertDifferent(ORACLE, column(DBType.LONG, 0, 0), oracleNumber(11, 0));
		assertDifferent(ORACLE, column(DBType.INT, 0, 0), oracleNumber(6, 0));
	}

	/** E.g. the type <code>INT</code> of Oracle is a number with 38 digits. */
	public void testDecimalForInteger() {
		for (DBType type : List.of(DBType.BOOLEAN, DBType.BYTE, DBType.SHORT, DBType.INT, DBType.LONG)) {
			assertLarger(ORACLE, column(type, 0, 0), oracleNumber(38, 0));
		}
		assertDifferent(H2, column(DBType.LONG, 0, 0), column(DBType.DECIMAL, 18, 0));
		assertLarger(H2, column(DBType.LONG, 0, 0), column(DBType.DECIMAL, 19, 0));
		assertDifferent(H2, column(DBType.INT, 0, 0), column(DBType.DECIMAL, 20, 2));
	}

	/** Oracle reports an integer type for a decimal number without fraction. */
	public void testDecimalWithoutFraction() {
		for (int size : new int[] { 1, 3, 5, 7, 10, 11, 12, 20, 21, 38 }) {
			DBColumn definition = column(DBType.DECIMAL, size, 0);
			assertCompatible(ORACLE, definition, oracleNumber(size, 0), true);
			assertCompatible(ORACLE, definition, oracleNumber(38, 0), false);
		}
		assertDifferent(ORACLE, column(DBType.DECIMAL, 15, 0), oracleNumber(11, 0));
		assertDifferent(ORACLE, column(DBType.DECIMAL, 7, 2), oracleNumber(11, 0));

		assertLarger(H2, column(DBType.DECIMAL, 9, 0), column(DBType.INT, 0, 0));
		assertDifferent(H2, column(DBType.DECIMAL, 10, 0), column(DBType.INT, 0, 0));
	}

	public void testDecimal() {
		assertCompatible(ORACLE, column(DBType.DECIMAL, 7, 2), oracleNumber(7, 2), true);
		assertDifferent(ORACLE, column(DBType.DECIMAL, 8, 2), oracleNumber(7, 2));
		assertDifferent(ORACLE, column(DBType.DECIMAL, 7, 3), oracleNumber(7, 2));
	}

	/** The column extracted from an Oracle database for a column of type <code>NUMBER</code>. */
	private static DBColumn oracleNumber(int size, int scale) {
		DBType type = ORACLE.analyzeSqlType(Types.NUMERIC, "NUMBER", size, scale);
		return type == DBType.DECIMAL ? column(type, size, scale) : column(type, 0, 0);
	}

	private static DBColumn column(DBType type, int size, int precision) {
		DBColumn column = DBSchemaFactory.createColumn("C");
		column.setType(type);
		column.setSize(size);
		column.setPrecision(precision);
		return column;
	}

	/** The existing column can be used, but is reported by the strict comparison. */
	private static void assertLarger(DBHelper sql, DBColumn definition, DBColumn existing) {
		assertCompatible(sql, definition, existing, false);
		assertEquals(1, differences(sql, definition, existing, true).size());
	}

	private static void assertCompatible(DBHelper sql, DBColumn definition, DBColumn existing, boolean strict) {
		assertEquals(List.of(), differences(sql, definition, existing, strict));
	}

	private static void assertDifferent(DBHelper sql, DBColumn definition, DBColumn existing) {
		assertEquals(1, differences(sql, definition, existing, false).size());
	}

	private static List<String> differences(DBHelper sql, DBColumn definition, DBColumn existing, boolean strict) {
		BufferingProtocol log = new BufferingProtocol();
		DBSchemaUtils.checkCompatible(log, sql, definition, existing, strict);
		return log.getErrors();
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(TestCheckCompatibleNumbers.class);
	}

}
