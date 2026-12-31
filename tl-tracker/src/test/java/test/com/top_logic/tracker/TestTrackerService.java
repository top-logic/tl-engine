/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.credential.SecretAssertions;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.credential.BasicCredentials;
import com.top_logic.basic.credential.NoCredentials;
import com.top_logic.basic.util.ResKey;
import com.top_logic.credential.tls.SecretClientTLS;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.TrackerConnectionKey;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProviderType;
import com.top_logic.tracker.TrackerService;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of {@link TrackerService}, its connections and their credentials.
 */
@SuppressWarnings("javadoc")
public class TestTrackerService extends TestCase {

	private static final String URL = "https://tracker.test/";

	private static final String PLACE = "app";

	private static final String CONNECTION = "connection-1";

	/** Name of the secret; the default secret store reads it from the system property. */
	private static final String SECRET_NAME = "test_tracker_token";

	private static final String TOKEN = "s3cr3t-token";

	private static final TrackerConnectionKey KEY =
		new TrackerConnectionKey(CONNECTION, InMemoryTrackerType.NAME, URL, SECRET_NAME);

	private TrackerService _service;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_service = TrackerService.getInstance();
		System.setProperty(SECRET_NAME, TOKEN);
	}

	@Override
	protected void tearDown() throws Exception {
		System.clearProperty(SECRET_NAME);
		_service.forget(CONNECTION);
		_service = null;
		super.tearDown();
	}

	public void testTypes() {
		assertEquals(List.of(InMemoryTrackerType.NAME, InMemoryTrackerType.NAME_WITH_USER),
			_service.getProviderTypeNames());
		assertEquals(InMemoryTrackerType.NAME, _service.getProviderType(InMemoryTrackerType.NAME).getName());
		assertNull(_service.getProviderType("other"));
		assertNull(_service.getProviderType(null));
	}

	public void testUnknownType() {
		ResKey expected = I18NConstants.ERROR_UNKNOWN_PROVIDER_TYPE__TYPE_KNOWN.fill("other",
			InMemoryTrackerType.NAME + ", " + InMemoryTrackerType.NAME_WITH_USER);
		TrackerConnectionKey key = new TrackerConnectionKey(CONNECTION, "other", URL, SECRET_NAME);
		assertError(expected, () -> _service.provider(key));
		assertError(expected, () -> _service.createProvider("other", URL, null, FixedSecretSource.config(TOKEN)));
		assertEquals(expected, _service.places(key).problem());
		assertEquals(List.of(), _service.places(key).places());
	}

	public void testProviderPerConnection() {
		InMemoryTrackerProvider provider = provider(KEY);
		assertSame(provider, provider(KEY));
		assertNotSame("Another secret.", provider,
			provider(new TrackerConnectionKey(CONNECTION, InMemoryTrackerType.NAME, URL, "other_secret")));
		_service.forget("connection-2");
		assertSame(provider, provider(KEY));
		_service.forget(CONNECTION);
		assertNotSame(provider, provider(KEY));
	}

	/** The client TLS of a connection reaches its provider and tells connections apart. */
	public void testClientTLS() {
		assertNull(provider(KEY).settings().tls());

		InMemoryTrackerProvider provider = provider(key("ca-1"));
		SecretClientTLS tls = (SecretClientTLS) provider.settings().tls();
		assertEquals("ca-1", ((FixedSecretSource.Config) tls.getConfig().getCa()).getValue());

		assertEquals(key("ca-1"), key("ca-1"));
		assertEquals(key("ca-1").hashCode(), key("ca-1").hashCode());
		assertSame("An equal configuration.", provider, provider(key("ca-1")));
		assertNotSame("Another CA.", provider, provider(key("ca-2")));
		assertNotSame("No client TLS.", provider, provider(KEY));
	}

	private static TrackerConnectionKey key(String ca) {
		SecretClientTLS.Config tls = TypedConfiguration.newConfigItem(SecretClientTLS.Config.class);
		tls.setCa(FixedSecretSource.config(ca));
		return new TrackerConnectionKey(CONNECTION, InMemoryTrackerType.NAME, URL, SECRET_NAME, tls);
	}

	public void testPlacesKept() {
		InMemoryTrackerProvider provider = provider(KEY);
		provider.addPlace(PLACE);
		assertEquals(List.of(PLACE), _service.places(KEY).places());
		assertNull(_service.places(KEY).problem());
		assertEquals("Asked once.", 1, provider.requests());

		_service.forget(CONNECTION);
		assertEquals("The connection is opened anew.", List.of(), _service.places(KEY).places());
		assertEquals(1, provider.requests());
	}

	public void testPlacesFailure() {
		InMemoryTrackerProvider provider = provider(KEY);
		ResKey problem = I18NConstants.ERROR_AUTHENTICATION_FAILED__TRACKER.fill(URL);
		provider.setFailure(new TopLogicException(problem));
		assertEquals(problem, _service.places(KEY).problem());
		assertEquals(problem, _service.places(KEY).problem());
		assertEquals("Asked once.", 1, provider.requests());
		assertEquals(problem, provider.checkPlace(PLACE));
	}

	public void testCheckPlace() {
		InMemoryTrackerProvider provider = provider(KEY);
		provider.addPlace(PLACE);
		assertNull(provider.checkPlace(PLACE));
		assertEquals(I18NConstants.ERROR_UNKNOWN_PLACE__PLACE_TRACKER_PLACES.fill("other", URL, PLACE),
			provider.checkPlace("other"));
	}

	/**
	 * A missing secret does not prevent opening the connection, its use reports it, and a secret
	 * provided later is used at once.
	 */
	public void testMissingSecret() {
		System.clearProperty(SECRET_NAME);
		ResKey problem = I18NConstants.ERROR_CREDENTIALS_UNAVAILABLE__TRACKER.fill(URL);

		InMemoryTrackerProvider provider = provider(KEY);
		TopLogicException ex = assertError(problem, provider::places);
		assertTrue("The cause names the secret.", SecretAssertions.report(ex.getCause()).contains(SECRET_NAME));
		assertEquals(problem, provider.checkPlace(PLACE));
		assertEquals(problem, _service.places(KEY).problem());

		System.setProperty(SECRET_NAME, TOKEN);
		assertEquals(List.of(), provider.places());
		assertEquals("Bearer " + TOKEN, provider.lastAuthorization());
	}

	public void testReplacedSecret() {
		InMemoryTrackerProvider provider = provider(KEY);
		provider.places();
		System.setProperty(SECRET_NAME, "other");
		provider.places();
		assertEquals("Bearer other", provider.lastAuthorization());
	}

	/**
	 * User name and password, given separately or together in the secret.
	 */
	public void testUser() {
		String expected = BasicCredentials.basicAuthorization("jane", TOKEN);
		InMemoryTrackerProvider separate = (InMemoryTrackerProvider) _service
			.createProvider(InMemoryTrackerType.NAME_WITH_USER, URL, " jane ", FixedSecretSource.config(TOKEN));
		separate.places();
		assertEquals(expected, separate.lastAuthorization());

		TrackerProviderType type = _service.getProviderType(InMemoryTrackerType.NAME_WITH_USER);
		System.setProperty(SECRET_NAME, type.credentialSecret(" jane ", TOKEN));
		InMemoryTrackerProvider together =
			provider(new TrackerConnectionKey(CONNECTION, InMemoryTrackerType.NAME_WITH_USER, URL, SECRET_NAME));
		together.places();
		assertEquals(expected, together.lastAuthorization());
	}

	public void testInvalidUser() {
		TrackerProviderType type = _service.getProviderType(InMemoryTrackerType.NAME_WITH_USER);
		assertError(I18NConstants.ERROR_MISSING_USER, () -> type.credentialSecret(" ", TOKEN));
		assertError(I18NConstants.ERROR_MISSING_USER, () -> type.credentialSecret(null, TOKEN));
		assertError(I18NConstants.ERROR_INVALID_USER, () -> type.credentialSecret("a:b", TOKEN));
		assertError(I18NConstants.ERROR_INVALID_USER, () -> type.credentials("a:b", FixedSecretSource.config(TOKEN)));
		assertEquals("The user name is ignored.", TOKEN,
			_service.getProviderType(InMemoryTrackerType.NAME).credentialSecret("a:b", TOKEN));
	}

	public void testDefaultUrl() {
		for (String none : new String[] { null, "" }) {
			assertEquals(InMemoryTrackerType.PUBLIC_URL, _service
				.createProvider(InMemoryTrackerType.NAME_WITH_USER, none, "jane", FixedSecretSource.config(TOKEN)).url());
			assertError(I18NConstants.ERROR_MISSING_URL,
				() -> _service.createProvider(InMemoryTrackerType.NAME, none, null, FixedSecretSource.config(TOKEN)));
		}
	}

	public void testUrl() {
		assertEquals("https://tracker.test/trac/", settings(" https://tracker.test/trac ").url());
		assertEquals("HTTP://tracker.test:3000/", settings("HTTP://tracker.test:3000/").url());
		assertEquals("http://[::1]:3000/", settings("http://[::1]:3000").url());
		assertEquals("https://tracker.test/@scope/", settings("https://tracker.test/@scope").url());
	}

	/**
	 * The refusal of an invalid URL does not repeat it, since it may contain a secret.
	 */
	public void testInvalidUrl() {
		for (String url : List.of("https://user:" + TOKEN + "@tracker.test/", "https://" + TOKEN + "@tracker.test/",
			"https://user%40example.com:" + TOKEN + "@tracker.test/")) {
			assertError(I18NConstants.ERROR_CREDENTIALS_IN_URL, () -> settings(url));
		}
		for (String url : List.of("", "no url " + TOKEN, "tracker.test", "/" + TOKEN, "ftp://tracker.test/" + TOKEN,
			"https:" + TOKEN + "@tracker.test/", "https://us er:" + TOKEN + "@tracker.test/",
			"https://" + TOKEN + "#x@tracker.test/", "https://tracker.test/?token=" + TOKEN,
			"https://tracker.test/#" + TOKEN)) {
			assertError(I18NConstants.ERROR_INVALID_URL, () -> settings(url));
		}
	}

	private static TrackerConnectionSettings settings(String url) {
		return new TrackerConnectionSettings(url,
			TypedConfigUtil.createInstance(TypedConfiguration.newConfigItem(NoCredentials.Config.class)));
	}

	private InMemoryTrackerProvider provider(TrackerConnectionKey key) {
		return (InMemoryTrackerProvider) _service.provider(key);
	}

	/**
	 * Asserts that the operation reports the given error, without revealing the token.
	 */
	private static TopLogicException assertError(ResKey expected, Runnable operation) {
		try {
			operation.run();
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey());
			SecretAssertions.assertNoSecret(ex, TOKEN);
			return ex;
		}
		fail("Expected: " + expected);
		return null;
	}

	/**
	 * The tests of this class, with the {@link TrackerService}.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestTrackerService.class), TrackerService.Module.INSTANCE));
	}

}
