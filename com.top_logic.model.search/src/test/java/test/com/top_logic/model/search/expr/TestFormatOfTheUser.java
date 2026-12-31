/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import java.util.Locale;

import junit.framework.Test;

import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.model.search.expr.config.operations.FormatFunctions;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Tests that a script compiled once formats in the locale of the user executing it.
 *
 * @see FormatFunctions#configuredFormat(String)
 * @see FormatFunctions#messageFormat(String)
 */
public class TestFormatOfTheUser extends AbstractSearchExpressionTest {

	/** A format of the {@link FormatterService} selected by a constant id. */
	public void testConfiguredFormat() throws Exception {
		assertInBothLocales("configuredFormat('date').format(date(2012, 11, 31))", "31.12.2012", "Dec 31, 2012");
	}

	/** A message format with a constant pattern. */
	public void testMessageFormat() throws Exception {
		assertInBothLocales("messageFormat('{0,number,0.0}').format(1.5)", "1,5", "1.5");
	}

	private void assertInBothLocales(String script, String german, String english) throws Exception {
		ThreadContext context = ThreadContext.getThreadContext();
		Locale before = context.getCurrentLocale();
		try {
			context.setCurrentLocale(Locale.US);
			QueryExecutor executor = QueryExecutor.compile(kb(), model(), search(script));
			assertEquals(english, executor.execute());
			context.setCurrentLocale(Locale.GERMANY);
			assertEquals(german, executor.execute());
			context.setCurrentLocale(Locale.US);
			assertEquals(english, executor.execute());
		} finally {
			context.setCurrentLocale(before);
		}
	}

	/** The test with the services it needs. */
	public static Test suite() {
		return suite(TestFormatOfTheUser.class, FormatterService.Module.INSTANCE);
	}

}
