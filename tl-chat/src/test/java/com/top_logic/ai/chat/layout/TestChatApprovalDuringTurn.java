/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.agent.approval.PendingApproval;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * What a chat run's approvals do while the person acts during the turn: switches auto-approve
 * (#943), or answers the moment the card is shown (#944).
 *
 * <p>
 * The run is a real {@link AgentLoop} with the approval callback a chat run gets from
 * {@link ChatProcessor#buildToolContext}; the model is scripted, and the person is a listener that
 * acts when the loop announces an approval - which is the earliest a browser can.
 * </p>
 */
public class TestChatApprovalDuringTurn extends BasicTestCase {

	private static final String MODEL = "test-model";

	private static final TokenUsage USAGE = new TokenUsage(100, 20, 0, 0, 0);

	/** How long a run may take that waits for nobody. */
	private static final long RUN_SECONDS = 10;

	private static Person account;

	private Person _previous;

	private UserInteractionStore _store;

	private ChatState _chat;

	/** Whether a person confirms every call of the {@link WriteTool}. */
	private boolean _confirmEveryCall;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (account == null) {
			account = TestPerson.createPerson("approval-during-turn-account");
		}
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		_previous = subSession.getPerson();
		subSession.setPerson(account);
		_store = new UserInteractionStore();
		_chat = ConversationRuntimes.detached().chatState(account);
	}

	@Override
	protected void tearDown() throws Exception {
		TLContextManager.getSubSession().setPerson(_previous);
		super.tearDown();
	}

	/** An answer given while the approval is being announced reaches the run (#944). */
	public void testAnAnswerAtTheAnnouncementReachesTheRun() throws Exception {
		_chat.setApprovalMode(ApprovalMode.MANUAL);
		AgentEventListener answersAtOnce = event -> {
			if (event instanceof AgentEvent.ApprovalRequired required) {
				_store.end(required.approvalRequestId(), answer("APPROVED"), null);
			}
		};

		AgentResult result = runWrites(1, answersAtOnce);

		assertEquals(StopReason.COMPLETE, result.stopReason());
	}

	/** Stopping the run while it waits for an approval ends the approval as a stop, not as a timeout. */
	public void testAStopDuringTheApprovalEndsItAsCancelled() throws Exception {
		_chat.setApprovalMode(ApprovalMode.MANUAL);
		CancellationToken token = new CancellationToken();
		List<AgentEvent> events = Collections.synchronizedList(new ArrayList<>());
		AgentEventListener stopsAtTheCard = event -> {
			events.add(event);
			if (event instanceof AgentEvent.ApprovalRequired) {
				token.cancel();
			}
		};

		AgentResult result = runWrites(1, stopsAtTheCard, token);

		assertEquals(StopReason.ABORTED, result.stopReason());
		assertEquals(ApprovalOutcome.CANCELLED, resolved(events).outcome());
		assertTrue("The write must not run.",
			events.stream().noneMatch(AgentEvent.ToolCallStarted.class::isInstance));
	}

	/** The comment of a rejection and the way it came reach the run. */
	public void testTheRejectionReachesTheRunWithCommentAndWay() throws Exception {
		_chat.setApprovalMode(ApprovalMode.MANUAL);
		List<AgentEvent> events = Collections.synchronizedList(new ArrayList<>());
		AgentEventListener rejects = event -> {
			events.add(event);
			if (event instanceof AgentEvent.ApprovalRequired required) {
				_store.end(required.approvalRequestId(),
					InteractionAnswer.resolved("REJECTED", "Not now.", null, "messenger"), null);
			}
		};

		AgentResult result = runWrites(1, rejects);

		assertEquals(StopReason.COMPLETE, result.stopReason());
		AgentEvent.ApprovalResolved resolved = resolved(events);
		assertEquals(ApprovalOutcome.REJECTED, resolved.outcome());
		assertEquals("Not now.", resolved.comment());
		assertEquals("messenger", resolved.answeredVia());
	}

	private static AgentEvent.ApprovalResolved resolved(List<AgentEvent> events) {
		synchronized (events) {
			return events.stream()
				.filter(AgentEvent.ApprovalResolved.class::isInstance)
				.map(AgentEvent.ApprovalResolved.class::cast)
				.findFirst()
				.orElseThrow(() -> new AssertionError("The approval did not end: " + events));
		}
	}

	/** Switching auto-approve on during the turn: the next writes of that turn are not asked (#943). */
	public void testSwitchingOnDuringTheTurnStopsAsking() throws Exception {
		_chat.setApprovalMode(ApprovalMode.MANUAL);
		List<String> asked = Collections.synchronizedList(new ArrayList<>());
		AgentEventListener switchesOnAtTheFirstCard = event -> {
			if (event instanceof AgentEvent.ApprovalRequired required) {
				if (_store.isPending(required.approvalRequestId())) {
					asked.add(required.toolCallId());
				}
				if ("call-0".equals(required.toolCallId())) {
					// The person switches the chat to auto-approve at the first card; the browser
					// then answers that card for them, and leaves.
					_chat.setApprovalMode(ApprovalMode.AUTO_APPROVE);
					_store.end(required.approvalRequestId(), answer("APPROVED"), null);
				}
			}
		};

		AgentResult result = runWrites(3, switchesOnAtTheFirstCard);

		assertEquals(StopReason.COMPLETE, result.stopReason());
		assertEquals("Only the write before the switch is asked.", List.of("call-0"), asked);
	}

	/** Switching auto-approve off during the turn: the next writes of that turn are asked (#943). */
	public void testSwitchingOffDuringTheTurnStartsAsking() throws Exception {
		_chat.setApprovalMode(ApprovalMode.AUTO_APPROVE);
		List<String> asked = Collections.synchronizedList(new ArrayList<>());
		AtomicInteger announced = new AtomicInteger();
		AgentEventListener switchesOffAtTheFirstWrite = event -> {
			if (event instanceof AgentEvent.ApprovalRequired required) {
				if (announced.getAndIncrement() == 0) {
					_chat.setApprovalMode(ApprovalMode.MANUAL);
				}
				if (_store.isPending(required.approvalRequestId())) {
					asked.add(required.toolCallId());
					_store.end(required.approvalRequestId(), answer("APPROVED"), null);
				}
			}
		};

		AgentResult result = runWrites(3, switchesOffAtTheFirstWrite);

		assertEquals(StopReason.COMPLETE, result.stopReason());
		assertEquals("Every write after the switch is asked.", List.of("call-1", "call-2"), asked);
	}

	/** A tool that asks at every call asks while the chat approves automatically. */
	public void testAutoApproveDoesNotAnswerAToolThatAsksAtEveryCall() throws Exception {
		_confirmEveryCall = true;
		_chat.setApprovalMode(ApprovalMode.AUTO_APPROVE);
		List<String> asked = Collections.synchronizedList(new ArrayList<>());
		AgentEventListener confirms = event -> {
			if (event instanceof AgentEvent.ApprovalRequired required
				&& _store.isPending(required.approvalRequestId())) {
				asked.add(required.toolCallId());
				_store.end(required.approvalRequestId(), answer("APPROVED"), null);
			}
		};

		AgentResult result = runWrites(2, confirms);

		assertEquals(StopReason.COMPLETE, result.stopReason());
		assertEquals(List.of("call-0", "call-1"), asked);
	}

	/** A person answers in a chat window in every mode, and nobody in a run without a person. */
	public void testOnlyARunWithAPersonCanConfirm() {
		RunOrigin window = RunOrigin.window(TLContextManager.getSubSession(), account);
		for (ApprovalMode mode : ApprovalMode.values()) {
			_chat.setApprovalMode(mode);
			assertTrue(context(window).canConfirm());
			assertFalse("A scheduled run has nobody to ask.", context(window.withUnattended()).canConfirm());
		}
	}

	private ToolContext context(RunOrigin origin) {
		return ChatProcessor.buildToolContext(_store, origin, _chat, null, new CancellationToken());
	}

	/**
	 * Runs a turn in which the model makes the given number of writes one after the other, with the
	 * approval callback of a chat run over {@link #_chat}.
	 *
	 * <p>
	 * A run that is still waiting for an approval after {@link #RUN_SECONDS} fails the test; its
	 * waits are then answered, so that it does not outlive the test.
	 * </p>
	 */
	private AgentResult runWrites(int writes, AgentEventListener person) throws Exception {
		return runWrites(writes, person, new CancellationToken());
	}

	/**
	 * {@link #runWrites(int, AgentEventListener)} for a run that the given token stops.
	 */
	private AgentResult runWrites(int writes, AgentEventListener person, CancellationToken token)
			throws Exception {
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Write."))));
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(new WriteTool(_confirmEveryCall));
		catalog.freeze();
		ApprovalCallback approval =
			ChatProcessor.buildToolContext(_store, RunOrigin.window(TLContextManager.getSubSession(), account), _chat, null, token)
				.approval();
		ToolContext context = new ToolContext(asksForWrites(), approval, TransactionScope.NOOP, token);
		AgentLoop loop = new AgentLoop(new AgentParams(MODEL, "You write.", 10,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), writesThenAnswers(writes), catalog);

		CompletableFuture<AgentResult> run =
			CompletableFuture.supplyAsync(() -> {
				try (RunCancellationBinding.Binding binding = RunCancellationBinding.bind(token)) {
					return loop.run(conversation, context, person);
				}
			});
		try {
			return run.get(RUN_SECONDS, TimeUnit.SECONDS);
		} catch (TimeoutException ex) {
			List<String> waiting = new ArrayList<>();
			for (PendingApproval pending : _store.getPendingApprovals()) {
				waiting.add(pending.request().toolCallId());
				_store.end(pending.id(), answer("REJECTED"), null);
			}
			fail("The run still waits for an approval nobody is going to give: " + waiting);
			return null;
		}
	}

	private static InteractionAnswer answer(String response) {
		return InteractionAnswer.resolved(response, null, null, "test");
	}

	/** A model that makes one write per turn, the given number of times, and then answers. */
	private static LLMProvider writesThenAnswers(int writes) {
		AtomicInteger calls = new AtomicInteger();
		return (request, handler) -> {
			int call = calls.getAndIncrement();
			List<ContentPart> content;
			if (call < writes) {
				// Arguments of its own each time: the loop blocks a call repeated with the same ones.
				ToolCall write = new ToolCall("call-" + call, WriteTool.NAME, "{\"n\":" + call + "}");
				handler.onEvent(new StreamEvent.ToolCallStart(0, write.id(), write.name()));
				handler.onEvent(new StreamEvent.ToolCallDelta(0, write.arguments()));
				content = List.of(write);
			} else if (call == writes) {
				content = List.of(new TextContent("Done."));
				handler.onEvent(new StreamEvent.TextDelta(0, "Done."));
			} else {
				throw new ProviderException(ProviderException.Kind.INVALID_REQUEST, 400,
					"No more answers (call " + call + ").");
			}
			handler.onEvent(new StreamEvent.MessageComplete("msg-" + call, MODEL,
				call < writes ? "tool_use" : "end_turn", USAGE, content));
		};
	}

	/** A context that permits every tool and asks for every write, as the chat's default does. */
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

	/** A write that needs an approval and changes nothing. */
	private static final class WriteTool implements Tool {

		static final String NAME = "write";

		private final boolean _everyCall;

		WriteTool(boolean everyCall) {
			_everyCall = everyCall;
		}

		@Override
		public boolean confirmEveryCall() {
			return _everyCall;
		}

		@Override
		public String name() {
			return NAME;
		}

		@Override
		public String description() {
			return "Writes.";
		}

		@Override
		public ToolSchema schema() {
			return new ToolSchema(NAME, "Writes.", "{}");
		}

		@Override
		public ToolMode mode() {
			return ToolMode.STRUCTURAL;
		}

		@Override
		public boolean isConcurrencySafe() {
			return false;
		}

		@Override
		public ToolResult execute(Map<String, Object> args, ToolExecutionContext context) {
			return ToolResult.of("Written.");
		}
	}

	/** */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatApprovalDuringTurn.class),
				ModelService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE));
	}
}
