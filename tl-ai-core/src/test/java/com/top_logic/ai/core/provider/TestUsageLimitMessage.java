/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.provider.ProviderException.Kind;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.util.Resources;

/**
 * Tests what a user is told when the usage limit of an account is exhausted, see
 * {@link ProviderException#errorKey()}.
 */
public class TestUsageLimitMessage extends BasicTestCase {

	private static final Instant END = Instant.parse("2026-12-30T19:34:00Z");

	/**
	 * The end of the limit is written as the views write a point in time, in the language and the time
	 * zone of the user.
	 */
	public void testEndOfTheLimit() {
		TimeZone before = ThreadContext.getTimeZone();
		try {
			for (String zone : List.of("Europe/Berlin", "Asia/Tokyo")) {
				TimeZone userZone = TimeZone.getTimeZone(zone);
				ThreadContext.getThreadContext().setCurrentTimeZone(userZone);
				for (Locale language : List.of(Locale.GERMAN, Locale.ENGLISH)) {
					String end = HTMLFormatter.getInstance(userZone, language).getMediumDateTimeFormat()
						.format(Date.from(END));
					String message = message(language);
					assertTrue(message + " has " + end, message.contains(" " + end));
				}
			}
			assertTrue(message(Locale.GERMAN), message(Locale.GERMAN).contains("bis 31.12.2026, 04:34 "));
		} finally {
			ThreadContext.getThreadContext().setCurrentTimeZone(before);
		}
	}

	private static String message(Locale language) {
		ProviderException failure = new ProviderException(Kind.USAGE_LIMIT, 400, "spent", null, null, END, null);
		return Resources.getInstance(language).getString(failure.errorKey());
	}

	/** The suite with the formats and the texts. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.withThreadContext(
			ServiceTestSetup.createSetup(new TestSuite(TestUsageLimitMessage.class),
				TimeZones.Module.INSTANCE,
				FormatterService.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE)));
	}

}
