/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.chatcompletions;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.provider.FixedCredentials;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.AbstractProviderStreamTest;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.provider.StreamEventContractAssertions;

/**
 * Contract tests for {@link ChatCompletionsProvider} stream parsing.
 */
public class TestChatCompletionsStreamContract extends AbstractProviderStreamTest {

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	static class TestableProvider extends ChatCompletionsProvider {
		/** */
		TestableProvider() {
			super(FixedCredentials.NONE, "https://example.test");
		}

		/** */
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

	@Override
	protected String cannedTextSSE() {
		return ""
			+ "data: {\"id\":\"chatcmpl-01\",\"model\":\"mistral-small-latest\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Hello\"},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-01\",\"model\":\"mistral-small-latest\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"content\":\" world\"},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-01\",\"model\":\"mistral-small-latest\","
			+ "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}],"
			+ "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}\n\n"

			+ "data: [DONE]\n\n";
	}

	@Override
	protected String cannedToolCallSSE() {
		return ""
			+ "data: {\"id\":\"chatcmpl-02\",\"model\":\"mistral-small-latest\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"id\":\"call_01\","
			+ "\"function\":{\"name\":\"get_weather\","
			+ "\"arguments\":\"{\\\"city\\\":\\\"Berlin\\\"}\"}}]},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-02\",\"model\":\"mistral-small-latest\","
			+ "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"tool_calls\"}],"
			+ "\"usage\":{\"prompt_tokens\":15,\"completion_tokens\":8}}\n\n"

			+ "data: [DONE]\n\n";
	}

	/**
	 * Tool call where {@code function.arguments} is split across several deltas, as Azure OpenAI
	 * and the canonical OpenAI Chat Completions API stream it: only the first delta carries
	 * {@code id} and {@code name}; subsequent deltas carry argument fragments keyed by
	 * {@code index} with no id/name. The fragments must be concatenated by index.
	 */
	public void testSplitToolCallArgumentsAccumulate() throws Exception {
		String sse = ""
			+ "data: {\"id\":\"chatcmpl-03\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_99\","
			+ "\"type\":\"function\",\"function\":{\"name\":\"loadSkills\",\"arguments\":\"\"}}]},"
			+ "\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-03\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,"
			+ "\"function\":{\"arguments\":\"{\\\"id\\\":\"}}]},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-03\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,"
			+ "\"function\":{\"arguments\":\"\\\"weather\\\"}\"}}]},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-03\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"tool_calls\"}],"
			+ "\"usage\":{\"prompt_tokens\":15,\"completion_tokens\":8}}\n\n"

			+ "data: [DONE]\n\n";

		List<StreamEvent> events = _provider.parse(toStream(sse));
		StreamEventContractAssertions.assertValidStream(events);

		ToolCall call = findToolCall(events);
		assertEquals("loadSkills", call.name());
		assertEquals("call_99", call.id());
		assertEquals("{\"id\":\"weather\"}", call.arguments());
	}

	/**
	 * Two tool calls streamed with split arguments, exercising index-keyed accumulation across
	 * distinct tool calls.
	 */
	public void testMultipleSplitToolCalls() throws Exception {
		String sse = ""
			+ "data: {\"id\":\"chatcmpl-04\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_a\","
			+ "\"type\":\"function\",\"function\":{\"name\":\"first\",\"arguments\":\"\"}}]},"
			+ "\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-04\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":1,\"id\":\"call_b\","
			+ "\"type\":\"function\",\"function\":{\"name\":\"second\",\"arguments\":\"\"}}]},"
			+ "\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-04\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,"
			+ "\"function\":{\"arguments\":\"{\\\"x\\\":1}\"}}]},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-04\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":1,"
			+ "\"function\":{\"arguments\":\"{\\\"y\\\":2}\"}}]},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-04\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"tool_calls\"}],"
			+ "\"usage\":{\"prompt_tokens\":20,\"completion_tokens\":12}}\n\n"

			+ "data: [DONE]\n\n";

		List<StreamEvent> events = _provider.parse(toStream(sse));
		StreamEventContractAssertions.assertValidStream(events);

		List<ToolCall> calls = events.stream()
			.filter(StreamEvent.MessageComplete.class::isInstance)
			.map(StreamEvent.MessageComplete.class::cast)
			.findFirst().orElseThrow()
			.content().stream()
			.filter(ToolCall.class::isInstance)
			.map(ToolCall.class::cast)
			.toList();

		assertEquals(2, calls.size());
		assertEquals("first", calls.get(0).name());
		assertEquals("{\"x\":1}", calls.get(0).arguments());
		assertEquals("second", calls.get(1).name());
		assertEquals("{\"y\":2}", calls.get(1).arguments());
	}

	/**
	 * With {@code stream_options.include_usage}, OpenAI/Azure send {@code "usage": null} on every
	 * content chunk and emit the populated usage in a trailing chunk whose {@code choices} array is
	 * empty. The parser must tolerate the null intermediates and capture the final usage.
	 */
	public void testIncludeUsageFinalChunk() throws Exception {
		String sse = ""
			+ "data: {\"id\":\"chatcmpl-05\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Hi\"},\"finish_reason\":null}],"
			+ "\"usage\":null}\n\n"

			+ "data: {\"id\":\"chatcmpl-05\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":null}\n\n"

			+ "data: {\"id\":\"chatcmpl-05\",\"model\":\"gpt-5\",\"choices\":[],"
			+ "\"usage\":{\"prompt_tokens\":11,\"completion_tokens\":3,\"total_tokens\":14}}\n\n"

			+ "data: [DONE]\n\n";

		List<StreamEvent> events = _provider.parse(toStream(sse));
		StreamEventContractAssertions.assertValidStream(events);

		StreamEvent.MessageComplete complete = events.stream()
			.filter(StreamEvent.MessageComplete.class::isInstance)
			.map(StreamEvent.MessageComplete.class::cast)
			.findFirst().orElseThrow();
		assertEquals(11, complete.usage().inputTokens());
		assertEquals(3, complete.usage().outputTokens());
		assertTrue("Reported when the count arrives.",
			events.contains(new StreamEvent.UsageReported(new TokenUsage(11, 3, 0, 0, 0))));
	}

	/**
	 * The reasoning tokens are a share of the output tokens, in a stream with and without
	 * {@code [DONE]}; missing and {@code null} details are none.
	 */
	public void testReasoningTokensParsed() throws Exception {
		assertReasoning(50, 30, "\"completion_tokens\":50,\"total_tokens\":61,"
			+ "\"completion_tokens_details\":{\"accepted_prediction_tokens\":0,\"reasoning_tokens\":30}");
		assertReasoning(50, 0, "\"completion_tokens\":50");
		assertReasoning(50, 0, "\"completion_tokens\":50,\"prompt_tokens_details\":null,"
			+ "\"completion_tokens_details\":null");
		assertReasoning(50, 0, "\"completion_tokens\":50,\"prompt_tokens_details\":{\"cached_tokens\":null},"
			+ "\"completion_tokens_details\":{\"reasoning_tokens\":null}");
	}

	/** Reasoning tokens the provider counts beside the completion tokens are added to the output. */
	public void testSeparateReasoningTokens() throws Exception {
		assertReasoning(598, 594, "\"completion_tokens\":4,\"total_tokens\":609,"
			+ "\"completion_tokens_details\":{\"reasoning_tokens\":594}");
		assertReasoning(80, 30, "\"completion_tokens\":50,\"total_tokens\":91,"
			+ "\"completion_tokens_details\":{\"reasoning_tokens\":30}");
	}

	private void assertReasoning(int output, int thinking, String usage) throws Exception {
		for (String end : new String[] { "data: [DONE]\n\n", "" }) {
			String sse = "data: {\"id\":\"chatcmpl-07\",\"model\":\"m\","
				+ "\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Hi\"},\"finish_reason\":\"stop\"}],"
				+ "\"usage\":{\"prompt_tokens\":11," + usage + "}}\n\n" + end;
			StreamEvent.MessageComplete complete = _provider.parse(toStream(sse)).stream()
				.filter(StreamEvent.MessageComplete.class::isInstance)
				.map(StreamEvent.MessageComplete.class::cast)
				.findFirst().orElseThrow();
			assertEquals(usage, 11, complete.usage().inputTokens());
			assertEquals(usage, output, complete.usage().outputTokens());
			assertEquals(usage, thinking, complete.usage().thinkingTokens());
		}
	}

	/**
	 * OpenAI/Azure automatic prompt caching reports cache hits in
	 * {@code usage.prompt_tokens_details.cached_tokens}; this must round-trip into the
	 * {@link com.top_logic.ai.core.message.TokenUsage} cache-read field.
	 */
	public void testCachedTokensParsed() throws Exception {
		String sse = ""
			+ "data: {\"id\":\"chatcmpl-06\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Hi\"},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-06\",\"model\":\"gpt-5\","
			+ "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}],"
			+ "\"usage\":{\"prompt_tokens\":4096,\"completion_tokens\":12,"
			+ "\"prompt_tokens_details\":{\"cached_tokens\":3072}}}\n\n"

			+ "data: [DONE]\n\n";

		List<StreamEvent> events = _provider.parse(toStream(sse));
		StreamEventContractAssertions.assertValidStream(events);

		StreamEvent.MessageComplete complete = events.stream()
			.filter(StreamEvent.MessageComplete.class::isInstance)
			.map(StreamEvent.MessageComplete.class::cast)
			.findFirst().orElseThrow();
		// prompt_tokens (4096) includes the cached share; inputTokens is the non-cached
		// remainder (1024), cacheReadTokens carries the cached share, and promptTokens()
		// reconstructs the full prompt size (4096) for compaction/context-window checks.
		assertEquals(1024, complete.usage().inputTokens());
		assertEquals(3072, complete.usage().cacheReadTokens());
		assertEquals(4096, complete.usage().promptTokens());
	}

	/**
	 * Some OpenAI-compatible servers (and some local servers) end the stream after the final chunk
	 * without the trailing {@code data: [DONE]} sentinel. As long as the model signalled a
	 * {@code finish_reason}, the response is whole and must still yield a
	 * {@link com.top_logic.ai.core.provider.StreamEvent.MessageComplete} rather than failing the
	 * run.
	 */
	public void testMissingDoneSentinelStillCompletes() throws Exception {
		String sse = ""
			+ "data: {\"id\":\"chatcmpl-07\",\"model\":\"glm-4.7-flash\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Hello\"},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-07\",\"model\":\"glm-4.7-flash\","
			+ "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}],"
			+ "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}\n\n";
		// No "data: [DONE]" line.

		List<StreamEvent> events = _provider.parse(toStream(sse));
		StreamEventContractAssertions.assertValidStream(events);

		StreamEvent.MessageComplete complete = events.stream()
			.filter(StreamEvent.MessageComplete.class::isInstance)
			.map(StreamEvent.MessageComplete.class::cast)
			.findFirst().orElseThrow();
		// "stop" is normalized to the internal "end_turn" by mapFinishReason.
		assertEquals("end_turn", complete.finishReason());
	}

	/**
	 * When the stream is cut mid-response — no {@code finish_reason} and no {@code [DONE]} — the
	 * accumulated content may be truncated, so the parser must surface a
	 * {@link com.top_logic.ai.core.provider.StreamEvent.Error} (which the loop turns into a
	 * clear provider error) instead of an opaque "No MessageComplete event received" or a partial
	 * message delivered as complete.
	 */
	public void testPrematureStreamEndReportsError() throws Exception {
		String sse = ""
			+ "data: {\"id\":\"chatcmpl-08\",\"model\":\"glm-4.7-flash\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"content\":\"I'll explore\"},\"finish_reason\":null}]}\n\n";
		// Connection drops here: no finish_reason chunk, no [DONE].

		List<StreamEvent> events = _provider.parse(toStream(sse));

		boolean hasError = events.stream().anyMatch(StreamEvent.Error.class::isInstance);
		boolean hasComplete = events.stream().anyMatch(StreamEvent.MessageComplete.class::isInstance);
		assertTrue("Expected a StreamEvent.Error for a truncated stream.", hasError);
		assertFalse("A truncated stream must not yield a MessageComplete.", hasComplete);
	}

	/**
	 * Reasoning models stream their chain of thought in {@code delta.reasoning_content} before the
	 * answer arrives in {@code delta.content}. The reasoning must surface as a thinking block
	 * (ThinkingStart/Delta/End) so the UI shows it live, and the answer as a normal text block.
	 */
	public void testReasoningContentBecomesThinking() throws Exception {
		String sse = ""
			+ "data: {\"id\":\"chatcmpl-09\",\"model\":\"qwen3.6\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\"Let me\"},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-09\",\"model\":\"qwen3.6\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\" think\"},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-09\",\"model\":\"qwen3.6\","
			+ "\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Answer\"},\"finish_reason\":null}]}\n\n"

			+ "data: {\"id\":\"chatcmpl-09\",\"model\":\"qwen3.6\","
			+ "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}],"
			+ "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":7}}\n\n"

			+ "data: [DONE]\n\n";

		List<StreamEvent> events = _provider.parse(toStream(sse));
		StreamEventContractAssertions.assertValidStream(events);

		String thinking = events.stream()
			.filter(StreamEvent.ThinkingDelta.class::isInstance)
			.map(StreamEvent.ThinkingDelta.class::cast)
			.map(StreamEvent.ThinkingDelta::text)
			.reduce("", String::concat);
		assertEquals("Let me think", thinking);
		assertTrue("Expected a ThinkingStart before the deltas.",
			events.stream().anyMatch(StreamEvent.ThinkingStart.class::isInstance));
		assertTrue("Expected a ThinkingEnd at stream close.",
			events.stream().anyMatch(StreamEvent.ThinkingEnd.class::isInstance));

		String text = events.stream()
			.filter(StreamEvent.TextDelta.class::isInstance)
			.map(StreamEvent.TextDelta.class::cast)
			.map(StreamEvent.TextDelta::text)
			.reduce("", String::concat);
		assertEquals("Answer", text);
	}

	private static ToolCall findToolCall(List<StreamEvent> events) {
		return events.stream()
			.filter(StreamEvent.MessageComplete.class::isInstance)
			.map(StreamEvent.MessageComplete.class::cast)
			.findFirst().orElseThrow()
			.content().stream()
			.filter(ToolCall.class::isInstance)
			.map(ToolCall.class::cast)
			.findFirst().orElseThrow();
	}
}
