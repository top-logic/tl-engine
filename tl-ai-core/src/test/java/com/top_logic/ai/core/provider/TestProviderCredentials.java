/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.credential.SecretAssertions;
import test.com.top_logic.basic.credential.TestAuthentications;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.AuthenticationConfig;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.NoCredentials;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.LiveThreads;
import com.top_logic.basic.util.ResKey;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.provider.anthropic.AnthropicMessagesProvider;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.openai.AzureOpenAIProviderConfig;
import com.top_logic.ai.core.provider.openai.ChatCompletionsProviderConfig;
import com.top_logic.ai.core.provider.openai.ResponsesProviderConfig;

/**
 * Tests how the LLM providers authenticate their requests: with the entries of their
 * <code>authentication</code>, an API key in the header the provider's API expects, other entries
 * in their own headers, a client certificate for the connection, or not at all.
 *
 * <p>
 * A local HTTP server records the headers of the requests the providers send.
 * </p>
 */
public class TestProviderCredentials extends TestCase {

	private static final String AUTHORIZATION = "authorization";

	private static final String X_API_KEY = "x-api-key";

	private static final String AZURE_API_KEY = "api-key";

	/** System property holding the API key of {@link #testMissingApiKeyMakesProviderInactive()}. */
	private static final String KEY_VARIABLE = "test.provider.credentials.key";

	/** System property marking the client TLS material of {@link #testClientTLSNotAvailable()} available. */
	private static final String TLS_VARIABLE = "test.provider.credentials.tls";

	private HttpServer _server;

	/** Headers of the received requests, names in lower case. */
	private final List<Map<String, String>> _requests = new ArrayList<>();

	/** Decides the HTTP status of a request from its headers. */
	private Function<Map<String, String>, Integer> _status = headers -> HttpURLConnection.HTTP_BAD_REQUEST;

	/**
	 * Parsing provider configurations resolves their nested configuration types through the
	 * <code>TypeIndex</code>, which needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestProviderCredentials.class)));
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
		System.clearProperty(KEY_VARIABLE);
		System.clearProperty(TLS_VARIABLE);
		_server.stop(0);
		ModelDiscoveryHelper.clearCache();
		super.tearDown();
	}

	private void handle(HttpExchange exchange) throws IOException {
		Map<String, String> headers = new TreeMap<>();
		exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.get(0)));
		int status;
		synchronized (_requests) {
			_requests.add(headers);
			status = _status.apply(headers);
		}
		exchange.getRequestBody().readAllBytes();
		byte[] body = (status == HttpURLConnection.HTTP_OK ? "{\"data\":[{\"id\":\"m1\"}]}" : "{}")
			.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(status, body.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(body);
		}
	}

	private String baseUrl() {
		return "http://127.0.0.1:" + _server.getAddress().getPort();
	}

	/** An API key entry of Anthropic is sent as bare <code>x-api-key</code>. */
	public void testAnthropicApiKey() throws Exception {
		Map<String, String> headers = streamOnce(provider(AnthropicProviderConfig.class, "",
			FixedSecretSource.apiKeyAuthentication("ant-key")));

		assertEquals("ant-key", headers.get(X_API_KEY));
		assertNull(headers.get(AUTHORIZATION));
		assertEquals("2023-06-01", headers.get(AnthropicMessagesProvider.VERSION_HEADER));
	}

	/** An API key entry of OpenAI is sent as bearer token. */
	public void testOpenAIApiKey() throws Exception {
		Map<String, String> headers = streamOnce(provider(ResponsesProviderConfig.class, "",
			FixedSecretSource.apiKeyAuthentication("oai-key")));

		assertEquals("Bearer oai-key", headers.get(AUTHORIZATION));
	}

	/** A local server is sent an API key entry as bearer token, as the OpenAI API expects it. */
	public void testLocalApiKey() throws Exception {
		Map<String, String> headers = streamOnce(provider(ChatCompletionsProviderConfig.class, "",
			FixedSecretSource.apiKeyAuthentication("local-key")));

		assertEquals("Bearer local-key", headers.get(AUTHORIZATION));
	}

	/** Azure OpenAI sends an API key entry as bearer token by default. */
	public void testAzureBearer() throws Exception {
		Map<String, String> headers = streamOnce(provider(AzureOpenAIProviderConfig.class, "",
			FixedSecretSource.apiKeyAuthentication("az-key")));

		assertEquals("Bearer az-key", headers.get(AUTHORIZATION));
		assertNull(headers.get(AZURE_API_KEY));
	}

	/** Azure OpenAI with the subscription-key scheme sends an API key entry in the <code>api-key</code> header. */
	public void testAzureApiKeyScheme() throws Exception {
		Map<String, String> headers = streamOnce(provider(AzureOpenAIProviderConfig.class,
			AzureOpenAIProviderConfig.Config.AUTH_SCHEME + "='" + AuthScheme.API_KEY.name() + "'",
			FixedSecretSource.apiKeyAuthentication("az-key")));

		assertEquals("az-key", headers.get(AZURE_API_KEY));
		assertNull(headers.get(AUTHORIZATION));
	}

	/** The authentication scheme of Azure OpenAI does not apply to an entry naming its own header. */
	public void testAzureApiKeySchemeLeavesHeaderEntry() throws Exception {
		Map<String, String> headers = streamOnce(provider(AzureOpenAIProviderConfig.class,
			AzureOpenAIProviderConfig.Config.AUTH_SCHEME + "='" + AuthScheme.API_KEY.name() + "'",
			authentication(headerCredentials("scheme='Bearer'", "gateway-token"))));

		assertEquals("Bearer gateway-token", headers.get(AUTHORIZATION));
		assertNull(headers.get(AZURE_API_KEY));
	}

	/** A provider with an empty authentication sends no credentials. */
	public void testNoAuthentication() throws Exception {
		LLMProviderConfig provider = provider(ResponsesProviderConfig.class, "", authentication(""));
		assertTrue(provider.getCredentials() instanceof NoCredentials);
		assertNull(provider.getClientTLS());
		assertTrue(provider.isAvailable());

		Map<String, String> headers = streamOnce(provider);

		assertNull(headers.get(AUTHORIZATION));
	}

	/** A provider without authentication sends no credentials. */
	public void testNoApiKey() throws Exception {
		Map<String, String> headers = streamOnce(provider(ResponsesProviderConfig.class, ""));

		assertNull(headers.get(AUTHORIZATION));
	}

	/**
	 * An API key given as attribute value is rejected without reporting it, also an empty one:
	 * without API key, the entry is omitted.
	 */
	public void testApiKeyAttributeRejected() {
		SecretAssertions.assertSecretRejected(() -> provider(AnthropicProviderConfig.class, "",
			authentication("<" + ApiKey.Config.TAG_NAME + " " + ApiKey.Config.SECRET + "='attribute-key'/>")),
			"attribute-key");
		SecretAssertions.assertSecretRejected(() -> provider(AnthropicProviderConfig.class, "",
			authentication("<" + ApiKey.Config.TAG_NAME + " " + ApiKey.Config.SECRET + "=''/>")), "");
	}

	/** An entry naming its own header is sent there, not in the header of the API key. */
	public void testHeaderCredentials() throws Exception {
		Map<String, String> headers = streamOnce(provider(AnthropicProviderConfig.class, "",
			authentication(headerCredentials("scheme='Bearer'", "gateway-token"))));

		assertEquals("Bearer gateway-token", headers.get(AUTHORIZATION));
		assertNull(headers.get(X_API_KEY));
	}

	/** A provider without API key of its own accepts other entries too. */
	public void testHeaderCredentialsOfLocalProvider() throws Exception {
		Map<String, String> headers = streamOnce(provider(ChatCompletionsProviderConfig.class, "",
			authentication(headerCredentials("header='X-Token'", "local-token"))));

		assertEquals("local-token", headers.get("x-token"));
	}

	/** An API key and a gateway token in another header are sent together. */
	public void testApiKeyAndHeaderCredentials() throws Exception {
		Map<String, String> headers = streamOnce(provider(AnthropicProviderConfig.class, "",
			authentication(apiKey(FixedSecretSource.element(ApiKey.Config.SECRET, "ant-key"))
				+ headerCredentials("header='X-Gateway' scheme='Bearer'", "gateway-token"))));

		assertEquals("ant-key", headers.get(X_API_KEY));
		assertEquals("Bearer gateway-token", headers.get("x-gateway"));
		assertNull(headers.get(AUTHORIZATION));
	}

	/** A client certificate and an API key are used together: the one for the connection, the other per request. */
	public void testClientTLSAndApiKey() throws Exception {
		LLMProviderConfig provider = provider(ResponsesProviderConfig.class, "",
			authentication(clientTLS(null) + apiKey(FixedSecretSource.element(ApiKey.Config.SECRET, "oai-key"))));

		assertTrue(provider.getClientTLS() instanceof TestAuthentications.TestingClientTLS);
		Map<String, String> headers = new TreeMap<>();
		provider.getCredentials().authenticate(headers::put);
		assertEquals(Map.of(CredentialProvider.AUTHORIZATION, "Bearer oai-key"), headers);
		assertTrue(provider.isAvailable());
	}

	/** A provider is inactive until the material of its client certificate is available. */
	public void testClientTLSNotAvailable() throws Exception {
		LLMProviderConfig provider = provider(ResponsesProviderConfig.class, "",
			authentication(clientTLS(TLS_VARIABLE) + apiKey(FixedSecretSource.element(ApiKey.Config.SECRET, "oai-key"))));

		assertFalse(provider.isAvailable());
		System.setProperty(TLS_VARIABLE, "present");
		assertTrue(provider.isAvailable());
	}

	/** A connection presents one client certificate: a second one is refused, naming the provider. */
	public void testTwoClientTLSRefused() {
		try {
			provider(ResponsesProviderConfig.class, "", authentication(clientTLS(null) + clientTLS(null)));
			fail("Two client certificates must not be accepted.");
		} catch (RuntimeException | ConfigurationException ex) {
			assertTrue("Not refused for two client certificates: " + ex,
				isRefused(ex, com.top_logic.basic.credential.I18NConstants.ERROR_SEVERAL_CLIENT_TLS__OWNER.fill("test")));
		}
	}

	/**
	 * A provider is inactive while its API key is missing, naming the secret, and becomes active
	 * when the secret is provided.
	 */
	public void testMissingApiKeyMakesProviderInactive() throws Exception {
		LLMProviderConfig provider = provider(AnthropicProviderConfig.class, "",
			authentication(headerCredentials("header='X-Gateway'", "gateway-token")
				+ apiKey("<" + ApiKey.Config.SECRET + " class='" + EnvironmentSecretSource.class.getName()
					+ "' name='" + KEY_VARIABLE + "'/>")));

		assertFalse(provider.isAvailable());
		assertNotNull("The missing secret is named.", provider.credentialsReference());

		System.setProperty(KEY_VARIABLE, "provided-later");
		assertTrue(provider.isAvailable());
		Map<String, String> headers = streamOnce(provider);
		assertEquals("provided-later", headers.get(X_API_KEY));
		assertEquals("gateway-token", headers.get("x-gateway"));
	}

	/** Model discovery uses the credentials, together with the provider's additional headers. */
	public void testDiscoveryHeaders() throws Exception {
		_status = headers -> HttpURLConnection.HTTP_OK;

		List<String> models =
			provider(AnthropicProviderConfig.class, "", FixedSecretSource.apiKeyAuthentication("ant-key"))
				.discoverModels();

		assertEquals(List.of("m1"), models);
		Map<String, String> headers = _requests.get(0);
		assertEquals("ant-key", headers.get(X_API_KEY));
		assertEquals("2023-06-01", headers.get(AnthropicMessagesProvider.VERSION_HEADER));
	}

	/** A rejected request is repeated once with fresh credentials. */
	public void testStreamRetriesWithFreshCredentials() throws Exception {
		RotatingCredentials credentials = new RotatingCredentials();
		_status = headers -> ("Bearer token-1".equals(headers.get(AUTHORIZATION)))
			? HttpURLConnection.HTTP_BAD_REQUEST
			: HttpURLConnection.HTTP_UNAUTHORIZED;

		streamOnce(TestResources.closeAfterTest(new OpenAIProviderStub(credentials)));

		assertEquals(1, credentials._invalidations);
		assertEquals(2, _requests.size());
		assertEquals("Bearer token-0", _requests.get(0).get(AUTHORIZATION));
		assertEquals("Bearer token-1", _requests.get(1).get(AUTHORIZATION));
	}

	/** Credentials rejected again are not tried a third time. */
	public void testStreamRetriesOnlyOnce() throws Exception {
		RotatingCredentials credentials = new RotatingCredentials();
		_status = headers -> HttpURLConnection.HTTP_UNAUTHORIZED;

		try {
			TestResources.closeAfterTest(new OpenAIProviderStub(credentials)).stream(request(), event -> {
				// Not observed.
			});
			fail("A rejected request must fail.");
		} catch (ProviderException ex) {
			assertEquals(ProviderException.Kind.AUTHENTICATION, ex.kind());
		}

		assertEquals(2, _requests.size());
		assertEquals(2, credentials._invalidations);
	}

	/** Credentials that cannot be obtained send no request and are not reported as rejected. */
	public void testUnobtainableCredentialsSendNothing() throws Exception {
		CredentialProvider unobtainable = request -> {
			throw new IllegalStateException("secret not set");
		};

		try {
			TestResources.closeAfterTest(new OpenAIProviderStub(unobtainable)).stream(request(), event -> {
				// Not observed.
			});
			fail("A request without credentials must fail.");
		} catch (ProviderException ex) {
			assertEquals(ProviderException.Kind.NO_CREDENTIALS, ex.kind());
		}

		assertEquals(List.of(), _requests);
	}

	/** Model discovery repeats a rejected request once with fresh credentials. */
	public void testDiscoveryRetriesWithFreshCredentials() {
		RotatingCredentials credentials = new RotatingCredentials();
		_status = headers -> ("Bearer token-1".equals(headers.get(AUTHORIZATION)))
			? HttpURLConnection.HTTP_OK
			: HttpURLConnection.HTTP_UNAUTHORIZED;

		List<String> models = ModelDiscoveryHelper.fetchModels(credentials, null, baseUrl());

		assertEquals(List.of("m1"), models);
		assertEquals(1, credentials._invalidations);
		assertEquals(2, _requests.size());
	}

	/**
	 * Whether a {@link ConfigurationError} with the given message is among the causes of the given
	 * exception thrown by the instantiation of a provider.
	 */
	private static boolean isRefused(Throwable ex, ResKey message) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConfigurationError error && message.equals(error.getErrorKey())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The client of a model discovery ends with the discovery.
	 */
	public void testModelDiscoveryLeavesNoClient() throws Exception {
		Set<Thread> before = LiveThreads.httpClientSelectors().live();
		_status = headers -> HttpURLConnection.HTTP_OK;

		ModelDiscoveryHelper.fetchModels(FixedCredentials.NONE, null, baseUrl());

		assertFalse("The request reached the server.", _requests.isEmpty());
		LiveThreads.httpClientSelectors().assertNoneStartedSince("The client ends with the discovery", before);
	}

	private static String authentication(String entries) {
		return "<" + AuthenticationConfig.AUTHENTICATION + ">" + entries + "</" + AuthenticationConfig.AUTHENTICATION + ">";
	}

	private static String apiKey(String secret) {
		return "<" + ApiKey.Config.TAG_NAME + ">" + secret + "</" + ApiKey.Config.TAG_NAME + ">";
	}

	private static String headerCredentials(String attributes, String secret) {
		return "<" + HeaderCredentials.Config.TAG_NAME + " " + attributes + ">"
			+ FixedSecretSource.element(HeaderCredentials.Config.SECRET, secret)
			+ "</" + HeaderCredentials.Config.TAG_NAME + ">";
	}

	/**
	 * A client TLS entry, available while the given system property is set, always if
	 * <code>null</code>.
	 */
	private static String clientTLS(String variable) {
		return "<" + TestAuthentications.TestingClientTLS.Config.TAG_NAME
			+ (variable == null ? "" : " " + TestAuthentications.TestingClientTLS.Config.VARIABLE + "='" + variable + "'")
			+ "/>";
	}

	private LLMProviderConfig provider(Class<? extends LLMProviderConfig> type, String attributes)
			throws ConfigurationException {
		return provider(type, attributes, "");
	}

	private LLMProviderConfig provider(Class<? extends LLMProviderConfig> type, String attributes, String content)
			throws ConfigurationException {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + type.getName() + "$Config'"
			+ " class='" + type.getName() + "' name='test' base-url='" + baseUrl() + "' models='m1' "
			+ attributes + ">" + content + "</provider>";
		LLMProviderConfig.Config config =
			(LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * Sends a request through the given provider and returns the headers the server received.
	 */
	private Map<String, String> streamOnce(LLMProviderConfig provider) {
		return streamOnce(TestResources.closeAfterTest(provider.createProvider()));
	}

	private Map<String, String> streamOnce(LLMProvider provider) {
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
		return new ProviderRequest("m1", null, List.of(), List.of(), 100);
	}

	/**
	 * Credentials sending a bearer token that is replaced by the next one on each invalidation.
	 */
	private static final class RotatingCredentials implements CredentialProvider {

		int _invalidations;

		@Override
		public void authenticate(com.top_logic.basic.credential.RequestAuthentication request) {
			request.setHeader(CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER + " token-" + _invalidations);
		}

		@Override
		public void invalidate() {
			_invalidations++;
		}

	}

	/**
	 * Provider against the local server with given credentials, mapping error responses to
	 * {@link ProviderException}s by their status.
	 */
	private final class OpenAIProviderStub extends AbstractStreamingProvider {

		OpenAIProviderStub(CredentialProvider credentials) {
			super(credentials, baseUrl(), defaultHttpClient());
		}

		@Override
		protected String endpointPath(ProviderRequest request) {
			return "/v1/chat/completions";
		}

		@Override
		protected String buildRequestJson(ProviderRequest request) {
			return "{}";
		}

		@Override
		protected void processStream(InputStream input, StreamHandler handler) {
			// Not reached.
		}

		@Override
		protected void handleErrorResponse(HttpResponse<InputStream> response) throws ProviderException {
			drainResponseBody(response);
			throw new ProviderException(ErrorClassifier.classifyByStatus(response.statusCode()),
				response.statusCode(), "HTTP " + response.statusCode());
		}

	}

}
