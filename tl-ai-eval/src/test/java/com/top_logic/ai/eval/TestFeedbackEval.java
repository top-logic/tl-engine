/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;

/**
 * The feedback conversations of {@code feedback-scenarios.config.xml} on a real model: whether the
 * shipped skill makes the agent help first, search, ask and file what the user confirmed.
 *
 * <p>
 * Off unless {@link FeedbackE2e#ENABLED_PROPERTY} is set. The result is a measurement, so a
 * conversation that fails does not fail the test; the report names it.
 * {@link TestFeedbackPlumbing} runs the same file on a scripted model in every build.
 * </p>
 */
public class TestFeedbackEval extends BasicTestCase {

	private final FeedbackConversations _conversations = new FeedbackConversations();

	@Override
	public void runBare() throws Throwable {
		if (!FeedbackE2e.enabled()) {
			superRunBare();
			return;
		}
		super.runBare();
	}

	@Override
	protected void tearDown() throws Exception {
		if (FeedbackE2e.enabled()) {
			_conversations.clear();
		}
		super.tearDown();
	}

	/**
	 * Runs each test as the root account, the account the runs act for. While the eval is off, the
	 * method runs without a context, see {@link #runBare()}.
	 */
	@Override
	protected void runTest() throws Throwable {
		if (!FeedbackE2e.enabled()) {
			super.runTest();
			return;
		}
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(PersonManager.getManager().getRoot(),
			() -> {
				super.runTest();
				return null;
			});
	}

	/** Every conversation (or the selected ones) on every arm, graded. */
	public void testTheConversations() throws Exception {
		FeedbackE2e.assumeEnabled();

		EvalConfig config = EvalSelection.select(FeedbackConversations.scenarios(), FeedbackE2e.ARMS_PROPERTY,
			FeedbackE2e.SCENARIOS_PROPERTY, FeedbackE2e.REPEATS_PROPERTY);
		List<RunRecord> rows = new ArrayList<>();
		for (EvalConfig.Arm arm : config.getArms().values()) {
			rows.addAll(_conversations.run(config, arm));
		}
		EvalSelection.report("feedback", rows);
	}

	/**
	 * The suite, on the services a conversation passes through - or the bare class when the
	 * conversations are off, so that the method reaches its assumption without the agent stack being
	 * booted.
	 */
	public static Test suite() {
		return FeedbackE2e.enabled() ? FeedbackConversations.suite(TestFeedbackEval.class)
			: new TestSuite(TestFeedbackEval.class);
	}
}
