/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CancellationException;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.Logger;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.listener.Listener;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.util.Resources;

import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ProviderException.Kind;
import com.top_logic.ai.core.provider.anthropic.AnthropicMessagesProvider;
import com.top_logic.ai.core.provider.bedrock.BedrockConverseProvider;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsProvider;
import com.top_logic.ai.core.provider.mistral.MistralProvider;
import com.top_logic.ai.core.provider.openai.OpenAIResponsesProvider;
import com.top_logic.ai.tool.api.CancellationToken;

/**
 * Test of the calls a provider refuses: how each adapter classifies an exhausted usage limit, against
 * a local server answering like the provider, and the line written to the application log.
 */
@SuppressWarnings("javadoc")
public class TestFailedModelCalls extends TestCase {

	private static final String MODEL = "test-model";

	private static final String PROMPT = "The secret plan of the user.";

	private static final String KEY = "sk-key-4711";

	private static final String REQUEST_ID = "req_0815";

	private static final String LOG_PREFIX = "Model call failed: ";

	private static final Instant END = Instant.parse("2026-09-01T00:00:00Z");

	private static final String OWN_LIMIT = "You have reached your specified API usage limits."
		+ " You will regain access on 2026-09-01 at 00:00 UTC.";

	private HttpServer _server;

	private int _status;

	private String _answer;

	private Runnable _beforeAnswer = () -> {
		// Nothing to do.
	};

	private String _requestIdHeader = "request-id";

	private final List<String> _log = Collections.synchronizedList(new ArrayList<>());

	private final Listener<LogEntry> _logListener = entry -> {
		if (entry.getMessage() != null && entry.getMessage().startsWith(LOG_PREFIX)) {
			_log.add(entry.getMessage());
		}
	};

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", this::handle);
		_server.start();
		Logger.getListenerRegistry().register(_logListener);
	}

	@Override
	protected void tearDown() throws Exception {
		Logger.getListenerRegistry().unregister(_logListener);
		TestResources.closeAll();
		_server.stop(0);
		super.tearDown();
	}

	private void handle(HttpExchange exchange) throws IOException {
		exchange.getRequestBody().readAllBytes();
		_beforeAnswer.run();
		byte[] answer = _answer.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set(_requestIdHeader, REQUEST_ID);
		exchange.sendResponseHeaders(_status, answer.length);
		exchange.getResponseBody().write(answer);
		exchange.close();
	}

	/** The monthly spend cap of the usage tier has a code; the type is the one of a rate limit. */
	public void testAnthropicSpendCap() {
		ProviderException ex = refusal(anthropic(), 429, anthropicError("rate_limit_error",
			"You have reached your API usage limits: the monthly cap. You will regain access on 2026-09-01 at 00:00 UTC.",
			",\"details\":{\"error_code\":\"enforced_spend_limit_reached\"}"));
		assertEquals(Kind.USAGE_LIMIT, ex.kind());
		assertEquals(END, ex.limitEnd());
	}

	/** A limit the organization set itself looks like an invalid request, only its message differs. */
	public void testAnthropicOwnLimit() {
		ProviderException ex = refusal(anthropic(), 400, anthropicError("invalid_request_error", OWN_LIMIT, ""));
		assertEquals(Kind.USAGE_LIMIT, ex.kind());
		assertEquals(END, ex.limitEnd());
		assertEquals("The words of the provider are kept.", OWN_LIMIT, ex.getMessage());

		ProviderException workspace = refusal(anthropic(), 400, anthropicError("invalid_request_error",
			"You have reached your specified workspace API usage limits.", ""));
		assertEquals(Kind.USAGE_LIMIT, workspace.kind());
		assertNull("The provider names no end.", workspace.limitEnd());
	}

	public void testAnthropicOtherRefusals() {
		assertKind(Kind.INVALID_REQUEST, anthropic(), 400, anthropicError("invalid_request_error",
			"The text 'You have reached your specified API usage limits' is not allowed.", ""));
		ProviderException ex = refusal(anthropic(), 429, anthropicError("rate_limit_error",
			"This request would exceed the rate limit. You will regain access on 2026-09-01 at 00:00 UTC.", ""));
		assertEquals(Kind.RATE_LIMITED, ex.kind());
		assertNull(ex.limitEnd());
		assertNull(ex.errorKey());
	}

	/** The error reported within the stream, after the response started with the status 200. */
	public void testAnthropicStream() throws Exception {
		StreamEvent.Error error = streamError(anthropic(),
			"event: error\ndata: " + anthropicError("invalid_request_error", OWN_LIMIT, "") + "\n\n");
		assertEquals(Kind.USAGE_LIMIT, error.kind());
		assertEquals(END, error.limitEnd());
		assertEquals(OWN_LIMIT, error.message());

		StreamEvent.Error overloaded = streamError(anthropic(),
			"event: error\ndata: " + anthropicError("overloaded_error", "Overloaded", "") + "\n\n");
		assertEquals(Kind.OVERLOADED, overloaded.kind());
		assertNull(overloaded.limitEnd());
	}

	public void testOpenAI() {
		for (AbstractStreamingProvider provider : List.of(openAI(), chatCompletions(), mistral())) {
			for (String code : List.of("organization_spend_limit_exceeded", "project_spend_limit_exceeded",
				"api_key_spend_limit_exceeded", "organization_usage_limit_exceeded")) {
				assertKind(Kind.USAGE_LIMIT, provider, 429, openAIError(code, "insufficient_quota"));
			}
			assertKind(Kind.USAGE_LIMIT, provider, 429, openAIError(null, "insufficient_quota"));
			assertKind("No limit that is renewed.", Kind.BILLING, provider, 429,
				openAIError("credit_balance_exhausted", "insufficient_quota"));
			assertKind(Kind.RATE_LIMITED, provider, 429, openAIError("rate_limit_exceeded", "requests"));
			assertKind(Kind.RATE_LIMITED, provider, 429, "Too many requests");
			assertKind(Kind.INVALID_REQUEST, provider, 400, openAIError(null, "invalid_request_error"));
		}
	}

	public void testOpenAIStream() throws Exception {
		assertEquals(Kind.USAGE_LIMIT, streamError(openAI(), responseFailed("project_spend_limit_exceeded")).kind());
		assertEquals(Kind.RATE_LIMITED, streamError(openAI(), responseFailed("rate_limit_exceeded")).kind());
	}

	public void testMistral() {
		for (String type : List.of("billing_customer_monthly_spending_limit_reached", "billing_api_budget_exhausted",
			"billing_spend_limit_org", "billing_spend_limit_workspace", "billing_spend_limit_user_group",
			"billing_spend_limit_user", "billing_spend_limit_api_key")) {
			assertKind(Kind.USAGE_LIMIT, mistral(), 402, mistralError(type));
		}
		assertKind(Kind.BILLING, mistral(), 402, mistralError("billing_payment_failed"));
		assertKind("A type of another provider.", Kind.BILLING, chatCompletions(), 402,
			mistralError("billing_api_budget_exhausted"));
	}

	public void testBedrock() {
		_requestIdHeader = "x-amzn-RequestId";
		assertKind(Kind.USAGE_LIMIT, bedrock(), 429,
			"{\"message\":\"Too many tokens per day, please wait before trying again.\"}");
		assertKind(Kind.RATE_LIMITED, bedrock(), 429,
			"{\"message\":\"Too many tokens, please wait before trying again.\"}");
		assertKind(Kind.INVALID_REQUEST, bedrock(), 400, "{\"message\":\"Too many tokens per day\"}");
	}

	/** The message for the user says what is wrong, without the words of the provider. */
	public void testUserMessage() {
		ProviderException ex =
			new ProviderException(Kind.USAGE_LIMIT, 400, OWN_LIMIT, null, REQUEST_ID, END, null);
		ThreadContext.inSystemContext(TestFailedModelCalls.class, () -> {
			BasicTestCase.executeInTimeZone(TimeZone.getTimeZone("Europe/Berlin"), () -> {
				String german = Resources.getInstance(Locale.GERMAN).getString(ex.errorKey());
				assertTrue(german, german.startsWith("Das Nutzungslimit des Kontos für das KI-Modell ist bis 01.09.2026, "));
				assertTrue("In the time zone of the user: " + german, german.contains("02:00 ausgeschöpft."));
				String english = Resources.getInstance(Locale.ENGLISH).getString(ex.errorKey());
				assertTrue(english, english.startsWith("The usage limit of the account for the AI model is exhausted until "));
				assertTrue(english, english.contains("2:00"));
				return null;
			});
		});
		ProviderException open = new ProviderException(Kind.USAGE_LIMIT, 429, "no more");
		assertEquals(I18NConstants.ERROR_USAGE_LIMIT_EXHAUSTED, open.errorKey());
		assertNull(new ProviderException(Kind.RATE_LIMITED, 429, "slow down").errorKey());
	}

	/** One line per call, with what the support of a provider needs, without prompt and key. */
	public void testLog() throws Exception {
		refusal(anthropic(), 400, anthropicError("invalid_request_error", OWN_LIMIT, ""));
		assertEquals(List.of(LOG_PREFIX + "provider=AnthropicMessagesProvider model=" + MODEL
			+ " kind=USAGE_LIMIT status=400 requestId=" + REQUEST_ID + " message=" + OWN_LIMIT), _log);

		_log.clear();
		streamError(anthropic(), "event: error\ndata: " + anthropicError("overloaded_error", "Over\\nloaded", "") + "\n\n");
		assertEquals(List.of(LOG_PREFIX + "provider=AnthropicMessagesProvider model=" + MODEL
			+ " kind=OVERLOADED requestId=" + REQUEST_ID + " message=Over loaded"), _log);
	}

	public void testLogOmitsWhatIsNotForIt() {
		String credentials = refusedLine(401, openAIError(null, "Incorrect API key provided: " + KEY));
		assertTrue(credentials, credentials.contains("kind=AUTHENTICATION"));
		assertFalse(credentials, credentials.contains(KEY));

		// A server repeating the request in an answer of an unknown form.
		String echo = refusedLine(400, "{\"detail\":[{\"input\":\"" + PROMPT + "\"}]}");
		assertTrue(echo, echo.endsWith("requestId=" + REQUEST_ID));

		String lengthy = refusedLine(500, "x".repeat(1000));
		assertTrue(lengthy, lengthy.endsWith(" message=" + "x".repeat(300) + "..."));
	}

	/** A call the user stopped is no failed call. */
	public void testCancelledCallIsNotLogged() {
		CancellationToken token = new CancellationToken();
		_status = 500;
		_answer = openAIError(null, "server_error");
		_beforeAnswer = token::cancel;
		try {
			openAI().stream(request(), new StreamHandler() {
				@Override
				public void onEvent(StreamEvent event) {
					// Not observed.
				}

				@Override
				public CancellationToken cancellation() {
					return token;
				}
			});
			fail("The call must end.");
		} catch (ProviderException | CancellationException ex) {
			assertEquals(List.of(), _log);
		} finally {
			// The cancellation may have interrupted this thread.
			Thread.interrupted();
		}
	}

	private String refusedLine(int status, String answer) {
		_log.clear();
		refusal(chatCompletions(), status, answer);
		assertEquals(1, _log.size());
		return _log.get(0);
	}

	private void assertKind(Kind expected, AbstractStreamingProvider provider, int status, String answer) {
		assertKind(null, expected, provider, status, answer);
	}

	private void assertKind(String message, Kind expected, AbstractStreamingProvider provider, int status,
			String answer) {
		ProviderException ex = refusal(provider, status, answer);
		assertEquals((message == null ? "" : message + " ") + provider.getClass().getSimpleName() + ": " + answer,
			expected, ex.kind());
		assertEquals(REQUEST_ID, ex.requestId());
		assertEquals(expected == Kind.USAGE_LIMIT, ex.errorKey() != null);
	}

	private ProviderException refusal(AbstractStreamingProvider provider, int status, String answer) {
		_status = status;
		_answer = answer;
		try {
			provider.stream(request(), event -> {
				// Not observed.
			});
		} catch (ProviderException ex) {
			return ex;
		}
		throw new AssertionError("The call must be refused.");
	}

	private StreamEvent.Error streamError(AbstractStreamingProvider provider, String answer) throws Exception {
		_status = 200;
		_answer = answer;
		List<StreamEvent> events = new ArrayList<>();
		provider.stream(request(), events::add);
		return events.stream().filter(StreamEvent.Error.class::isInstance).map(StreamEvent.Error.class::cast)
			.findFirst().orElseThrow();
	}

	private static ProviderRequest request() {
		return new ProviderRequest(MODEL, null, List.of(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(new TextContent(PROMPT)))), List.of(), 1000);
	}

	private static String anthropicError(String type, String message, String more) {
		return "{\"type\":\"error\",\"error\":{\"type\":\"" + type + "\",\"message\":\"" + message + "\"" + more
			+ "},\"request_id\":\"" + REQUEST_ID + "\"}";
	}

	private static String openAIError(String code, String type) {
		return "{\"error\":{\"message\":\"Refused: " + type + "\",\"type\":\"" + type + "\",\"param\":null,\"code\":"
			+ (code == null ? "null" : "\"" + code + "\"") + "}}";
	}

	private static String responseFailed(String code) {
		return "data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"" + code
			+ "\",\"message\":\"Refused\"}}}\n\n";
	}

	private static String mistralError(String type) {
		return "{\"object\":\"error\",\"message\":\"Refused\",\"type\":\"" + type + "\",\"param\":null,\"code\":\"1300\"}";
	}

	private String url() {
		return "http://127.0.0.1:" + _server.getAddress().getPort();
	}

	private AbstractStreamingProvider anthropic() {
		return TestResources.closeAfterTest(
			new AnthropicMessagesProvider(FixedCredentials.anthropic(KEY), url(), "2023-06-01"));
	}

	private AbstractStreamingProvider openAI() {
		return TestResources.closeAfterTest(new OpenAIResponsesProvider(FixedCredentials.bearer(KEY), url()));
	}

	private AbstractStreamingProvider chatCompletions() {
		return TestResources.closeAfterTest(new ChatCompletionsProvider(FixedCredentials.bearer(KEY), url()));
	}

	private AbstractStreamingProvider mistral() {
		return TestResources.closeAfterTest(new MistralProvider(FixedCredentials.bearer(KEY), url()));
	}

	private AbstractStreamingProvider bedrock() {
		return TestResources.closeAfterTest(new BedrockConverseProvider(FixedCredentials.bearer(KEY), url()));
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestFailedModelCalls.class)));
	}

}
