/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.credential.tls.TLSTestMaterial;
import test.com.top_logic.credential.tls.TLSTestMaterial.Identity;
import test.com.top_logic.credential.tls.TestingSecretSource;

import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.message.BasicClassicHttpRequest;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.credential.tls.SecretClientTLS;

/**
 * Tests the {@link ClientTLSConfig#getTls() client TLS} of the {@link ServiceMethodRegistry}: the
 * client executing the requests of its methods connects to an HTTPS server requiring a client
 * certificate with the configured TLS, and fails without it.
 */
public class TestServiceMethodRegistryClientTLS extends TestCase {

	private static final String CA = "test_openapi_tls_ca";

	private static final String CERT = "test_openapi_tls_cert";

	private static final String KEY = "test_openapi_tls_key";

	private static final String API_PATH = "/api";

	private static final String ANSWER = "ok";

	private static TLSTestMaterial _authority;

	private static Identity _server;

	private static Identity _client;

	private HttpsServer _https;

	/** The subjects of the client certificates of the requests served. */
	private final List<String> _clientSubjects = new CopyOnWriteArrayList<>();

	/**
	 * Parsing the registry configuration resolves the nested configuration types of the secret
	 * sources and the client TLS through the <code>TypeIndex</code>, which needs the module system
	 * running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestServiceMethodRegistryClientTLS.class)),
				SecretStoreService.Module.INSTANCE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_authority == null) {
			_authority = TLSTestMaterial.createCA("OpenAPI Test CA");
			_server = _authority.issueServer("openapi-server");
			_client = _authority.issueClient("openapi-client");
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
		_https.createContext(API_PATH, this::handle);
		_https.start();
	}

	@Override
	protected void tearDown() throws Exception {
		_https.stop(0);
		TestingSecretSource.clear();
		super.tearDown();
	}

	/** With the configured client TLS, the request presents the client certificate. */
	public void testWithTLS() throws Exception {
		TestingSecretSource.set(CA, _authority.caPem());
		TestingSecretSource.set(CERT, _client.certPem());
		TestingSecretSource.set(KEY, _client.keyPem());
		ServiceMethodRegistry registry = registry(
			"<" + ClientTLSConfig.TLS + " class='" + SecretClientTLS.class.getName() + "'>"
				+ source(SecretClientTLS.Config.CA, CA) + source(SecretClientTLS.Config.CERT, CERT)
				+ source(SecretClientTLS.Config.KEY, KEY)
				+ "</" + ClientTLSConfig.TLS + ">");

		assertEquals(ANSWER, call(registry));
		assertEquals(List.of(_client.subject()), _clientSubjects);
	}

	/** Without client TLS, the server of a foreign CA is rejected and no request is served. */
	public void testWithoutTLS() throws Exception {
		ServiceMethodRegistry registry = registry("");
		try {
			call(registry);
			fail("A connection without client TLS must fail.");
		} catch (SSLException ex) {
			// Expected: the server certificate is not trusted by the JVM, and no client
			// certificate is presented.
		}
		assertEquals(List.of(), _clientSubjects);
	}

	/**
	 * Client TLS trusting the server but without client certificate is rejected by the server,
	 * which requires one.
	 */
	public void testWithoutClientCertificate() throws Exception {
		TestingSecretSource.set(CA, _authority.caPem());
		ServiceMethodRegistry registry = registry(
			"<" + ClientTLSConfig.TLS + " class='" + SecretClientTLS.class.getName() + "'>"
				+ source(SecretClientTLS.Config.CA, CA)
				+ "</" + ClientTLSConfig.TLS + ">");
		try {
			call(registry);
			fail("A connection without client certificate must fail.");
		} catch (IOException ex) {
			// Expected: the server requires a client certificate.
		}
		assertEquals(List.of(), _clientSubjects);
	}

	private String call(ServiceMethodRegistry registry) throws IOException {
		URI uri = URI.create("https://" + TLSTestMaterial.LOOPBACK + ":" + _https.getAddress().getPort() + API_PATH);
		try (CloseableHttpClient client = registry.createClientBuilder().build()) {
			return client.execute(new BasicClassicHttpRequest("GET", uri),
				response -> EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8));
		}
	}

	private static ServiceMethodRegistry registry(String content) throws ConfigurationException {
		String xml = "<instance class='" + ServiceMethodRegistry.class.getName() + "'>" + content + "</instance>";
		ServiceMethodRegistry.Config<?> config = (ServiceMethodRegistry.Config<?>) TypedConfiguration
			.parse("instance", ServiceMethodRegistry.Config.class, CharacterContents.newContent(xml));
		return new ServiceMethodRegistry(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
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
		byte[] bytes = ANSWER.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(200, bytes.length);
		try (OutputStream os = exchange.getResponseBody()) {
			os.write(bytes);
		}
	}

}
