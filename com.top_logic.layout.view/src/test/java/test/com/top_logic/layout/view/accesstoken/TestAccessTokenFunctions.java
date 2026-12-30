/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.accesstoken;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpSession;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.ConcealedValue;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionConfig;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.base.services.simpleajax.PingServlet;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.view.accesstoken.AccessTokenFunctions;
import com.top_logic.layout.view.accesstoken.NewAccessTokenPage;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.connection.ConnectionFunctions;
import com.top_logic.layout.view.connection.ConnectionsPage;
import com.top_logic.layout.view.accesstoken.I18NConstants;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link AccessTokenFunctions}: creating a token with and without a permission that binds
 * to the session, and who may revoke a token.
 *
 * <p>
 * The permissions {@link #PLAIN} and {@link #SESSION} are contributed by the test configuration;
 * {@link #SESSION} binds to the session through {@link RecordingSessionBinding}.
 * </p>
 */
public class TestAccessTokenFunctions extends BasicTestCase {

	private static final String PLAIN = "test-plain";

	private static final String SESSION = "test-session";

	private static final String CATEGORIZED = "test-categorized";

	private final List<AccessToken> _tokens = new ArrayList<>();

	private Person _actor;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_actor = TLContextManager.getSubSession().getPerson();
	}

	@Override
	protected void tearDown() throws Exception {
		actAs(PersonManager.getManager().getRoot());
		for (AccessToken token : _tokens) {
			if (token.tValid()) {
				AccessTokens.revoke(token);
			}
		}
		_tokens.clear();
		RecordingSessionBinding.SESSIONS.clear();
		actAs(_actor);
		super.tearDown();
	}

	/**
	 * A token without a permission that binds to the session is created anywhere, binds no
	 * session, and has no invitation.
	 */
	public void testCreateWithoutSession() {
		Person owner = TestPerson.createPerson("tokenOwnerPlain");
		actAs(owner);

		String plain = AccessTokenFunctions.create("plain", null, List.of(PLAIN));

		AccessToken token = track(AccessTokens.find(plain));
		assertEquals(owner, token.getOwner());
		assertEquals(List.of(PLAIN), AccessTokens.permissions(token));
		assertNull(token.getSessionKey());
		assertTrue(RecordingSessionBinding.SESSIONS.isEmpty());
		assertNull(AccessTokenFunctions.invitation(plain));
	}

	/**
	 * A permission may be passed as offered by {@link AccessTokenFunctions#permissions(ResKey)}.
	 */
	public void testCreateWithOfferedPermission() {
		actAs(TestPerson.createPerson("tokenOwnerOffered"));
		Object offered = AccessTokenFunctions.permissions(null).stream()
			.filter(permission -> permission.getName().equals(PLAIN))
			.findFirst()
			.orElseThrow();

		AccessToken token = track(AccessTokens.find(AccessTokenFunctions.create("offered", 1, List.of(offered))));

		assertEquals(List.of(PLAIN), AccessTokens.permissions(token));
	}

	/**
	 * The permissions are offered under their categories, a permission without one under the general
	 * heading, and only the preselected ones are chosen in advance.
	 */
	public void testCategoriesAndPreselection() {
		actAs(TestPerson.createPerson("tokenOwnerCategories"));
		ResKey category = AccessTokenPermissions.getInstance().getPermission(CATEGORIZED).getCategory();
		assertNotNull(category);

		assertEquals(List.of(I18NConstants.PERMISSION_CATEGORY_GENERAL, category),
			AccessTokenFunctions.permissionCategories());
		assertEquals(List.of(PLAIN, SESSION), names(AccessTokenFunctions.permissions(I18NConstants.PERMISSION_CATEGORY_GENERAL)));
		assertEquals(List.of(CATEGORIZED), names(AccessTokenFunctions.permissions(category)));
		assertEquals(List.of(PLAIN, CATEGORIZED, SESSION), names(AccessTokenFunctions.permissions(null)));
		assertEquals(List.of(PLAIN), names(NewAccessTokenPage.preselectedPermissions(InputValues.NONE)));
	}

	private static List<String> names(List<PermissionConfig> permissions) {
		return permissions.stream().map(PermissionConfig::getName).toList();
	}

	/**
	 * A token with a permission that binds to the session registers the session it is created in
	 * under the key it stores, and its invitation names the endpoint.
	 */
	public void testCreateWithSession() throws Throwable {
		Person owner = TestPerson.createPerson("tokenOwnerSession");
		actAs(owner);
		TLSubSessionContext subSession = TLContextManager.getSubSession();

		ServletRunner runner = new ServletRunner();
		runner.registerServlet("lpServlet", PingServlet.class.getName());
		InvocationContext invocation =
			runner.newClient().newInvocation(new PostMethodWebRequest("http://localhost/lpServlet"));
		HttpSession session = invocation.getRequest().getSession(true);

		String[] result = new String[2];
		Throwable[] problem = new Throwable[1];
		Thread request = new Thread(() -> {
			try {
				ThreadContextManager.setupInteractionContext(subSession, null, invocation.getRequest(),
					invocation.getResponse());
				try {
					result[0] = AccessTokenFunctions.create("session", null, List.of(PLAIN, SESSION));
					result[1] = AccessTokenFunctions.invitation(result[0]);
				} finally {
					ThreadContextManager.getManager().removeInteraction();
				}
			} catch (Throwable ex) {
				problem[0] = ex;
			}
		});
		request.start();
		request.join();
		if (problem[0] != null) {
			throw problem[0];
		}
		HistoryUtils.updateSessionRevision();

		AccessToken token = track(AccessTokens.find(result[0]));
		assertNotNull(token.getSessionKey());
		assertSame(session, RecordingSessionBinding.SESSIONS.get(token.getSessionKey().getValue()));
		assertTrue(result[1], result[1].endsWith(RecordingSessionBinding.ENDPOINT_PATH + " " + result[0]));
	}

	/**
	 * A token with a permission that binds to the session cannot be created outside of a session.
	 */
	public void testCreateWithSessionOutsideSession() {
		actAs(TestPerson.createPerson("tokenOwnerNoSession"));
		try {
			AccessTokenFunctions.create("no session", null, List.of(SESSION));
			fail("A session binding permission needs a session.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_NO_SESSION, ex.getErrorKey());
		}
	}

	/**
	 * The owner revokes their token, a stranger does not, an administrator does.
	 */
	public void testRevoke() {
		Person owner = TestPerson.createPerson("tokenOwnerRevoke");
		Person stranger = TestPerson.createPerson("tokenStranger");
		Person admin = PersonManager.getManager().getRoot();
		assertTrue(admin.isAdmin());
		assertFalse(stranger.isAdmin());

		actAs(owner);
		AccessToken byOwner = track(AccessTokens.find(AccessTokenFunctions.create("by owner", null, List.of(PLAIN))));
		AccessToken byStranger =
			track(AccessTokens.find(AccessTokenFunctions.create("by stranger", null, List.of(PLAIN))));
		AccessToken byAdmin = track(AccessTokens.find(AccessTokenFunctions.create("by admin", null, List.of(PLAIN))));

		assertTrue(AccessTokenFunctions.revoke(byOwner));
		assertFalse("The owner revokes their token.", byOwner.tValid());

		actAs(stranger);
		try {
			AccessTokenFunctions.revoke(byStranger);
			fail("A stranger must not revoke the token.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_TOKEN_NOT_OWNED, ex.getErrorKey());
		}
		assertTrue(byStranger.tValid());

		actAs(admin);
		assertTrue(AccessTokenFunctions.revoke(byAdmin));
		assertFalse("An administrator revokes any token.", byAdmin.tValid());
	}

	/**
	 * A token is a connection: its permissions are listed by their configurations - a name no
	 * module offers stands for itself - and the owner revokes it, a stranger does not.
	 */
	public void testTokenAsConnection() {
		Person owner = TestPerson.createPerson("connectionOwner");
		Person stranger = TestPerson.createPerson("connectionStranger");
		actAs(owner);
		AccessToken token =
			track(AccessTokens.find(AccessTokenFunctions.create("connected", null, List.of(PLAIN, CATEGORIZED))));
		AccessTokenPermissions offered = AccessTokenPermissions.getInstance();

		assertEquals("connected", token.getConnectionName());
		assertEquals(owner, token.getConnectionOwner());
		assertNotNull(token.getConnectionKind());
		assertEquals(List.of(offered.getPermission(PLAIN), offered.getPermission(CATEGORIZED)),
			ConnectionsPage.permissions(InputValues.NONE, token));

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			token.setPermissions(PLAIN + AccessTokens.PERMISSION_SEPARATOR + "test-gone");
			tx.commit();
		}
		assertEquals(List.of(offered.getPermission(PLAIN), "test-gone"), ConnectionsPage.permissions(InputValues.NONE, token));

		assertEquals(token.revokeConsequence(), revokeConsequence(token));
		assertEquals(token.revokeConsequence(), revokeConsequence(List.of(token)));
		assertNull("Nothing is selected.", revokeConsequence(null));
		assertNull("An account is no connection.", revokeConsequence(owner));
		assertEquals("An account is no connection.", List.of(), ConnectionsPage.permissions(InputValues.NONE, owner));

		actAs(stranger);
		try {
			ConnectionFunctions.revoke(token);
			fail("A stranger must not revoke the connection.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.layout.view.connection.I18NConstants.ERROR_CONNECTION_NOT_OWNED,
				ex.getErrorKey());
		}
		assertTrue(token.tValid());

		actAs(owner);
		assertTrue(ConnectionFunctions.revoke(List.of(token)));
		assertFalse("The owner revokes the connection.", token.tValid());

		try {
			ConnectionFunctions.revoke(owner);
			fail("An account is no connection.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.layout.view.connection.I18NConstants.ERROR_NOT_A_CONNECTION, ex.getErrorKey());
		}
	}

	private static ResKey revokeConsequence(Object selected) {
		return ConnectionsPage
			.revokeConsequence(InputValues.of(List.of(ConnectionsPage.SELECTED_CONNECTION), selected));
	}

	/**
	 * TL-Script reads the hash and the session key of a token as concealed values, never as the
	 * stored text.
	 */
	public void testSecretsAreConcealedInScript() throws Throwable {
		actAs(TestPerson.createPerson("tokenOwnerScript"));
		AccessToken token = track(AccessTokens.find(AccessTokenFunctions.create("script", null, List.of(PLAIN))));
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			token.setSessionKey(new Secret("script-session"));
			tx.commit();
		}

		for (String attribute : List.of(AccessToken.SECRET_HASH_ATTR, AccessToken.SESSION_KEY_ATTR)) {
			String access = "t -> $t.get(`" + AccessToken.MODULE + ":" + AccessToken.ACCESS_TOKEN_TYPE + "#"
				+ attribute + "`)";
			Object value = compile(access).execute(token);
			assertTrue(attribute + " is no secret: " + value, value instanceof Secret);
			assertEquals(ConcealedValue.CONCEALED_TEXT, compile(access + ".toString()").execute(token));
			assertEquals("\"" + ConcealedValue.CONCEALED_TEXT + "\"", compile(access + ".toJson()").execute(token));
		}
	}

	private static QueryExecutor compile(String script) throws ConfigurationException {
		return QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script));
	}

	private AccessToken track(AccessToken token) {
		assertNotNull(token);
		_tokens.add(token);
		return token;
	}

	private static void actAs(Person person) {
		TLContextManager.getSubSession().setPerson(person);
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		Test innerTest = ServiceTestSetup.createSetup(new TestSuite(TestAccessTokenFunctions.class),
			ModelService.Module.INSTANCE, AccessTokenPermissions.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
		String customFile = CustomPropertiesDecorator.createFileName(TestAccessTokenFunctions.class);
		innerTest = new CustomPropertiesSetup(innerTest, customFile, true);
		return PersonManagerSetup.createPersonManagerSetup(innerTest);
	}

}
