/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventAssertions;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.execution.WaitUntilCancelled;
import com.top_logic.ai.core.memory.ByteBasedTokenEstimator;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.memory.SummarizingStrategy;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;

/**
 * When {@link AgentLoop} checks the compaction budget, relative to the request it protects.
 *
 * <p>
 * The contract of Gitea #367: a conversation that no longer fits its budget is compacted
 * <em>before</em> the turn's request is built, so it never spends a round trip on a request the
 * model cannot take. The provider below refuses an oversized request the way a real API does, and
 * every test here counts what reached it.
 * </p>
 */
public class TestCompactionOrder extends TestCase {

	/** Tool execution runs in a system interaction, so the thread context has to be up. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestCompactionOrder.class)));
	}

	private static final Instant T0 = Instant.parse("2026-09-19T12:00:00Z");

	private static final String MODEL = "test-model";

	/** Tokens the model can take. A request over this is refused, as a real API would. */
	private static final int HARD_CONTEXT_LIMIT = 700;

	/** Tool output large enough that keeping it costs more than the whole budget. */
	private static final String FAT_RESULT = "y".repeat(6000);

	private static final String SUMMARY = "The user asked many questions.";

	private static final ToolSchema READ_REPORT =
		new ToolSchema("readReport", "Reads the report.", "{\"type\":\"object\"}");

	/**
	 * An over-budget conversation is compacted before anything is sent.
	 *
	 * <p>
	 * This is the regression: the check used to run at the <em>end</em> of a turn, so the first
	 * request of such a conversation was built, sent, refused with a context overflow, and only then
	 * compacted and retried - two requests where one does.
	 * </p>
	 */
	public void testAnOverBudgetConversationIsNotSentBeforeItIsCompacted() {
		ConversationMemory memory = memory();
		fillBeyondBudget(memory);
		assertTrue("Premise: the conversation must be over budget before the run starts.",
			memory.shouldCompact());

		ScriptedModel provider = refusingOversized(answering());
		List<AgentEvent> events = run(memory, provider);

		assertEquals("The over-budget conversation must reach the provider exactly once.",
			1, provider.requests().size());
		assertEquals("No request may have been refused.", 0, refused(provider));
		assertEquals(List.of("proactive"), compactionTriggers(events));
		assertEquals(StopReason.COMPLETE, resultOf(events));
	}

	/** The compaction is reported before the request it spares, not after it. */
	public void testTheCompactionIsReportedBeforeTheRequestItSpares() {
		ConversationMemory memory = memory();
		fillBeyondBudget(memory);

		List<AgentEvent> events = run(memory, refusingOversized(answering()));

		assertEquals("Turn, compaction, request - in that order.",
			List.of("TurnStarted", "CompactionStarted", "CompactionCompleted", "ContextComposition"),
			outline(events));
	}

	/**
	 * A turn whose tool results blew the budget is compacted before the next turn's request.
	 *
	 * <p>
	 * That is the other half of the same question: tool results are appended during the turn, and
	 * the next moment they are actually used is the request of the turn that follows. Nothing is
	 * refused in between.
	 * </p>
	 */
	public void testAGrownTurnIsCompactedBeforeTheNextRequest() {
		ConversationMemory memory = memory();
		memory.add(new UserMessage("u1", T0, List.of(new TextContent("Read the report."))));

		ScriptedModel provider = refusingOversized(callsTheToolThenAnswers());
		List<AgentEvent> events = run(memory, provider);

		assertEquals("One request per turn, and no retry.", 2, provider.requests().size());
		assertEquals("No request may have been refused.", 0, refused(provider));
		assertEquals(List.of("proactive"), compactionTriggers(events));
		assertEquals("The compaction belongs to the turn that would have sent the fat history.",
			List.of(2), compactionTurns(events));
		assertEquals("Turn one sends, turn two compacts and only then sends.",
			List.of("TurnStarted", "ContextComposition", "TurnStarted",
				"CompactionStarted", "CompactionCompleted", "ContextComposition"),
			outline(events));
		assertEquals(StopReason.COMPLETE, resultOf(events));
	}

	/** A conversation that fits its budget is left alone - the ordinary session is untouched. */
	public void testAConversationWithinBudgetIsNotCompacted() {
		ConversationMemory memory = memory();
		memory.add(new UserMessage("u1", T0, List.of(new TextContent("Anything to do?"))));

		ScriptedModel provider = refusingOversized(answering());
		List<AgentEvent> events = run(memory, provider);

		assertEquals(1, provider.requests().size());
		assertEquals(List.of(), compactionTriggers(events));
		assertEquals(StopReason.COMPLETE, resultOf(events));
	}

	/**
	 * A run that ends over budget does not compact on its way out; the next run does, before its
	 * first request.
	 *
	 * <p>
	 * This is the deliberate part of the change. The end-of-turn check used to fire once more after
	 * the last turn, spending a summarizer call on a conversation that may never be continued. The
	 * work it did is not lost: whoever continues the conversation compacts it at the start of their
	 * first turn, which is the point at which it would otherwise cost a refused request.
	 * </p>
	 */
	public void testTheCompactionOfALastTurnIsDeferredToTheNextRun() {
		ConversationMemory memory = memory();
		memory.add(new UserMessage("u1", T0, List.of(new TextContent("Read the report."))));

		List<AgentEvent> first = run(memory, refusingOversized(callsTheToolThenAnswers()), 1);
		assertEquals("A single turn that only calls a tool cannot finish.",
			StopReason.MAX_TURNS, resultOf(first));
		assertEquals("Nothing is compacted after the last turn of a run.",
			List.of(), compactionTriggers(first));
		assertTrue("Premise: that run left the conversation over budget.", memory.shouldCompact());

		memory.add(new UserMessage("u2", T0, List.of(new TextContent("And now?"))));
		ScriptedModel provider = refusingOversized(answering());
		List<AgentEvent> second = run(memory, provider);

		assertEquals(List.of("proactive"), compactionTriggers(second));
		assertEquals("The deferred compaction still costs no request.", 0, refused(provider));
		assertEquals(1, provider.requests().size());
		assertEquals(StopReason.COMPLETE, resultOf(second));
	}

	/**
	 * Half of the budget is taken by what a request holds besides its messages: one compaction makes
	 * room for it, so the next requests trigger none, and the model still has the summary.
	 */
	public void testOneCompactionMakesRoomForTheWholeRequest() {
		int overhead = 5_000;
		AtomicInteger summaries = new AtomicInteger();
		LLMProvider summarizer = new ScriptedModel((request, turn) -> {
			summaries.incrementAndGet();
			return Reply.text(SUMMARY).withUsage(usage(10));
		});
		ConversationMemory memory = new ConversationMemory(new Conversation(), new ByteBasedTokenEstimator(),
			new SummarizingStrategy(summarizer, MODEL, 512, 1), 20_000, 10_000);
		ScriptedModel provider = new ScriptedModel(
			(request, turn) -> Reply.text("Done.").withUsage(usage(overhead + tokens(request))));

		List<Integer> compactedIn = new ArrayList<>();
		int compactions = 0;
		int question = 0;
		while (question < 40 && (compactions == 0 || question < compactedIn.get(0) + 3)) {
			question++;
			memory.add(new UserMessage("u" + question, T0, List.of(new TextContent("q".repeat(1_600)))));
			List<AgentEvent> events = run(memory, provider);
			for (AgentEvent event : events) {
				if (event instanceof AgentEvent.CompactionCompleted completed) {
					compactions++;
					compactedIn.add(question);
					assertTrue("The request fits the budget after the compaction: "
						+ completed.result().tokensAfter(),
						completed.result().tokensAfter() < memory.usableTokens());
				}
			}
			assertEquals(StopReason.COMPLETE, resultOf(events));
		}

		assertEquals("One compaction, and none in the turns after it: " + compactedIn, 1, compactions);
		assertEquals(1, summaries.get());
		assertEquals("Three more questions were answered.", compactedIn.get(0) + 3, question);
		List<ProviderRequest> requests = provider.requests();
		assertTrue("The model still has the summary.",
			requests.get(requests.size() - 1).messages().stream().anyMatch(TestCompactionOrder::isTheSummary));
	}

	/**
	 * What a request holds besides its messages exceeds the budget on its own: a short conversation is
	 * left as it is, turn after turn. One that outgrows the share left to the messages is compacted
	 * once, and then left alone again.
	 */
	public void testAnOverheadAboveTheBudgetDoesNotCostTheHistory() {
		int overhead = 11_000;
		AtomicInteger summaries = new AtomicInteger();
		LLMProvider summarizer = new ScriptedModel((request, turn) -> {
			summaries.incrementAndGet();
			return Reply.text(SUMMARY).withUsage(usage(10));
		});
		ConversationMemory memory = new ConversationMemory(new Conversation(), new ByteBasedTokenEstimator(),
			new SummarizingStrategy(summarizer, MODEL, 512, 1), 20_000, 10_000);
		ScriptedModel provider = new ScriptedModel(
			(request, turn) -> Reply.text("Done.").withUsage(usage(overhead + tokens(request))));

		List<AgentEvent> events = new ArrayList<>();
		for (int question = 1; question <= 5; question++) {
			memory.add(new UserMessage("u" + question, T0, List.of(new TextContent("Question " + question))));
			events.addAll(run(memory, provider));
		}
		assertTrue("Premise: every request is over the budget.", memory.estimateTokens() > memory.usableTokens());
		assertEquals(List.of(), compactionTriggers(events));
		assertEquals("The history is complete.", List.of("u1", "u2", "u3", "u4", "u5"),
			memory.messages().stream().filter(UserMessage.class::isInstance).map(Message::id).toList());

		memory.add(new UserMessage("long", T0, List.of(new TextContent("q".repeat(12_000)))));
		events.addAll(run(memory, provider));
		for (int question = 6; question <= 9; question++) {
			memory.add(new UserMessage("u" + question, T0, List.of(new TextContent("Question " + question))));
			events.addAll(run(memory, provider));
		}

		assertEquals("One compaction, then quiet.", List.of("proactive"), compactionTriggers(events));
		assertEquals(1, summaries.get());
		assertTrue("The model still has the summary.",
			provider.requests().get(provider.requests().size() - 1).messages().stream()
				.anyMatch(TestCompactionOrder::isTheSummary));
	}

	/**
	 * A run that is cancelled while it waits for the summary ends as cancelled at once. Its history is
	 * what it was before: not truncated, and no request is sent with it.
	 */
	public void testCancelDuringTheCompactionBeforeARequest() {
		ScriptedModel provider = refusingOversized(answering());

		List<AgentEvent> events = assertHistorySurvivesCancel(provider, HARD_CONTEXT_LIMIT, 0, "proactive");

		assertEquals(0, provider.requests().size());
		assertEquals(0, completed(events).totalUsage().totalTokens());
	}

	/** The same for the compaction that answers a refused request. */
	public void testCancelDuringTheCompactionAfterARefusal() {
		ScriptedModel provider = refusingOversized(answering());

		// Just within the budget, so that the run sends the request.
		assertHistorySurvivesCancel(provider, 4 * HARD_CONTEXT_LIMIT, 1_000, "reactive");

		assertEquals("The refused request is not repeated.", 1, provider.requests().size());
		assertEquals(1, refused(provider));
	}

	/**
	 * @param overhead
	 *        What a request holds besides its messages.
	 */
	private static List<AgentEvent> assertHistorySurvivesCancel(ScriptedModel provider, int budget, int overhead,
			String trigger) {
		WaitUntilCancelled summary = new WaitUntilCancelled();
		ConversationMemory memory = new ConversationMemory(new Conversation(), new ByteBasedTokenEstimator(),
			new SummarizingStrategy(new ScriptedModel(summary.asModel()), MODEL, 512, 1), 2 * budget, budget);
		memory.updateTokenBaseline(usage(overhead));
		fillBeyondBudget(memory);
		List<Message> before = List.copyOf(memory.messages());
		CancellationToken token = new CancellationToken();
		Thread stop = new Thread(() -> {
			summary.awaitEntered();
			token.cancel();
		});
		stop.start();

		List<AgentEvent> events = new ArrayList<>();
		AgentResult result = new AgentLoop(params(5), provider, fatResultRegistry(), memory).run(
			new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE, TransactionScope.NOOP, token),
			events::add);

		assertEquals(StopReason.ABORTED, result.stopReason());
		assertEquals(StopReason.ABORTED, resultOf(events));
		assertEquals(before, memory.messages());
		assertEquals(List.of(trigger), compactionTriggers(events));
		assertFalse("No history was replaced: " + outline(events), outline(events).contains("CompactionCompleted"));
		assertNull("A cancellation is no error.",
			AgentEventAssertions.firstOfType(events, AgentEvent.ProviderError.class));
		return events;
	}

	private static AgentEvent.RunCompleted completed(List<AgentEvent> events) {
		return AgentEventAssertions.firstOfType(events, AgentEvent.RunCompleted.class);
	}

	private static boolean isTheSummary(Message message) {
		return message instanceof UserMessage user && user.content().stream()
			.anyMatch(part -> part instanceof TextContent text && text.text().endsWith(SUMMARY));
	}

	// ---- Harness ----

	/**
	 * A model that answers with the given script and refuses the oversized requests, the way a
	 * provider API does.
	 */
	private static ScriptedModel refusingOversized(Script answers) {
		return new ScriptedModel((request, turn) -> {
			int requested = tokens(request);
			if (requested > HARD_CONTEXT_LIMIT) {
				throw new ProviderException(ProviderException.Kind.CONTEXT_WINDOW_EXCEEDED, 400,
					"Request of " + requested + " tokens exceeds the context window.");
			}
			return answers.reply(request, turn);
		});
	}

	/** How many of the requests the given model received were refused for being too large. */
	private static long refused(ScriptedModel provider) {
		return provider.requests().stream().filter(request -> tokens(request) > HARD_CONTEXT_LIMIT).count();
	}

	private static int tokens(ProviderRequest request) {
		return new ByteBasedTokenEstimator().estimateTokens(request.messages());
	}

	/** Answers every request with the same plain text. */
	private static Script answering() {
		return (request, turn) -> Reply.text("Done.").withUsage(usage(200));
	}

	/**
	 * Calls the fat tool on the first request and answers on every later one.
	 *
	 * <p>
	 * Counts its calls itself rather than the turns of the conversation, which the compaction this
	 * test is about rewrites.
	 * </p>
	 */
	private static Script callsTheToolThenAnswers() {
		AtomicInteger call = new AtomicInteger();
		return (request, turn) -> call.getAndIncrement() > 0
			? Reply.text("Done.").withUsage(usage(200))
			: Reply.of(new ToolCall("tc1", READ_REPORT.name(), "{}")).withUsage(usage(400));
	}

	private static List<AgentEvent> run(ConversationMemory memory, ScriptedModel provider) {
		return run(memory, provider, 5);
	}

	private static List<AgentEvent> run(ConversationMemory memory, ScriptedModel provider, int maxTurns) {
		List<AgentEvent> events = new ArrayList<>();
		AgentEventListener capture = events::add;
		new AgentLoop(params(maxTurns), provider, fatResultRegistry(), memory)
			.run(ToolContext.EMPTY, capture);
		return events;
	}

	/**
	 * The events this issue is about, in the order they were emitted: the turns, the compactions
	 * and the requests. Everything else a run emits is noise here.
	 */
	private static List<String> outline(List<AgentEvent> events) {
		List<String> outline = new ArrayList<>();
		for (AgentEvent event : events) {
			if (event instanceof AgentEvent.TurnStarted) {
				outline.add("TurnStarted");
			} else if (event instanceof AgentEvent.CompactionStarted) {
				outline.add("CompactionStarted");
			} else if (event instanceof AgentEvent.CompactionCompleted) {
				outline.add("CompactionCompleted");
			} else if (event instanceof AgentEvent.ContextComposition) {
				outline.add("ContextComposition");
			}
		}
		return outline;
	}

	private static List<String> compactionTriggers(List<AgentEvent> events) {
		return events.stream()
			.filter(AgentEvent.CompactionStarted.class::isInstance)
			.map(event -> ((AgentEvent.CompactionStarted) event).trigger())
			.toList();
	}

	private static List<Integer> compactionTurns(List<AgentEvent> events) {
		return events.stream()
			.filter(AgentEvent.CompactionStarted.class::isInstance)
			.map(event -> ((AgentEvent.CompactionStarted) event).turnNumber())
			.toList();
	}

	private static StopReason resultOf(List<AgentEvent> events) {
		return events.stream()
			.filter(AgentEvent.RunCompleted.class::isInstance)
			.map(event -> ((AgentEvent.RunCompleted) event).reason())
			.findFirst().orElseThrow();
	}

	/** Enough exchanges to push the conversation past its budget before a run starts. */
	private static void fillBeyondBudget(ConversationMemory memory) {
		memory.add(new UserMessage("u0", T0, List.of(new TextContent(FAT_RESULT))));
		memory.add(new UserMessage("u1", T0, List.of(new TextContent("Anything else to do?"))));
	}

	/**
	 * A window of 1400 tokens with 700 reserved, so compaction triggers at the same 700 tokens the
	 * provider refuses to exceed.
	 */
	private static ConversationMemory memory() {
		return new ConversationMemory(new Conversation(), new ByteBasedTokenEstimator(),
			new SummarizingStrategy(summarizer(), MODEL, 512, 1),
			2 * HARD_CONTEXT_LIMIT, HARD_CONTEXT_LIMIT);
	}

	/** Stands in for the summarizer model, which is a plain provider call like any other. */
	private static LLMProvider summarizer() {
		return new ScriptedModel((request, turn) -> Reply.text("The report was read.").withUsage(usage(10)));
	}

	private static AgentParams params(int maxTurns) {
		return new AgentParams(MODEL, "You are a test assistant.", maxTurns,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS);
	}

	private static TokenUsage usage(int inputTokens) {
		return new TokenUsage(inputTokens, 20, 0, 0, 0);
	}

	private static ToolCatalog fatResultRegistry() {
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(ToolStubs.builder(READ_REPORT.name()).description(READ_REPORT.description())
			.schema(READ_REPORT).result(FAT_RESULT).build());
		catalog.freeze();
		return catalog;
	}

	/** Guards the premise these tests rest on: the fat result is worth more than the budget. */
	public void testFatResultDoesNotFitTheBudget() {
		int fat = new ByteBasedTokenEstimator().estimateTokens(
			List.of(new UserMessage("x", T0, List.of(new TextContent(FAT_RESULT)))));
		assertTrue("The fat result has to be worth more than the whole budget, or nothing in "
			+ "this test compacts: " + fat, fat > HARD_CONTEXT_LIMIT);
	}
}
