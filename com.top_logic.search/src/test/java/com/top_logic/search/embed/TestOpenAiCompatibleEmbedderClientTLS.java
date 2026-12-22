/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.embed;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.util.List;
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
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.credential.tls.SecretClientTLS;

/**
 * Tests {@link OpenAiCompatibleEmbedder} against an HTTPS server requiring a client certificate,
 * with client TLS configured as its {@link ClientTLSConfig#getTls() TLS} next to its credentials.
 */
public class TestOpenAiCompatibleEmbedderClientTLS extends TestCase {

	private static final String CA = "test_embed_tls_ca";

	private static final String CERT = "test_embed_tls_cert";

	private static final String KEY = "test_embed_tls_key";

	private static final String TOKEN = "embed-token-4711";

	private static TLSTestMaterial _authority;

	private static Identity _server;

	private static Identity _client;

	private HttpsServer _https;

	private final List<String> _clientSubjects = new CopyOnWriteArrayList<>();

	private final List<String> _authorizations = new CopyOnWriteArrayList<>();

	/**
	 * Parsing embedder configurations resolves the nested configuration types of the secret sources
	 * and credentials through the <code>TypeIndex</code>, which needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestOpenAiCompatibleEmbedderClientTLS.class)),
				SecretStoreService.Module.INSTANCE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_authority == null) {
			_authority = TLSTestMaterial.createCA("Embedder Test CA");
			_server = _authority.issueServer("embedder-server");
			_client = _authority.issueClient("embedder-client");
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
		_https.stop(0);
		TestingSecretSource.clear();
		super.tearDown();
	}

	/** With the TLS material, the embedder presents the client certificate and sends the header. */
	public void testWithMaterial() throws Exception {
		TestingSecretSource.set(CA, _authority.caPem());
		TestingSecretSource.set(CERT, _client.certPem());
		TestingSecretSource.set(KEY, _client.keyPem());

		float[] vector = embedder().embedQuery("q");

		assertEquals(2, vector.length);
		assertEquals(List.of(_client.subject()), _clientSubjects);
		assertEquals(List.of(CredentialProvider.BEARER + " " + TOKEN), _authorizations);
	}

	/** Without the TLS material, the request fails at the handshake and reaches no handler. */
	public void testWithoutMaterial() throws Exception {
		Embedder embedder = embedder();
		try {
			embedder.embedQuery("q");
			fail("A request without client certificate must fail.");
		} catch (EmbeddingException ex) {
			// The embedder reports the failure of the handshake by its message, which names the
			// missing secrets.
			String message = ex.getMessage();
			assertTrue(message, message.contains(SSLHandshakeException.class.getSimpleName()));
			assertTrue(message, message.contains(CA));
			assertTrue(message, message.contains(CERT));
			assertTrue(message, message.contains(KEY));
		}
		assertEquals(List.of(), _clientSubjects);
		assertEquals(List.of(), _authorizations);
	}

	private Embedder embedder() throws Exception {
		String type = OpenAiCompatibleEmbedder.class.getName();
		String xml = "<embedder xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + type + "$Config'"
			+ " name='test' class='" + type + "' base-url='https://" + TLSTestMaterial.LOOPBACK + ":"
			+ _https.getAddress().getPort() + "'"
			+ " model='m' dimensions='2' retries='0' retry-delay-millis='1'>"
			+ "<" + ClientTLSConfig.TLS + " class='" + SecretClientTLS.class.getName() + "'>"
			+ source(SecretClientTLS.Config.CA, CA) + source(SecretClientTLS.Config.CERT, CERT)
			+ source(SecretClientTLS.Config.KEY, KEY)
			+ "</" + ClientTLSConfig.TLS + ">"
			+ "<credentials class='" + HeaderCredentials.class.getName() + "' scheme='"
			+ CredentialProvider.BEARER + "'>"
			+ FixedSecretSource.element(HeaderCredentials.Config.SECRET, TOKEN)
			+ "</credentials>"
			+ "</embedder>";
		Object config = TypedConfiguration.parse(CharacterContents.newContent(xml));
		@SuppressWarnings("unchecked")
		PolymorphicConfiguration<? extends Embedder> embedderConfig =
			(PolymorphicConfiguration<? extends Embedder>) config;
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(embedderConfig);
	}

	private static String source(String property, String name) {
		return "<" + property + " class='" + TestingSecretSource.class.getName() + "' name='" + name + "'/>";
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (InputStream in = exchange.getRequestBody()) {
			in.readAllBytes();
		}
		X509Certificate client =
			(X509Certificate) ((HttpsExchange) exchange).getSSLSession().getPeerCertificates()[0];
		_clientSubjects.add(client.getSubjectX500Principal().getName());
		_authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION)));
		byte[] bytes = "{\"object\":\"list\",\"data\":[{\"object\":\"embedding\",\"index\":0,\"embedding\":[1.0,2.0]}]}"
			.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(200, bytes.length);
		try (OutputStream os = exchange.getResponseBody()) {
			os.write(bytes);
		}
	}

}
