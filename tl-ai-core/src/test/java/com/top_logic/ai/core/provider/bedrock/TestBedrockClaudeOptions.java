/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.bedrock;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.http.HttpClient;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import junit.framework.TestCase;

import com.top_logic.ai.core.provider.ReasoningEffort;
import com.top_logic.ai.core.provider.ReasoningSetting;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.FixedCredentials;
import com.top_logic.ai.core.provider.ApiFamilies;
import com.top_logic.ai.core.provider.MessageHistorySanitizer;
import com.top_logic.ai.core.provider.OutputLimit;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.provider.StreamEventContractAssertions;

import de.haumacher.msgbuf.json.JsonUtil;

/**
 * Tests that Claude on AWS Bedrock gets the options and the thinking continuity it gets from the
 * Anthropic Messages API, and that other models on Bedrock get none of them.
 */
public class TestBedrockClaudeOptions extends TestCase {

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	private static final String CLAUDE = "eu.anthropic.claude-opus-5-5";

	private static final String NOVA = "amazon.nova-pro-v1:0";

	private static final Map<String, Object> CLAUDE_OPTIONS =
		Map.of(ProviderRequest.REASONING, new ReasoningSetting.Level(ReasoningEffort.HIGH, ReasoningEffort.HIGH, "high"), ProviderRequest.TOP_K, Integer.valueOf(40),
			ProviderRequest.CACHE_TTL, "1h");

	/**
	 * Effort, {@code top_k} and the cache lifetime of a Claude model reach the Converse request.
	 */
	public void testClaudeOptionsInRequest() throws Exception {
		Map<String, Object> root = build(CLAUDE, CLAUDE_OPTIONS, List.of(user("Hello.")));

		Map<String, Object> additional = map(root.get("additionalModelRequestFields"));
		assertNotNull("Claude options must be sent as additionalModelRequestFields.", additional);
		assertEquals(Long.valueOf(40), additional.get("top_k"));
		Map<String, Object> thinking = map(additional.get("thinking"));
		assertNotNull("Thinking must be configured.", thinking);
		assertEquals("adaptive", thinking.get("type"));
		assertEquals("high", map(additional.get("output_config")).get("effort"));

		List<Object> system = list(root.get("system"));
		assertEquals("1h", map(map(system.get(system.size() - 1)).get("cachePoint")).get("ttl"));
		for (Object message : list(root.get("messages"))) {
			List<Object> content = list(map(message).get("content"));
			for (Object block : content) {
				Map<String, Object> cachePoint = map(map(block).get("cachePoint"));
				if (cachePoint != null) {
					assertEquals("1h", cachePoint.get("ttl"));
				}
			}
		}
	}

	/**
	 * A model that is not Claude gets none of Anthropic's options, even if they are in the request.
	 */
	public void testOtherModelGetsNoClaudeOptions() throws Exception {
		Map<String, Object> root = build(NOVA, CLAUDE_OPTIONS, List.of(user("Hello.")));

		assertNull(root.get("additionalModelRequestFields"));
		List<Object> system = list(root.get("system"));
		assertNull(map(map(system.get(system.size() - 1)).get("cachePoint")).get("ttl"));
	}

	/** Nova 2 takes its reasoning configuration, with a high effort neither limit nor sampling. */
	public void testNova2() throws Exception {
		String nova2 = "eu.amazon.nova-2-lite-v1:0";

		Map<String, Object> low = build(nova2, Map.of(ProviderRequest.REASONING, new ReasoningSetting.Level(ReasoningEffort.LOW, ReasoningEffort.LOW, "low"), "temperature", 0.5),
			List.of(user("Hello.")));
		assertEquals(Map.of("reasoningConfig", Map.of("type", "enabled", "maxReasoningEffort", "low")),
			low.get("additionalModelRequestFields"));
		assertEquals(0.5, map(low.get("inferenceConfig")).get("temperature"));
		assertNotNull(map(low.get("inferenceConfig")).get("maxTokens"));

		Map<String, Object> high = build(nova2, Map.of(ProviderRequest.REASONING, new ReasoningSetting.Level(ReasoningEffort.HIGH, ReasoningEffort.HIGH, "high"), "temperature", 0.5),
			List.of(user("Hello.")));
		assertEquals(Map.of("reasoningConfig", Map.of("type", "enabled", "maxReasoningEffort", "high")),
			high.get("additionalModelRequestFields"));
		assertNull(high.get("inferenceConfig"));

		Map<String, Object> off =
			build(nova2, Map.of(ProviderRequest.REASONING, new ReasoningSetting.Off(new ReasoningSetting.Level(ReasoningEffort.NONE, ReasoningEffort.LOW, "low"))), List.of(user("Hello.")));
		assertEquals(Map.of("reasoningConfig", Map.of("type", "disabled")), off.get("additionalModelRequestFields"));
	}

	/** GLM takes the effort level; a model without documented field gets the request without the wish. */
	public void testOtherModels() throws Exception {
		Map<String, Object> options = Map.of(ProviderRequest.REASONING, new ReasoningSetting.Level(ReasoningEffort.HIGH, ReasoningEffort.HIGH, "high"));
		assertEquals(Map.of("reasoning_effort", "high"),
			build("us.zai.glm-5.4", options, List.of(user("Hello."))).get("additionalModelRequestFields"));
		assertEquals("Without a switch, the least level is sent.", Map.of("reasoning_effort", "low"),
			build("us.zai.glm-5.4", Map.of(ProviderRequest.REASONING, new ReasoningSetting.Off(new ReasoningSetting.Level(ReasoningEffort.NONE, ReasoningEffort.LOW, "low"))),
				List.of(user("Hello."))).get("additionalModelRequestFields"));

		for (String model : List.of("openai.gpt-6-sol", NOVA)) {
			UserMessage hello = user("Hello.");
			assertEquals(build(model, Map.of(), List.of(hello)), build(model, options, List.of(hello)));
		}
	}

	/** Thinking of Claude is switched off as on the Anthropic API. */
	public void testClaudeOff() throws Exception {
		Map<String, Object> root = build("eu.anthropic.claude-sonnet-4-6",
			Map.of(ProviderRequest.REASONING, new ReasoningSetting.Off(new ReasoningSetting.Level(ReasoningEffort.NONE, ReasoningEffort.LOW, "low"))), List.of(user("Hello.")));
		assertEquals(Map.of("thinking", Map.of("type", "disabled")), root.get("additionalModelRequestFields"));
	}

	/**
	 * Without a cache lifetime, the cache points carry none.
	 */
	public void testNoTtlWithoutCacheTtl() throws Exception {
		Map<String, Object> root = build(CLAUDE, Map.of(ProviderRequest.REASONING, new ReasoningSetting.Level(ReasoningEffort.LOW, ReasoningEffort.LOW, "low")), List.of(user("Hello.")));

		List<Object> system = list(root.get("system"));
		assertEquals(Map.of("type", "default"), map(system.get(system.size() - 1)).get("cachePoint"));
	}

	/**
	 * Thinking streamed by Bedrock is replayed to Bedrock in the next round, with its signature.
	 */
	public void testThinkingIsReplayed() throws Exception {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		buf.write(frame("messageStart", "{\"role\":\"assistant\"}"));
		buf.write(frame("contentBlockDelta",
			"{\"contentBlockIndex\":0,\"delta\":{\"reasoningContent\":{\"text\":\"Let me \"}}}"));
		buf.write(frame("contentBlockDelta",
			"{\"contentBlockIndex\":0,\"delta\":{\"reasoningContent\":{\"text\":\"think.\"}}}"));
		buf.write(frame("contentBlockDelta",
			"{\"contentBlockIndex\":0,\"delta\":{\"reasoningContent\":{\"signature\":\"sig-1\"}}}"));
		buf.write(frame("contentBlockStop", "{\"contentBlockIndex\":0}"));
		buf.write(frame("contentBlockDelta", "{\"contentBlockIndex\":1,\"delta\":{\"text\":\"Hi\"}}"));
		buf.write(frame("contentBlockStop", "{\"contentBlockIndex\":1}"));
		buf.write(frame("messageStop", "{\"stopReason\":\"end_turn\"}"));
		buf.write(frame("metadata", "{\"usage\":{\"inputTokens\":5,\"outputTokens\":2}}"));

		List<StreamEvent> events = new ArrayList<>();
		TestResources.closeAfterTest(new TestableProvider()).parse(new ByteArrayInputStream(buf.toByteArray()), events);
		StreamEventContractAssertions.assertValidStream(events);
		assertTrue("Thinking must be streamed.",
			events.stream().anyMatch(StreamEvent.ThinkingDelta.class::isInstance));

		StreamEvent.MessageComplete complete = (StreamEvent.MessageComplete) events.stream()
			.filter(StreamEvent.MessageComplete.class::isInstance).findFirst().orElseThrow();
		List<ContentPart> content = complete.content();
		ThinkingContent thinking = (ThinkingContent) content.get(0);
		assertEquals("Let me think.", thinking.text());
		assertEquals("sig-1", thinking.continuityToken());
		assertEquals(BedrockConverseProviderConfig.DEFAULT_CATALOG_PROVIDER_ID, thinking.provider());

		UserMessage hello = user("Hello.");
		AssistantMessage assistant = sanitize(List.of(hello), BedrockConverseProviderConfig.DEFAULT_CATALOG_PROVIDER_ID)
			.stamp(new AssistantMessage(UUID.randomUUID().toString(), Instant.now(),
				content, new TokenUsage(5, 2, 0, 0, 0), "end_turn"));
		List<Message> history = sanitize(List.of(hello, assistant, user("Go on.")),
			BedrockConverseProviderConfig.DEFAULT_CATALOG_PROVIDER_ID).messages();

		Map<String, Object> root = build(CLAUDE, Map.of(), history);
		List<Object> replayed = list(map(list(root.get("messages")).get(1)).get("content"));
		Map<String, Object> reasoningText =
			map(map(map(replayed.get(0)).get("reasoningContent")).get("reasoningText"));
		assertNotNull("The thinking block must be replayed as reasoningContent.", reasoningText);
		assertEquals("Let me think.", reasoningText.get("text"));
		assertEquals("sig-1", reasoningText.get("signature"));
		assertEquals("Hi", map(replayed.get(1)).get("text"));
	}

	/**
	 * Thinking is stamped with the catalog ID the provider is configured with: it is replayed to a
	 * provider of that ID and dropped for another one.
	 */
	public void testThinkingStampedWithConfiguredCatalogId() throws Exception {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		buf.write(frame("contentBlockDelta",
			"{\"contentBlockIndex\":0,\"delta\":{\"reasoningContent\":{\"text\":\"Hmm.\"}}}"));
		buf.write(frame("contentBlockDelta",
			"{\"contentBlockIndex\":0,\"delta\":{\"reasoningContent\":{\"signature\":\"sig-2\"}}}"));
		buf.write(frame("contentBlockStop", "{\"contentBlockIndex\":0}"));
		buf.write(frame("contentBlockDelta", "{\"contentBlockIndex\":1,\"delta\":{\"text\":\"Hi\"}}"));
		buf.write(frame("contentBlockStop", "{\"contentBlockIndex\":1}"));
		buf.write(frame("messageStop", "{\"stopReason\":\"end_turn\"}"));
		buf.write(frame("metadata", "{\"usage\":{\"inputTokens\":5,\"outputTokens\":2}}"));

		List<StreamEvent> events = new ArrayList<>();
		TestResources.closeAfterTest(new TestableProvider("my-bedrock")).parse(new ByteArrayInputStream(buf.toByteArray()), events);
		StreamEvent.MessageComplete complete = (StreamEvent.MessageComplete) events.stream()
			.filter(StreamEvent.MessageComplete.class::isInstance).findFirst().orElseThrow();
		ThinkingContent thinking = (ThinkingContent) complete.content().get(0);
		assertEquals("my-bedrock", thinking.provider());

		UserMessage hello = user("Hello.");
		AssistantMessage assistant = sanitize(List.of(hello), "my-bedrock")
			.stamp(new AssistantMessage(UUID.randomUUID().toString(), Instant.now(),
				complete.content(), new TokenUsage(5, 2, 0, 0, 0), "end_turn"));
		List<Message> history = List.of(hello, assistant);
		assertTrue(hasThinking(sanitize(history, "my-bedrock").messages()));
		assertFalse(hasThinking(
			sanitize(history, BedrockConverseProviderConfig.DEFAULT_CATALOG_PROVIDER_ID).messages()));
		assertFalse("Thinking behind a changed message.",
			hasThinking(sanitize(List.of(user("Hello, edited."), assistant), "my-bedrock").messages()));
	}

	/**
	 * Redacted reasoning opens no thinking block, and is sent back unchanged at its position. Each delta
	 * is encoded for itself.
	 */
	public void testRedactedReasoning() throws Exception {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		buf.write(frame("messageStart", "{\"role\":\"assistant\"}"));
		buf.write(frame("contentBlockDelta",
			"{\"contentBlockIndex\":0,\"delta\":{\"reasoningContent\":{\"redactedContent\":\"AA==\"}}}"));
		buf.write(frame("contentBlockDelta",
			"{\"contentBlockIndex\":0,\"delta\":{\"reasoningContent\":{\"redactedContent\":\"AQI=\"}}}"));
		buf.write(frame("contentBlockStop", "{\"contentBlockIndex\":0}"));
		buf.write(frame("contentBlockDelta", "{\"contentBlockIndex\":1,\"delta\":{\"text\":\"Hi\"}}"));
		buf.write(frame("contentBlockStop", "{\"contentBlockIndex\":1}"));
		buf.write(frame("messageStop", "{\"stopReason\":\"end_turn\"}"));
		buf.write(frame("metadata", "{\"usage\":{\"inputTokens\":5,\"outputTokens\":2}}"));

		List<StreamEvent> events = new ArrayList<>();
		TestResources.closeAfterTest(new TestableProvider()).parse(new ByteArrayInputStream(buf.toByteArray()), events);
		StreamEventContractAssertions.assertValidStream(events);
		assertFalse("Redacted reasoning must not open a thinking block.",
			events.stream().anyMatch(StreamEvent.ThinkingStart.class::isInstance));

		StreamEvent.MessageComplete complete = (StreamEvent.MessageComplete) events.stream()
			.filter(StreamEvent.MessageComplete.class::isInstance).findFirst().orElseThrow();
		assertEquals(List.of(
			ThinkingContent.ofRedacted("AAEC", BedrockConverseProviderConfig.DEFAULT_CATALOG_PROVIDER_ID),
			new TextContent("Hi")), complete.content());

		AssistantMessage answer = new AssistantMessage(UUID.randomUUID().toString(), Instant.now(),
			complete.content(), new TokenUsage(5, 2, 0, 0, 0), "end_turn");
		Map<String, Object> root = build(CLAUDE, Map.of(), List.of(user("Hello."), answer, user("Go on.")));
		assertEquals(List.of(
			Map.of(BedrockConverseRequestBuilder.REASONING_CONTENT,
				Map.of(BedrockConverseRequestBuilder.REDACTED_CONTENT, "AAEC")),
			Map.of("text", "Hi")), map(list(root.get("messages")).get(1)).get("content"));
	}

	/**
	 * A thinking block of the history is sent as {@code reasoningContent} with text and signature,
	 * in front of the text and the tool call of its assistant message.
	 */
	public void testThinkingReplayedBeforeToolUse() throws Exception {
		AssistantMessage assistant = new AssistantMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(
				new ThinkingContent("Need the weather.", "sig-3",
					BedrockConverseProviderConfig.DEFAULT_CATALOG_PROVIDER_ID),
				new TextContent("Let me look that up."),
				new ToolCall("tu_1", "get_weather", "{\"city\":\"Berlin\"}")),
			new TokenUsage(5, 2, 0, 0, 0), "tool_use");
		ToolResultMessage result = new ToolResultMessage(UUID.randomUUID().toString(), Instant.now(),
			"tu_1", "get_weather", new ToolState.Completed("Sunny", Instant.now(), Instant.now(), false));

		Map<String, Object> root = build(CLAUDE, Map.of(), List.of(user("Weather?"), assistant, result));
		List<Object> content = list(map(list(root.get("messages")).get(1)).get("content"));
		assertEquals(3, content.size());
		Map<String, Object> reasoningText = map(map(map(content.get(0))
			.get(BedrockConverseRequestBuilder.REASONING_CONTENT)).get(BedrockConverseRequestBuilder.REASONING_TEXT));
		assertEquals("Need the weather.", reasoningText.get(BedrockConverseRequestBuilder.REASONING_TEXT_TEXT));
		assertEquals("sig-3", reasoningText.get(BedrockConverseRequestBuilder.REASONING_TEXT_SIGNATURE));
		assertEquals("Let me look that up.", map(content.get(1)).get("text"));
		assertEquals("tu_1", map(map(content.get(2)).get("toolUse")).get("toolUseId"));
	}

	/** The history as Claude on Bedrock may receive it. */
	private static MessageHistorySanitizer.Sanitized sanitize(List<Message> history, String providerId) {
		return MessageHistorySanitizer.sanitize(history, providerId, ApiFamilies.ANTHROPIC, null, List.of());
	}

	private static boolean hasThinking(List<Message> history) {
		return ((AssistantMessage) history.get(1)).content().stream().anyMatch(ThinkingContent.class::isInstance);
	}

	private static Map<String, Object> build(String model, Map<String, Object> options, List<Message> messages)
			throws Exception {
		ProviderRequest request = new ProviderRequest(model, "You are helpful.", messages, List.of(), 4096,
			options, null, null);
		return map(JsonUtil.parseJsonValue(BedrockConverseRequestBuilder.buildRequestJson(request)));
	}

	private static UserMessage user(String text) {
		return new UserMessage(UUID.randomUUID().toString(), Instant.now(), List.of(new TextContent(text)));
	}

	private static byte[] frame(String eventType, String payload) throws Exception {
		Map<String, String> headers = new LinkedHashMap<>();
		headers.put(":event-type", eventType);
		headers.put(":message-type", "event");
		return TestEventStreamReader.frame(headers, payload);
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> map(Object value) {
		return (Map<String, Object>) value;
	}

	@SuppressWarnings("unchecked")
	private static List<Object> list(Object value) {
		return (List<Object>) value;
	}

	/**
	 * Exposes the stream parsing of {@link BedrockConverseProvider} without an HTTP round trip.
	 */
	/**
	 * Claude is asked with an output limit, as on the Anthropic API, because its thinking budget is
	 * derived from it; another model may be asked without one.
	 */
	public void testClaudeRequiresAnOutputLimit() throws Exception {
		BedrockConverseProvider provider = TestResources.closeAfterTest(new TestableProvider());
		assertTrue(provider.requiresOutputLimit("eu.anthropic.claude-haiku-4-5"));
		assertFalse(provider.requiresOutputLimit("amazon.nova-pro-v1:0"));

		UserMessage user = new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(new TextContent("Think about it.")));
		try {
			BedrockConverseRequestBuilder.buildRequestJson(new ProviderRequest("eu.anthropic.claude-haiku-4-5",
				null, List.<Message> of(user), List.of(), OutputLimit.NONE, Map.of(ProviderRequest.REASONING,
					new ReasoningSetting.Budget(ReasoningEffort.MAX, 1024, null))));
			fail("A Claude request without output limit must be refused.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}

		@SuppressWarnings("unchecked")
		Map<String, Object> body = (Map<String, Object>) JsonUtil.parseJsonValue(
			BedrockConverseRequestBuilder.buildRequestJson(new ProviderRequest("eu.anthropic.claude-haiku-4-5",
				null, List.<Message> of(user), List.of(), 40_000, Map.of(ProviderRequest.REASONING,
					new ReasoningSetting.Budget(ReasoningEffort.MAX, 1024, null)))));
		@SuppressWarnings("unchecked")
		Map<String, Object> inference = (Map<String, Object>) body.get("inferenceConfig");
		assertEquals(40_000, ((Number) inference.get("maxTokens")).intValue());
		@SuppressWarnings("unchecked")
		Map<String, Object> additional = (Map<String, Object>) body.get("additionalModelRequestFields");
		@SuppressWarnings("unchecked")
		Map<String, Object> thinking = (Map<String, Object>) additional.get("thinking");
		assertEquals("The budget stays below the limit.", 39_999,
			((Number) thinking.get("budget_tokens")).intValue());
	}

	private static final class TestableProvider extends BedrockConverseProvider {

		TestableProvider() {
			super(FixedCredentials.NONE, "https://bedrock.example.com", HttpClient.newHttpClient());
		}

		TestableProvider(String catalogProviderId) {
			super(FixedCredentials.NONE, null, "https://bedrock.example.com", 10, 10, Map.of(), catalogProviderId);
		}

		void parse(java.io.InputStream in, List<StreamEvent> events) throws Exception {
			processStream(in, events::add);
		}
	}
}
