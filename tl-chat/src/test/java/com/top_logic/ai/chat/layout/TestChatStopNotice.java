/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import junit.framework.TestCase;

import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.I18NConstants;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.OutputLimit;

import com.top_logic.basic.util.ResKey;

/**
 * The notice the chat appends to the answer of a run that ended at a limit, see
 * {@link ChatProcessor#stopNotice(AgentResult, com.top_logic.ai.core.agent.ToolContext)}.
 */
public class TestChatStopNotice extends TestCase {

	/** A run cut off at the output limit, with or without text, gets the output-limit notice. */
	public void testOutputLimit() {
		assertEquals(I18NConstants.RUN_STOPPED_OUTPUT_LIMIT,
			ChatProcessor.stopNotice(new AgentResult(StopReason.OUTPUT_LIMIT, 1, TokenUsage.EMPTY, 4096, false),
				null));
	}

	/**
	 * Without text the reason is the same: the notice depends on the stop reason, not on the answer,
	 * also for a request that stated no limit.
	 */
	public void testOutputLimitWithoutText() {
		assertEquals(I18NConstants.RUN_STOPPED_OUTPUT_LIMIT, ChatProcessor.stopNotice(
			new AgentResult(StopReason.OUTPUT_LIMIT, 2, TokenUsage.EMPTY, OutputLimit.NONE, false), null));
	}

	/** A run whose conversation fills the context window gets the notice that says so. */
	public void testContextWindowFull() {
		assertEquals(I18NConstants.RUN_STOPPED_CONTEXT_WINDOW,
			ChatProcessor.stopNotice(new AgentResult(StopReason.OUTPUT_LIMIT, 1, TokenUsage.EMPTY, 4096, true),
				null));
	}

	/** A run without text that did not reach a limit gets the no-answer notice. */
	public void testNoAnswer() {
		assertEquals(I18NConstants.RUN_STOPPED_NO_ANSWER,
			ChatProcessor.stopNotice(new AgentResult(StopReason.NO_ANSWER, 2, TokenUsage.EMPTY), null));
	}

	/** A run that spent a usage limit gets the notice of that limit, not the one of the account's budget. */
	public void testUsageLimit() {
		ResKey notice = com.top_logic.ai.core.limits.I18NConstants.SCOPE_AGENT;
		assertEquals(notice, ChatProcessor.stopNotice(new AgentResult(StopReason.BUDGET_EXHAUSTED, 1,
			TokenUsage.EMPTY, null, null, OutputLimit.NONE, false, 0, notice), null));
	}

	/** A complete run, and a call that ran no loop, get no notice. */
	public void testComplete() {
		assertNull(ChatProcessor.stopNotice(new AgentResult(StopReason.COMPLETE, 1, TokenUsage.EMPTY), null));
		assertNull(ChatProcessor.stopNotice(null, null));
	}
}
