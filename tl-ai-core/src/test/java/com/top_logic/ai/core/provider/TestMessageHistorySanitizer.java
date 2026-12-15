/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolReferenceContent;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.anthropic.AnthropicRequestBuilder;
import com.top_logic.ai.tool.api.ToolSchema;

/**
 * What a provider may be given back of its own and another's thinking.
 *
 * <p>
 * The regression behind a chat that died mid-conversation: an assistant turn carrying a thinking
 * block was replayed to Anthropic without the block's signature, the API answered
 * {@code messages.1.content.1.thinking.signature: Field required}, and because the block stayed in
 * memory every later send failed the same way.
 * </p>
 */
public class TestMessageHistorySanitizer extends TestCase {

	private static final Instant T0 = Instant.parse("2026-09-13T10:00:00Z");

	private static final String SYSTEM = "system";

	private static final List<ToolSchema> TOOLS = List.of(
		new ToolSchema("outlineModel", "Outlines.", "{\"type\":\"object\"}"),
		new ToolSchema("read", "Reads.", "{\"type\":\"object\"}"));

	/** The history the user's report produced: a turn with thinking, a tool call and its result. */
	private static List<Message> history(ThinkingContent thinking) {
		return List.of(
			new UserMessage("u1", T0, List.of(new TextContent("Wer bist du? Denk nach."))),
			new AssistantMessage("a1", T0, List.of(
				thinking,
				new TextContent("Ich sehe nach."),
				new ToolCall("tc1", "outlineModel", "{}")), TokenUsage.EMPTY, "tool_use"),
			new ToolResultMessage("tr1", T0, "tc1", "outlineModel", new ToolState.Completed("ok", T0, T0, false)),
			new UserMessage("u2", T0, List.of(new TextContent("Und jetzt das Modell erkunden."))));
	}

	/** Anthropic gets its own signed thinking back untouched. */
	public void testSignedThinkingSurvivesToItsOwnProvider() {
		ThinkingContent signed = stamped(new ThinkingContent("Überlegung", "sig-abc", "anthropic"));
		List<Message> sent = forProvider(history(signed), "anthropic");

		assertEquals(4, sent.size());
		assertEquals(List.of(signed), thinkingOf(sent));
	}

	/**
	 * A thinking block without its signature is dropped rather than sent.
	 *
	 * <p>
	 * Anthropic requires the signature and refuses the whole request without it. The block is the
	 * model's own scratchpad, so dropping it costs continuity of reasoning; sending it costs the
	 * conversation.
	 * </p>
	 */
	public void testUnsignedThinkingIsDropped() {
		List<Message> sent =
			forProvider(history(new ThinkingContent("Überlegung", null, "anthropic")),
				"anthropic");

		assertEquals("Only the thinking block goes; the turn keeps its text and tool call.", 4, sent.size());
		assertEquals(List.of(), thinkingOf(sent));
		assertEquals(2, ((AssistantMessage) sent.get(1)).content().size());
	}

	/** A block whose origin was never recorded could come from anywhere, so it is not replayed. */
	public void testThinkingOfUnknownOriginIsDropped() {
		List<Message> sent =
			forProvider(history(new ThinkingContent("Überlegung", "sig-abc", null)),
				"anthropic");

		assertEquals(List.of(), thinkingOf(sent));
	}

	/**
	 * Switching the model to another provider mid-session must not break the conversation.
	 *
	 * <p>
	 * An Anthropic signature means nothing to {@code OpenAI} and the other way round, so each
	 * provider only ever sees thinking it minted itself.
	 * </p>
	 */
	public void testThinkingIsStrippedAcrossProviders() {
		List<Message> anthropicHistory = history(new ThinkingContent("Überlegung", "sig-abc", "anthropic"));
		assertEquals(List.of(), thinkingOf(forProvider(anthropicHistory, "openai")));
		assertEquals(List.of(), thinkingOf(forProvider(anthropicHistory, "xai")));

		List<Message> openAiHistory = history(new ThinkingContent("Reasoning", "enc-xyz", "openai"));
		assertEquals(List.of(), thinkingOf(forProvider(openAiHistory, "anthropic")));
		assertEquals(1, thinkingOf(forProvider(openAiHistory, "openai")).size());
	}

	/** An assistant turn left with nothing to say goes with its content: providers refuse an empty one. */
	public void testAssistantTurnOfOnlyThinkingDisappears() {
		List<Message> sent = forProvider(List.of(
			new UserMessage("u1", T0, List.of(new TextContent("Denk nach."))),
			new AssistantMessage("a1", T0, List.of(new ThinkingContent("still", "sig", "anthropic")),
				TokenUsage.EMPTY, "stop")),
			"openai");

		assertEquals(1, sent.size());
		assertTrue(sent.get(0) instanceof UserMessage);
	}

	/** Nothing to remove means nothing is copied. */
	public void testCleanHistoryIsReturnedUnchanged() {
		List<Message> clean = List.of(
			new UserMessage("u1", T0, List.of(new TextContent("Hallo"))),
			new AssistantMessage("a1", T0, List.of(new TextContent("Hallo!")), TokenUsage.EMPTY, "stop"));

		assertSame(clean, forProvider(clean, "anthropic"));
	}

	/**
	 * The end of the chain: what the Anthropic request builder actually writes.
	 *
	 * <p>
	 * Every {@code thinking} block in the body must carry a {@code signature}; that is the exact
	 * condition the API checked when it rejected the conversation.
	 * </p>
	 */
	public void testEveryThinkingBlockInTheRequestIsSigned() {
		for (ThinkingContent thinking : List.of(
			stamped(new ThinkingContent("Überlegung", "sig-abc", "anthropic")),
			new ThinkingContent("Überlegung", null, "anthropic"),
			new ThinkingContent("Überlegung", "enc-xyz", "openai"))) {
			List<Message> sent = forProvider(history(thinking), "anthropic");
			String body;
			try {
				body = AnthropicRequestBuilder.buildRequestJson(new ProviderRequest(
					"claude-sonnet-4-6", SYSTEM, sent, TOOLS, 1024));
			} catch (ProviderException ex) {
				throw new AssertionError("The request could not be built.", ex);
			}

			int block = body.indexOf("\"type\":\"thinking\"");
			while (block >= 0) {
				int next = body.indexOf("\"type\":", block + 1);
				String slice = next < 0 ? body.substring(block) : body.substring(block, next);
				assertTrue("A thinking block reached the request without a signature: " + slice,
					slice.contains("\"signature\""));
				block = body.indexOf("\"type\":\"thinking\"", block + 1);
			}
		}
	}

	/** Thinking without a fingerprint is not given back to Claude: it is not known whether it fits. */
	public void testUnstampedThinkingIsDropped() {
		MessageHistorySanitizer.Sanitized sent =
			sanitize(history(new ThinkingContent("Überlegung", "sig-abc", "anthropic")), SYSTEM, TOOLS);

		assertEquals(List.of(), thinkingOf(sent.messages()));
		assertEquals(List.of(1), sent.changedPrefixes());
	}

	/** A fingerprint of another version of the projection matches nothing. */
	public void testFingerprintOfAnotherVersionIsDropped() {
		ThinkingContent signed = stamped(new ThinkingContent("Überlegung", "sig-abc", "anthropic"));
		String fingerprint = signed.prefixFingerprint();
		String version = "v" + PrefixFingerprint.VERSION + ":";
		assertTrue(fingerprint.startsWith(version));

		ThinkingContent other = signed.withPrefixFingerprint("v0:" + fingerprint.substring(version.length()));
		assertEquals(List.of(), thinkingOf(sanitize(history(other), SYSTEM, TOOLS).messages()));
	}

	/** The system prompt and each aspect of the tools, their order included, count. */
	public void testChangedRequestDropsThinking() {
		List<Message> history = history(stamped(new ThinkingContent("Überlegung", "sig-abc", "anthropic")));
		assertEquals(1, thinkingOf(sanitize(history, SYSTEM, TOOLS).messages()).size());

		ToolSchema first = TOOLS.get(0);
		ToolSchema second = TOOLS.get(1);
		assertEquals(List.of(), thinkingOf(sanitize(history, "Other.", TOOLS).messages()));
		for (List<ToolSchema> tools : List.of(
			List.<ToolSchema> of(),
			List.of(first),
			List.of(second, first),
			List.of(first, new ToolSchema("other", second.description(), second.inputSchemaJson())),
			List.of(first, new ToolSchema(second.name(), "Other.", second.inputSchemaJson())),
			List.of(first, new ToolSchema(second.name(), second.description(), "{\"type\":\"string\"}")))) {
			assertEquals(tools.toString(), List.of(), thinkingOf(sanitize(history, SYSTEM, tools).messages()));
		}
	}

	/** Thinking of other API families keeps its behavior: it is replayed without a fingerprint. */
	public void testOtherFamilyIsNotBoundToThePrefix() {
		ThinkingContent reasoning = new ThinkingContent("Reasoning", "enc-xyz", "openai");
		for (String family : new String[] { ApiFamilies.OPENAI, ApiFamilies.XAI, null }) {
			MessageHistorySanitizer.Sanitized sent =
				MessageHistorySanitizer.sanitize(history(reasoning), "openai", family, SYSTEM, TOOLS);
			assertEquals(List.of(reasoning), thinkingOf(sent.messages()));
			assertEquals(List.of(), sent.changedPrefixes());
		}
	}

	/** Redacted thinking goes to the provider it came from only, and together with the other thinking. */
	public void testRedactedThinkingFollowsTheSameRules() {
		UserMessage question = user("Denk nach.");
		AssistantMessage answer = sanitize(List.of(question), SYSTEM, TOOLS).stamp(
			answer(ThinkingContent.ofRedacted("opaque", "anthropic"), new ThinkingContent("Eins", "sig-1", "anthropic")));
		List<Message> history = List.of(question, answer);

		assertSame(history, sanitize(history, SYSTEM, TOOLS).messages());
		assertEquals("Changed prefix.", List.of(), thinkingOf(sanitize(history, SYSTEM + "!", TOOLS).messages()));
		assertEquals("Another provider.", List.of(), thinkingOf(
			MessageHistorySanitizer.sanitize(history, "openai", ApiFamilies.OPENAI, SYSTEM, TOOLS).messages()));
	}

	/** Blocks of one answer depend on each other: without one of them, Claude gets none. */
	public void testThinkingOfAnAnswerIsKeptOrDroppedAsAWhole() {
		UserMessage question = user("Denk nach.");
		AssistantMessage answer = answer(new ThinkingContent("Eins", "sig-1", "anthropic"),
			new TextContent("Text"), new ThinkingContent("Zwei", null, "anthropic"));
		answer = sanitize(List.of(question), SYSTEM, TOOLS).stamp(answer);

		List<Message> history = List.of(question, answer);
		assertEquals(List.of(), thinkingOf(sanitize(history, SYSTEM, TOOLS).messages()));
		assertEquals("Another family loses the block without token only.", 1, thinkingOf(
			MessageHistorySanitizer.sanitize(history, "anthropic", "other", SYSTEM, TOOLS).messages()).size());
	}

	/**
	 * Thinking left out once stays out, and an answer given after that keeps its thinking; what is
	 * regenerated on a reload does not count.
	 */
	public void testAnswerAfterDroppedThinkingIsKept() {
		UserMessage question = user("Erste Frage.");
		AssistantMessage old = answer(new ThinkingContent("Alt", "sig-1", "anthropic"), new TextContent("Antwort."));
		List<Message> before = List.of(question, old, user("Zweite Frage."));
		AssistantMessage recent = sanitize(before, SYSTEM, TOOLS)
			.stamp(answer(new ThinkingContent("Neu", "sig-2", "anthropic"), new TextContent("Antwort.")));

		AssistantMessage reloaded = new AssistantMessage("other-id", T0.plusSeconds(5), old.content(),
			new TokenUsage(1, 2, 3, 4, 5), "stop");
		MessageHistorySanitizer.Sanitized sent =
			sanitize(List.of(question, reloaded, user("Zweite Frage."), recent), SYSTEM, TOOLS);

		assertEquals(List.of("Neu"), thinkingOf(sent.messages()).stream().map(ThinkingContent::text).toList());
		assertEquals(List.of(1), sent.changedPrefixes());
	}

	/** Of a tool result counts what the model is given, not what only the agent loop notes about it. */
	public void testOnlyWhatIsSentOfAToolResultCounts() {
		ToolState live = new ToolState.Completed("ok", T0, T0, false, "short", 100);
		ToolState replayed = new ToolState.Completed("ok", T0.plusSeconds(1), T0.plusSeconds(2), false);
		assertEquals(fingerprintWith(live), fingerprintWith(replayed));
		assertEquals(fingerprintWith(new ToolState.Failed("Broken.", T0, T0, true)),
			fingerprintWith(new ToolState.Failed("Broken.", T0, T0, false)));

		assertFalse(fingerprintWith(live).equals(fingerprintWith(new ToolState.Completed("other", T0, T0, false))));
		assertFalse(fingerprintWith(live).equals(fingerprintWith(new ToolState.Failed("ok", T0, T0))));
		assertFalse(fingerprintWith(live).equals(fingerprintWith(new ToolState.Completed("ok", T0, T0, false, null,
			-1, List.of(new ImageContent("data:image/png;base64,AAAA", "image/png"))))));
	}

	private static String fingerprintWith(ToolState state) {
		return sanitize(List.of(user("Los."), answer(new ToolCall("tc1", "read", "{}")),
			new ToolResultMessage("tr1", T0, "tc1", "read", state)), SYSTEM, TOOLS).fingerprint();
	}

	private static UserMessage user(String text) {
		return new UserMessage("u", T0, List.of(new TextContent(text)));
	}

	private static AssistantMessage answer(ContentPart... content) {
		return new AssistantMessage("a", T0, List.of(content), TokenUsage.EMPTY, "stop");
	}

	/** The thinking, stamped as the answer to the first message of {@link #history(ThinkingContent)}. */
	private static ThinkingContent stamped(ThinkingContent thinking) {
		return thinking.withPrefixFingerprint(
			sanitize(history(thinking).subList(0, 1), SYSTEM, TOOLS).fingerprint());
	}

	/** The messages Claude receives. */
	private static MessageHistorySanitizer.Sanitized sanitize(List<Message> messages, String systemPrompt,
			List<ToolSchema> tools) {
		return MessageHistorySanitizer.sanitize(messages, "anthropic", ApiFamilies.ANTHROPIC, systemPrompt, tools);
	}

	/** The messages a vendor's own API receives, whose API family is spelled like its provider ID. */
	/**
	 * Only references to deferred tools of the request are sent. A result without any is the plain text
	 * it would be without references.
	 */
	public void testReferencesToOtherToolsAreDropped() {
		ToolResultMessage loaded = new ToolResultMessage("r1", T0, "c1", "loadSkill", new ToolState.Completed("Loaded.",
			T0, T0, false, null, -1, ToolReferenceContent.resultContent("Loaded.", List.of("read", "gone"))));
		List<Message> history = List.of(loaded);

		MessageHistorySanitizer.Sanitized plain =
			MessageHistorySanitizer.sanitize(history, "anthropic", "anthropic", SYSTEM, TOOLS);
		assertEquals(List.of(), completed(plain).content());
		assertEquals("Loaded.", completed(plain).result());

		MessageHistorySanitizer.Sanitized deferred =
			MessageHistorySanitizer.sanitize(history, "anthropic", "anthropic", SYSTEM, TOOLS, Set.of("read"));
		assertEquals(ToolReferenceContent.resultContent("Loaded.", List.of("read")), completed(deferred).content());
		assertFalse(plain.fingerprint().equals(deferred.fingerprint()));
	}

	/** A deferred tool is covered by the fingerprint from the first reference to it on. */
	public void testFingerprintOfDeferredTools() {
		ToolSchema read = TOOLS.get(1);
		ToolSchema changed = new ToolSchema(read.name(), "Reads differently.", read.inputSchemaJson());
		Message loaded = new ToolResultMessage("r1", T0, "c1", "loadSkill", new ToolState.Completed("Loaded.",
			T0, T0, false, null, -1, ToolReferenceContent.resultContent("Loaded.", List.of("read"))));

		PrefixFingerprint without = new PrefixFingerprint(SYSTEM, TOOLS.subList(0, 1), Set.of());
		PrefixFingerprint first = new PrefixFingerprint(SYSTEM, TOOLS, Set.of("read"));
		PrefixFingerprint second = new PrefixFingerprint(SYSTEM, List.of(TOOLS.get(0), changed), Set.of("read"));
		assertEquals(without.value(), first.value());
		assertEquals(without.value(), second.value());

		first.add(loaded);
		second.add(loaded);
		assertFalse(first.value().equals(second.value()));
	}

	private static ToolState.Completed completed(MessageHistorySanitizer.Sanitized sanitized) {
		return (ToolState.Completed) ((ToolResultMessage) sanitized.messages().get(0)).state();
	}

	private static List<Message> forProvider(List<Message> messages, String providerId) {
		return MessageHistorySanitizer.sanitize(messages, providerId, providerId, SYSTEM, TOOLS).messages();
	}

	private static List<ThinkingContent> thinkingOf(List<Message> messages) {
		return messages.stream()
			.filter(AssistantMessage.class::isInstance)
			.map(AssistantMessage.class::cast)
			.flatMap(message -> message.content().stream())
			.filter(ThinkingContent.class::isInstance)
			.map(ThinkingContent.class::cast)
			.toList();
	}

}
