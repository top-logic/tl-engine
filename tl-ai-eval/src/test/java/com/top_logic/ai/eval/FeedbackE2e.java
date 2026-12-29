/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import org.junit.Assume;

import test.com.top_logic.basic.junit.AssumptionAwareRunner;

/**
 * The switch of {@link TestFeedbackEval}: the feedback conversations on a real model, which cost
 * money and need a key.
 *
 * <p>
 * They need nothing else: the issue tracker is the one of {@link FeedbackFixture} in memory.
 * </p>
 *
 * @see AssumptionAwareRunner
 */
public class FeedbackE2e {

	/** System property that enables the feedback conversations on a real model. */
	public static final String ENABLED_PROPERTY = "tl.ai.feedback.e2e";

	/** System property naming the arms to run, comma-separated; all when unset. */
	public static final String ARMS_PROPERTY = "tl.ai.feedback.arms";

	/** System property naming the conversations to run, comma-separated; all when unset. */
	public static final String SCENARIOS_PROPERTY = "tl.ai.feedback.scenarios";

	/** System property overriding the repeats of the file. */
	public static final String REPEATS_PROPERTY = "tl.ai.feedback.repeats";

	private FeedbackE2e() {
		// Static utility.
	}

	/** Skips the calling test unless {@link #ENABLED_PROPERTY} is set. */
	public static void assumeEnabled() {
		Assume.assumeTrue("the feedback conversations are off, enable with -D" + ENABLED_PROPERTY + "=true",
			enabled());
	}

	/** Whether {@link #ENABLED_PROPERTY} is set; for the setup around the methods. */
	public static boolean enabled() {
		return Boolean.getBoolean(ENABLED_PROPERTY);
	}
}
