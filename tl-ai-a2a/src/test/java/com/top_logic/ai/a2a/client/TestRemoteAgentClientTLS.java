/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.credential.tls.TLSTestMaterial;
import test.com.top_logic.credential.tls.TLSTestMaterial.Identity;
import test.com.top_logic.credential.tls.TestingSecretSource;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import com.top_logic.ai.a2a.A2AService.RemoteAgentConfig;
import com.top_logic.ai.a2a.client.RemoteAgents.RemoteAgent;
import com.top_logic.ai.a2a.protocol.Json;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.credential.tls.SecretClientTLS;

/**
 * Tests a remote agent with {@link ClientTLSConfig#getTls() client TLS} against an HTTPS server
 * requiring a client certificate: the agent card is read with the client certificate but without
 * the headers of the {@link RemoteAgentConfig#getCredentials() credentials}, a call carries both.
 */
public class TestRemoteAgentClientTLS extends TestCase {

	private static final String CA = "test_a2a_tls_ca";

	private static final String CERT = "test_a2a_tls_cert";

	private static final String KEY = "test_a2a_tls_key";

	private static final String TOKEN = "a2a-tls-token-4711";

	private static final String CARD_PATH = "/a2a/other/agent-card.json";

	private static final String ENDPOINT_PATH = "/a2a/other";

	private static TLSTestMaterial _authority;

	private static Identity _server;

	private static Identity _client;

	private HttpsServer _https;

	/** The path, client subject and <code>Authorization</code> header of each request served. */
	private final List<String> _requests = new CopyOnWriteArrayList<>();

	/**
	 * Parsing remote agent configurations resolves the nested configuration types of the secret
	 * sources, the client TLS and the credentials through the <code>TypeIndex</code>, which needs
	 * the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestRemoteAgentClientTLS.class)),
				SecretStoreService.Module.INSTANCE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_authority == null) {
			_authority = TLSTestMaterial.createCA("A2A Test CA");
			_server = _authority.issueServer("a2a-server");
			_client = _authority.issueClient("a2a-client");
		}
		TestingSecretSource.clear();

		_https = HttpsServer.create(new InetSocketAddress(TLSTestMaterial.LOOPBACK, 0), 0);
		_https.setHttpsConfigurator(new HttpsConfigurator(_authority.serverContext(_server, new AtomicInteger())) {
			@Override
			public void configure(HttpsParameters params) {
				SSLParameters parameters = getSSLContext().getDefaultSSLParameters();
				parameters.setNeedClientAuth(true);
				params.setSSLParameters(parameters);
			}
		});
		_https.createContext("/", this::handle);
		_https.start();
	}

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		_https.stop(0);
		TestingSecretSource.clear();
		super.tearDown();
	}

	/**
	 * The card is read with the client certificate and without credentials, the call presents the
	 * client certificate and sends the credentials.
	 */
	public void testCardAndCall() throws Exception {
		provideMaterial();
		RemoteAgent agent = agent();
		A2AClient client = new A2AClient();

		Map<String, Object> card = agent.card(client);
		assertEquals("Other", Json.str(card, "name"));

		client.call(base() + ENDPOINT_PATH, agent.httpClient(), agent.credentials(), "GetTask", Json.map("id", "t1"),
			Duration.ofSeconds(10));

		assertEquals(List.of(
			request(CARD_PATH, _client.subject(), null),
			request(ENDPOINT_PATH, _client.subject(), CredentialProvider.BEARER + " " + TOKEN)),
			_requests);
	}

	/** Without the TLS material, the card cannot be read, and no request reaches the server. */
	public void testCardWithoutMaterial() throws Exception {
		RemoteAgent agent = agent();
		try {
			agent.card(new A2AClient());
			fail("Reading the card without client certificate must fail.");
		} catch (SSLHandshakeException ex) {
			// Expected.
		}
		assertEquals(List.of(), _requests);
	}

	private static void provideMaterial() {
		TestingSecretSource.set(CA, _authority.caPem());
		TestingSecretSource.set(CERT, _client.certPem());
		TestingSecretSource.set(KEY, _client.keyPem());
	}

	private String base() {
		return "https://" + TLSTestMaterial.LOOPBACK + ":" + _https.getAddress().getPort();
	}

	private RemoteAgent agent() throws ConfigurationException {
		String xml = "<remote-agent xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + RemoteAgentConfig.class.getName() + "'"
			+ " name='other' card-url='" + base() + CARD_PATH + "'>"
			+ "<" + ClientTLSConfig.TLS + " class='" + SecretClientTLS.class.getName() + "'>"
			+ source(SecretClientTLS.Config.CA, CA) + source(SecretClientTLS.Config.CERT, CERT)
			+ source(SecretClientTLS.Config.KEY, KEY)
			+ "</" + ClientTLSConfig.TLS + ">"
			+ "<" + RemoteAgentConfig.CREDENTIALS + " class='" + HeaderCredentials.class.getName() + "'"
			+ " scheme='" + CredentialProvider.BEARER + "'>"
			+ FixedSecretSource.element(HeaderCredentials.Config.SECRET, TOKEN)
			+ "</" + RemoteAgentConfig.CREDENTIALS + ">"
			+ "</remote-agent>";
		RemoteAgentConfig config = (RemoteAgentConfig) TypedConfiguration.parse(CharacterContents.newContent(xml));
		RemoteAgents agents =
			TestResources.closeAfterTest(new RemoteAgents(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, List.of(config)));
		return agents.get("other");
	}

	private static String source(String property, String name) {
		return "<" + property + " class='" + TestingSecretSource.class.getName() + "' name='" + name + "'/>";
	}

	private static String request(String path, String subject, String authorization) {
		return path + " " + subject + " " + authorization;
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (InputStream in = exchange.getRequestBody()) {
			in.readAllBytes();
		}
		X509Certificate client =
			(X509Certificate) ((HttpsExchange) exchange).getSSLSession().getPeerCertificates()[0];
		String path = exchange.getRequestURI().getPath();
		_requests.add(request(path, client.getSubjectX500Principal().getName(),
			exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION)));
		String answer = path.equals(CARD_PATH) ? "{\"name\":\"Other\"}"
			: "{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"result\":{\"id\":\"t1\"}}";
		byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(200, bytes.length);
		try (OutputStream os = exchange.getResponseBody()) {
			os.write(bytes);
		}
	}

}
