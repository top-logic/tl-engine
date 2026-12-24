/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.memory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.UserMessage;

/**
 * Tests for {@link ConversationMemory}.
 */
public class TestConversationMemory extends TestCase {

	private static final Instant T0 = Instant.parse("2026-04-06T12:00:00Z");

	private UserMessage userMsg(String id, String text) {
		return new UserMessage(id, T0, List.of(new TextContent(text)));
	}

	private AssistantMessage assistantMsg(String id, String text) {
		return new AssistantMessage(id, T0, List.of(new TextContent(text)),
			TokenUsage.EMPTY, "stop");
	}

	/** add() delegates to underlying conversation. */
	public void testAdd() {
		Conversation conv = new Conversation();
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			200_000, 33_000);

		memory.add(userMsg("u1", "Hello"));
		assertEquals(1, memory.messages().size());
		assertEquals(1, conv.size());
	}

	/** estimateTokens without baseline uses full estimation. */
	public void testEstimateTokensNoBaseline() {
		Conversation conv = new Conversation();
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			200_000, 33_000);

		// "Hello, world!" = 13 bytes / 4 = 3 content + 4 overhead + 3 priming = 10
		memory.add(userMsg("u1", "Hello, world!"));
		assertEquals(10, memory.estimateTokens());
	}

	/** After updateTokenBaseline, uses API actual + estimate of new messages. */
	public void testEstimateTokensWithBaseline() {
		Conversation conv = new Conversation();
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			200_000, 33_000);

		memory.add(userMsg("u1", "Hello"));
		memory.add(assistantMsg("a1", "Hi"));

		// Simulate API saying the request used 5000 input tokens
		memory.updateTokenBaseline(new TokenUsage(5000, 100, 0, 0, 0));

		// Now add a new message after baseline
		// The list estimate for [u2] alone: priming(3) + content(4) + overhead(4) = 11
		memory.add(userMsg("u2", "New message text!"));

		// Should be: baseline (5000) + estimate of [u2] list (11) = 5011
		assertEquals(5011, memory.estimateTokens());
	}

	/** shouldCompact returns false when under budget. */
	public void testShouldCompactFalse() {
		Conversation conv = new Conversation();
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			200_000, 33_000);

		memory.add(userMsg("u1", "Hello"));
		assertFalse(memory.shouldCompact());
	}

	/** shouldCompact returns true when over usable budget. */
	public void testShouldCompactTrue() {
		Conversation conv = new Conversation();
		// Tiny window: 100 tokens, 20 reserved -> 80 usable
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			100, 20);

		// "x".repeat(400) = 400 bytes / 4 = 100 tokens -> over 80 usable
		memory.add(userMsg("u1", "x".repeat(400)));
		assertTrue(memory.shouldCompact());
	}

	/** compact() runs the strategy and updates the conversation. */
	public void testCompact() {
		Conversation conv = new Conversation();
		// Small window: 200 tokens, 50 reserved -> 150 usable
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(2),
			200, 50);

		// Add messages totaling > 150 tokens
		memory.add(userMsg("u1", "x".repeat(400)));      // 100 tokens
		memory.add(assistantMsg("a1", "x".repeat(400))); // 100 tokens
		memory.add(userMsg("u2", "recent"));              // ~1 token
		memory.add(assistantMsg("a2", "recent"));         // ~1 token

		assertTrue(memory.shouldCompact());

		CompactionResult result = memory.compact("auto", RequestUsageListener.NONE);

		assertNotNull(result);
		assertTrue(result.messagesSummarized() > 0);
		assertTrue(result.tokensAfter() < result.tokensBefore());

		// Conversation should now have fewer tokens
		assertFalse(memory.shouldCompact());
	}

	/** compact(trigger) preserves the trigger label. */
	public void testCompactManualTrigger() {
		Conversation conv = new Conversation();
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(2),
			200, 50);

		memory.add(userMsg("u1", "x".repeat(400)));
		memory.add(assistantMsg("a1", "x".repeat(400)));
		memory.add(userMsg("u2", "keep"));
		memory.add(assistantMsg("a2", "keep"));

		CompactionResult result = memory.compact("manual", RequestUsageListener.NONE);
		assertEquals("manual", result.trigger());
	}

	/** usableTokens is contextWindow - reserved. */
	public void testUsableTokens() {
		ConversationMemory memory = new ConversationMemory(
			new Conversation(), new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			200_000, 33_000);

		assertEquals(167_000, memory.usableTokens());
	}

	/** conversation() returns the underlying Conversation. */
	public void testConversationAccessor() {
		Conversation conv = new Conversation();
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			200_000, 33_000);

		assertSame(conv, memory.conversation());
	}

	/** withDefaults factory creates memory with ByteBasedTokenEstimator and 33K reserve. */
	public void testWithDefaults() {
		ConversationMemory memory = ConversationMemory.withDefaults(
			new TruncatingStrategy(), 200_000);

		assertEquals(167_000, memory.usableTokens());
		assertNotNull(memory.conversation());
	}

	/**
	 * The baseline must count the full prompt including cached tokens. With prompt caching,
	 * the provider reports a tiny non-cached {@code inputTokens} slice (the bulk of the
	 * prompt arrives as cache reads) — using only {@code inputTokens} would reset the
	 * estimate to nearly zero after every response and compaction would never trigger.
	 */
	public void testBaselineIncludesCachedTokens() {
		ConversationMemory memory = ConversationMemory.withDefaults(
			new TruncatingStrategy(2), 5_000);

		// More than the quarter of the budget the messages are left in any case.
		memory.add(userMsg("u1", "x".repeat(4_000)));
		memory.add(assistantMsg("a1", "Hi"));

		// Anthropic-style cached response: 18 non-cached input, 43_000 read from cache
		memory.updateTokenBaseline(new TokenUsage(18, 100, 0, 43_000, 900));

		assertEquals(43_918, memory.estimateTokens());
		assertTrue(memory.shouldCompact());
	}

	/** setContextWindowTokens re-aligns the compaction budget for a later run. */
	public void testSetContextWindowTokens() {
		ConversationMemory memory = ConversationMemory.withDefaults(
			new TruncatingStrategy(), 200_000);
		assertEquals(200_000, memory.contextWindowTokens());
		assertEquals(167_000, memory.usableTokens());

		memory.add(userMsg("u1", "x".repeat(400))); // ~100 tokens
		assertFalse(memory.shouldCompact());

		// Shrink to a window smaller than the estimate -> compaction now due
		memory.setContextWindowTokens(150);
		assertEquals(150, memory.contextWindowTokens());
		assertTrue(memory.shouldCompact());

		// Grow again -> no longer due
		memory.setContextWindowTokens(200_000);
		assertFalse(memory.shouldCompact());
	}

	/** setContextWindowTokens rejects non-positive values. */
	public void testSetContextWindowTokensRejectsNonPositive() {
		ConversationMemory memory = ConversationMemory.withDefaults(
			new TruncatingStrategy(), 200_000);
		try {
			memory.setContextWindowTokens(0);
			fail("Expected IllegalArgumentException");
		} catch (IllegalArgumentException expected) {
			// expected
		}
	}

	/**
	 * Windows smaller than the reserve keep a positive budget: the reserve is capped at
	 * half the window, so a 5000-token window with the default 33K reserve yields 2500
	 * usable tokens instead of a negative budget that would compact on every turn.
	 */
	public void testUsableTokensClampsReserveForSmallWindows() {
		ConversationMemory memory = ConversationMemory.withDefaults(
			new TruncatingStrategy(), 5_000);

		assertEquals(2_500, memory.usableTokens());

		memory.add(userMsg("u1", "Hello"));
		assertFalse(memory.shouldCompact());
	}

	/** After compaction, baseline is reset. */
	public void testBaselineResetAfterCompaction() {
		Conversation conv = new Conversation();
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(2),
			200, 50);

		memory.add(userMsg("u1", "x".repeat(400)));
		memory.add(assistantMsg("a1", "x".repeat(400)));
		memory.add(userMsg("u2", "keep"));
		memory.add(assistantMsg("a2", "keep"));

		// Set a baseline before compaction
		memory.updateTokenBaseline(new TokenUsage(50000, 100, 0, 0, 0));

		int overhead = 50_000 - estimate(memory.messages().subList(0, 3));

		memory.compact("auto", RequestUsageListener.NONE);

		// The baseline counted the messages that are gone; what the request cost besides them
		// stays.
		assertEquals(overhead + estimate(memory.messages()), memory.estimateTokens());
		assertTrue("The two long messages are gone.", estimate(memory.messages()) < 100);
	}

	/**
	 * What a request costs besides its messages is taken from its answer, which is in the conversation
	 * by then but was not in the request; an answer without a token count leaves what is known.
	 */
	public void testOverheadIsMeasuredWithoutTheAnswer() {
		ConversationMemory memory = new ConversationMemory(
			new Conversation(), new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			200_000, 33_000);
		memory.add(userMsg("u1", "Hello, world!"));
		memory.add(assistantMsg("a1", "x".repeat(4_000)));
		memory.updateTokenBaseline(new TokenUsage(5_010, 1_000, 0, 0, 0));

		memory.replaceAll(List.of());
		assertEquals("The request held the 10 tokens of the question.", 5_000, memory.estimateTokens());

		memory.updateTokenBaseline(TokenUsage.EMPTY);
		assertEquals(5_000, memory.estimateTokens());
	}

	/**
	 * The strategy gets what the rest of the request leaves for the messages, and the result counts
	 * that rest before and after.
	 */
	public void testCompactionLeavesRoomForTheOverhead() {
		RecordingStrategy strategy = new RecordingStrategy();
		ConversationMemory memory = new ConversationMemory(
			new Conversation(), new ByteBasedTokenEstimator(), strategy, 2_000, 1_000);
		fill(memory);
		measure(memory, 400);
		int before = memory.estimateTokens();

		CompactionResult result = memory.compact("proactive", RequestUsageListener.NONE);

		assertEquals(List.of(600), strategy._targets);
		assertEquals(before, result.tokensBefore());
		assertEquals(400 + estimate(memory.messages()), result.tokensAfter());
		assertEquals(memory.estimateTokens(), result.tokensAfter());
		assertEquals("proactive", result.trigger());
	}

	/** As long as no request was measured, the messages alone count and get the whole budget. */
	public void testCompactionWithoutMeasurement() {
		RecordingStrategy strategy = new RecordingStrategy();
		ConversationMemory memory = new ConversationMemory(
			new Conversation(), new ByteBasedTokenEstimator(), strategy, 2_000, 1_000);
		fill(memory);
		int before = estimate(memory.messages());

		CompactionResult result = memory.compact("auto", RequestUsageListener.NONE);

		assertEquals(List.of(1_000), strategy._targets);
		assertEquals(before, result.tokensBefore());
		assertEquals(estimate(memory.messages()), result.tokensAfter());
		assertEquals(estimate(memory.messages()), memory.estimateTokens());
	}

	/**
	 * Where the rest of the request takes the whole budget, the messages are still left a quarter of
	 * it.
	 */
	public void testMessagesKeepAQuarterOfTheBudget() {
		RecordingStrategy strategy = new RecordingStrategy();
		ConversationMemory memory = new ConversationMemory(
			new Conversation(), new ByteBasedTokenEstimator(), strategy, 2_000, 1_000);
		fill(memory);
		measure(memory, 1_200);

		memory.compact("auto", RequestUsageListener.NONE);

		assertEquals(List.of(250), strategy._targets);
		List<Message> compacted = memory.messages();
		assertEquals("The last question stays.", "last", compacted.get(compacted.size() - 2).id());
		assertTrue("Every request is over the budget.", memory.estimateTokens() >= memory.usableTokens());
		assertFalse("The messages have nothing more to give.", memory.shouldCompact());
	}

	/** Messages of more than 1000 tokens, the last two of them short. */
	private void fill(ConversationMemory memory) {
		for (int n = 0; n < 12; n++) {
			memory.add(userMsg("u" + n, "x".repeat(400)));
		}
		memory.add(userMsg("last", "And now?"));
		memory.add(assistantMsg("answer", "Done."));
	}

	/** Reports a request with the given tokens besides its messages. */
	private static void measure(ConversationMemory memory, int overhead) {
		List<Message> messages = memory.messages();
		int requested = estimate(messages.subList(0, messages.size() - 1));
		memory.updateTokenBaseline(new TokenUsage(overhead + requested, 1, 0, 0, 0));
	}

	private static int estimate(List<Message> messages) {
		return new ByteBasedTokenEstimator().estimateTokens(messages);
	}

	/** Keeps the last two messages and writes down the targets it was given. */
	private static final class RecordingStrategy implements CompactionStrategy {

		final List<Integer> _targets = new ArrayList<>();

		@Override
		public CompactionResult compact(List<Message> messages, int targetTokens, TokenEstimator estimator,
				int tokensBefore, RequestUsageListener usage) {
			_targets.add(targetTokens);
			return new TruncatingStrategy(2).compact(messages, targetTokens, estimator, tokensBefore, usage);
		}
	}

	/**
	 * Replacing the conversation leaves exactly the given messages, and no baseline of the old ones;
	 * what a request costs besides its messages stays known.
	 */
	public void testReplaceAll() {
		Conversation conv = new Conversation();
		ConversationMemory memory = new ConversationMemory(
			conv, new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			200_000, 33_000);
		memory.add(userMsg("u1", "Old"));
		memory.updateTokenBaseline(new TokenUsage(50000, 100, 0, 0, 0));

		List<Message> replacement = List.of(userMsg("u2", "Hello, world!"));
		memory.replaceAll(replacement);

		assertEquals(replacement, memory.messages());
		// The old message was estimated with 3 + 4 tokens.
		assertEquals(50_000 - 7 + 10, memory.estimateTokens());
	}
}
