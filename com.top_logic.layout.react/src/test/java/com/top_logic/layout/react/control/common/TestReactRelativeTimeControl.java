/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.common;

import java.time.Instant;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests {@link ReactRelativeTimeControl}.
 */
public class TestReactRelativeTimeControl extends TestCase {

	private static final Date MOMENT = Date.from(Instant.parse("2026-12-23T23:30:00Z"));

	/** The date shown for an old timestamp is that of the user's time zone, in the user's format. */
	public void testDate() throws Exception {
		assertDate("23.12.2026", "America/New_York", Locale.GERMANY);
		assertDate("24.12.2026", "Asia/Kolkata", Locale.GERMANY);
		assertDate("Dec 24, 2026", "Asia/Kolkata", Locale.US);
	}

	private void assertDate(String expected, String zone, Locale locale) throws Exception {
		ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
		user.setCurrentLocale(locale);
		user.setCurrentTimeZone(TimeZone.getTimeZone(zone));
		ReactRelativeTimeControl[] result = new ReactRelativeTimeControl[1];
		ThreadContextManager.inContext(user, () -> {
			result[0] = new ReactRelativeTimeControl(
				new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), MOMENT);
		});
		Map<?, ?> state = (Map<?, ?>) JSON.fromString(result[0].stateAsJSON());
		assertEquals(expected, state.get("date"));
		assertTrue(result[0].scriptingScalarState().containsKey("label"));
		assertFalse(result[0].scriptingScalarState().containsKey("date"));
	}

	/** The test suite, with the formats of a language. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactRelativeTimeControl.class, ThreadContextManager.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, FormatterService.Module.INSTANCE, TimeZones.Module.INSTANCE));
	}

}
