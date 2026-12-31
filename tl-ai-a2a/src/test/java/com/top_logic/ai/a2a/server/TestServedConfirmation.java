/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.server;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.ToolPermissionFilter;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.knowledge.wrap.person.PersonManager;

/**
 * The run of an A2A task offers no tool with {@link Tool#confirmEveryCall()}: the calling agent
 * answers questions of the run, but it is no person who confirms a call.
 */
public class TestServedConfirmation extends BasicTestCase {

	/** The tools of the test. */
	public static class Sender {

		/** Demands the confirmation of every call. */
		@ToolMethod(description = "Send", mode = ToolMode.EXTERNAL, group = ToolGroups.INTERACTION,
			confirmEveryCall = true)
		public String send() {
			return "Sent.";
		}

		/** The same without the demand. */
		@ToolMethod(description = "Ping", mode = ToolMode.EXTERNAL, group = ToolGroups.INTERACTION)
		public String ping() {
			return "Pong.";
		}
	}

	/** Only the tool without the demand can act, although the run can ask its caller questions. */
	public void testNobodyConfirmsACall() {
		ToolContext context = AgentRunBackend.toolContext(PersonManager.getManager().getRoot(), null, true, null, null,
			new CancellationToken());

		assertTrue(context.attended());
		assertFalse(context.canConfirm());
		for (Tool tool : AnnotatedTools.from(new Sender())) {
			String reason = ToolPermissionFilter.unconfirmableReason(tool, context);
			assertEquals(reason, "send".equals(tool.name()), reason != null);
		}
	}

	/** */
	public static Test suite() {
		return ServedRuns.suite(TestServedConfirmation.class);
	}
}
