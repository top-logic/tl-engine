/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.credential;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import javax.net.ssl.SSLContext;

import junit.framework.Test;

import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.AuthenticationConfig;
import com.top_logic.basic.credential.Authentications;
import com.top_logic.basic.credential.BasicCredentials;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CombinedCredentials;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.I18NConstants;
import com.top_logic.basic.credential.NoCredentials;

/**
 * Test case for the {@link AuthenticationConfig authentication list} of a consumer and its
 * instantiation by
 * {@link Authentications#create(InstantiationContext, String, java.util.List, String, String)}.
 */
@SuppressWarnings("javadoc")
public class TestAuthentications extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "config";

	private static final String OWNER = "test-service";

	private static final String TEST_VARIABLE = "test.authentications.secret";

	private static final String TLS_VARIABLE = "test.authentications.tls";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TestCredentialProvider.CountingSecretSource.INVALIDATIONS.set(0);
		System.clearProperty(TEST_VARIABLE);
		System.clearProperty(TLS_VARIABLE);
	}

	@Override
	protected void tearDown() throws Exception {
		System.clearProperty(TEST_VARIABLE);
		System.clearProperty(TLS_VARIABLE);
		super.tearDown();
	}

	public interface Config extends AuthenticationConfig {
		// Pure mixin.
	}

	public void testEmpty() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config><authentication/></config>");

		assertTrue(resolved.credentials() instanceof NoCredentials);
		assertNull(resolved.tls());
		assertTrue(resolved.isAvailable());
		assertEquals(Collections.emptyMap(), authenticate(resolved));
	}

	public void testWithoutList() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config/>");

		assertTrue(resolved.credentials() instanceof NoCredentials);
		assertNull(resolved.tls());
	}

	public void testApiKeyWithScheme() throws ConfigurationException {
		Config config = read("<config><authentication>" + apiKey(FixedSecretSource.element("secret", "s3cr3t"))
			+ "</authentication></config>");
		Authentications.Resolved resolved = Authentications.create(context, OWNER, config.getAuthentication(),
			CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER);

		assertTrue("A single entry is used as it is.", resolved.credentials() instanceof HeaderCredentials);
		assertEquals(Collections.singletonMap("Authorization", "Bearer s3cr3t"), authenticate(resolved));
	}

	public void testApiKeyBare() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config><authentication>"
			+ apiKey(FixedSecretSource.element("secret", "s3cr3t")) + "</authentication></config>");

		assertEquals(Collections.singletonMap("x-api-key", "s3cr3t"), authenticate(resolved));
	}

	public void testDefaultEntryIsApiKey() throws ConfigurationException {
		Config config = read("<config><authentication>"
			+ "<entry>" + FixedSecretSource.element("secret", "s3cr3t") + "</entry>"
			+ "</authentication></config>");

		assertTrue(config.getAuthentication().get(0) instanceof ApiKey.Config);
		Authentications.Resolved resolved =
			Authentications.create(context, OWNER, config.getAuthentication(), "x-api-key", null);
		assertEquals(Collections.singletonMap("x-api-key", "s3cr3t"), authenticate(resolved));
	}

	public void testDefaultEntryKeepsTaggedEntries() throws ConfigurationException {
		Config config = read("<config><authentication>"
			+ "<" + TestingClientTLS.Config.TAG_NAME + "/>"
			+ "<" + HeaderCredentials.Config.TAG_NAME + " header='X-Gateway'>"
			+ FixedSecretSource.element("secret", "gw")
			+ "</" + HeaderCredentials.Config.TAG_NAME + ">"
			+ apiKey(FixedSecretSource.element("secret", "key"))
			+ "</authentication></config>");

		assertTrue(config.getAuthentication().get(0) instanceof TestingClientTLS.Config);
		assertTrue(config.getAuthentication().get(1) instanceof HeaderCredentials.Config);
		assertTrue(config.getAuthentication().get(2) instanceof ApiKey.Config);
	}

	public void testApiKeyAndHeader() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config><authentication>"
			+ apiKey(FixedSecretSource.element("secret", "key"))
			+ "<" + HeaderCredentials.Config.TAG_NAME + " header='X-Gateway' scheme='Bearer'>"
			+ FixedSecretSource.element("secret", "gw")
			+ "</" + HeaderCredentials.Config.TAG_NAME + ">"
			+ "</authentication></config>");

		assertTrue(resolved.credentials() instanceof CombinedCredentials);
		Map<String, String> expected = new HashMap<>();
		expected.put("x-api-key", "key");
		expected.put("X-Gateway", "Bearer gw");
		assertEquals(expected, authenticate(resolved));
	}

	public void testTwoHeaders() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config><authentication>"
			+ "<" + HeaderCredentials.Config.TAG_NAME + " header='X-One'>"
			+ FixedSecretSource.element("secret", "1")
			+ "</" + HeaderCredentials.Config.TAG_NAME + ">"
			+ "<" + HeaderCredentials.Config.TAG_NAME + " header='X-Two'>"
			+ FixedSecretSource.element("secret", "2")
			+ "</" + HeaderCredentials.Config.TAG_NAME + ">"
			+ "</authentication></config>");

		Map<String, String> expected = new HashMap<>();
		expected.put("X-One", "1");
		expected.put("X-Two", "2");
		assertEquals(expected, authenticate(resolved));
	}

	public void testBasic() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config><authentication>"
			+ "<" + BasicCredentials.Config.TAG_NAME + " user='u'>"
			+ FixedSecretSource.element("password", "p")
			+ "</" + BasicCredentials.Config.TAG_NAME + ">"
			+ "</authentication></config>");

		String expected = "Basic " + Base64.getEncoder().encodeToString("u:p".getBytes(StandardCharsets.UTF_8));
		assertEquals(Collections.singletonMap("Authorization", expected), authenticate(resolved));
		assertNull(resolved.tls());
	}

	public void testClientTLSAndApiKey() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config><authentication>"
			+ "<" + TestingClientTLS.Config.TAG_NAME + "/>"
			+ apiKey(FixedSecretSource.element("secret", "key"))
			+ "</authentication></config>");

		assertTrue(resolved.tls() instanceof TestingClientTLS);
		assertTrue(resolved.credentials() instanceof HeaderCredentials);
		assertEquals(Collections.singletonMap("x-api-key", "key"), authenticate(resolved));
		assertTrue(resolved.isAvailable());
	}

	public void testClientTLSOnly() throws ConfigurationException {
		Authentications.Resolved resolved =
			create("<config><authentication><" + TestingClientTLS.Config.TAG_NAME + "/></authentication></config>");

		assertTrue(resolved.tls() instanceof TestingClientTLS);
		assertTrue(resolved.credentials() instanceof NoCredentials);
	}

	public void testTwoClientTLSRejected() throws ConfigurationException {
		try {
			create("<config><authentication>"
				+ "<" + TestingClientTLS.Config.TAG_NAME + "/>"
				+ "<" + TestingClientTLS.Config.TAG_NAME + "/>"
				+ "</authentication></config>");
			fail("A connection has one client certificate.");
		} catch (ConfigurationError ex) {
			assertEquals(I18NConstants.ERROR_SEVERAL_CLIENT_TLS__OWNER.fill(OWNER), ex.getErrorKey());
		}
	}

	public void testApiKeyNotAvailable() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config><authentication>"
			+ "<" + HeaderCredentials.Config.TAG_NAME + " header='X-Gateway'>"
			+ FixedSecretSource.element("secret", "gw")
			+ "</" + HeaderCredentials.Config.TAG_NAME + ">"
			+ apiKey(envSecret()) + "</authentication></config>");

		assertFalse("A missing API key makes the authentication unavailable.", resolved.isAvailable());
		assertNotNull("The missing secret is named.", resolved.credentials().reference());

		System.setProperty(TEST_VARIABLE, "provided-later");
		assertTrue(resolved.isAvailable());
		Map<String, String> expected = new HashMap<>();
		expected.put("X-Gateway", "gw");
		expected.put("x-api-key", "provided-later");
		assertEquals(expected, authenticate(resolved));
	}

	public void testApiKeyEntryAvailability() throws ConfigurationException {
		Config config = read("<config><authentication>" + apiKey(envSecret()) + "</authentication></config>");
		ApiKey apiKey = (ApiKey) getInstance(config.getAuthentication().get(0));

		assertFalse(apiKey.isAvailable());
		assertNotNull(apiKey.reference());
		System.setProperty(TEST_VARIABLE, "key");
		assertTrue(apiKey.isAvailable());
	}

	public void testClientTLSNotAvailable() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config><authentication>"
			+ "<" + TestingClientTLS.Config.TAG_NAME + " " + TestingClientTLS.Config.VARIABLE + "='" + TLS_VARIABLE
			+ "'/>"
			+ apiKey(FixedSecretSource.element("secret", "key"))
			+ "</authentication></config>");

		assertFalse(resolved.isAvailable());
		System.setProperty(TLS_VARIABLE, "present");
		assertTrue(resolved.isAvailable());
	}

	public void testCombinedInvalidatesAll() throws ConfigurationException {
		Authentications.Resolved resolved = create("<config><authentication>"
			+ apiKey("<secret class='" + TestCredentialProvider.CountingSecretSource.class.getName() + "'/>")
			+ "<" + HeaderCredentials.Config.TAG_NAME + " header='X-Gateway'>"
			+ "<secret class='" + TestCredentialProvider.CountingSecretSource.class.getName() + "'/>"
			+ "</" + HeaderCredentials.Config.TAG_NAME + ">"
			+ "</authentication></config>");

		resolved.credentials().invalidate();

		assertEquals(2, TestCredentialProvider.CountingSecretSource.INVALIDATIONS.get());
	}

	/**
	 * {@link ClientTLS} for tests, available while the system property named in its
	 * configuration is set.
	 */
	public static class TestingClientTLS extends AbstractConfiguredInstance<TestingClientTLS.Config>
			implements ClientTLS {

		@TagName(Config.TAG_NAME)
		public interface Config extends PolymorphicConfiguration<TestingClientTLS> {

			String TAG_NAME = "test-client-tls";

			String VARIABLE = "variable";

			/**
			 * Name of the system property that must be set for the material to be available, empty
			 * for always available.
			 */
			@Name(VARIABLE)
			String getVariable();

		}

		public TestingClientTLS(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public SSLContext getSSLContext() {
			throw new UnsupportedOperationException();
		}

		@Override
		public boolean isAvailable() {
			String variable = getConfig().getVariable();
			return variable == null || variable.isEmpty() || System.getProperty(variable) != null;
		}

	}

	private static String apiKey(String secret) {
		return "<" + ApiKey.Config.TAG_NAME + ">" + secret + "</" + ApiKey.Config.TAG_NAME + ">";
	}

	private static String envSecret() {
		return "<secret class='" + EnvironmentSecretSource.class.getName() + "' name='" + TEST_VARIABLE + "'/>";
	}

	private Authentications.Resolved create(String xml) throws ConfigurationException {
		Config config = read(xml);
		return Authentications.create(context, OWNER, config.getAuthentication(), "x-api-key", null);
	}

	private static Map<String, String> authenticate(Authentications.Resolved resolved) {
		Map<String, String> headers = new HashMap<>();
		resolved.credentials().authenticate(headers::put);
		return headers;
	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		return Collections.singletonMap(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(Config.class));
	}

	public static Test suite() {
		return suite(TestAuthentications.class);
	}

}
