/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.security.SecurityContextProxy;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.core.tools.introspection.ListToolsTool;
import com.top_logic.ai.tool.api.ApprovalPreview;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.ToolSchema;

/**
 * A tool with {@link Tool#confirmEveryCall()} runs only after a person confirmed that very call,
 * whatever else would let a call pass without a question; where nobody can confirm, it does not run.
 */
public class TestConfirmEveryCall extends TestCase {

	private static final String SEND = "sendReport";

	private static final String EDIT = "editText";

	/** How often {@link #SEND} ran. */
	private final AtomicInteger _sent = new AtomicInteger();

	/** The requests the person was asked. */
	private final List<ApprovalRequest> _asked = new ArrayList<>();

	private final List<AgentEvent> _events = new ArrayList<>();

	private final Conversation _conversation = new Conversation();

	/** What a call of {@link #SEND} says it sends. */
	private Function<Map<String, Object>, ApprovalPreview> _preview = arguments -> null;

	/** "Allow for this chat" counts for the one call it answered. */
	public void testAnApprovalForTheChatHoldsForOneCall() {
		run(new ToolContext(permitsAll(), person(request -> new ApprovalResult.ApprovedForSession("chat"))),
			ToolMode.EXTERNAL, SEND, SEND);

		assertEquals(2, _asked.size());
		assertEquals(2, _sent.get());
		assertEquals(List.of(ApprovalOutcome.APPROVED, ApprovalOutcome.APPROVED), outcomes());
	}

	/** The same answer for another tool holds for the chat: only the demand of the tool differs. */
	public void testAnApprovalForTheChatHoldsForAnotherTool() {
		run(new ToolContext(permitsAll(), person(request -> new ApprovalResult.ApprovedForSession("chat"))),
			ToolMode.EXTERNAL, EDIT, EDIT);

		assertEquals(1, _asked.size());
		assertFalse(_asked.get(0).confirmEveryCall());
	}

	/** A tool name that an earlier run left among the approved ones of the chat does not count. */
	public void testTheChatsApprovedToolsDoNotCount() {
		run(new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat")),
			TransactionScope.NOOP, Set.of(SEND)), ToolMode.EXTERNAL, SEND);

		assertEquals(1, _asked.size());
		assertEquals(1, _sent.get());
	}

	/** A security context that lets every call pass does not answer for the person. */
	public void testACallTheSecurityContextAllowsIsAsked() {
		run(new ToolContext(SecurityContext.UNRESTRICTED, person(request -> new ApprovalResult.Approved("chat"))),
			ToolMode.EXTERNAL, SEND);

		assertEquals(1, _asked.size());
		assertEquals(1, _sent.get());
	}

	/** Also a call that changes nothing is confirmed: it may still show something to others. */
	public void testAReadingCallIsAsked() {
		run(new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat"))),
			ToolMode.READ, SEND);

		assertEquals(1, _asked.size());
	}

	/** The request and its announcement say that the answer holds for one call. */
	public void testTheRequestSaysThatItIsForOneCall() {
		run(new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat"))),
			ToolMode.EXTERNAL, SEND, EDIT);

		assertEquals(List.of(true, false), _asked.stream().map(ApprovalRequest::confirmEveryCall).toList());
		assertEquals(List.of(true, false), _events.stream()
			.filter(AgentEvent.ApprovalRequired.class::isInstance)
			.map(event -> ((AgentEvent.ApprovalRequired) event).confirmEveryCall())
			.toList());
	}

	/** The person sees what the tool says it sends, by the arguments of the call. */
	public void testTheRequestShowsWhatTheCallSends() {
		_preview = arguments -> preview("Number " + arguments.get("n"));

		run(new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat"))),
			ToolMode.EXTERNAL, SEND, EDIT);

		assertEquals("Number 0", _asked.get(0).preview().fields().get(0).text());
		assertNull("A tool without a preview has none.", _asked.get(1).preview());
		assertEquals(_asked.stream().map(ApprovalRequest::preview).toList(), _events.stream()
			.filter(AgentEvent.ApprovalRequired.class::isInstance)
			.map(event -> ((AgentEvent.ApprovalRequired) event).preview())
			.toList());
	}

	/** A call that cannot be shown is refused: nobody is asked, and the run goes on. */
	public void testACallThatCannotBeShownIsRefused() {
		_preview = arguments -> {
			throw new IllegalStateException("No picture of it.");
		};

		run(new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat"))),
			ToolMode.EXTERNAL, SEND);

		assertEquals(List.of(), _asked);
		assertEquals(0, _sent.get());
		assertTrue(failure(), failure().contains("No picture of it."));
	}

	private static ApprovalPreview preview(String text) {
		return new ApprovalPreview(List.of(
			new ApprovalPreview.Field(com.top_logic.ai.tool.api.I18NConstants.TOOL_CALL__TOOL.fill(SEND), text)),
			List.of());
	}

	/** A rejected call does not run. */
	public void testARejectedCallDoesNotRun() {
		run(new ToolContext(permitsAll(), person(request -> new ApprovalResult.Rejected("No.", "chat"))),
			ToolMode.EXTERNAL, SEND);

		assertEquals(1, _asked.size());
		assertEquals(0, _sent.get());
	}

	/** In a run whose calls are approved automatically, the call is refused with the reason. */
	public void testWithoutAPersonTheCallIsRefused() {
		ScriptedModel model =
			run(new ToolContext(permitsAll(), ApprovalCallback.AUTO_APPROVE), ToolMode.EXTERNAL, SEND, EDIT);

		assertRefused();
		assertEquals("Not offered to the model.", List.of(EDIT), offered(model));
	}

	/** In an unattended run, also a callback that would ask a person is not asked. */
	public void testInAnUnattendedRunTheCallIsRefused() {
		ScriptedModel model = run(
			new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat"))).unattended(),
			ToolMode.EXTERNAL, SEND);

		assertRefused();
		assertEquals(List.of(), _asked);
		assertEquals("Not offered to the model.", List.of(EDIT), offered(model));
	}

	/** Where a person can confirm, the tool is offered. */
	public void testWithAPersonTheToolIsOffered() {
		ScriptedModel model = run(
			new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat"))), ToolMode.EXTERNAL);

		assertEquals(List.of(EDIT, SEND), offered(model));
	}

	/** An agent another agent delegates to asks the person of the chat. */
	public void testADelegateAsksThePersonOfItsParent() {
		ToolContext parent = new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat")),
			TransactionScope.NOOP, Set.of(SEND));

		run(parent.forDelegation(TransactionScope.NOOP), ToolMode.EXTERNAL, SEND);

		assertEquals(1, _asked.size());
		assertEquals(1, _sent.get());
	}

	/** So does a subagent that works in the background of the chat. */
	public void testABackgroundSubagentAsksThePersonOfItsParent() {
		ToolContext parent = new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat")),
			TransactionScope.NOOP, Set.of(SEND));

		run(parent.forDetachedSubagent(TransactionScope.NOOP, new CancellationToken()), ToolMode.EXTERNAL, SEND);

		assertEquals(1, _asked.size());
		assertEquals(1, _sent.get());
	}

	/** Neither of them has a person when the parent has none. */
	public void testAChildOfARunWithoutAPersonIsRefused() {
		ToolContext parent = new ToolContext(permitsAll(), ApprovalCallback.AUTO_APPROVE);

		run(parent.forDetachedSubagent(TransactionScope.NOOP, new CancellationToken()), ToolMode.EXTERNAL, SEND);
		assertRefused();
		assertFalse(parent.forDelegation(TransactionScope.NOOP).canConfirm());
	}

	/** The run of a script - {@code aiAgentChat} - approves by itself and has nobody to ask. */
	public void testTheRunOfAScriptIsRefused() {
		ToolContext script;
		try (RunSecurityBinding.Binding bound = RunSecurityBinding.bind(new SecurityContextProxy(permitsAll()))) {
			script = ToolContext.forCurrentUser();
		}

		run(script, ToolMode.EXTERNAL, SEND);

		assertRefused();
	}

	/** Such a call never joins a batch in which nobody is asked. */
	public void testTheCallJoinsNoConcurrentBatch() {
		ToolContext context = new ToolContext(permitsAll(), ApprovalCallback.AUTO_APPROVE);
		AgentLoop loop = new AgentLoop(params(), model(), catalog(ToolMode.READ));

		assertFalse(loop.isConcurrencySafe(new ToolCall("c", SEND, "{}"), context));
	}

	/** {@code listTools} names the tool with the reason where nobody can confirm, and as callable else. */
	public void testListToolsSaysThatNobodyCanConfirm() {
		ListToolsTool listTools =
			new ListToolsTool("agent", List.of(tool(SEND, ToolMode.EXTERNAL).confirmEveryCall().build()), List.of(), null);

		String without = listTools.execute(Map.of(), new ToolContext(permitsAll(), ApprovalCallback.AUTO_APPROVE)).text();
		String with = listTools
			.execute(Map.of(), new ToolContext(permitsAll(), person(request -> new ApprovalResult.Approved("chat")))).text();

		assertTrue(without, without.contains("unable to act in this run"));
		assertTrue(without, without.contains("nobody can confirm"));
		assertFalse(with, with.contains("unable to act in this run"));
		assertTrue(with, with.contains(SEND));
	}

	private void assertRefused() {
		assertEquals("The tool must not run.", 0, _sent.get());
		assertTrue("Nobody is asked.", _events.stream().noneMatch(event -> event instanceof AgentEvent.ApprovalRequired
			required && SEND.equals(required.toolName())));
		String refusal = failure();
		assertTrue(refusal, refusal.contains(SEND) && refusal.contains("nobody can confirm"));
	}

	/** The error of the first failed call. */
	private String failure() {
		for (Message message : _conversation.messages()) {
			if (message instanceof ToolResultMessage result && result.state() instanceof ToolState.Failed failed) {
				return failed.error();
			}
		}
		throw new AssertionError("No call failed.");
	}

	private List<ApprovalOutcome> outcomes() {
		return _events.stream()
			.filter(AgentEvent.ApprovalResolved.class::isInstance)
			.map(event -> ((AgentEvent.ApprovalResolved) event).outcome())
			.toList();
	}

	/** The names of the tools the model was offered with its first request, in alphabetical order. */
	private static List<String> offered(ScriptedModel model) {
		return model.requests().get(0).tools().stream().map(ToolSchema::name).sorted().toList();
	}

	/**
	 * Runs a conversation in which the model calls the given tools one after the other, each with
	 * arguments of its own, and then answers.
	 *
	 * @param mode
	 *        The mode of {@link #SEND}.
	 */
	private ScriptedModel run(ToolContext context, ToolMode mode, String... calls) {
		_conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Do it."))));
		ScriptedModel model = model(calls);

		AgentResult result = new AgentLoop(params(), model, catalog(mode)).run(_conversation, context, _events::add);

		assertEquals(StopReason.COMPLETE, result.stopReason());
		return model;
	}

	private static ScriptedModel model(String... calls) {
		List<Reply> replies = new ArrayList<>();
		for (int n = 0; n < calls.length; n++) {
			replies.add(Reply.of(new ToolCall("call-" + n, calls[n], "{\"n\":" + n + "}")));
		}
		replies.add(Reply.text("Done."));
		return new ScriptedModel(Script.of(replies));
	}

	private ToolCatalog catalog(ToolMode mode) {
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(tool(SEND, mode).confirmEveryCall().execute((args, context) -> {
			_sent.incrementAndGet();
			return ToolResult.of("Sent.");
		}).preview(_preview).build());
		catalog.register(tool(EDIT, ToolMode.EXTERNAL).build());
		catalog.freeze();
		return catalog;
	}

	private static ToolStubs.Builder tool(String name, ToolMode mode) {
		return ToolStubs.builder(name).mode(mode);
	}

	private static AgentParams params() {
		return new AgentParams("test-model", "You are a test assistant.", AgentParams.DEFAULT_MAX_TURNS,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS);
	}

	/** A callback that asks a person who answers as given. */
	private ApprovalCallback person(Function<ApprovalRequest, ApprovalResult> answer) {
		return new ApprovalCallback() {
			@Override
			public boolean asksPerson() {
				return true;
			}

			@Override
			public ApprovalResult requestApproval(ApprovalRequest request) {
				_asked.add(request);
				return answer.apply(request);
			}
		};
	}

	/** A context that permits every tool and asks as the default does. */
	private static SecurityContext permitsAll() {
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

	/** A run needs a thread context. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestConfirmEveryCall.class)));
	}
}
