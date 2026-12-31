/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import static com.top_logic.service.signin.FakeAuthorizationServer.parseForm;
import static com.top_logic.service.signin.SignInTestSupport.KEY_SECRET;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecret;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecretLogged;
import static com.top_logic.service.signin.SignInTestSupport.newKey;

import java.net.URI;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.FakeAuthorizationServer.Issued;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * The sign-in with OAuth at a service that takes several accounts of a person and is no resource of
 * its own (RFC 8707): which account a login belongs to, the test of the tokens before they are
 * stored, and their renewal per account.
 *
 * <p>
 * The round trip of the browser and the overlapping renewals are the same for every service. The
 * tests of the MCP servers check them, which are resources with one account per person.
 * </p>
 */
public class TestServiceOAuthSignIn extends BasicTestCase {

	private static final String MAIL = "oauth-mail";

	private static final String CLIENT_ID = "tl-app";

	private static final String ACCOUNT = "anna@example.com";

	private static final String OTHER_ACCOUNT = "info@example.com";

	private static final String RESOURCE = "resource";

	private ServiceSignInService _signIns;

	private FakeHttpServer _server;

	private FakeAuthorizationServer _authorization;

	private MemoryService _mail;

	private Person _anna;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(KEY_SECRET, newKey());
		_signIns = ServiceSignInService.getInstance();
		_server = new FakeHttpServer();
		_authorization = new FakeAuthorizationServer(_server);
		_mail = new MemoryService(MAIL, true, MemoryService.oauthSignIn(CLIENT_ID, _authorization.issuer())) {
			@Override
			public SignInCheck check(Person person, String account, SignInCredentials credentials) {
				SignInCheck answer = super.check(person, account, credentials);
				return _authorization.accepts(CredentialProvider.BEARER + " " + credentials.secret())
					&& !_refuse ? SignInCheck.ACCEPTED : answer;
			}
		};
		_signIns.register(_mail);
		_anna = TestPerson.createPerson("service-oauth-anna-" + UUID.randomUUID());
	}

	/** Whether the service refuses the tokens, e.g. because they are for another account. */
	private boolean _refuse;

	@Override
	protected void tearDown() throws Exception {
		_signIns.unregister(_mail);
		_server.stop();
		TestPerson.deletePersonAndUser(_anna);
		System.clearProperty(KEY_SECRET);
		super.tearDown();
	}

	/**
	 * Two logins at one service end as two sign-ins, each with the tokens of its account. No request
	 * to the authorization server names a resource, which most of them do not know.
	 */
	public void testTokensBelongToTheAccountOfTheLogin() {
		List<OAuthOutcome> told = new ArrayList<>();
		URI first = _signIns.startOAuthSignIn(_anna, MAIL, SignInAccount.of(ACCOUNT), told::add);
		URI second = _signIns.startOAuthSignIn(_anna, MAIL, SignInAccount.of(OTHER_ACCOUNT), told::add);

		// The browser returns in the other order.
		complete(second);
		complete(first);

		assertEquals(List.of(OAuthOutcome.SIGNED_IN, OAuthOutcome.SIGNED_IN), told);
		assertEquals(List.of(OTHER_ACCOUNT, ACCOUNT), _mail._checked);
		assertEquals(_authorization.issued(0).access(), stored(OTHER_ACCOUNT).secret());
		assertEquals(_authorization.issued(1).access(), stored(ACCOUNT).secret());
		assertFalse(parseForm(first.getRawQuery()).containsKey(RESOURCE));
		for (Map<String, String> request : _authorization.tokenRequests()) {
			assertFalse(request.containsKey(RESOURCE));
		}
	}

	/**
	 * Tokens the service refuses, e.g. because the person signed in with another account than the
	 * named one, are not stored, and neither the message nor the log holds them.
	 */
	public void testRefusedTokensAreNotStored() {
		_refuse = true;
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		OAuthCompletion completion;
		try {
			URI page = _signIns.startOAuthSignIn(_anna, MAIL, SignInAccount.of(ACCOUNT), outcome -> fail("The card waits on."));
			completion =
				_signIns.completeOAuthSignIn(_anna, state(page), _authorization.authorize(page), null, null);
		} finally {
			log.deactivate();
		}

		assertEquals(OAuthOutcome.FAILED, completion.outcome());
		assertEquals(List.of(), _signIns.getSignIns(_anna));
		Issued issued = _authorization.issued(0);
		assertNoSecret("message", Resources.getInstance().getString(completion.message()), issued.access(),
			issued.refresh());
		assertNoSecretLogged(log, issued.access(), issued.refresh());
	}

	/** A due token is renewed for its account only, without naming a resource. */
	public void testRenewalPerAccount() throws Exception {
		_authorization.setLifetime(1);
		complete(_signIns.startOAuthSignIn(_anna, MAIL, SignInAccount.of(ACCOUNT), null));
		_authorization.setLifetime(3600);
		complete(_signIns.startOAuthSignIn(_anna, MAIL, SignInAccount.of(OTHER_ACCOUNT), null));
		// Half of the lifetime of one second is the margin: the token is due after half a second.
		Thread.sleep(700);

		assertEquals(CredentialProvider.BEARER + " " + _authorization.issued(1).access(), header(OTHER_ACCOUNT));
		String renewed = header(ACCOUNT);

		assertEquals(CredentialProvider.BEARER + " " + _authorization.issued(2).access(), renewed);
		List<Map<String, String>> refreshes = _authorization.refreshRequests();
		assertEquals(1, refreshes.size());
		assertEquals(_authorization.issued(0).refresh(), refreshes.get(0).get("refresh_token"));
		assertFalse(refreshes.get(0).containsKey(RESOURCE));
		HistoryUtils.updateSessionRevision();
		assertEquals(_authorization.issued(2).refresh(), stored(ACCOUNT).refreshToken());
		assertEquals("The other account keeps its tokens.", _authorization.issued(1).refresh(),
			stored(OTHER_ACCOUNT).refreshToken());
	}

	private void complete(URI page) {
		assertEquals(OAuthOutcome.SIGNED_IN, _signIns
			.completeOAuthSignIn(_anna, state(page), _authorization.authorize(page), null, null).outcome());
	}

	private SignInCredentials stored(String account) {
		return _signIns.credentials(_anna, SignInTarget.of(_mail, account));
	}

	/** The <code>Authorization</code> header of a request for the given account. */
	private String header(String account) throws Exception {
		String[] result = new String[1];
		RequestAuthentication request = new RequestAuthentication() {
			@Override
			public void setHeader(String name, String value) {
				assertEquals(CredentialProvider.AUTHORIZATION, name);
				result[0] = value;
			}
		};
		_mail.effectiveSignIn().credentials(_anna, _mail, account).authenticate(request);
		return result[0];
	}

	private static String state(URI page) {
		return parseForm(page.getRawQuery()).get("state");
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		Test test = new TestSuite(TestServiceOAuthSignIn.class);
		test = ServiceTestSetup.createSetup(test, ModelService.Module.INSTANCE, ServiceSignInService.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
