/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.sql;

import java.util.List;
import java.util.OptionalLong;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.sql.DB2Helper;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.H2Helper;
import com.top_logic.basic.sql.MSSQLHelper;
import com.top_logic.basic.sql.MySQLHelper;
import com.top_logic.basic.sql.Oracle12Helper;
import com.top_logic.basic.sql.PostgreSQLHelper;

/**
 * Test of the limits of an index in {@link DBHelper}: the size of the key and the length of the name.
 */
public class TestIndexLimits extends TestCase {

	private static final int DEFAULT_STRING_SIZE = 1333;

	/**
	 * The longest text that fits into an index together with the technical columns.
	 */
	public void testTextSize() {
		assertLongestText(842, 1684, MSSQLHelper.class);
		assertLongestText(764, 3056, MySQLHelper.class);
		assertLongestText(666, 2664, PostgreSQLHelper.class);
		assertLongestText(248, 992, DB2Helper.class);
	}

	private void assertLongestText(int size, int binarySize, Class<? extends DBHelper> dialect) {
		DBHelper sql = DBHelper.createDefaultInstance(dialect);
		assertTrue(fits(sql, size, false));
		assertFalse(fits(sql, size + 1, false));
		if (dialect != PostgreSQLHelper.class) {
			assertTrue(fits(sql, binarySize, true));
			assertFalse(fits(sql, binarySize + 1, true));
		}
	}

	private static boolean fits(DBHelper sql, int size, boolean binary) {
		long branch = sql.getIndexSize(DBType.LONG, 0, 0, true).getAsLong();
		long revision = sql.getIndexSize(DBType.LONG, 0, 0, true).getAsLong();
		return sql.getIndexSize(DBType.STRING, size, 0, binary).getAsLong() + branch + revision <= sql
			.getMaxIndexSize();
	}

	/**
	 * A text column that is not limited to a certain size cannot be indexed.
	 */
	public void testUnlimitedText() {
		for (Class<? extends DBHelper> dialect : List.<Class<? extends DBHelper>> of(H2Helper.class,
			MSSQLHelper.class, MySQLHelper.class, PostgreSQLHelper.class, DB2Helper.class, Oracle12Helper.class)) {
			DBHelper sql = DBHelper.createDefaultInstance(dialect);
			assertEquals(OptionalLong.empty(), sql.getIndexSize(DBType.CLOB, 0, 0, false));
			assertEquals(OptionalLong.empty(), sql.getIndexSize(DBType.BLOB, 0, 0, false));
		}
	}

	/**
	 * The default size of a text column fits into an index of H2 and Oracle.
	 */
	public void testDefaultSize() {
		assertTrue(fits(DBHelper.createDefaultInstance(H2Helper.class), DEFAULT_STRING_SIZE, false));
		assertTrue(fits(DBHelper.createDefaultInstance(Oracle12Helper.class), DEFAULT_STRING_SIZE, false));
	}

	/**
	 * A name that is too long for the database is shortened to a unique one.
	 */
	public void testQualifiedName() {
		DBHelper sql = DBHelper.createDefaultInstance(MySQLHelper.class);
		assertEquals("TABLE_COLUMN", sql.qualifiedName("TABLE", "COLUMN"));

		String table = "T".repeat(40);
		assertEquals(64, sql.qualifiedName(table, "C".repeat(23)).length());
		assertFalse(sql.qualifiedName(table, "C".repeat(23)).contains(DBHelper.checksum(table + '_' + "C".repeat(23))));

		String first = sql.qualifiedName(table, "C".repeat(30) + "1");
		String second = sql.qualifiedName(table, "C".repeat(30) + "2");
		assertTrue(first, first.length() <= sql.getMaxNameLength());
		assertFalse(first.equals(second));
		assertEquals(first, sql.qualifiedName(table, "C".repeat(30) + "1"));
	}

	/**
	 * Suite of tests.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestIndexLimits.class);
	}

}
