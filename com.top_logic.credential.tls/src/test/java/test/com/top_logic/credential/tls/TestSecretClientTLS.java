/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.credential.tls;

import java.io.IOException;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSessionContext;

import junit.framework.Test;

import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;
import test.com.top_logic.credential.tls.TLSTestMaterial.Identity;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.credential.SecretReferences;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.util.ResKey;
import com.top_logic.credential.tls.ClientTLSCredentials;
import com.top_logic.credential.tls.ClientTLSException;
import com.top_logic.credential.tls.I18NConstants;
import com.top_logic.credential.tls.MissingMaterialException;
import com.top_logic.credential.tls.SecretClientTLS;

/**
 * Test case for {@link SecretClientTLS} and {@link ClientTLSCredentials}: TLS handshakes with a
 * client certificate against a local server requiring one.
 */
@SuppressWarnings("javadoc")
public class TestSecretClientTLS extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "config";

	private static final String CA = "test_tls_ca";

	private static final String CERT = "test_tls_cert";

	private static final String KEY = "test_tls_key";

	private static final String API_KEY = "test_tls_api_key";

	private static final String API_KEY_VALUE = "api-key-4711";

	private static final String PEM_MARKER = "-----BEGIN";

	private static TLSTestMaterial _authority;

	private static Identity _server;

	private static Identity _client1;

	private static Identity _client2;

	public interface Config extends ConfigurationItem {

		@Name("tls")
		@ImplementationClassDefault(SecretClientTLS.class)
		PolymorphicConfiguration<? extends SecretClientTLS> getTls();

		@Name("credentials")
		PolymorphicConfiguration<? extends CredentialProvider> getCredentials();

	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_authority == null) {
			_authority = TLSTestMaterial.createCA("Test CA");
			_server = _authority.issueServer("server");
			_client1 = _authority.issueClient("client-1");
			_client2 = _authority.issueClient("client-2");
		}
		TestingSecretSource.clear();
	}

	@Override
	protected void tearDown() throws Exception {
		TestingSecretSource.clear();
		super.tearDown();
	}

	public void testHandshake() throws Exception {
		provide(_authority.caPem(), _client1.certPem(), _client1.keyPem());
		SecretClientTLS tls = tls(CA, CERT, KEY);
		assertTrue(tls.isAvailable());

		assertEquals(_client1.subject(), connect(tls.getSSLContext()));
	}

	public void testKeyFormats() throws Exception {
		provide(_authority.caPem(), _client1.certPem(), _client1.pkcs8KeyPem());
		SecretClientTLS tls = tls(CA, CERT, KEY);
		assertEquals("PKCS#8 key", _client1.subject(), connect(tls.getSSLContext()));

		Identity ecClient = _authority.issueECClient("ec-client");
		provide(_authority.caPem(), ecClient.certPem(), ecClient.keyPem());
		assertEquals("SEC1 key", ecClient.subject(), connect(tls.getSSLContext()));
	}

	public void testChainInCert() throws Exception {
		provide(_authority.caPem(), _client1.certPem() + _authority.caPem(), _client1.keyPem());
		SecretClientTLS tls = tls(CA, CERT, KEY);
		assertEquals(_client1.subject(), connect(tls.getSSLContext()));
	}

	public void testMissingMaterial() throws Exception {
		SecretClientTLS tls = tls(CA, CERT, KEY);
		assertFalse(tls.isAvailable());

		// Created without reading a secret.
		SSLContext context = tls.getSSLContext();

		Exception failure = failingConnect(context);
		MissingMaterialException missing = MissingMaterialException.find(failure);
		assertNotNull("Missing material not reported: " + failure, missing);
		assertEquals(I18NConstants.ERROR_TLS_MATERIAL_MISSING__SECRETS.fill(
			I18NConstants.TLS_SECRET_LIST__FIRST_REST.fill(
				I18NConstants.TLS_SECRET_LIST__FIRST_REST.fill(
					label(I18NConstants.CA_CERTIFICATE, CA), label(I18NConstants.CLIENT_CERTIFICATE, CERT)),
				label(I18NConstants.PRIVATE_KEY, KEY))),
			missing.getErrorKey());
		String message = missing.getMessage();
		assertTrue(message, message.contains(CA));
		assertTrue(message, message.contains(CERT));
		assertTrue(message, message.contains(KEY));

		// Only the client certificate and key missing, the present CA is not quoted.
		TestingSecretSource.set(CA, _authority.caPem());
		failure = failingConnect(context);
		missing = MissingMaterialException.find(failure);
		assertNotNull("Missing material not reported: " + failure, missing);
		message = missing.getMessage();
		assertFalse(message, message.contains(CA));
		assertTrue(message, message.contains(CERT));
		assertTrue(message, message.contains(KEY));
		assertNoPem(failure);

		// The same context works as soon as the secrets are provided.
		TestingSecretSource.set(CERT, _client1.certPem());
		TestingSecretSource.set(KEY, _client1.keyPem());
		assertTrue(tls.isAvailable());
		assertEquals(_client1.subject(), connect(context));
	}

	public void testRotation() throws Exception {
		provide(_authority.caPem(), _client1.certPem(), _client1.keyPem());
		SSLContext context = tls(CA, CERT, KEY).getSSLContext();
		assertEquals(_client1.subject(), connect(context));

		TestingSecretSource.set(CERT, _client2.certPem());
		TestingSecretSource.set(KEY, _client2.keyPem());
		assertEquals(_client2.subject(), connect(context));
	}

	public void testResumption() throws Exception {
		provide(_authority.caPem(), _client1.certPem(), _client1.keyPem());
		SSLContext context = tls(CA, CERT, KEY).getSSLContext();
		try (TLSTestServer server = new TLSTestServer(_authority, _server)) {
			assertEquals(_client1.subject(), server.connect(context));
			assertEquals(1, server.getFullHandshakes());

			// Unchanged secrets, the session is resumed.
			assertEquals(_client1.subject(), server.connect(context));
			assertEquals("Session not resumed.", 1, server.getFullHandshakes());
		}
	}

	public void testRotationSameServer() throws Exception {
		provide(_authority.caPem(), _client1.certPem(), _client1.keyPem());
		SSLContext context = tls(CA, CERT, KEY).getSSLContext();
		try (TLSTestServer server = new TLSTestServer(_authority, _server)) {
			assertEquals(_client1.subject(), server.connect(context));
			assertEquals(_client1.subject(), server.connect(context));
			assertEquals("Second connection resumes the session.", 1, server.getFullHandshakes());

			TestingSecretSource.set(CERT, _client2.certPem());
			TestingSecretSource.set(KEY, _client2.keyPem());
			assertEquals(_client2.subject(), server.connect(context));
			assertEquals("Renewed material needs a full handshake.", 2, server.getFullHandshakes());

			assertEquals(_client2.subject(), server.connect(context));
			assertEquals("The session of the renewed material is resumed.", 2, server.getFullHandshakes());
		}
	}

	public void testEngineChecksMaterial() throws Exception {
		provide(_authority.caPem(), _client1.certPem(), _client1.keyPem());
		SSLContext context = tls(CA, CERT, KEY).getSSLContext();
		try (TLSTestServer server = new TLSTestServer(_authority, _server)) {
			assertEquals(_client1.subject(), server.connect(context));
		}
		List<SSLSession> sessions = clientSessions(context);
		assertFalse("No session kept.", sessions.isEmpty());

		// An unchanged secret keeps the sessions for the engine an HTTP client creates.
		context.createSSLEngine(TLSTestMaterial.LOOPBACK, 443);
		for (SSLSession session : sessions) {
			assertTrue(session.isValid());
		}

		TestingSecretSource.set(CERT, _client2.certPem());
		TestingSecretSource.set(KEY, _client2.keyPem());
		context.createSSLEngine(TLSTestMaterial.LOOPBACK, 443);
		for (SSLSession session : sessions) {
			assertFalse("Session of the previous material still valid.", session.isValid());
		}
	}

	public void testMissingMaterialCreatesEngine() throws Exception {
		SSLContext context = tls(CA, CERT, KEY).getSSLContext();
		assertNotNull(context.createSSLEngine(TLSTestMaterial.LOOPBACK, 443));
		assertNotNull(context.getSocketFactory().createSocket());
	}

	private static List<SSLSession> clientSessions(SSLContext context) {
		List<SSLSession> result = new ArrayList<>();
		SSLSessionContext sessions = context.getClientSessionContext();
		for (Enumeration<byte[]> ids = sessions.getIds(); ids.hasMoreElements();) {
			SSLSession session = sessions.getSession(ids.nextElement());
			if (session != null) {
				result.add(session);
			}
		}
		return result;
	}

	public void testKeyInCert() throws Exception {
		provide(_authority.caPem(), _client1.keyPem(), _client1.keyPem());
		SSLContext context = tls(CA, CERT, KEY).getSSLContext();

		Exception failure = failingConnect(context);
		assertNull(MissingMaterialException.find(failure));
		ClientTLSException problem = findTLSProblem(failure);
		assertEquals(I18NConstants.ERROR_NO_CERTIFICATE__SECRET.fill(label(I18NConstants.CLIENT_CERTIFICATE, CERT)),
			problem.getErrorKey());
		assertTrue(problem.getMessage(), problem.getMessage().contains(CERT));
		assertNoPem(failure);
	}

	public void testGarbageKey() throws Exception {
		provide(_authority.caPem(), _client1.certPem(), _client1.certPem());
		SSLContext context = tls(CA, CERT, KEY).getSSLContext();

		Exception failure = failingConnect(context);
		ClientTLSException problem = findTLSProblem(failure);
		assertEquals(I18NConstants.ERROR_NO_PRIVATE_KEY__SECRET.fill(label(I18NConstants.PRIVATE_KEY, KEY)),
			problem.getErrorKey());
		assertNoPem(failure);
	}

	public void testForeignServerCA() throws Exception {
		TLSTestMaterial foreign = TLSTestMaterial.createCA("Foreign CA");
		Identity foreignServer = foreign.issueServer("foreign-server");
		provide(_authority.caPem(), _client1.certPem(), _client1.keyPem());
		SSLContext context = tls(CA, CERT, KEY).getSSLContext();

		// The server accepts clients of the CA, but presents a certificate of a foreign CA.
		try (TLSTestServer server = new TLSTestServer(_authority, foreignServer)) {
			try {
				server.connect(context);
				fail("A server certificate of a foreign CA must be rejected.");
			} catch (SSLHandshakeException ex) {
				assertNull(MissingMaterialException.find(ex));
			}
		}
	}

	public void testServerAuthenticationOnly() throws Exception {
		TestingSecretSource.set(CA, _authority.caPem());
		SecretClientTLS tls = tls(CA, null, null);
		assertTrue(tls.isAvailable());

		// The server requires a client certificate, the client has none.
		try (TLSTestServer server = new TLSTestServer(_authority, _server)) {
			try {
				server.connect(tls.getSSLContext());
				fail("A client without certificate must be rejected by the server.");
			} catch (IOException ex) {
				assertNull(MissingMaterialException.find(ex));
			}
		}
	}

	public void testCertWithoutKey() throws Exception {
		Config config = read("<config><tls>" + source("cert", CERT) + "</tls></config>");
		try {
			getInstance(config.getTls());
			fail("A client certificate without key must be rejected.");
		} catch (RuntimeException ex) {
			assertTrue(ex.toString(), containsKey(ex, I18NConstants.ERROR_CLIENT_CERTIFICATE_INCOMPLETE));
		}
	}

	public void testNoMaterial() throws Exception {
		Config config = read("<config><tls/></config>");
		try {
			getInstance(config.getTls());
			fail("A TLS configuration without material must be rejected.");
		} catch (RuntimeException ex) {
			assertTrue(ex.toString(), containsKey(ex, I18NConstants.ERROR_NO_TLS_MATERIAL));
		}
	}

	public void testCredentials() throws Exception {
		Config config = read("<config><credentials class='" + ClientTLSCredentials.class.getName() + "'>"
			+ "<tls>" + source("ca", CA) + source("cert", CERT) + source("key", KEY) + "</tls>"
			+ "<credentials class='" + HeaderCredentials.class.getName() + "' scheme='Bearer'>"
			+ source("secret", API_KEY)
			+ "</credentials>"
			+ "</credentials></config>");
		CredentialProvider credentials = getInstance(config.getCredentials());

		assertFalse(credentials.isAvailable());
		TestingSecretSource.set(API_KEY, API_KEY_VALUE);
		assertFalse("TLS material missing.", credentials.isAvailable());
		provide(_authority.caPem(), _client1.certPem(), _client1.keyPem());
		assertTrue(credentials.isAvailable());
		TestingSecretSource.set(API_KEY, null);
		assertFalse("API key missing.", credentials.isAvailable());
		TestingSecretSource.set(API_KEY, API_KEY_VALUE);

		assertEquals(ResKey.text(API_KEY), credentials.reference());

		Map<String, String> headers = new HashMap<>();
		credentials.authenticate(headers::put);
		assertEquals(Collections.singletonMap(CredentialProvider.AUTHORIZATION, "Bearer " + API_KEY_VALUE),
			headers);

		HttpClient.Builder builder = HttpClient.newBuilder();
		credentials.configure(builder);
		HttpClient client = builder.build();
		assertNotSame(SSLContext.getDefault(), client.sslContext());
		assertEquals(_client1.subject(), connect(client.sslContext()));
	}

	public void testCredentialsDelegation() throws Exception {
		Config config = read("<config><credentials class='" + ClientTLSCredentials.class.getName() + "'>"
			+ "<tls>" + source("ca", CA) + "</tls>"
			+ "<credentials class='" + CountingCredentials.class.getName() + "'/>"
			+ "</credentials></config>");
		CredentialProvider credentials = getInstance(config.getCredentials());

		credentials.invalidate();
		credentials.invalidate();
		assertEquals(2, CountingCredentials.invalidations());

		HttpClient.Builder builder = HttpClient.newBuilder();
		credentials.configure(builder);
		assertEquals("Nested provider configures the client.", 1, CountingCredentials.configurations());
	}

	public void testWithoutNestedCredentials() throws Exception {
		provide(_authority.caPem(), _client1.certPem(), _client1.keyPem());
		Config config = read("<config><credentials class='" + ClientTLSCredentials.class.getName() + "'>"
			+ "<tls>" + source("ca", CA) + source("cert", CERT) + source("key", KEY) + "</tls>"
			+ "</credentials></config>");
		CredentialProvider credentials = getInstance(config.getCredentials());

		assertTrue(credentials.isAvailable());
		Map<String, String> headers = new HashMap<>();
		credentials.authenticate(headers::put);
		assertEquals(Collections.emptyMap(), headers);
	}

	public void testSecretReferences() throws Exception {
		Config config = read("<config><credentials class='" + ClientTLSCredentials.class.getName() + "'>"
			+ "<tls><ca name='" + CA + "'/><cert name='" + CERT + "'/><key name='" + KEY + "'/></tls>"
			+ "</credentials></config>");

		List<SecretReference> references = SecretReferences.of(null, config);
		Map<String, SecretReference> byPath = new HashMap<>();
		for (SecretReference reference : references) {
			byPath.put(reference.getPath(), reference);
		}
		String sep = SecretReferences.PATH_SEPARATOR;
		assertEquals(byPath.keySet().toString(), 3, references.size());
		assertReference(byPath.get("credentials" + sep + "tls" + sep + "ca"), CA);
		assertReference(byPath.get("credentials" + sep + "tls" + sep + "cert"), CERT);
		assertReference(byPath.get("credentials" + sep + "tls" + sep + "key"), KEY);
	}

	private static void assertReference(SecretReference reference, String name) {
		assertNotNull(name, reference);
		assertEquals(NamedSecretSource.class, reference.getKind());
		assertEquals(name, reference.getSecretName());
	}

	private static ResKey label(ResKey part, String name) {
		return I18NConstants.TLS_SECRET__PART_REFERENCE.fill(part, ResKey.text(name));
	}

	private static void provide(String ca, String cert, String key) {
		TestingSecretSource.set(CA, ca);
		TestingSecretSource.set(CERT, cert);
		TestingSecretSource.set(KEY, key);
	}

	private SecretClientTLS tls(String ca, String cert, String key) throws ConfigurationException {
		StringBuilder xml = new StringBuilder("<config><tls>");
		if (ca != null) {
			xml.append(source("ca", ca));
		}
		if (cert != null) {
			xml.append(source("cert", cert));
		}
		if (key != null) {
			xml.append(source("key", key));
		}
		xml.append("</tls></config>");
		Config config = read(xml.toString());
		return getInstance(config.getTls());
	}

	private static String source(String property, String name) {
		return "<" + property + " class='" + TestingSecretSource.class.getName() + "' name='" + name + "'/>";
	}

	private static String connect(SSLContext context)
			throws IOException, ExecutionException, InterruptedException, TimeoutException {
		try (TLSTestServer server = new TLSTestServer(_authority, _server)) {
			return server.connect(context);
		}
	}

	private static Exception failingConnect(SSLContext context) throws Exception {
		try (TLSTestServer server = new TLSTestServer(_authority, _server)) {
			server.connect(context);
			fail("Handshake must fail.");
			return null;
		} catch (SSLHandshakeException ex) {
			return ex;
		}
	}

	private static ClientTLSException findTLSProblem(Throwable failure) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof ClientTLSException problem) {
				return problem;
			}
		}
		throw new AssertionError("No TLS problem reported: " + failure, failure);
	}

	private static boolean containsKey(Throwable failure, ResKey key) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof I18NFailure i18n && key.equals(i18n.getErrorKey())) {
				return true;
			}
		}
		return false;
	}

	private static void assertNoPem(Throwable failure) {
		String[] values = { _authority.caPem(), _client1.certPem(), _client1.keyPem() };
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			String message = String.valueOf(cause.getMessage());
			assertFalse(message, message.contains(PEM_MARKER));
			for (String value : values) {
				for (String line : value.split("\n")) {
					if (line.length() > 20) {
						assertFalse("PEM content in: " + message, message.contains(line.trim()));
					}
				}
			}
		}
	}

	/**
	 * {@link CredentialProvider} counting the calls a delegating provider passes on.
	 */
	public static class CountingCredentials
			extends AbstractConfiguredInstance<CountingCredentials.Config<?>>
			implements CredentialProvider {

		public interface Config<I extends CountingCredentials> extends PolymorphicConfiguration<I> {
			// No options.
		}

		private static int _invalidations;

		private static int _configurations;

		public CountingCredentials(InstantiationContext context, Config<?> config) {
			super(context, config);
			_invalidations = 0;
			_configurations = 0;
		}

		static int invalidations() {
			return _invalidations;
		}

		static int configurations() {
			return _configurations;
		}

		@Override
		public void configure(HttpClient.Builder builder) {
			_configurations++;
		}

		@Override
		public void authenticate(RequestAuthentication request) {
			// Nothing to add.
		}

		@Override
		public void invalidate() {
			_invalidations++;
		}

	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		return Collections.singletonMap(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(Config.class));
	}

	public static Test suite() {
		return suite(TestSecretClientTLS.class, SecretStoreService.Module.INSTANCE);
	}

}
