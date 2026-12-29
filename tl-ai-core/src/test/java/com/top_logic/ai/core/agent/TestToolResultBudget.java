/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.ProgressReporter;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.ToolSchema;

/**
 * The character budget of a tool result that {@link ToolExecutionContext#maxResultChars()} tells a
 * tool.
 */
public class TestToolResultBudget extends TestCase {

	private static final Instant T0 = Instant.parse("2026-12-10T10:00:00Z");

	private static final TokenUsage USAGE = new TokenUsage(10, 5, 0, 0, 0);

	private static final String TOOL_NAME = "read_budget";

	private static final int MAX_TOOL_RESULT_CHARS = 1234;

	/**
	 * A tool called in an agent run sees the limit the loop truncates its result with - the
	 * {@code maxToolResultChars} the agent factory hands to the loop.
	 */
	public void testToolInAgentRunSeesTheLoopLimit() {
		List<Integer> seen = new CopyOnWriteArrayList<>();

		AgentLoop loop = loop(seen, MAX_TOOL_RESULT_CHARS);
		loop.run(conversation(), ToolContext.unrestricted(), event -> {
			// The events are not what this test is about.
		});

		assertEquals(List.of(Integer.valueOf(MAX_TOOL_RESULT_CHARS)), seen);
	}

	/**
	 * A loop built without an explicit limit tells its tools the installation default.
	 */
	public void testToolInAgentRunWithDefaultLimit() {
		List<Integer> seen = new CopyOnWriteArrayList<>();

		AgentLoop loop = new AgentLoop(params(), model(), catalog(seen));
		loop.run(conversation(), ToolContext.unrestricted(), event -> {
			// The events are not what this test is about.
		});

		assertEquals(List.of(Integer.valueOf(AgentLoop.DEFAULT_MAX_RESULT_CHARS)), seen);
	}

	/**
	 * A tool called without an agent loop gets no budget, so it delivers its result completely.
	 */
	public void testToolOutsideAgentRunHasNoBudget() {
		assertEquals(ToolExecutionContext.UNLIMITED_RESULT_CHARS, ToolContext.EMPTY.maxResultChars());
		assertEquals(ToolExecutionContext.UNLIMITED_RESULT_CHARS, ToolContext.unrestricted().maxResultChars());

		ToolExecutionContext plain = new ToolExecutionContext() {
			@Override
			public ProgressReporter progressReporter() {
				return ProgressReporter.NOOP;
			}

			@Override
			public CancellationToken cancellationToken() {
				return CancellationToken.UNCANCELLABLE;
			}
		};
		assertEquals("A context that names no budget has none.", ToolExecutionContext.UNLIMITED_RESULT_CHARS,
			plain.maxResultChars());
	}

	/**
	 * The budget survives the copies the loop makes of a context for a single call.
	 */
	public void testBudgetSurvivesContextCopies() {
		ToolContext context = ToolContext.unrestricted().withMaxResultChars(MAX_TOOL_RESULT_CHARS);

		assertEquals(MAX_TOOL_RESULT_CHARS, context.withToolCallId("c1").maxResultChars());
		assertEquals(MAX_TOOL_RESULT_CHARS, context.withModel(new ModelRef(null, "other")).maxResultChars());
		assertEquals(MAX_TOOL_RESULT_CHARS, context.unattended().maxResultChars());
	}

	private static AgentLoop loop(List<Integer> seen, int maxResultChars) {
		return new AgentLoop(params(), model(), catalog(seen), maxResultChars);
	}

	private static AgentParams params() {
		return new AgentParams("test-model", "system", 10, AgentParams.DEFAULT_MAX_OUTPUT_TOKENS);
	}

	private static ScriptedModel model() {
		return new ScriptedModel(Script.of(
			Reply.of(List.of(new ToolCall("c1", TOOL_NAME, "{}"))).withUsage(USAGE),
			Reply.of(List.of(new TextContent("Done."))).withUsage(USAGE)));
	}

	private static ToolCatalog catalog(List<Integer> seen) {
		ToolCatalog tools = new ToolCatalog();
		tools.register(budgetTool(seen));
		tools.freeze();
		return tools;
	}

	private static Tool budgetTool(List<Integer> seen) {
		return ToolStubs.builder(TOOL_NAME).description("Records its result budget.")
			.schema(new ToolSchema(TOOL_NAME, "Records its result budget.", "{}")).execute((args, context) -> {
				seen.add(Integer.valueOf(context.maxResultChars()));
				return ToolResult.of(TOOL_NAME);
			}).build();
	}

	private static Conversation conversation() {
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", T0, List.of(new TextContent("Go"))));
		return conversation;
	}

	/**
	 * Boots the thread context the loop executes its tool calls in.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestToolResultBudget.class)));
	}
}
