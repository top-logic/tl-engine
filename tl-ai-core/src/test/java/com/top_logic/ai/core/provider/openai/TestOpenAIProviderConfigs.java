/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.openai;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.AbstractLLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.ModelDiscoveryHelper;
import com.top_logic.ai.core.provider.PdfInput;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsProvider;

/**
 * Tests the provider types {@link ChatCompletionsProviderConfig} and {@link ResponsesProviderConfig}:
 * the provider each creates, the endpoint and the shape of its requests, its authentication and
 * the discovery of its models.
 *
 * <p>
 * A local HTTP server records the requests the providers send.
 * </p>
 */
public class TestOpenAIProviderConfigs extends TestCase {

	private static final String API_KEY_VALUE = "test-key";

	/** One received request. */
	private record Request(String method, String path, Map<String, String> headers, String body) {
		// Plain value.
	}

	private HttpServer _server;

	private final List<Request> _requests = new ArrayList<>();

	/**
	 * Parsing provider configurations resolves their nested configuration types through the
	 * <code>TypeIndex</code>, and the credentials need the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestOpenAIProviderConfigs.class)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", this::handle);
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		_server.stop(0);
		ModelDiscoveryHelper.clearCache();
		super.tearDown();
	}

	private void handle(HttpExchange exchange) throws IOException {
		Map<String, String> headers = new TreeMap<>();
		exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.get(0)));
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		String path = exchange.getRequestURI().getPath();
		synchronized (_requests) {
			_requests.add(new Request(exchange.getRequestMethod(), path, headers, body));
		}
		boolean models = path.endsWith("/models");
		int status = models ? HttpURLConnection.HTTP_OK : HttpURLConnection.HTTP_BAD_REQUEST;
		byte[] answer = (models ? "{\"data\":[{\"id\":\"m1\"},{\"id\":\"m2\"}]}" : "{}")
			.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(status, answer.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(answer);
		}
	}

	private String serverUrl() {
		return "http://127.0.0.1:" + _server.getAddress().getPort();
	}

	/** A Chat Completions provider posts a streamed chat completion with the messages. */
	public void testChatCompletionsRequest() throws Exception {
		LLMProviderConfig config = provider(ChatCompletionsProviderConfig.class, serverUrl(), true);
		assertTrue(config.createProvider() instanceof ChatCompletionsProvider);

		Request request = streamOnce(config);
		assertEquals("POST", request.method());
		assertEquals("/v1/chat/completions", request.path());
		assertEquals("Bearer " + API_KEY_VALUE, request.headers().get("authorization"));
		assertTrue(request.body(), request.body().contains("\"messages\""));
		assertFalse(request.body(), request.body().contains("\"input\""));
		assertTrue(request.body(), request.body().contains("\"stream\":true"));
		assertTrue(request.body(), request.body().contains("\"model\":\"m1\""));
	}

	/** A Responses provider posts a streamed response with the input. */
	public void testResponsesRequest() throws Exception {
		LLMProviderConfig config = provider(ResponsesProviderConfig.class, serverUrl(), true);
		assertTrue(config.createProvider() instanceof OpenAIResponsesProvider);

		Request request = streamOnce(config);
		assertEquals("POST", request.method());
		assertEquals("/v1/responses", request.path());
		assertEquals("Bearer " + API_KEY_VALUE, request.headers().get("authorization"));
		assertTrue(request.body(), request.body().contains("\"input\""));
		assertFalse(request.body(), request.body().contains("\"messages\""));
		assertTrue(request.body(), request.body().contains("\"stream\":true"));
		assertTrue(request.body(), request.body().contains("\"model\":\"m1\""));
	}

	/**
	 * A base URL ending in the API version <code>/v1</code> (with or without slash) reaches the same
	 * endpoint as the one without path.
	 */
	public void testBaseUrlWithVersion() throws Exception {
		assertEquals("/v1/chat/completions",
			streamOnce(provider(ChatCompletionsProviderConfig.class, serverUrl() + "/v1/", true)).path());
		assertEquals("/v1/responses",
			streamOnce(provider(ResponsesProviderConfig.class, serverUrl() + "/v1", true)).path());
	}

	/** A base URL with another version path is the API root as given. */
	public void testBaseUrlWithOtherVersion() throws Exception {
		assertEquals("/api/paas/v4/chat/completions",
			streamOnce(provider(ChatCompletionsProviderConfig.class, serverUrl() + "/api/paas/v4", true)).path());
		assertEquals("/v1/solar/chat/completions",
			streamOnce(provider(ChatCompletionsProviderConfig.class, serverUrl() + "/v1/solar/", true)).path());
		assertEquals("/openai/responses",
			streamOnce(provider(ResponsesProviderConfig.class, serverUrl() + "/openai", true)).path());

		_requests.clear();
		assertEquals(List.of("m1", "m2"),
			provider(ChatCompletionsProviderConfig.class, serverUrl() + "/api/paas/v4", true).discoverModels());
		assertEquals("/api/paas/v4/models", _requests.get(_requests.size() - 1).path());
	}

	/** Without API key, e.g. for a local server, the requests are sent without authentication. */
	public void testWithoutApiKey() throws Exception {
		Request chat = streamOnce(provider(ChatCompletionsProviderConfig.class, serverUrl(), false));
		assertNull(chat.headers().get("authorization"));

		Request responses = streamOnce(provider(ResponsesProviderConfig.class, serverUrl(), false));
		assertNull(responses.headers().get("authorization"));
	}

	/** Both list the models of the server from its models endpoint. */
	public void testDiscoverModels() throws Exception {
		for (Class<? extends LLMProviderConfig> type : List.of(ChatCompletionsProviderConfig.class,
			ResponsesProviderConfig.class)) {
			ModelDiscoveryHelper.clearCache();
			_requests.clear();
			assertEquals(type.getSimpleName(), List.of("m1", "m2"),
				provider(type, serverUrl(), true).discoverModels());
			Request request = _requests.get(_requests.size() - 1);
			assertEquals("GET", request.method());
			assertEquals("/v1/models", request.path());
			assertEquals("Bearer " + API_KEY_VALUE, request.headers().get("authorization"));
		}
	}

	/** PDFs are converted for the Chat Completions API and sent as files to the Responses API. */
	public void testDefaultPdfInput() throws Exception {
		assertEquals(PdfInput.CONVERT, provider(ChatCompletionsProviderConfig.class, serverUrl(), false).pdfInput());
		assertEquals(PdfInput.FILE, provider(ResponsesProviderConfig.class, serverUrl(), false).pdfInput());
	}

	/** Neither type assumes a server: the base URL must be given, and there is no catalog ID. */
	public void testNoVendorDefaults() throws Exception {
		for (Class<? extends LLMProviderConfig> type : List.of(ChatCompletionsProviderConfig.class,
			ResponsesProviderConfig.class)) {
			try {
				parse(type, "");
				fail(type.getSimpleName() + ": a configuration without base URL must be refused.");
			} catch (ConfigurationException | RuntimeException ex) {
				// Expected.
			}
			LLMProviderConfig.Config config = parse(type, " base-url='" + serverUrl() + "'");
			String catalogId = config.getCatalogProviderId();
			assertTrue(type.getSimpleName() + ": " + catalogId, catalogId == null || catalogId.isEmpty());
		}
	}

	private LLMProviderConfig provider(Class<? extends LLMProviderConfig> type, String baseUrl, boolean apiKey)
			throws ConfigurationException {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + type.getName() + "$Config'"
			+ " class='" + type.getName() + "' name='test' base-url='" + baseUrl + "' models='m1'>"
			+ (apiKey ? FixedSecretSource.element(AbstractLLMProviderConfig.Config.API_KEY, API_KEY_VALUE) : "")
			+ "</provider>";
		LLMProviderConfig.Config config =
			(LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	private static LLMProviderConfig.Config parse(Class<? extends LLMProviderConfig> type, String attributes)
			throws ConfigurationException {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + type.getName() + "$Config'"
			+ " class='" + type.getName() + "' name='test' models='m1'" + attributes + "/>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	/**
	 * Sends a request through the given provider and returns the request the server received.
	 */
	private Request streamOnce(LLMProviderConfig config) {
		LLMProvider provider = TestResources.closeAfterTest(config.createProvider());
		try {
			provider.stream(request(), event -> {
				// Not observed.
			});
		} catch (ProviderException ex) {
			// The server answers with an error, only the request is of interest.
		}
		assertFalse("No request received.", _requests.isEmpty());
		return _requests.get(_requests.size() - 1);
	}

	private static ProviderRequest request() {
		UserMessage message = new UserMessage("u1", Instant.now(), List.of(new TextContent("Hello")));
		return new ProviderRequest("m1", "Be brief.", List.of(message), List.of(), 100);
	}
}
