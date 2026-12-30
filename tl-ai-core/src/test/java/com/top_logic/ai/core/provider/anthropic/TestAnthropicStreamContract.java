/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.anthropic;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.FixedCredentials;
import com.top_logic.ai.core.provider.AbstractProviderStreamTest;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.provider.StreamEventContractAssertions;

/**
 * Contract tests for {@link AnthropicMessagesProvider} stream parsing.
 */
public class TestAnthropicStreamContract extends AbstractProviderStreamTest {

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	static class TestableProvider extends AnthropicMessagesProvider {
		TestableProvider() {
			super(FixedCredentials.NONE);
		}

		TestableProvider(String catalogProviderId) {
			super(FixedCredentials.NONE, null, "https://api.example.com", "2023-06-01", 10, 10, Map.of(),
				catalogProviderId);
		}

		List<StreamEvent> parse(InputStream sse) throws IOException, ProviderException {
			List<StreamEvent> events = new ArrayList<>();
			processStream(sse, events::add);
			return events;
		}
	}

	private final TestableProvider _provider = TestResources.closeAfterTest(new TestableProvider());

	@Override
	protected List<StreamEvent> parseStream(InputStream sse) throws Exception {
		return _provider.parse(sse);
	}

	/** The count of the prompt is known from the start, also when the answer is cut off afterwards. */
	public void testPromptIsCountedAtTheStart() throws Exception {
		String stream = cannedTextSSE();
		List<StreamEvent> events = parseStream(toStream(stream.substring(0, stream.indexOf("event: content_block_stop"))));

		assertEquals(List.of(
			new StreamEvent.StreamStart(),
			new StreamEvent.UsageReported(new TokenUsage(10, 0, 0, 0, 0)),
			new StreamEvent.TextStart(0),
			new StreamEvent.TextDelta(0, "Hello"),
			new StreamEvent.TextDelta(0, " world")), events);
	}

	@Override
	protected String cannedTextSSE() {
		return ""
			+ "event: message_start\n"
			+ "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_01\",\"type\":\"message\","
			+ "\"role\":\"assistant\",\"model\":\"claude-haiku-4-5-20251001\","
			+ "\"usage\":{\"input_tokens\":10,\"output_tokens\":0}}}\n\n"

			+ "event: content_block_start\n"
			+ "data: {\"type\":\"content_block_start\",\"index\":0,"
			+ "\"content_block\":{\"type\":\"text\",\"text\":\"\"}}\n\n"

			+ "event: content_block_delta\n"
			+ "data: {\"type\":\"content_block_delta\",\"index\":0,"
			+ "\"delta\":{\"type\":\"text_delta\",\"text\":\"Hello\"}}\n\n"

			+ "event: content_block_delta\n"
			+ "data: {\"type\":\"content_block_delta\",\"index\":0,"
			+ "\"delta\":{\"type\":\"text_delta\",\"text\":\" world\"}}\n\n"

			+ "event: content_block_stop\n"
			+ "data: {\"type\":\"content_block_stop\",\"index\":0}\n\n"

			+ "event: message_delta\n"
			+ "data: {\"type\":\"message_delta\","
			+ "\"delta\":{\"stop_reason\":\"end_turn\"},\"usage\":{\"output_tokens\":5}}\n\n"

			+ "event: message_stop\n"
			+ "data: {\"type\":\"message_stop\"}\n\n";
	}

	@Override
	protected String cannedToolCallSSE() {
		return ""
			+ "event: message_start\n"
			+ "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_02\",\"type\":\"message\","
			+ "\"role\":\"assistant\",\"model\":\"claude-haiku-4-5-20251001\","
			+ "\"usage\":{\"input_tokens\":15,\"output_tokens\":0}}}\n\n"

			+ "event: content_block_start\n"
			+ "data: {\"type\":\"content_block_start\",\"index\":0,"
			+ "\"content_block\":{\"type\":\"tool_use\",\"id\":\"toolu_01\",\"name\":\"get_weather\"}}\n\n"

			+ "event: content_block_delta\n"
			+ "data: {\"type\":\"content_block_delta\",\"index\":0,"
			+ "\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"{\\\"city\\\":\"}}\n\n"

			+ "event: content_block_delta\n"
			+ "data: {\"type\":\"content_block_delta\",\"index\":0,"
			+ "\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"\\\"Berlin\\\"}\"}}\n\n"

			+ "event: content_block_stop\n"
			+ "data: {\"type\":\"content_block_stop\",\"index\":0}\n\n"

			+ "event: message_delta\n"
			+ "data: {\"type\":\"message_delta\","
			+ "\"delta\":{\"stop_reason\":\"tool_use\"},\"usage\":{\"output_tokens\":8}}\n\n"

			+ "event: message_stop\n"
			+ "data: {\"type\":\"message_stop\"}\n\n";
	}

	@Override
	protected String cannedThinkingSSE() {
		return ""
			+ "event: message_start\n"
			+ "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_03\",\"type\":\"message\","
			+ "\"role\":\"assistant\",\"model\":\"claude-sonnet-4-20250514\","
			+ "\"usage\":{\"input_tokens\":12,\"output_tokens\":0}}}\n\n"

			+ "event: content_block_start\n"
			+ "data: {\"type\":\"content_block_start\",\"index\":0,"
			+ "\"content_block\":{\"type\":\"thinking\",\"text\":\"\"}}\n\n"

			+ "event: content_block_delta\n"
			+ "data: {\"type\":\"content_block_delta\",\"index\":0,"
			+ "\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"Let me think about this.\"}}\n\n"

			+ "event: content_block_stop\n"
			+ "data: {\"type\":\"content_block_stop\",\"index\":0}\n\n"

			+ "event: content_block_start\n"
			+ "data: {\"type\":\"content_block_start\",\"index\":1,"
			+ "\"content_block\":{\"type\":\"text\",\"text\":\"\"}}\n\n"

			+ "event: content_block_delta\n"
			+ "data: {\"type\":\"content_block_delta\",\"index\":1,"
			+ "\"delta\":{\"type\":\"text_delta\",\"text\":\"The answer is 42.\"}}\n\n"

			+ "event: content_block_stop\n"
			+ "data: {\"type\":\"content_block_stop\",\"index\":1}\n\n"

			+ "event: message_delta\n"
			+ "data: {\"type\":\"message_delta\","
			+ "\"delta\":{\"stop_reason\":\"end_turn\"},\"usage\":{\"output_tokens\":15}}\n\n"

			+ "event: message_stop\n"
			+ "data: {\"type\":\"message_stop\"}\n\n";
	}

	/**
	 * Thinking is stamped with the catalog ID the provider is configured with, and with the default
	 * catalog ID of the Anthropic API otherwise.
	 */
	public void testThinkingStampedWithCatalogId() throws Exception {
		assertEquals("my-anthropic", thinkingOrigin(TestResources.closeAfterTest(new TestableProvider("my-anthropic"))));
		assertEquals(AnthropicProviderConfig.DEFAULT_CATALOG_PROVIDER_ID, thinkingOrigin(_provider));
	}

	/**
	 * A {@code redacted_thinking} block takes no content index: the following text block is
	 * content 0, the stream contract holds, and no event announces the block. The response carries it
	 * in front of the text.
	 */
	public void testRedactedThinkingTakesNoContentIndex() throws Exception {
		String sse = ""
			+ "event: message_start\n"
			+ "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_04\",\"type\":\"message\","
			+ "\"role\":\"assistant\",\"model\":\"claude-sonnet-4-20250514\","
			+ "\"usage\":{\"input_tokens\":12,\"output_tokens\":0}}}\n\n"

			+ "event: content_block_start\n"
			+ "data: {\"type\":\"content_block_start\",\"index\":0,"
			+ "\"content_block\":{\"type\":\"redacted_thinking\",\"data\":\"AAEC\"}}\n\n"

			+ "event: content_block_stop\n"
			+ "data: {\"type\":\"content_block_stop\",\"index\":0}\n\n"

			+ "event: content_block_start\n"
			+ "data: {\"type\":\"content_block_start\",\"index\":1,"
			+ "\"content_block\":{\"type\":\"text\",\"text\":\"\"}}\n\n"

			+ "event: content_block_delta\n"
			+ "data: {\"type\":\"content_block_delta\",\"index\":1,"
			+ "\"delta\":{\"type\":\"text_delta\",\"text\":\"The answer is 42.\"}}\n\n"

			+ "event: content_block_stop\n"
			+ "data: {\"type\":\"content_block_stop\",\"index\":1}\n\n"

			+ "event: message_delta\n"
			+ "data: {\"type\":\"message_delta\","
			+ "\"delta\":{\"stop_reason\":\"end_turn\"},\"usage\":{\"output_tokens\":15}}\n\n"

			+ "event: message_stop\n"
			+ "data: {\"type\":\"message_stop\"}\n\n";

		List<StreamEvent> events = parseStream(toStream(sse));
		StreamEventContractAssertions.assertValidStream(events);
		assertFalse("Redacted thinking must not open a thinking block.",
			events.stream().anyMatch(StreamEvent.ThinkingStart.class::isInstance));

		StreamEvent.MessageComplete complete = (StreamEvent.MessageComplete) events.stream()
			.filter(StreamEvent.MessageComplete.class::isInstance).findFirst().orElseThrow();
		assertEquals(List.of(
			ThinkingContent.ofRedacted("AAEC", AnthropicProviderConfig.DEFAULT_CATALOG_PROVIDER_ID),
			new TextContent("The answer is 42.")), complete.content());
	}

	/** The thinking tokens of the final usage are passed on as a share of the output tokens. */
	public void testThinkingTokens() throws Exception {
		assertEquals(new TokenUsage(12, 348, 312, 0, 0),
			usage("{\"output_tokens\":348,\"output_tokens_details\":{\"thinking_tokens\":312}}"));
	}

	/** A usage that states no thinking tokens counts none. */
	public void testThinkingTokensNotReported() throws Exception {
		TokenUsage none = new TokenUsage(12, 348, 0, 0, 0);
		assertEquals(none, usage("{\"output_tokens\":348}"));
		assertEquals(none, usage("{\"output_tokens\":348,\"output_tokens_details\":null}"));
		assertEquals(none, usage("{\"output_tokens\":348,\"output_tokens_details\":{}}"));
	}

	/** The output tokens of {@code message_delta} include those {@code message_start} stated. */
	public void testOutputTokensAreCumulative() throws Exception {
		assertEquals(348, usage("{\"output_tokens\":348}").outputTokens());
		assertEquals("A final usage without the count keeps the first one.", 3, usage("{}").outputTokens());
	}

	/**
	 * A reply the context window cut off ends with the finish reason the loop knows for it; the other
	 * stop reasons stay as Anthropic names them.
	 */
	public void testStopReasons() throws Exception {
		assertEquals(AssistantMessage.FINISH_CONTEXT_WINDOW,
			finishReason(AnthropicMessagesProvider.STOP_CONTEXT_WINDOW_EXCEEDED));
		assertEquals(AssistantMessage.FINISH_MAX_TOKENS, finishReason("max_tokens"));
		assertEquals("end_turn", finishReason("end_turn"));
	}

	/** The finish reason of a response whose {@code message_delta} event names the given stop reason. */
	private String finishReason(String stopReason) throws Exception {
		String sse = ""
			+ "event: message_start\n"
			+ "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_06\",\"type\":\"message\","
			+ "\"role\":\"assistant\",\"model\":\"claude-sonnet-4-20250514\","
			+ "\"usage\":{\"input_tokens\":12,\"output_tokens\":3}}}\n\n"

			+ "event: message_delta\n"
			+ "data: {\"type\":\"message_delta\","
			+ "\"delta\":{\"stop_reason\":\"" + stopReason + "\"},\"usage\":{\"output_tokens\":5}}\n\n"

			+ "event: message_stop\n"
			+ "data: {\"type\":\"message_stop\"}\n\n";
		return parseStream(toStream(sse)).stream()
			.filter(StreamEvent.MessageComplete.class::isInstance).map(StreamEvent.MessageComplete.class::cast)
			.findFirst().orElseThrow().finishReason();
	}

	/** The usage of a response whose final {@code message_delta} event carries the given one. */
	private TokenUsage usage(String finalUsage) throws Exception {
		String sse = ""
			+ "event: message_start\n"
			+ "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_05\",\"type\":\"message\","
			+ "\"role\":\"assistant\",\"model\":\"claude-sonnet-4-20250514\","
			+ "\"usage\":{\"input_tokens\":12,\"output_tokens\":3,\"output_tokens_details\":null}}}\n\n"

			+ "event: message_delta\n"
			+ "data: {\"type\":\"message_delta\","
			+ "\"delta\":{\"stop_reason\":\"end_turn\"},\"usage\":" + finalUsage + "}\n\n"

			+ "event: message_stop\n"
			+ "data: {\"type\":\"message_stop\"}\n\n";
		return parseStream(toStream(sse)).stream()
			.filter(StreamEvent.MessageComplete.class::isInstance).map(StreamEvent.MessageComplete.class::cast)
			.findFirst().orElseThrow().usage();
	}

	private String thinkingOrigin(TestableProvider provider) throws Exception {
		StreamEvent.MessageComplete complete = (StreamEvent.MessageComplete) provider.parse(toStream(cannedThinkingSSE())).stream()
			.filter(StreamEvent.MessageComplete.class::isInstance).findFirst().orElseThrow();
		return complete.content().stream().filter(ThinkingContent.class::isInstance)
			.map(ThinkingContent.class::cast).findFirst().orElseThrow().provider();
	}
}
