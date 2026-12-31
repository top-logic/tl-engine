/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import static com.top_logic.service.signin.SignInTestSupport.KEY_SECRET;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecret;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecretLogged;
import static com.top_logic.service.signin.SignInTestSupport.newKey;
import static com.top_logic.service.signin.SignInTestSupport.stackTrace;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.credential.SecretReferences;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.secret.EncryptionKeySecret;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.util.model.ModelService;

/**
 * Test case for {@link ServiceSignInService}: the tokens of a sign-in come back as stored, only for the
 * person and the service they were stored for, never through the model, and never in a message.
 */
@SuppressWarnings("javadoc")
public class TestServiceSignInService extends BasicTestCase {

	private static final String GITEA = "gitea";

	private static final String WIKI = "wiki";

	private static final SignInTarget GITEA_TARGET = new SignInTarget(GITEA, "https://git.example.com/mcp", null);

	private static final SignInTarget WIKI_TARGET = new SignInTarget(WIKI, "https://wiki.example.com/mcp", null);

	private static final OAuthClientIdentity CLIENT =
		new OAuthClientIdentity("https://git.example.com/", "tl-app", null, null);

	private final List<Person> _persons = new ArrayList<>();

	private ServiceSignInService _service;

	private Person _anna;

	private Person _ben;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(KEY_SECRET, newKey());
		_service = ServiceSignInService.getInstance();
		_anna = newPerson("anna");
		_ben = newPerson("ben");
	}

	@Override
	protected void tearDown() throws Exception {
		for (Person person : _persons) {
			if (person.tValid()) {
				TestPerson.deletePersonAndUser(person);
			}
		}
		System.clearProperty(KEY_SECRET);
		super.tearDown();
	}

	public void testTokenRoundTrip() {
		SignInCredentials tokens = SignInCredentials.token(newToken());
		ServiceSignIn signIn = _service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, tokens);

		assertEquals(tokens, _service.credentials(_anna, GITEA_TARGET));
		assertTrue(isSignedIn(_anna, GITEA));
		assertEquals(signIn, _service.getSignIn(_anna, GITEA, null));
		assertEquals(_anna, signIn.getPerson());
		assertEquals(GITEA, signIn.getService());
		assertEquals(SignInMethod.TOKEN, signIn.getMethod());
		assertNotNull(signIn.getCreatedAt());
	}

	public void testOAuthRoundTrip() {
		SignInCredentials tokens = SignInCredentials.oauth(newToken(), newToken(), Instant.ofEpochMilli(1_800_000_000_000L), CLIENT);
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH, tokens);

		SignInCredentials read = _service.credentials(_anna, GITEA_TARGET);
		assertEquals(tokens.secret(), read.secret());
		assertEquals(tokens.refreshToken(), read.refreshToken());
		assertEquals(tokens.renewAt(), read.renewAt());
	}

	public void testOAuthWithoutRefreshAndRenewal() {
		SignInCredentials tokens = SignInCredentials.oauth(newToken(), null, null, CLIENT);
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH, tokens);

		SignInCredentials read = _service.credentials(_anna, GITEA_TARGET);
		assertEquals(tokens.secret(), read.secret());
		assertNull(read.refreshToken());
		assertNull(read.renewAt());
	}

	/**
	 * The sign-in is one of the connections of the person, with the attributes the list of
	 * connections shows.
	 */
	public void testConnection() {
		ServiceSignIn signIn = _service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH,
			SignInCredentials.oauth(newToken(), null, null, CLIENT));

		assertEquals(GITEA, signIn.getConnectionName());
		assertEquals(_anna, signIn.getConnectionOwner());
		assertEquals(signIn.getCreatedAt(), signIn.getConnectionCreated());
		assertEquals(I18NConstants.CONNECTION_KIND_OAUTH__KIND.fill(I18NConstants.UNKNOWN_SERVICE_KIND),
			signIn.getConnectionKind());
		assertNull(signIn.getConnectionPermissions());
	}

	/**
	 * Signing in again replaces the earlier sign-in at the same service: one sign-in, one row of
	 * tokens.
	 */
	public void testSignInAgainReplaces() {
		ServiceSignIn first = _service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		SignInCredentials tokens = SignInCredentials.oauth(newToken(), newToken(), null, CLIENT);
		ServiceSignIn second = _service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH, tokens);

		assertEquals(first, second);
		assertEquals(SignInMethod.OAUTH, second.getMethod());
		assertEquals(tokens, _service.credentials(_anna, GITEA_TARGET));
		assertEquals(List.of(second), _service.getSignIns(_anna));
		assertNotNull(secretRow(second));
	}

	/**
	 * Replacing the tokens, e.g. after an OAuth refresh, keeps method and time of the sign-in, and
	 * does not bring back a sign-in the person removed meanwhile.
	 */
	public void testReplaceTokens() {
		SignInCredentials first = SignInCredentials.oauth(newToken(), newToken(), null, CLIENT);
		ServiceSignIn signIn = _service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH, first);
		Date createdAt = signIn.getCreatedAt();

		SignInCredentials refreshed = SignInCredentials.oauth(newToken(), newToken(), Instant.now(), CLIENT);
		assertEquals(refreshed, _service.replaceTokens(_anna, GITEA_TARGET, first, refreshed));
		assertEquals(refreshed, _service.credentials(_anna, GITEA_TARGET));
		assertEquals(createdAt, signIn.getCreatedAt());
		assertEquals(SignInMethod.OAUTH, signIn.getMethod());

		assertTrue(_service.remove(_anna, GITEA, null));
		assertNull(_service.replaceTokens(_anna, GITEA_TARGET, refreshed, SignInCredentials.token(newToken())));
		assertFalse(isSignedIn(_anna, GITEA));
		assertNull(_service.credentials(_anna, GITEA_TARGET));
	}

	/**
	 * A renewal that started from tokens that changed meanwhile, by a new sign-in or another
	 * renewal, neither replaces nor removes the newer tokens: it gets them back.
	 */
	public void testNewerTokensStay() {
		SignInCredentials old = SignInCredentials.oauth(newToken(), newToken(), null, CLIENT);
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH, old);
		SignInCredentials newer = SignInCredentials.oauth(newToken(), newToken(), null, CLIENT);
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH, newer);

		assertEquals(newer, _service.replaceTokens(_anna, GITEA_TARGET, old, SignInCredentials.oauth(newToken(), newToken(), null, CLIENT)));
		assertEquals(newer, _service.credentials(_anna, GITEA_TARGET));
		assertEquals(newer, _service.remove(_anna, GITEA_TARGET, old));
		assertEquals(newer, _service.credentials(_anna, GITEA_TARGET));

		assertNull(_service.remove(_anna, GITEA_TARGET, newer));
		assertFalse(isSignedIn(_anna, GITEA));
		assertNull(_service.remove(_anna, GITEA_TARGET, newer));
	}

	public void testSignInsPerPersonAndService() {
		SignInCredentials annaGitea = SignInCredentials.token(newToken());
		SignInCredentials annaWiki = SignInCredentials.token(newToken());
		SignInCredentials benGitea = SignInCredentials.token(newToken());
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, annaGitea);
		_service.signIn(_anna, WIKI_TARGET, SignInMethod.TOKEN, annaWiki);
		_service.signIn(_ben, GITEA_TARGET, SignInMethod.TOKEN, benGitea);

		assertEquals(annaGitea, _service.credentials(_anna, GITEA_TARGET));
		assertEquals(annaWiki, _service.credentials(_anna, WIKI_TARGET));
		assertEquals(benGitea, _service.credentials(_ben, GITEA_TARGET));
		assertNull(_service.credentials(_ben, WIKI_TARGET));
		assertFalse(isSignedIn(_ben, WIKI));
		assertEquals(2, _service.getSignIns(_anna).size());
		assertEquals(1, _service.getSignIns(_ben).size());
	}

	/**
	 * A cipher text copied to the sign-in of another person at the same service does not decrypt.
	 */
	public void testCipherTextOfOtherPersonRejected() {
		ServiceSignIn anna = _service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		ServiceSignIn ben = _service.signIn(_ben, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));

		writeCipherText(ben, cipherText(anna));

		assertNotAuthentic(_ben, GITEA_TARGET);
	}

	/**
	 * A cipher text copied to the sign-in of the same person at another service does not decrypt.
	 */
	public void testCipherTextOfOtherServiceRejected() {
		ServiceSignIn gitea = _service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		ServiceSignIn wiki = _service.signIn(_anna, WIKI_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));

		writeCipherText(wiki, cipherText(gitea));

		assertNotAuthentic(_anna, WIKI_TARGET);
	}

	/**
	 * A cipher text of another use of the same key, here encrypted without associated data like
	 * the secrets in the database, does not decrypt, even if its plain text is valid tokens.
	 */
	public void testCipherTextOfOtherPurposeRejected() {
		ServiceSignIn signIn = _service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		byte[] otherUse = EncryptionKeySecret.encryption(KEY_SECRET).encrypt(SignInCredentials.token(newToken()).encode());

		writeCipherText(signIn, Base64.getEncoder().encodeToString(otherUse));

		assertNotAuthentic(_anna, GITEA_TARGET);
	}

	/**
	 * Tokens decrypt only for the address they were stored for: when an administrator changes the
	 * address of a service, its tokens never go to the new address.
	 */
	public void testTokensDecryptOnlyForTheirAddress() {
		SignInCredentials tokens = SignInCredentials.oauth(newToken(), newToken(), null, CLIENT);
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH, tokens);

		assertNotAuthentic(_anna, new SignInTarget(GITEA, "https://other.example.com/mcp", null));
		assertEquals(tokens, _service.credentials(_anna, GITEA_TARGET));
	}

	/**
	 * The client the tokens were issued to is stored with them, also the secret of a client the
	 * application registered at runtime.
	 */
	public void testClientIsStoredWithTheTokens() {
		OAuthClientIdentity registered =
			new OAuthClientIdentity("https://git.example.com/", "registered-1", newToken(), "client_secret_post");
		SignInCredentials tokens = SignInCredentials.oauth(newToken(), newToken(), null, registered);
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH, tokens);

		assertEquals(registered, _service.credentials(_anna, GITEA_TARGET).client());
	}

	/**
	 * A key that is missing or holds no key is no reason to doubt the stored tokens: the error says
	 * that the key is not available, and the tokens decrypt again once it is back.
	 */
	public void testUnavailableKeyIsNotARejection() {
		SignInCredentials tokens = SignInCredentials.token(newToken());
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, tokens);
		String key = System.getProperty(KEY_SECRET);

		for (String unavailable : new String[] { null, "not a key" }) {
			if (unavailable == null) {
				System.clearProperty(KEY_SECRET);
			} else {
				System.setProperty(KEY_SECRET, unavailable);
			}
			try {
				_service.credentials(_anna, GITEA_TARGET);
				fail("Tokens decrypted without a key.");
			} catch (ServiceSignInService.KeyUnavailableException ex) {
				// The key is not available.
			}
		}

		System.setProperty(KEY_SECRET, key);
		assertEquals(tokens, _service.credentials(_anna, GITEA_TARGET));
	}

	/**
	 * A sign-in that does not decrypt stays: the person can revoke it, and it works again once the
	 * former key or address is back. However often it is used meanwhile, the log names it once.
	 */
	public void testUnreadableSignInStays() throws Exception {
		SignInCredentials tokens = SignInCredentials.token(newToken());
		ServiceSignIn signIn = _service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, tokens);
		String key = System.getProperty(KEY_SECRET);

		System.setProperty(KEY_SECRET, newKey());
		assertEquals(1, warningsOf(() -> assertUnreadable(GITEA_TARGET, 50)));
		assertEquals("Listed, so that the person can revoke it.", List.of(signIn), _service.getSignIns(_anna));

		System.setProperty(KEY_SECRET, key);
		assertEquals(tokens, _service.requireCredentials(_anna, GITEA_TARGET));

		SignInTarget moved = new SignInTarget(GITEA, "https://other.example.com/mcp", null);
		assertEquals("It worked in between.", 1, warningsOf(() -> assertUnreadable(moved, 50)));
		assertEquals(List.of(signIn), _service.getSignIns(_anna));
		assertEquals(tokens, _service.requireCredentials(_anna, GITEA_TARGET));
	}

	/** The log names an unreadable sign-in again after it was replaced, and nothing is kept for a removed one. */
	public void testUnreadableSignInIsLoggedAgainAfterItWasReplaced() throws Exception {
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		_service.signIn(_ben, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		SignInTarget moved = new SignInTarget(GITEA, "https://other.example.com/mcp", null);
		assertEquals(1, warningsOf(() -> assertUnreadable(moved, 3)));

		_service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		assertEquals(1, warningsOf(() -> assertUnreadable(moved, 3)));
		assertEquals(1, _service.loggedUnreadable());

		_service.getSignIn(_anna, GITEA, null).revoke();
		assertEquals(0, _service.loggedUnreadable());
	}

	/** However often the missing key is needed, the log says once that it is missing. */
	public void testUnavailableKeyIsLoggedOnce() throws Exception {
		_service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		System.clearProperty(KEY_SECRET);
		assertEquals(1, warningsOf(() -> {
			for (int n = 0; n < 50; n++) {
				try {
					_service.isUsable(_anna, GITEA_TARGET);
					fail("There is no key.");
				} catch (ServiceSignInService.KeyUnavailableException ex) {
					// Expected.
				}
			}
		}));
	}

	private void assertUnreadable(SignInTarget target, int accesses) {
		for (int n = 0; n < accesses; n++) {
			try {
				_service.requireCredentials(_anna, target);
				fail("Decrypted.");
			} catch (SignInRequiredException ex) {
				assertFalse("The service rejected nothing.", ex.isRejected());
			}
		}
	}

	/** The number of warnings and errors the given accesses log. */
	private static int warningsOf(Runnable accesses) {
		CollectingLogListener log = new CollectingLogListener(EnumSet.of(Level.WARN, Level.ERROR), true);
		try {
			accesses.run();
		} finally {
			log.deactivate();
		}
		return log.getLogEntries().size();
	}

	/**
	 * The key is one of the secrets the overview of the administration lists.
	 */
	public void testKeyInSecretOverview() {
		List<SecretReference> references =
			SecretReferences.of(ServiceSignInService.Module.INSTANCE, _service.getConfig());

		assertEquals(1, references.size());
		SecretReference key = references.get(0);
		assertEquals(ServiceSignInService.Config.KEY_SECRET, key.getPath());
		assertEquals(KEY_SECRET, key.getSecretName());
		assertEquals(SecretPhase.STARTUP, key.getPhase());
		assertEquals(SecretReference.Status.AVAILABLE, key.getStatus());
	}

	public void testRevokeRemovesSignInAndTokens() {
		ServiceSignIn signIn = _service.signIn(_anna, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		KnowledgeItem row = secretRow(signIn);

		signIn.revoke();

		assertFalse(signIn.tValid());
		assertFalse(row.isAlive());
		assertFalse(isSignedIn(_anna, GITEA));
		assertNull(_service.credentials(_anna, GITEA_TARGET));
		assertFalse(_service.remove(_anna, GITEA, null));
	}

	public void testDeletingPersonRemovesSignInAndTokens() {
		Person carl = newPerson("carl");
		ServiceSignIn signIn = _service.signIn(carl, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(newToken()));
		KnowledgeItem row = secretRow(signIn);

		TestPerson.deletePersonAndUser(carl);

		assertFalse(signIn.tValid());
		assertFalse(row.isAlive());
	}

	/**
	 * Neither the tokens nor their cipher text are reachable through the model, and so not from
	 * TL-Script: no attribute of a sign-in holds them, and no model type is stored in the table of
	 * the cipher texts.
	 */
	public void testTokensNotInModel() {
		String accessToken = newToken();
		String refreshToken = newToken();
		ServiceSignIn signIn = _service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH,
			SignInCredentials.oauth(accessToken, refreshToken, null, CLIENT));
		String cipherText = cipherText(signIn);

		for (TLStructuredTypePart part : signIn.tType().getAllParts()) {
			String value = String.valueOf(signIn.tValue(part));
			assertNoSecret(part.getName(), value, accessToken, refreshToken, cipherText);
		}
		for (TLModule module : ModelService.getApplicationModel().getModules()) {
			for (TLClass type : module.getClasses()) {
				assertFalse("Model type stored with the tokens: " + type,
					ServiceSignInService.SECRET_TABLE.equals(TLAnnotations.getTable(type)));
			}
		}
	}

	/**
	 * Storing, reading, replacing, rejecting and removing tokens writes none of them to the log,
	 * into an error or into the text of an object.
	 */
	public void testNoTokenInMessages() {
		String accessToken = newToken();
		String refreshToken = newToken();
		String otherToken = newToken();
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		String errorText;
		ServiceSignIn signIn;
		SignInCredentials tokens;
		try {
			signIn = _service.signIn(_anna, GITEA_TARGET, SignInMethod.OAUTH,
				SignInCredentials.oauth(accessToken, refreshToken, Instant.now(), CLIENT));
			tokens = _service.credentials(_anna, GITEA_TARGET);
			_service.replaceTokens(_anna, GITEA_TARGET, tokens, SignInCredentials.oauth(accessToken, refreshToken, null, CLIENT));
			ServiceSignIn other =
				_service.signIn(_ben, GITEA_TARGET, SignInMethod.TOKEN, SignInCredentials.token(otherToken));
			writeCipherText(other, cipherText(signIn));
			errorText = assertNotAuthentic(_ben, GITEA_TARGET);
			_service.remove(_ben, GITEA, null);
			signIn.revoke();
		} finally {
			log.deactivate();
		}

		assertNoSecretLogged(log, accessToken, refreshToken, otherToken);
		assertNoSecret("error", errorText, accessToken, refreshToken, otherToken);
		assertNoSecret("tokens", tokens.toString(), accessToken, refreshToken, otherToken);
		assertNoSecret("sign-in", signIn.toString(), accessToken, refreshToken, otherToken);
	}

	/**
	 * A person has one sign-in per account at a service. A cipher text copied to the sign-in with
	 * another account does not decrypt, and removing one sign-in keeps the other.
	 */
	public void testSignInsPerAccount() {
		SignInTarget work = new SignInTarget(WIKI, "https://wiki.example.com/", "anna@work.example.com");
		SignInTarget club = new SignInTarget(WIKI, "https://wiki.example.com/", "anna@club.example.com");
		SignInCredentials workToken = SignInCredentials.token(newToken());
		SignInCredentials clubToken = SignInCredentials.token(newToken());
		ServiceSignIn workSignIn = _service.signIn(_anna, work, SignInMethod.TOKEN, workToken);
		ServiceSignIn clubSignIn = _service.signIn(_anna, club, SignInMethod.TOKEN, clubToken);

		assertEquals("anna@work.example.com", workSignIn.getAccount());
		assertEquals(workToken, _service.credentials(_anna, work));
		assertEquals(clubToken, _service.credentials(_anna, club));
		assertEquals(2, _service.getSignIns(_anna, WIKI).size());
		assertFalse("No sign-in without an account.", isSignedIn(_anna, WIKI));

		String clubCipherText = cipherText(clubSignIn);
		writeCipherText(clubSignIn, cipherText(workSignIn));
		assertNotAuthentic(_anna, club);
		writeCipherText(clubSignIn, clubCipherText);

		assertTrue(_service.remove(_anna, WIKI, work.account()));
		assertNull(_service.credentials(_anna, work));
		assertEquals(clubToken, _service.credentials(_anna, club));
	}

	/**
	 * Two services of the same name are refused, whichever module contributes them: the sign-ins of
	 * one would go to the other.
	 */
	public void testServiceNamesAreUnique() throws Exception {
		MemoryService first = new MemoryService(WIKI, false, MemoryService.tokenSignIn(null));
		MemoryService second = new MemoryService(WIKI, true, MemoryService.tokenSignIn(null));
		_service.register(first);
		try {
			try {
				_service.register(second);
				fail("Two services with one name.");
			} catch (ConfigurationError ex) {
				assertTrue(ex.getMessage(), ex.getMessage().contains(WIKI));
			}
			_service.unregister(second);
			assertSame("The refused service removes nothing.", first, _service.getService(WIKI));
		} finally {
			_service.unregister(first);
		}
		assertNull(_service.getService(WIKI));
	}

	/**
	 * Reads tokens that must not decrypt.
	 *
	 * @return The text of the error and its causes.
	 */
	private String assertNotAuthentic(Person person, SignInTarget target) {
		try {
			_service.credentials(person, target);
		} catch (ServiceSignInService.NotAuthenticException ex) {
			assertEquals(I18NConstants.ERROR_SIGN_IN_NOT_AUTHENTIC__SERVICE_PERSON.fill(target.service(), person.getName()),
				ex.getErrorKey());
			return stackTrace(ex);
		}
		throw new AssertionError("Tokens of " + person.getName() + " at " + target + " decrypted.");
	}

	private boolean isSignedIn(Person person, String service) {
		return _service.getSignIn(person, service, null) != null;
	}

	private Person newPerson(String name) {
		Person person = TestPerson.createPerson("service-sign-in-" + name + "-" + UUID.randomUUID());
		_persons.add(person);
		return person;
	}

	private static String cipherText(ServiceSignIn signIn) {
		return (String) secretRow(signIn).getAttributeValue(ServiceSignInService.CIPHER_TEXT_ATTR);
	}

	private static void writeCipherText(ServiceSignIn signIn, String cipherText) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			secretRow(signIn).setAttributeValue(ServiceSignInService.CIPHER_TEXT_ATTR, cipherText);
			tx.commit();
		}
	}

	private static KnowledgeItem secretRow(ServiceSignIn signIn) {
		return (KnowledgeItem) PersistencyLayer.getKnowledgeBase()
			.getObjectByAttribute(ServiceSignInService.SECRET_TABLE, ServiceSignInService.SIGN_IN_ATTR, signIn.tHandle());
	}

	private static String newToken() {
		return "token-" + UUID.randomUUID();
	}

	public static Test suite() {
		Test test = new TestSuite(TestServiceSignInService.class);
		test = ServiceTestSetup.createSetup(test, ModelService.Module.INSTANCE, ServiceSignInService.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
