/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.memory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.TestCase;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.CompactionMarker;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.tool.api.CancellationToken;

/**
 * Tests for {@link SummarizingStrategy}.
 */
public class TestSummarizingStrategy extends TestCase {

	private static final Instant T0 = Instant.parse("2026-04-06T12:00:00Z");

	private static final TokenUsage USAGE = new TokenUsage(100, 50, 0, 0, 0);

	private final TokenEstimator _estimator = new ByteBasedTokenEstimator();

	private UserMessage userMsg(String id, String text) {
		return new UserMessage(id, T0, List.of(new TextContent(text)));
	}

	private AssistantMessage assistantMsg(String id, String text) {
		return new AssistantMessage(id, T0, List.of(new TextContent(text)),
			TokenUsage.EMPTY, "stop");
	}

	private AssistantMessage toolCallMsg(String id, String callId) {
		return new AssistantMessage(id, T0,
			List.of(new ToolCall(callId, "someTool", "{}")),
			TokenUsage.EMPTY, "tool_use");
	}

	private ToolResultMessage toolResultMsg(String id, String callId, String text) {
		return new ToolResultMessage(id, T0, callId, "someTool",
			new ToolState.Completed(text, T0, T0, false));
	}

	private static String textOf(UserMessage msg) {
		StringBuilder sb = new StringBuilder();
		for (ContentPart part : msg.content()) {
			if (part instanceof TextContent tc) {
				sb.append(tc.text());
			}
		}
		return sb.toString();
	}

	/** Creates a mock provider that returns the given summary text. */
	private LLMProvider summaryProvider(String summaryText) {
		return new ScriptedModel((request, turn) -> Reply.text(summaryText).withUsage(USAGE));
	}

	/** Summarizes old messages, preserves recent ones. */
	public void testSummarizesOldPreservesRecent() {
		String longText = "x".repeat(400); // 100 tokens each
		List<Message> messages = List.of(
			userMsg("u1", longText),
			assistantMsg("a1", longText),
			userMsg("u2", longText),
			assistantMsg("a2", longText),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"));

		LLMProvider provider = summaryProvider("Summary of old conversation.");

		SummarizingStrategy strategy = new SummarizingStrategy(provider, "test-model", 4096);
		CompactionResult result = strategy.compact(messages, 250, _estimator);

		// Result should have: CompactionMarker + UserMessage(summary) + 4 preserved messages
		assertTrue(result.replacementMessages().get(0) instanceof CompactionMarker);
		assertTrue(result.replacementMessages().get(1) instanceof UserMessage);
		UserMessage summary = (UserMessage) result.replacementMessages().get(1);
		assertTrue(textOf(summary).contains("Summary of old conversation."));

		// 4 recent messages preserved (u2, a2, u3, a3)
		assertEquals(6, result.replacementMessages().size());
		assertEquals("u2", result.replacementMessages().get(2).id());
		assertEquals("a2", result.replacementMessages().get(3).id());
		assertEquals("u3", result.replacementMessages().get(4).id());
		assertEquals("a3", result.replacementMessages().get(5).id());
		assertEquals(2, result.messagesSummarized());
	}

	/** Falls back to truncation when LLM call fails. */
	public void testFallsBackOnProviderError() {
		String longText = "x".repeat(400);
		List<Message> messages = List.of(
			userMsg("u1", longText),
			assistantMsg("a1", longText),
			userMsg("u2", longText),
			assistantMsg("a2", longText),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"));

		LLMProvider failingProvider = new ScriptedModel((request, turn) -> {
			throw new ProviderException(
				ProviderException.Kind.OVERLOADED, 500, "Internal error");
		});

		SummarizingStrategy strategy = new SummarizingStrategy(failingProvider, "test-model", 4096);
		CompactionResult result = strategy.compact(messages, 50, _estimator);

		// Should still produce a valid result via truncation fallback
		assertNotNull(result);
		assertTrue(result.replacementMessages().size() > 0);
		assertTrue(result.replacementMessages().get(0) instanceof CompactionMarker);
	}

	/** Passes conversation messages to the LLM for summarization. */
	public void testPassesMessagesToProvider() {
		AtomicReference<ProviderRequest> captured = new AtomicReference<>();

		LLMProvider capturingProvider = new ScriptedModel((request, turn) -> {
			captured.set(request);
			return Reply.text("Summary.").withUsage(USAGE);
		});

		List<Message> messages = List.of(
			userMsg("u1", "x".repeat(400)),
			assistantMsg("a1", "x".repeat(400)),
			userMsg("u2", "x".repeat(400)),
			assistantMsg("a2", "x".repeat(400)),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"));

		SummarizingStrategy strategy = new SummarizingStrategy(capturingProvider, "sum-model", 4096);
		strategy.compact(messages, 50, _estimator);

		ProviderRequest req = captured.get();
		assertNotNull(req);
		assertEquals("sum-model", req.model());
		assertNotNull(req.systemPrompt());
		assertFalse(req.messages().isEmpty());
	}

	/**
	 * The summarizer gets no images, but the file names of those that have one, cleaned as in every
	 * request.
	 */
	public void testImagesAreNamedToTheSummarizer() {
		AtomicReference<ProviderRequest> captured = new AtomicReference<>();
		LLMProvider capturingProvider = new ScriptedModel((request, turn) -> {
			captured.set(request);
			return Reply.text("Summary.").withUsage(USAGE);
		});
		String url = "data:image/png;base64,AAAA";
		List<Message> messages = List.of(
			new UserMessage("u1", T0, List.of(new TextContent("x".repeat(400)),
				new ImageContent(url, "image/png", "the \"new\"\nchart.png"), new ImageContent(url, "image/png"))),
			assistantMsg("a1", "x".repeat(400)),
			userMsg("u2", "x".repeat(400)),
			assistantMsg("a2", "x".repeat(400)),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"));

		new SummarizingStrategy(capturingProvider, "sum-model", 4096).compact(messages, 50, _estimator);

		assertEquals(List.of(new TextContent("x".repeat(400)), new TextContent("[image \"the 'new' chart.png\"]"),
			new TextContent("[image]")), ((UserMessage) captured.get().messages().get(0)).content());
	}

	/**
	 * The identifier of every stored file reaches the summarizer: that of an image in its placeholder,
	 * that of the others with the attachment, and the prompt asks to keep it.
	 */
	public void testStoredFilesKeepTheirIdentifier() {
		AtomicReference<ProviderRequest> captured = new AtomicReference<>();
		LLMProvider capturingProvider = new ScriptedModel((request, turn) -> {
			captured.set(request);
			return Reply.text("Summary.").withUsage(USAGE);
		});
		PdfContent pdf = new PdfContent("JVBERi0=", "application/pdf", "offer.pdf", "AgentFile:2");
		FileContent csv = new FileContent("AgentFile:3", "data.csv", "text/csv", 5);
		List<Message> messages = List.of(
			new UserMessage("u1", T0, List.of(new TextContent("x".repeat(400)),
				new ImageContent("data:image/png;base64,AAAA", "image/png", "chart.png", "AgentFile:1"), pdf, csv)),
			assistantMsg("a1", "x".repeat(400)),
			userMsg("u2", "x".repeat(400)),
			assistantMsg("a2", "x".repeat(400)),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"));

		new SummarizingStrategy(capturingProvider, "sum-model", 4096).compact(messages, 50, _estimator);

		assertEquals(List.of(new TextContent("x".repeat(400)),
			new TextContent("[image \"chart.png\" (AgentFile:1)]"), pdf, csv),
			((UserMessage) captured.get().messages().get(0)).content());
		assertTrue(captured.get().systemPrompt().contains("Every attached file"));
	}

	/**
	 * The request ends with the instruction to summarize, also where the summarized messages end with
	 * a tool result: a model left with that result takes the next step of the work instead, and the
	 * step would replace the history.
	 */
	public void testRequestEndsWithTheInstruction() {
		AtomicReference<ProviderRequest> captured = new AtomicReference<>();
		LLMProvider capturingProvider = new ScriptedModel((request, turn) -> {
			captured.set(request);
			return Reply.text("Summary.").withUsage(USAGE);
		});

		List<Message> messages = List.of(
			userMsg("u1", "x".repeat(400)),
			toolCallMsg("a1", "call-1"),
			toolResultMsg("t1", "call-1", "x".repeat(400)),
			assistantMsg("a2", "recent"),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"),
			userMsg("u4", "recent"));

		CompactionResult result =
			new SummarizingStrategy(capturingProvider, "sum-model", 4096).compact(messages, 50, _estimator);

		List<Message> sent = captured.get().messages();
		assertTrue(textOf((UserMessage) sent.get(sent.size() - 2)).startsWith("[Tool result: someTool"));
		assertEquals(SummarizingStrategy.SUMMARIZATION_REQUEST, textOf((UserMessage) sent.get(sent.size() - 1)));

		assertFalse("The instruction belongs to the summarizer request, not to the conversation.",
			result.replacementMessages().stream()
				.filter(UserMessage.class::isInstance)
				.anyMatch(m -> textOf((UserMessage) m).contains(SummarizingStrategy.SUMMARIZATION_REQUEST)));
	}

	/** A Failed tool result's error is capped and sent as plain UserMessage text. */
	public void testFailedToolResultErrorTruncated() {
		AtomicReference<ProviderRequest> captured = new AtomicReference<>();
		LLMProvider capturingProvider = new ScriptedModel((request, turn) -> {
			captured.set(request);
			return Reply.text("Summary.").withUsage(USAGE);
		});

		String longError = "e".repeat(SummarizingStrategy.MAX_TOOL_RESULT_CHARS + 500);
		List<Message> messages = List.of(
			userMsg("u1", "x".repeat(400)),
			toolCallMsg("a1", "call-1"),
			new ToolResultMessage("t1", T0, "call-1", "someTool",
				new ToolState.Failed(longError, T0, T0, false)),
			userMsg("u2", "x".repeat(400)),
			assistantMsg("a2", "x".repeat(400)),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"));

		SummarizingStrategy strategy = new SummarizingStrategy(capturingProvider, "sum-model", 4096);
		strategy.compact(messages, 50, _estimator);

		ProviderRequest req = captured.get();
		assertNotNull(req);
		// ToolResultMessage is converted to a UserMessage with text; no raw tool_result block.
		assertFalse("Provider request must not contain ToolResultMessage",
			req.messages().stream().anyMatch(ToolResultMessage.class::isInstance));
		// The error text must appear truncated inside the UserMessage.
		boolean sawTruncatedError = req.messages().stream()
			.filter(UserMessage.class::isInstance)
			.map(UserMessage.class::cast)
			.flatMap(um -> um.content().stream())
			.filter(TextContent.class::isInstance)
			.map(TextContent.class::cast)
			.map(TextContent::text)
			.anyMatch(t -> t.contains("[Tool error: someTool →")
				&& t.contains("[truncated:"));
		assertTrue("Failed tool result's error must be truncated before being sent to the summarizer",
			sawTruncatedError);
	}

	/** Tool calls and results are converted to text so the provider never receives tool_use blocks. */
	public void testToolCallsConvertedToTextForSummarizer() {
		AtomicReference<ProviderRequest> captured = new AtomicReference<>();
		LLMProvider capturingProvider = new ScriptedModel((request, turn) -> {
			captured.set(request);
			return Reply.text("Summary.").withUsage(USAGE);
		});

		List<Message> messages = List.of(
			userMsg("u1", "x".repeat(400)),
			toolCallMsg("a1", "call-1"),
			toolResultMsg("t1", "call-1", "the output"),
			userMsg("u2", "x".repeat(400)),
			assistantMsg("a2", "x".repeat(400)),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"));

		SummarizingStrategy strategy = new SummarizingStrategy(capturingProvider, "sum-model", 4096);
		strategy.compact(messages, 50, _estimator);

		ProviderRequest req = captured.get();
		assertNotNull(req);
		// No tool_result blocks
		assertFalse("Provider request must not contain ToolResultMessage",
			req.messages().stream().anyMatch(ToolResultMessage.class::isInstance));
		// No tool_use blocks inside AssistantMessages
		assertFalse("Provider request must not contain ToolCall blocks",
			req.messages().stream()
				.filter(AssistantMessage.class::isInstance)
				.map(AssistantMessage.class::cast)
				.flatMap(a -> a.content().stream())
				.anyMatch(ToolCall.class::isInstance));
		// Tool call appears as text in the AssistantMessage
		assertTrue("AssistantMessage must describe the tool call as text",
			req.messages().stream()
				.filter(AssistantMessage.class::isInstance)
				.map(AssistantMessage.class::cast)
				.flatMap(a -> a.content().stream())
				.filter(TextContent.class::isInstance)
				.map(TextContent.class::cast)
				.map(TextContent::text)
				.anyMatch(t -> t.contains("[Called tool: someTool")));
		// Tool result appears as text in a UserMessage
		assertTrue("Tool result must appear as UserMessage text",
			req.messages().stream()
				.filter(UserMessage.class::isInstance)
				.map(UserMessage.class::cast)
				.flatMap(um -> um.content().stream())
				.filter(TextContent.class::isInstance)
				.map(TextContent.class::cast)
				.map(TextContent::text)
				.anyMatch(t -> t.contains("[Tool result: someTool →")));
	}

	/** A provider that streams the given events, one after the other. */
	private static LLMProvider streaming(Runnable afterwards, StreamEvent... events) {
		return (request, handler) -> {
			for (StreamEvent event : events) {
				handler.onEvent(event);
			}
			afterwards.run();
		};
	}

	private static boolean hasSummary(CompactionResult result) {
		return result.replacementMessages().stream().anyMatch(message -> message instanceof UserMessage user
			&& textOf(user).contains(SummarizingStrategy.SUMMARY_PREFIX));
	}

	private List<Message> longConversation() {
		String longText = "x".repeat(400);
		return List.of(userMsg("u1", longText), assistantMsg("a1", longText), userMsg("u2", longText),
			assistantMsg("a2", longText), userMsg("u3", "recent"), assistantMsg("a3", "recent"));
	}

	/**
	 * The request for a summary has the token of the run. Its cancellation is no failure to fall back
	 * from: there is neither a truncated history nor the half of a summary, but what the request has
	 * used is reported.
	 */
	public void testCancelledSummary() {
		for (boolean providerThrows : new boolean[] { false, true }) {
			CancellationToken run = new CancellationToken();
			AtomicReference<CancellationToken> seen = new AtomicReference<>();
			LLMProvider provider = (request, handler) -> {
				seen.set(handler.cancellation());
				streaming(() -> run.cancel(), new StreamEvent.StreamStart(), new StreamEvent.TextDelta(0, "Half a"))
					.stream(request, handler);
				if (providerThrows) {
					throw new ProviderException(ProviderException.Kind.UNKNOWN, 0, "Stream closed.");
				}
			};
			List<TokenUsage> booked = new ArrayList<>();
			SummarizingStrategy strategy = new SummarizingStrategy(provider, "test-model", 4096);

			try (RunCancellationBinding.Binding binding = RunCancellationBinding.bind(run)) {
				strategy.compact(longConversation(), 50, _estimator, 500, (id, model, usage) -> booked.add(usage));
				fail("The cancellation is not reported.");
			} catch (CancellationException ex) {
				// Expected.
			}
			assertSame(run, seen.get());
			assertEquals(1, booked.size());
			assertTrue("The input was sent: " + booked, booked.get(0).inputTokens() > 0);
		}
	}

	/** An answer that ends with an error, or before it is complete, is not used as a summary. */
	public void testHalfSummaryIsNotUsed() {
		Runnable nothing = () -> {
			// The stream just ends.
		};
		StreamEvent start = new StreamEvent.StreamStart();
		StreamEvent half = new StreamEvent.TextDelta(0, "Half a");
		for (LLMProvider provider : List.of(
			streaming(nothing, start, half),
			streaming(nothing, start, half,
				new StreamEvent.Error("Overloaded.", ProviderException.Kind.OVERLOADED)))) {
			CompactionResult result =
				new SummarizingStrategy(provider, "test-model", 4096).compact(longConversation(), 50, _estimator);

			assertTrue(result.replacementMessages().get(0) instanceof CompactionMarker);
			assertFalse(hasSummary(result));
		}
	}

	/** Falls back to truncation when the LLM returns an empty summary. */
	public void testFallsBackOnEmptySummary() {
		String longText = "x".repeat(400);
		List<Message> messages = List.of(
			userMsg("u1", longText),
			assistantMsg("a1", longText),
			userMsg("u2", longText),
			assistantMsg("a2", longText),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"));

		LLMProvider emptyProvider = new ScriptedModel((request, turn) -> Reply.of().withUsage(USAGE));

		SummarizingStrategy strategy = new SummarizingStrategy(emptyProvider, "test-model", 4096);
		CompactionResult result = strategy.compact(messages, 50, _estimator);

		assertNotNull(result);
		assertTrue(result.replacementMessages().size() > 0);
		assertTrue(result.replacementMessages().get(0) instanceof CompactionMarker);
		// Falls back to truncation: no summary UserMessage with SUMMARY_PREFIX
		assertFalse(result.replacementMessages().stream()
			.filter(UserMessage.class::isInstance)
			.map(UserMessage.class::cast)
			.anyMatch(um -> textOf(um).contains(SummarizingStrategy.SUMMARY_PREFIX)));
	}

	/** When already under budget, returns messages unchanged. */
	public void testAlreadyUnderBudget() {
		List<Message> messages = List.of(
			userMsg("u1", "Hi"),
			assistantMsg("a1", "Hello"));

		LLMProvider provider = summaryProvider("Should not be called.");

		SummarizingStrategy strategy = new SummarizingStrategy(provider, "test-model", 4096);
		CompactionResult result = strategy.compact(messages, 100_000, _estimator);

		assertEquals(2, result.replacementMessages().size());
		assertEquals(0, result.messagesSummarized());
	}

	/** The split never orphans tool results from their originating tool calls. */
	public void testSplitKeepsToolCallAndResultsTogether() {
		String longText = "x".repeat(400);
		// Default minPreserve = 4 would split at index 4 — right between the
		// tool-call assistant message (index 3) and its tool results (indices 4, 5).
		List<Message> messages = List.of(
			userMsg("u1", longText),
			assistantMsg("a1", longText),
			userMsg("u2", longText),
			toolCallMsg("a2", "call-1"),
			toolResultMsg("t1", "call-1", longText),
			toolResultMsg("t2", "call-1", longText),
			userMsg("u3", "recent"),
			assistantMsg("a3", "recent"));

		LLMProvider provider = summaryProvider("Summary.");
		SummarizingStrategy strategy = new SummarizingStrategy(provider, "test-model", 4096);
		CompactionResult result = strategy.compact(messages, 250, _estimator);

		List<Message> replacement = result.replacementMessages();
		// The tool-call message must be preserved together with its results.
		assertTrue(replacement.stream().anyMatch(m -> "a2".equals(m.id())));
		assertTrue(replacement.stream().anyMatch(m -> "t1".equals(m.id())));
		assertTrue(replacement.stream().anyMatch(m -> "t2".equals(m.id())));
		// No preserved message may be a tool result without its tool call.
		for (int i = 0; i < replacement.size(); i++) {
			Message msg = replacement.get(i);
			if (msg instanceof ToolResultMessage tr) {
				final String callId = tr.toolCallId();
				boolean callPreserved = replacement.stream()
					.filter(AssistantMessage.class::isInstance)
					.map(AssistantMessage.class::cast)
					.flatMap(a -> a.content().stream())
					.filter(ToolCall.class::isInstance)
					.map(ToolCall.class::cast)
					.anyMatch(tc -> tc.id().equals(callId));
				assertTrue("Tool result " + msg.id() + " lost its tool call", callPreserved);
			}
		}
	}
}
