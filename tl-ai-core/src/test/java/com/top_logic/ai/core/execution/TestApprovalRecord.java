/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.time.Instant;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.util.model.ModelService;

/**
 * How a recorded run stores the end of an approval ({@code tl.ai.execution:InteractionRequest}): a
 * stop as {@link InteractionState#CANCELLED}, a timeout as {@link InteractionState#TIMED_OUT}.
 */
public class TestApprovalRecord extends BasicTestCase {

	/** A stop while the run waits for an approval is stored as a stop. */
	public void testStopIsStoredAsCancelled() {
		CancellationToken token = new CancellationToken();
		InteractionRequest row = recordApproval("run-stopped", request -> {
			token.cancel();
			return new ApprovalResult.Cancelled();
		}, token);

		assertEquals(InteractionState.CANCELLED.name(), row.getState().getName());
	}

	/** A timeout is stored as a timeout, not as a stop. */
	public void testTimeoutIsStoredAsTimedOut() {
		InteractionRequest row =
			recordApproval("run-timed-out", request -> new ApprovalResult.TimedOut(), new CancellationToken());

		assertEquals(InteractionState.TIMED_OUT.name(), row.getState().getName());
	}

	/**
	 * Runs a recorded turn whose model calls one write that needs an approval, decided by the given
	 * callback, and returns the stored request.
	 */
	private static InteractionRequest recordApproval(String runId, ApprovalCallback approval,
			CancellationToken token) {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, null, "approval-record-test");
		AgentExecution execution = store.beginExecution(session, runId, "orchestrator", "test-model", null, null);

		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Edit."))));
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(ToolStubs.tool("edit", ToolMode.STRUCTURAL));
		catalog.freeze();
		ScriptedModel model = new ScriptedModel(Script.of(List.of(
			Reply.of(new ToolCall("tc1", "edit", "{}")),
			Reply.text("Done."))));

		ToolContext context = new ToolContext(asksForWrites(), approval, TransactionScope.NOOP, token);
		context.executionHandle().set(execution);
		String[] requestId = new String[1];
		new AgentLoop(new AgentParams("test-model", "You edit.", 5, AgentParams.DEFAULT_MAX_OUTPUT_TOKENS),
			model, catalog).run(conversation, context, event -> {
				if (event instanceof AgentEvent.ApprovalRequired required) {
					requestId[0] = required.approvalRequestId();
				}
			});

		assertNotNull("The run must have asked.", requestId[0]);
		HistoryUtils.updateSessionRevision();
		InteractionRequest row = findByRequestId(requestId[0]);
		assertNotNull("The approval must have been recorded.", row);
		return row;
	}

	private static SecurityContext asksForWrites() {
		return new SecurityContext() {
			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}
		};
	}

	private static InteractionRequest findByRequestId(String requestId) {
		for (TLObject obj : MetaElementUtil.getAllInstancesOf(
				TlAiExecutionFactory.getInteractionRequestType(), TLObject.class)) {
			InteractionRequest request = (InteractionRequest) obj;
			if (requestId.equals(request.getRequestId())) {
				return request;
			}
		}
		return null;
	}

	/** */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestApprovalRecord.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
