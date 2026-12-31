/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.Calendar;
import java.util.Date;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the TL-Script functions that compare or round values with a given precision.
 */
@SuppressWarnings("javadoc")
public class TestComparisonFunctions extends AbstractSearchExpressionTest {

	private static final String SAME_DAY = "a -> b -> isDateEqual($a, $b)";

	private static final String LATER_DAY = "a -> b -> isDateGreater($a, $b)";

	public void testRound() throws Exception {
		assertEquals(3.0, eval("round(2.6)"));
		assertEquals("Rounds a tie to the even neighbour.", 2.0, eval("round(2.5)"));
		assertEquals(2.35, eval("round(2.345, 2)"));
		assertEquals(0.0, eval("round(null)"));
		assertFails("round('abc')");
	}

	public void testRoundDay() throws Exception {
		Date morning = date(2020, 9, 13, 8);
		assertEquals(date(2020, 9, 13, 0), eval("a -> roundDay($a)", morning));
		assertNull(eval("roundDay(null)"));
		assertNull("Not a date.", eval("roundDay('2020-09-13')"));
	}

	public void testDates() throws Exception {
		Date morning = date(2020, 9, 13, 8);
		Date evening = date(2020, 9, 13, 20);
		Date next = date(2020, 9, 14, 1);
		assertEquals(true, eval(SAME_DAY, morning, evening));
		assertEquals(false, eval(SAME_DAY, evening, next));
		assertEquals(false, eval(SAME_DAY, evening, null));
		assertEquals(true, eval(SAME_DAY, null, null));

		assertEquals(false, eval(LATER_DAY, evening, morning));
		assertEquals(true, eval(LATER_DAY, next, evening));
		assertEquals(false, eval(LATER_DAY, evening, next));
		assertNull(eval(LATER_DAY, evening, null));
	}

	public void testNumbers() throws Exception {
		assertEquals(true, eval("isFloatEqual(1.23, 1.234, 2)"));
		assertEquals(false, eval("isFloatEqual(1.23, 1.234, 3)"));
		assertEquals(false, eval("isFloatGreater(1.234, 1.23, 2)"));
		assertEquals(true, eval("isFloatGreater(1.234, 1.23, 3)"));
		assertFails("isFloatEqual('a', 'b', 2)");
		assertFails("isFloatEqual(1, 2)");

		assertEquals(true, eval("isGreater(2, 1)"));
		assertEquals(false, eval("isGreater(1, 1)"));
		assertNull(eval("isGreater(null, 1)"));
	}

	public void testTexts() throws Exception {
		assertEquals(true, eval("isStringGreater('b', 'a')"));
		assertEquals(false, eval("isStringGreater('a', 'a')"));
		assertEquals("Ignores the case by default.", false, eval("isStringGreater('a', 'A')"));
		assertEquals(true, eval("isStringGreater('a', 'A', true)"));
		assertNull(eval("isStringGreater('a', null)"));
	}

	private void assertFails(String script) throws Exception {
		try {
			Object result = eval(script);
			fail("Must fail, got: " + result);
		} catch (TopLogicException | ConfigurationError ex) {
			// Expected.
		}
	}

	private static Date date(int year, int month, int day, int hour) {
		Calendar calendar = Calendar.getInstance();
		calendar.clear();
		calendar.set(year, month - 1, day, hour, 0);
		return calendar.getTime();
	}

	public static Test suite() {
		return suite(TestComparisonFunctions.class);
	}

}
