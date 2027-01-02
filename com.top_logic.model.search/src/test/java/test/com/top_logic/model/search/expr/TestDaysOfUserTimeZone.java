/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.time.TimeZones;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.parser.ParseException;

/**
 * Tests the scripts that find and correct the values of a <code>tl.core:Date</code> attribute stored
 * as midnight in the time zone of a user instead of midnight in the system time zone.
 */
public class TestDaysOfUserTimeZone extends AbstractSearchExpressionTest {

	private static final String ENTRY = "TestDaysOfUserTimeZone:Entry";

	private static final String DAY = "day";

	/** Lists the objects whose value is no day. */
	private static final String FIND = """
		all(`my.module:MyType`).filter(o -> {
		  d = $o.get(`my.module:MyType#myDate`);
		  if($d == null, false, {
		    s = $d.toSystemCalendar();
		    $d.toMillis() != date($s.year(), $s.month(), $s.day()).toMillis();
		  });
		})
		""";

	/** Corrects the values that are midnight in the time zone of the current user. */
	private static final String CORRECT = """
		all(`my.module:MyType`).foreach(o -> {
		  d = $o.get(`my.module:MyType#myDate`);
		  if($d == null, null, {
		    s = $d.toSystemCalendar();
		    u = $d.toUserCalendar();
		    wrong = $d.toMillis() != date($s.year(), $s.month(), $s.day()).toMillis();
		    if($wrong && $u.hour() == 0 && $u.minute() == 0 && $u.second() == 0,
		      $o.set(`my.module:MyType#myDate`, date($u.year(), $u.month(), $u.day())),
		      null);
		  });
		})
		""";

	/** Converts a day to midnight of the same day in the time zone of the current user. */
	private static final String TO_USER_MIDNIGHT = """
		start -> { s = $start.toSystemCalendar(); dateTime($s.year(), $s.month(), $s.day(), 0, 0, 0, 0); }
		""";

	/** The scripts find exactly the wrong values and correct those the user has entered. */
	public void testFindAndCorrect() {
		DistinctTimeZones.forEachUser(() -> {
			checkFindAndCorrect(LocalDate.of(2026, 12, 24));
			checkFindAndCorrect(LocalDate.of(2026, 7, 1));
		});
	}

	private void checkFindAndCorrect(LocalDate day) {
		Date expected = DistinctTimeZones.inSystemZone(day.atStartOfDay());
		Date time = DistinctTimeZones.inUserZone(day.atTime(14, 30));
		TLObject correct = entry(expected);
		TLObject ofUser = entry(DistinctTimeZones.inUserZone(day.atStartOfDay()));
		TLObject other = entry(time);
		TLObject empty = entry(null);

		assertEquals(Set.of(ofUser, other), found());

		try (Transaction tx = begin()) {
			run(CORRECT);
			tx.commit();
		}

		assertEquals(expected, ofUser.tValueByName(DAY));
		assertEquals(expected, correct.tValueByName(DAY));
		assertEquals(time, other.tValueByName(DAY));
		assertNull(empty.tValueByName(DAY));
		assertEquals(Set.of(other), found());

		try (Transaction tx = begin()) {
			for (TLObject entry : List.of(correct, ofUser, other, empty)) {
				entry.tDelete();
			}
			tx.commit();
		}
	}

	private Set<?> found() {
		return new HashSet<>((Collection<?>) run(FIND));
	}

	/** A day is converted to the start of the same day for the user. */
	public void testToUserMidnight() {
		DistinctTimeZones.forEachUser(() -> {
			LocalDateTime day = LocalDate.of(2026, 12, 24).atStartOfDay();
			assertEquals(DistinctTimeZones.inUserZone(day),
				run(TO_USER_MIDNIGHT, DistinctTimeZones.inSystemZone(day)));
		});
	}

	private Object run(String template, Object... args) {
		try {
			return execute(search(script(template)), args);
		} catch (ParseException ex) {
			throw new AssertionError(ex);
		}
	}

	private static String script(String template) {
		return template.replace("my.module:MyType#myDate", ENTRY + "#" + DAY).replace("my.module:MyType", ENTRY);
	}

	private TLObject entry(Date day) {
		TLObject result = newObject(ENTRY, String.valueOf(day));
		try (Transaction tx = begin()) {
			result.tUpdateByName(DAY, day);
			tx.commit();
		}
		return result;
	}

	private static Transaction begin() {
		return kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	/** The test suite with the model of the test. */
	public static Test suite() {
		return KBSetup.getKBTest(TestDaysOfUserTimeZone.class,
			ServiceTestSetup.createStarterFactoryForModules(
				(testCase, suiteName) -> {
					TestSuite suite = new TestSuite(testCase);
					suite.setName(suiteName);
					return TestReferersSupported.setupModel(suite, TestDaysOfUserTimeZone.class);
				},
				getModules(TimeZones.Module.INSTANCE)));
	}

}
