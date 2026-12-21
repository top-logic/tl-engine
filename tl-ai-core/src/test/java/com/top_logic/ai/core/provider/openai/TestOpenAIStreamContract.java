/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.openai;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.provider.FixedCredentials;
import com.top_logic.ai.core.limits.BudgetAllowance;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.AbstractProviderStreamTest;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.StreamEvent;

/**
 * Contract tests for {@link OpenAIResponsesProvider} stream parsing.
 */
public class TestOpenAIStreamContract extends AbstractProviderStreamTest {

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	static class TestableProvider extends OpenAIResponsesProvider {
		TestableProvider() {
			super(FixedCredentials.NONE);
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

	/**
	 * A reasoning model's tokens count once against the budget: the Responses API states
	 * {@code reasoning_tokens} as a breakdown of {@code output_tokens}, not beside them (#730).
	 */
	public void testReasoningTokensCountOnceAgainstTheBudget() throws Exception {
		TokenUsage usage = null;
		for (StreamEvent event : parseStream(new ByteArrayInputStream(
			cannedThinkingSSE().getBytes(StandardCharsets.UTF_8)))) {
			if (event instanceof StreamEvent.MessageComplete complete) {
				usage = complete.usage();
			}
		}
		assertNotNull(usage);
		assertEquals("The reasoning share is reported.", 10, usage.thinkingTokens());
		assertEquals("12 input + 15 output, of which 10 were reasoning.", 27, usage.totalTokens());

		BudgetAllowance allowance = BudgetAllowance.of(1000);
		allowance.record(usage, null);
		assertEquals(27, allowance.spentTokens());
	}

	/**
	 * An incomplete response ends at the output limit only if it says so; one the content filter
	 * stopped keeps that reason, so that the run does not name the output limit for it.
	 */
	public void testIncompleteReason() throws Exception {
		assertEquals(AssistantMessage.FINISH_MAX_TOKENS, finishReasonOfIncomplete("{\"reason\":\"max_output_tokens\"}"));
		assertEquals("content_filter", finishReasonOfIncomplete("{\"reason\":\"content_filter\"}"));
		assertEquals("Without details, the limit is what ends a response early.",
			AssistantMessage.FINISH_MAX_TOKENS, finishReasonOfIncomplete(null));
	}

	private String finishReasonOfIncomplete(String details) throws Exception {
		String sse = ""
			+ "event: message\n"
			+ "data: {\"type\":\"response.incomplete\",\"response\":{\"id\":\"resp_01\","
			+ "\"status\":\"incomplete\""
			+ (details == null ? "" : ",\"incomplete_details\":" + details)
			+ "}}\n\n";
		for (StreamEvent event : parseStream(new ByteArrayInputStream(sse.getBytes(StandardCharsets.UTF_8)))) {
			if (event instanceof StreamEvent.MessageComplete complete) {
				return complete.finishReason();
			}
		}
		throw new AssertionError("No completion parsed from: " + sse);
	}

	@Override
	protected String cannedTextSSE() {
		return ""
			+ "event: message\n"
			+ "data: {\"type\":\"response.created\",\"response\":{\"id\":\"resp_01\",\"model\":\"gpt-4.1-nano\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_item.added\",\"output_index\":0,"
			+ "\"item\":{\"type\":\"message\",\"id\":\"item_01\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_text.delta\",\"output_index\":0,"
			+ "\"content_index\":0,\"delta\":\"Hello\"}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_text.delta\",\"output_index\":0,"
			+ "\"content_index\":0,\"delta\":\" world\"}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_item.done\",\"output_index\":0,"
			+ "\"item\":{\"type\":\"message\",\"id\":\"item_01\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.completed\",\"response\":{\"id\":\"resp_01\","
			+ "\"model\":\"gpt-4.1-nano\",\"status\":\"completed\","
			+ "\"usage\":{\"input_tokens\":10,\"output_tokens\":5}}}\n\n";
	}

	@Override
	protected String cannedToolCallSSE() {
		return ""
			+ "event: message\n"
			+ "data: {\"type\":\"response.created\",\"response\":{\"id\":\"resp_02\",\"model\":\"gpt-4.1-nano\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_item.added\",\"output_index\":0,"
			+ "\"item\":{\"type\":\"function_call\",\"id\":\"fc_01\",\"call_id\":\"call_01\","
			+ "\"name\":\"get_weather\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.function_call_arguments.delta\",\"output_index\":0,"
			+ "\"delta\":\"{\\\"city\\\":\"}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.function_call_arguments.delta\",\"output_index\":0,"
			+ "\"delta\":\"\\\"Berlin\\\"}\"}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_item.done\",\"output_index\":0,"
			+ "\"item\":{\"type\":\"function_call\",\"id\":\"fc_01\",\"call_id\":\"call_01\","
			+ "\"name\":\"get_weather\",\"arguments\":\"{\\\"city\\\":\\\"Berlin\\\"}\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.completed\",\"response\":{\"id\":\"resp_02\","
			+ "\"model\":\"gpt-4.1-nano\",\"status\":\"completed\","
			+ "\"usage\":{\"input_tokens\":15,\"output_tokens\":8}}}\n\n";
	}

	@Override
	protected String cannedThinkingSSE() {
		return ""
			+ "event: message\n"
			+ "data: {\"type\":\"response.created\",\"response\":{\"id\":\"resp_03\",\"model\":\"o4-mini\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_item.added\",\"output_index\":0,"
			+ "\"item\":{\"type\":\"reasoning\",\"id\":\"item_r1\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.reasoning_summary_text.delta\",\"output_index\":0,"
			+ "\"content_index\":0,\"delta\":\"Thinking deeply.\"}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_item.done\",\"output_index\":0,"
			+ "\"item\":{\"type\":\"reasoning\",\"id\":\"item_r1\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_item.added\",\"output_index\":1,"
			+ "\"item\":{\"type\":\"message\",\"id\":\"item_m1\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_text.delta\",\"output_index\":1,"
			+ "\"content_index\":0,\"delta\":\"The answer is 42.\"}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.output_item.done\",\"output_index\":1,"
			+ "\"item\":{\"type\":\"message\",\"id\":\"item_m1\"}}\n\n"

			+ "event: message\n"
			+ "data: {\"type\":\"response.completed\",\"response\":{\"id\":\"resp_03\","
			+ "\"model\":\"o4-mini\",\"status\":\"completed\","
			+ "\"usage\":{\"input_tokens\":12,\"output_tokens\":15,"
			+ "\"output_tokens_details\":{\"reasoning_tokens\":10}}}}\n\n";
	}
}
