/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.oauth;

import java.net.URL;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.TokenIntrospectionSuccessResponse;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.service.openapi.common.authentication.oauth.DefaultURIProvider;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;

/**
 * Test of the account a {@link ClientCredentialsAuthenticator} names for an access token: an
 * {@link Person#isAgentAccount() agent account} only where the administrator maps the client to
 * it, never where the claims of the token name it.
 */
public class TestClientCredentialsAuthenticator extends TestCase {

	private static final String CLIENT = "test-client";

	private static final String AGENT = "tokenAgentAccount";

	private Person _agent;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_agent = ThreadContext.inSystemContext(TestClientCredentialsAuthenticator.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				Person result = Person.create(kb(), AGENT, null);
				result.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
				tx.commit();
				return result;
			}
		});
	}

	@Override
	protected void tearDown() throws Exception {
		ThreadContext.inSystemContext(TestClientCredentialsAuthenticator.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				_agent.tDelete();
				tx.commit();
			}
		});
		super.tearDown();
	}

	/** The claims of a token that name an agent account are refused. */
	public void testAgentAccountFromClaims() throws Exception {
		ClientCredentialsAuthenticator authenticator = authenticator(Map.of());
		try {
			authenticator.findAccountName(response(), null, null);
			fail("An agent account named by the claims of a token must be refused.");
		} catch (AuthenticationFailure ex) {
			assertEquals(I18NConstants.ERROR_AGENT_ACCOUNT_IN_TOKEN__USER.fill(AGENT), ex.getErrorKey());
		}
	}

	/** The mapping of the administrator may name an agent account for a client. */
	public void testAgentAccountFromMapping() throws Exception {
		ClientCredentialsAuthenticator authenticator = authenticator(Map.of(CLIENT, AGENT));
		assertEquals(AGENT, authenticator.findAccountName(response(), null, null));
	}

	private static ClientCredentialsAuthenticator authenticator(Map<String, String> userNameByClientId)
			throws Exception {
		ServerCredentials.Config<?> config = TypedConfiguration.newConfigItem(ServerCredentials.Config.class);
		config.setInUserContext(true);
		DefaultURIProvider.Config uris = TypedConfiguration.newConfigItem(DefaultURIProvider.Config.class);
		uris.update(uris.descriptor().getProperty(DefaultURIProvider.Config.TOKEN_URL),
			new URL("http://localhost/token"));
		config.setURIProvider(uris);
		ServerCredentialSecret secret = TypedConfiguration.newConfigItem(ServerCredentialSecret.class);
		return new ClientCredentialsAuthenticator(config, secret, null, userNameByClientId);
	}

	/** An introspection response of an active token of {@link #CLIENT} whose user is {@link #AGENT}. */
	private static TokenIntrospectionSuccessResponse response() {
		return new TokenIntrospectionSuccessResponse.Builder(true)
			.clientID(new ClientID(CLIENT))
			.username(AGENT)
			.build();
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestClientCredentialsAuthenticator.class,
			ServiceTestSetup.createStarterFactoryForModules(PersonManager.Module.INSTANCE));
	}

}
