/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.reporting.flex.chart.config.util;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.reporting.flex.chart.config.util.KeyCompare;

/**
 * Test for {@link KeyCompare}.
 */
public class TestKeyCompare extends TestCase {

	/** Text keys are ordered in the language of the current user. */
	public void testTextsInLanguage() {
		assertOrder(Locale.GERMAN, "apfel", "Arzt", "Ärzte", "Zoo");
		assertOrder(Locale.forLanguageTag("sv"), "apfel", "Arzt", "Zoo", "Ärzte");
	}

	/** Different texts are different keys, also if a language does not distinguish them. */
	public void testDifferentTextsAreNeverEqual() {
		assertOrder(Locale.GERMAN, "Arzt", "Arzt\u0001");
	}

	/** Keys other than texts have their natural order. */
	public void testNumbers() {
		assertOrder(Locale.GERMAN, 2, 9, 10);
	}

	private static void assertOrder(Locale locale, Object... expected) {
		ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
		user.setCurrentLocale(locale);
		ThreadContextManager.inContext(user, () -> {
			List<Object> keys = Arrays.asList(expected.clone());
			Collections.reverse(keys);
			keys.sort(KeyCompare.INSTANCE);
			assertEquals(Arrays.asList(expected), keys);
		});
	}

	/** Test suite requiring the {@link ThreadContextManager} creating the sessions. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestKeyCompare.class, ThreadContextManager.Module.INSTANCE));
	}

}
