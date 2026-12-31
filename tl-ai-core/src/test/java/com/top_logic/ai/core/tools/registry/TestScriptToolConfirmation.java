/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.registry;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.registry.ScriptToolFactory.ScriptToolConfig;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * A script tool with {@link ScriptToolConfig#getConfirmEveryCall()} runs only after a person
 * confirmed that very call, and not at all where nobody can confirm.
 */
public class TestScriptToolConfirmation extends AbstractConfiguredFunctionTest {

	private static final String TAG = "tool";

	private static final String SEND = "send";

	private static final String PING = "ping";

	/** The names of the tools the person was asked about. */
	private final List<String> _asked = new ArrayList<>();

	/** The person is asked at each call, although each answer allows the tool for the chat. */
	public void testEveryCallIsAsked() throws ConfigurationException {
		List<ToolState> results = run(new ApprovalCallback() {
			@Override
			public boolean asksPerson() {
				return true;
			}

			@Override
			public ApprovalResult requestApproval(ApprovalRequest request) {
				_asked.add(request.toolName());
				return new ApprovalResult.ApprovedForSession("chat");
			}
		}, List.of(PING, SEND));

		assertEquals(List.of(SEND, SEND), _asked);
		for (ToolState result : results) {
			assertTrue(result.toString(), result instanceof ToolState.Completed);
		}
	}

	/** Without a person, the tool is not offered and a call is refused; the other tool runs. */
	public void testRefusedWithoutAPerson() throws ConfigurationException {
		List<ToolState> results = run(ApprovalCallback.AUTO_APPROVE, List.of(PING));

		for (int n = 0; n < 2; n++) {
			String refusal = ((ToolState.Failed) results.get(n)).error();
			assertTrue(refusal, refusal.contains("nobody can confirm"));
		}
		assertTrue(results.get(2).toString(), results.get(2) instanceof ToolState.Completed);
	}

	/**
	 * Lets the model call {@link #SEND} twice and {@link #PING} once, in a run that needs no approval.
	 *
	 * @param offered
	 *        The names of the tools the model must be offered.
	 * @return The results of the three calls.
	 */
	private static List<ToolState> run(ApprovalCallback approval, List<String> offered)
			throws ConfigurationException {
		ScriptToolFactory.Config config = TypedConfiguration.newConfigItem(ScriptToolFactory.Config.class);
		for (String xml : List.of(
			"<tool name='" + SEND + "' mode='READ' implementation='1' " + ScriptToolConfig.CONFIRM_EVERY_CALL
				+ "='true'/>",
			"<tool name='" + PING + "' mode='READ' implementation='1'/>")) {
			ScriptToolConfig tool = read(TAG, ScriptToolConfig.class, xml);
			config.getTools().put(tool.getName(), tool);
		}
		ToolCatalog catalog = new ToolCatalog();
		for (Tool tool : new ScriptToolFactory(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config)
			.createTools()) {
			catalog.register(tool);
		}
		catalog.freeze();

		ScriptedModel model = new ScriptedModel(Script.of(List.of(
			Reply.of(new ToolCall("call-1", SEND, "{}")),
			Reply.of(new ToolCall("call-2", SEND, "{}")),
			Reply.of(new ToolCall("call-3", PING, "{}")),
			Reply.text("Done."))));
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Do it."))));
		new AgentLoop(new AgentParams("test-model", "You are a test assistant.", AgentParams.DEFAULT_MAX_TURNS,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), model, catalog)
				.run(conversation, new ToolContext(SecurityContext.UNRESTRICTED, approval), event -> {
					// Not observed.
				});

		assertEquals(offered,
			model.requests().get(0).tools().stream().map(ToolSchema::name).sorted().toList());
		return conversation.messages().stream()
			.filter(ToolResultMessage.class::isInstance)
			.map(message -> ((ToolResultMessage) message).state())
			.toList();
	}

	/**
	 * The {@link Test} suite of this test case, with the default database only: nothing here depends
	 * on the database.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestScriptToolConfirmation.class, getModules()));
	}

}
