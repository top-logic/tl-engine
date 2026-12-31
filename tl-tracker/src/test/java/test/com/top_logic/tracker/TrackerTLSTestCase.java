/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLParameters;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;

import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.credential.tls.TLSTestMaterial;
import test.com.top_logic.credential.tls.TLSTestMaterial.Identity;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.credential.tls.SecretClientTLS;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.TrackerProvider;

/**
 * Base class for the test of the client TLS of a kind of issue tracker: the tests of this class run
 * against a local server with a certificate of an own CA that requires a client certificate.
 *
 * <p>
 * The server refuses the credentials of each request, so it needs no knowledge of the interface of the
 * tracker.
 * </p>
 */
@SuppressWarnings("javadoc")
public abstract class TrackerTLSTestCase extends TrackerTestCase {

	private static final String TOKEN = "tracker-tls-token-4711";

	private static TLSTestMaterial _authority;

	private static Identity _server;

	private static Identity _client;

	private final String _type;

	private final String _user;

	/** The subject of the client certificate of each request that has credentials. */
	private final List<String> _requests = new CopyOnWriteArrayList<>();

	private HttpsServer _https;

	/**
	 * Creates a {@link TrackerTLSTestCase}.
	 *
	 * @param name
	 *        The name of the test method.
	 * @param type
	 *        The name of the kind of tracker.
	 * @param user
	 *        The user name of the connection, <code>null</code> for none.
	 */
	protected TrackerTLSTestCase(String name, String type, String user) {
		setName(name);
		_type = type;
		_user = user;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_authority == null) {
			_authority = TLSTestMaterial.createCA("Tracker Test CA");
			_server = _authority.issueServer("tracker-server");
			_client = _authority.issueClient("tracker-client");
		}
		addSecret(_client.keyPem());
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

	private void handle(HttpExchange exchange) throws IOException {
		exchange.getRequestBody().readAllBytes();
		X509Certificate client =
			(X509Certificate) ((HttpsExchange) exchange).getSSLSession().getPeerCertificates()[0];
		if (exchange.getRequestHeaders().containsKey(CredentialProvider.AUTHORIZATION)) {
			_requests.add(client.getSubjectX500Principal().getName());
		}
		exchange.sendResponseHeaders(401, -1);
		exchange.close();
	}

	@Override
	protected void tearDown() throws Exception {
		_https.stop(0);
		super.tearDown();
	}

	/**
	 * The server is checked against the configured CA and gets the client certificate, also with the
	 * request repeated after the first refusal.
	 */
	public void testClientCertificate() {
		TrackerProvider provider = connect(tls(_authority, _client));
		assertRefused(I18NConstants.ERROR_AUTHENTICATION_FAILED__TRACKER.fill(url()), provider::places);
		assertTrue("The request is repeated: " + _requests, _requests.size() >= 2);
		assertEquals(Set.of(_client.subject()), Set.copyOf(_requests));
	}

	/** The default trust store does not know the CA. */
	public void testWithoutTLS() {
		assertUnreachable(null);
	}

	public void testOtherAuthority() {
		assertUnreachable(tls(TLSTestMaterial.createCA("Other CA"), _client));
	}

	public void testWithoutClientCertificate() {
		assertUnreachable(tls(_authority, null));
	}

	private void assertUnreachable(ClientTLS tls) {
		TrackerProvider provider = connect(tls);
		assertRefusedWith(I18NConstants.ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM.getKey(), provider::places);
		assertEquals("The credentials do not leave the application.", List.of(), _requests);
	}

	private TrackerProvider connect(ClientTLS tls) {
		return provider(_type, url(), _user, TOKEN, tls);
	}

	private String url() {
		return "https://" + TLSTestMaterial.LOOPBACK + ":" + _https.getAddress().getPort() + "/";
	}

	private static ClientTLS tls(TLSTestMaterial authority, Identity client) {
		SecretClientTLS.Config config = TypedConfiguration.newConfigItem(SecretClientTLS.Config.class);
		config.setCa(FixedSecretSource.config(authority.caPem()));
		if (client != null) {
			config.setCert(FixedSecretSource.config(client.certPem()));
			config.setKey(FixedSecretSource.config(client.keyPem()));
		}
		return TypedConfigUtil.createInstance(config);
	}

}
