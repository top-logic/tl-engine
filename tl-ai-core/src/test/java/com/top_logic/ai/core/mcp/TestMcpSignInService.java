/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import static com.top_logic.ai.core.mcp.McpTestSupport.KEY_SECRET;
import static com.top_logic.ai.core.mcp.McpTestSupport.newKey;
import static com.top_logic.element.model.storage.ComputedAttributeChecks.*;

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

import com.top_logic.basic.Logger.LogEntry;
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
 * Test case for {@link McpSignInService}: the tokens of a sign-in come back as stored, only for the
 * person and the server they were stored for, never through the model, and never in a message.
 */
@SuppressWarnings("javadoc")
public class TestMcpSignInService extends BasicTestCase {

	private static final String GITEA = "gitea";

	private static final String WIKI = "wiki";

	private static final McpSignInTarget GITEA_TARGET = new McpSignInTarget(GITEA, "https://git.example.com/mcp");

	private static final McpSignInTarget WIKI_TARGET = new McpSignInTarget(WIKI, "https://wiki.example.com/mcp");

	private static final OAuthClientIdentity CLIENT =
		new OAuthClientIdentity("https://git.example.com/", "tl-app", null, null);

	private final List<Person> _persons = new ArrayList<>();

	private McpSignInService _service;

	private Person _anna;

	private Person _ben;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(KEY_SECRET, newKey());
		_service = McpSignInService.getInstance();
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
		McpSignInTokens tokens = McpSignInTokens.token(newToken());
		McpSignInConnection signIn = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.TOKEN, tokens);

		assertEquals(tokens, _service.tokens(_anna, GITEA_TARGET));
		assertTrue(_service.isSignedIn(_anna, GITEA));
		assertEquals(signIn, _service.getSignIn(_anna, GITEA));
		assertEquals(_anna, signIn.getPerson());
		assertEquals(GITEA, signIn.getServer());
		assertEquals(McpSignInMethod.TOKEN, signIn.getMethod());
		assertNotNull(signIn.getCreatedAt());
	}

	public void testOAuthRoundTrip() {
		McpSignInTokens tokens = McpSignInTokens.oauth(newToken(), newToken(), Instant.ofEpochMilli(1_800_000_000_000L), CLIENT);
		_service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH, tokens);

		McpSignInTokens read = _service.tokens(_anna, GITEA_TARGET);
		assertEquals(tokens.accessToken(), read.accessToken());
		assertEquals(tokens.refreshToken(), read.refreshToken());
		assertEquals(tokens.renewAt(), read.renewAt());
	}

	public void testOAuthWithoutRefreshAndRenewal() {
		McpSignInTokens tokens = McpSignInTokens.oauth(newToken(), null, null, CLIENT);
		_service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH, tokens);

		McpSignInTokens read = _service.tokens(_anna, GITEA_TARGET);
		assertEquals(tokens.accessToken(), read.accessToken());
		assertNull(read.refreshToken());
		assertNull(read.renewAt());
	}

	/**
	 * The sign-in is one of the connections of the person, with the attributes the list of
	 * connections shows.
	 */
	public void testConnection() {
		McpSignInConnection signIn = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH,
			McpSignInTokens.oauth(newToken(), null, null, CLIENT));

		assertEquals(GITEA, signIn.getConnectionName());
		assertEquals(_anna, signIn.getConnectionOwner());
		assertEquals(signIn.getCreatedAt(), signIn.getConnectionCreated());
		assertEquals(I18NConstants.CONNECTION_KIND_OAUTH, signIn.getConnectionKind());
		assertNull(signIn.getConnectionPermissions());
		assertComputed(((McpSignInConnectionImpl) signIn).connectionName(), signIn,
			McpSignInConnection.CONNECTION_NAME_ATTR);
		assertComputed(((McpSignInConnectionImpl) signIn).connectionKind(), signIn,
			McpSignInConnection.CONNECTION_KIND_ATTR);
		assertEquals(2, checkEmptyForOtherImplementation(McpSignInConnection.MCP_MODULE));
	}

	/**
	 * Signing in again replaces the earlier sign-in at the same server: one sign-in, one row of
	 * tokens.
	 */
	public void testSignInAgainReplaces() {
		McpSignInConnection first = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.TOKEN, McpSignInTokens.token(newToken()));
		McpSignInTokens tokens = McpSignInTokens.oauth(newToken(), newToken(), null, CLIENT);
		McpSignInConnection second = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH, tokens);

		assertEquals(first, second);
		assertEquals(McpSignInMethod.OAUTH, second.getMethod());
		assertEquals(tokens, _service.tokens(_anna, GITEA_TARGET));
		assertEquals(List.of(second), _service.getSignIns(_anna));
		assertNotNull(secretRow(second));
	}

	/**
	 * Replacing the tokens, e.g. after an OAuth refresh, keeps method and time of the sign-in, and
	 * does not bring back a sign-in the person removed meanwhile.
	 */
	public void testReplaceTokens() {
		McpSignInTokens first = McpSignInTokens.oauth(newToken(), newToken(), null, CLIENT);
		McpSignInConnection signIn = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH, first);
		Date createdAt = signIn.getCreatedAt();

		McpSignInTokens refreshed = McpSignInTokens.oauth(newToken(), newToken(), Instant.now(), CLIENT);
		assertEquals(refreshed, _service.replaceTokens(_anna, GITEA_TARGET, first, refreshed));
		assertEquals(refreshed, _service.tokens(_anna, GITEA_TARGET));
		assertEquals(createdAt, signIn.getCreatedAt());
		assertEquals(McpSignInMethod.OAUTH, signIn.getMethod());

		assertTrue(_service.remove(_anna, GITEA));
		assertNull(_service.replaceTokens(_anna, GITEA_TARGET, refreshed, McpSignInTokens.token(newToken())));
		assertFalse(_service.isSignedIn(_anna, GITEA));
		assertNull(_service.tokens(_anna, GITEA_TARGET));
	}

	/**
	 * A renewal that started from tokens that changed meanwhile, by a new sign-in or another
	 * renewal, neither replaces nor removes the newer tokens: it gets them back.
	 */
	public void testNewerTokensStay() {
		McpSignInTokens old = McpSignInTokens.oauth(newToken(), newToken(), null, CLIENT);
		_service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH, old);
		McpSignInTokens newer = McpSignInTokens.oauth(newToken(), newToken(), null, CLIENT);
		_service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH, newer);

		assertEquals(newer, _service.replaceTokens(_anna, GITEA_TARGET, old, McpSignInTokens.oauth(newToken(), newToken(), null, CLIENT)));
		assertEquals(newer, _service.tokens(_anna, GITEA_TARGET));
		assertEquals(newer, _service.remove(_anna, GITEA_TARGET, old));
		assertEquals(newer, _service.tokens(_anna, GITEA_TARGET));

		assertNull(_service.remove(_anna, GITEA_TARGET, newer));
		assertFalse(_service.isSignedIn(_anna, GITEA));
		assertNull(_service.remove(_anna, GITEA_TARGET, newer));
	}

	public void testSignInsPerPersonAndServer() {
		McpSignInTokens annaGitea = McpSignInTokens.token(newToken());
		McpSignInTokens annaWiki = McpSignInTokens.token(newToken());
		McpSignInTokens benGitea = McpSignInTokens.token(newToken());
		_service.signIn(_anna, GITEA_TARGET, McpSignInMethod.TOKEN, annaGitea);
		_service.signIn(_anna, WIKI_TARGET, McpSignInMethod.TOKEN, annaWiki);
		_service.signIn(_ben, GITEA_TARGET, McpSignInMethod.TOKEN, benGitea);

		assertEquals(annaGitea, _service.tokens(_anna, GITEA_TARGET));
		assertEquals(annaWiki, _service.tokens(_anna, WIKI_TARGET));
		assertEquals(benGitea, _service.tokens(_ben, GITEA_TARGET));
		assertNull(_service.tokens(_ben, WIKI_TARGET));
		assertFalse(_service.isSignedIn(_ben, WIKI));
		assertEquals(2, _service.getSignIns(_anna).size());
		assertEquals(1, _service.getSignIns(_ben).size());
	}

	/**
	 * A cipher text copied to the sign-in of another person at the same server does not decrypt.
	 */
	public void testCipherTextOfOtherPersonRejected() {
		McpSignInConnection anna = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.TOKEN, McpSignInTokens.token(newToken()));
		McpSignInConnection ben = _service.signIn(_ben, GITEA_TARGET, McpSignInMethod.TOKEN, McpSignInTokens.token(newToken()));

		writeCipherText(ben, cipherText(anna));

		assertNotAuthentic(_ben, GITEA_TARGET);
	}

	/**
	 * A cipher text copied to the sign-in of the same person at another server does not decrypt.
	 */
	public void testCipherTextOfOtherServerRejected() {
		McpSignInConnection gitea = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.TOKEN, McpSignInTokens.token(newToken()));
		McpSignInConnection wiki = _service.signIn(_anna, WIKI_TARGET, McpSignInMethod.TOKEN, McpSignInTokens.token(newToken()));

		writeCipherText(wiki, cipherText(gitea));

		assertNotAuthentic(_anna, WIKI_TARGET);
	}

	/**
	 * A cipher text of another use of the same key, here encrypted without associated data like
	 * the secrets in the database, does not decrypt, even if its plain text is valid tokens.
	 */
	public void testCipherTextOfOtherPurposeRejected() {
		McpSignInConnection signIn = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.TOKEN, McpSignInTokens.token(newToken()));
		byte[] otherUse = EncryptionKeySecret.encryption(KEY_SECRET).encrypt(McpSignInTokens.token(newToken()).encode());

		writeCipherText(signIn, Base64.getEncoder().encodeToString(otherUse));

		assertNotAuthentic(_anna, GITEA_TARGET);
	}

	/**
	 * Tokens decrypt only for the address they were stored for: when an administrator changes the
	 * address of a server, its tokens never go to the new address.
	 */
	public void testTokensDecryptOnlyForTheirAddress() {
		McpSignInTokens tokens = McpSignInTokens.oauth(newToken(), newToken(), null, CLIENT);
		_service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH, tokens);

		assertNotAuthentic(_anna, new McpSignInTarget(GITEA, "https://other.example.com/mcp"));
		assertEquals(tokens, _service.tokens(_anna, GITEA_TARGET));
	}

	/**
	 * The client the tokens were issued to is stored with them, also the secret of a client the
	 * application registered at runtime.
	 */
	public void testClientIsStoredWithTheTokens() {
		OAuthClientIdentity registered =
			new OAuthClientIdentity("https://git.example.com/", "registered-1", newToken(), "client_secret_post");
		McpSignInTokens tokens = McpSignInTokens.oauth(newToken(), newToken(), null, registered);
		_service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH, tokens);

		assertEquals(registered, _service.tokens(_anna, GITEA_TARGET).client());
	}

	/**
	 * A key that is missing or holds no key is no reason to doubt the stored tokens: the error says
	 * that the key is not available, and the tokens decrypt again once it is back.
	 */
	public void testUnavailableKeyIsNotARejection() {
		McpSignInTokens tokens = McpSignInTokens.token(newToken());
		_service.signIn(_anna, GITEA_TARGET, McpSignInMethod.TOKEN, tokens);
		String key = System.getProperty(KEY_SECRET);

		for (String unavailable : new String[] { null, "not a key" }) {
			if (unavailable == null) {
				System.clearProperty(KEY_SECRET);
			} else {
				System.setProperty(KEY_SECRET, unavailable);
			}
			try {
				_service.tokens(_anna, GITEA_TARGET);
				fail("Tokens decrypted without a key.");
			} catch (McpSignInService.KeyUnavailableException ex) {
				// The key is not available.
			}
		}

		System.setProperty(KEY_SECRET, key);
		assertEquals(tokens, _service.tokens(_anna, GITEA_TARGET));
	}

	/**
	 * The key is one of the secrets the overview of the administration lists.
	 */
	public void testKeyInSecretOverview() {
		List<SecretReference> references =
			SecretReferences.of(McpSignInService.Module.INSTANCE, _service.getConfig());

		assertEquals(1, references.size());
		SecretReference key = references.get(0);
		assertEquals(McpSignInService.Config.KEY_SECRET, key.getPath());
		assertEquals(KEY_SECRET, key.getSecretName());
		assertEquals(SecretPhase.STARTUP, key.getPhase());
		assertEquals(SecretReference.Status.AVAILABLE, key.getStatus());
	}

	public void testRevokeRemovesSignInAndTokens() {
		McpSignInConnection signIn = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.TOKEN, McpSignInTokens.token(newToken()));
		KnowledgeItem row = secretRow(signIn);

		signIn.revoke();

		assertFalse(signIn.tValid());
		assertFalse(row.isAlive());
		assertFalse(_service.isSignedIn(_anna, GITEA));
		assertNull(_service.tokens(_anna, GITEA_TARGET));
		assertFalse(_service.remove(_anna, GITEA));
	}

	public void testDeletingPersonRemovesSignInAndTokens() {
		Person carl = newPerson("carl");
		McpSignInConnection signIn = _service.signIn(carl, GITEA_TARGET, McpSignInMethod.TOKEN, McpSignInTokens.token(newToken()));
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
		McpSignInConnection signIn = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH,
			McpSignInTokens.oauth(accessToken, refreshToken, null, CLIENT));
		String cipherText = cipherText(signIn);

		for (TLStructuredTypePart part : signIn.tType().getAllParts()) {
			String value = String.valueOf(signIn.tValue(part));
			assertNoSecret(part.getName(), value, accessToken, refreshToken, cipherText);
		}
		for (TLModule module : ModelService.getApplicationModel().getModules()) {
			for (TLClass type : module.getClasses()) {
				assertFalse("Model type stored with the tokens: " + type,
					McpSignInService.SECRET_TABLE.equals(TLAnnotations.getTable(type)));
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
		McpSignInConnection signIn;
		McpSignInTokens tokens;
		try {
			signIn = _service.signIn(_anna, GITEA_TARGET, McpSignInMethod.OAUTH,
				McpSignInTokens.oauth(accessToken, refreshToken, Instant.now(), CLIENT));
			tokens = _service.tokens(_anna, GITEA_TARGET);
			_service.replaceTokens(_anna, GITEA_TARGET, tokens, McpSignInTokens.oauth(accessToken, refreshToken, null, CLIENT));
			McpSignInConnection other =
				_service.signIn(_ben, GITEA_TARGET, McpSignInMethod.TOKEN, McpSignInTokens.token(otherToken));
			writeCipherText(other, cipherText(signIn));
			errorText = assertNotAuthentic(_ben, GITEA_TARGET);
			_service.remove(_ben, GITEA);
			signIn.revoke();
		} finally {
			log.deactivate();
		}

		for (LogEntry entry : log.getLogEntries()) {
			assertNoSecret("log", entry.getMessage(), accessToken, refreshToken, otherToken);
			if (entry.getException().hasValue()) {
				assertNoSecret("logged error", stackTrace(entry.getException().get()), accessToken, refreshToken,
					otherToken);
			}
		}
		assertNoSecret("error", errorText, accessToken, refreshToken, otherToken);
		assertNoSecret("tokens", tokens.toString(), accessToken, refreshToken, otherToken);
		assertNoSecret("sign-in", signIn.toString(), accessToken, refreshToken, otherToken);
	}

	/**
	 * Reads tokens that must not decrypt.
	 *
	 * @return The text of the error and its causes.
	 */
	private String assertNotAuthentic(Person person, McpSignInTarget target) {
		try {
			_service.tokens(person, target);
		} catch (McpSignInService.NotAuthenticException ex) {
			assertEquals(I18NConstants.ERROR_SIGN_IN_NOT_AUTHENTIC__SERVER_PERSON.fill(target.server(), person.getName()),
				ex.getErrorKey());
			return stackTrace(ex);
		}
		throw new AssertionError("Tokens of " + person.getName() + " at " + target + " decrypted.");
	}

	private static void assertNoSecret(String where, String text, String... secrets) {
		for (String secret : secrets) {
			assertFalse("Secret in " + where + ": " + text, text.contains(secret));
		}
	}

	private static String stackTrace(Throwable ex) {
		StringBuilder result = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			result.append(cause).append('\n');
		}
		return result.toString();
	}

	private Person newPerson(String name) {
		Person person = TestPerson.createPerson("mcp-sign-in-" + name + "-" + UUID.randomUUID());
		_persons.add(person);
		return person;
	}

	private static String cipherText(McpSignInConnection signIn) {
		return (String) secretRow(signIn).getAttributeValue(McpSignInService.CIPHER_TEXT_ATTR);
	}

	private static void writeCipherText(McpSignInConnection signIn, String cipherText) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			secretRow(signIn).setAttributeValue(McpSignInService.CIPHER_TEXT_ATTR, cipherText);
			tx.commit();
		}
	}

	private static KnowledgeItem secretRow(McpSignInConnection signIn) {
		return (KnowledgeItem) PersistencyLayer.getKnowledgeBase()
			.getObjectByAttribute(McpSignInService.SECRET_TABLE, McpSignInService.SIGN_IN_ATTR, signIn.tHandle());
	}

	private static String newToken() {
		return "token-" + UUID.randomUUID();
	}

	public static Test suite() {
		Test test = new TestSuite(TestMcpSignInService.class);
		test = ServiceTestSetup.createSetup(test, ModelService.Module.INSTANCE, McpSignInService.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
