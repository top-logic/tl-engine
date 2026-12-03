/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.access;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpServletRequest;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.credential.LiteralSecretSource;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.service.openapi.common.authentication.apikey.APIKeyPosition;
import com.top_logic.service.openapi.common.authentication.apikey.APIKeySecret;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.apikey.APIKeyAuthentication;
import com.top_logic.service.openapi.server.authentication.apikey.ServerAPIKeySecret;
import com.top_logic.service.openapi.server.authentication.conf.ServerSecret;
import com.top_logic.util.model.ModelService;

/**
 * How the agent endpoints treat an {@link Person#isAgentAccount() agent account}: a personal
 * access token of an agent account is refused, an API key that names an agent account acts as it.
 */
public class TestAgentAccountEndpointAccess extends BasicTestCase {

	private static final String API_KEY_HEADER = "X-API-Key";

	private static final String API_KEY = "key-for-agent-account";

	private Person _agent;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction()) {
			_agent = Person.create(kb(), "endpointAgentAccount", null);
			_agent.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = kb().beginTransaction()) {
			_agent.tDelete();
			tx.commit();
		}
		super.tearDown();
	}

	/**
	 * A personal access token whose owner is an agent account is refused, also one created before
	 * the account became an agent account.
	 */
	public void testAccessTokenOfAnAgentAccountIsRefused() throws Exception {
		AccessTokens.Created created;
		try (Transaction tx = kb().beginTransaction()) {
			created = AccessTokens.create(PersonManager.getManager().getRoot(), "endpoint", null,
				List.of(AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ)), null);
			created.token().setOwner(_agent);
			tx.commit();
		}
		try {
			EndpointAuthentication.resolve(new AccessTokenAuthenticator(),
				request(AuthorizationUtil.AUTHORIZATION_HEADER_NAME,
					AccessTokenAuthentication.BEARER_SCHEME + ' ' + created.plain()),
				null, TestAgentAccountEndpointAccess.class);
			fail("The token of an agent account must be refused.");
		} catch (AuthenticationFailure ex) {
			assertEquals(I18NConstants.ERROR_ACCESS_TOKEN_OF_AGENT_ACCOUNT, ex.getErrorKey());
		} finally {
			AccessTokens.revoke(created.token());
		}
	}

	/**
	 * An API key of an endpoint whose user names an agent account acts as the agent account: it is
	 * a credential of another system, not a login.
	 */
	public void testApiKeyNamingAnAgentAccountActsAsIt() throws Exception {
		APIKeyAuthentication.Config<?> authentication =
			TypedConfiguration.newConfigItem(APIKeyAuthentication.Config.class);
		authentication.setDomain("apikey");
		authentication.setPosition(APIKeyPosition.HEADER);
		authentication.setParameterName(API_KEY_HEADER);
		Authenticator authenticator = TypedConfigUtil.createInstance(authentication)
			.createAuthenticator(List.of(secret("apikey", API_KEY, _agent.getName())));

		EndpointAuthentication.Caller caller = EndpointAuthentication.resolve(authenticator,
			request(API_KEY_HEADER, API_KEY), null, TestAgentAccountEndpointAccess.class);

		assertEquals(_agent, caller.account());
	}

	private static ServerSecret secret(String domain, String apiKey, String userId) {
		ServerAPIKeySecret secret = TypedConfiguration.newConfigItem(ServerAPIKeySecret.class);
		set(secret, APIKeySecret.DOMAIN, domain);
		LiteralSecretSource.Config key = TypedConfiguration.newConfigItem(LiteralSecretSource.Config.class);
		key.setValue(apiKey);
		set(secret, APIKeySecret.API_KEY, key);
		set(secret, ServerAPIKeySecret.USER_ID, userId);
		return secret;
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	/**
	 * A {@link HttpServletRequest} that carries the given value in the given header, and keeps the
	 * attributes in which the authentication reports the scopes of the credential.
	 */
	private static HttpServletRequest request(String header, String value) {
		Map<String, String> headers = Map.of(header, value);
		Map<String, Object> attributes = new HashMap<>();
		return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> {
				switch (method.getName()) {
					case "getHeader":
						return headers.get(args[0]);
					case "getAttribute":
						return attributes.get(args[0]);
					case "setAttribute":
						attributes.put((String) args[0], args[1]);
						return null;
					case "removeAttribute":
						attributes.remove(args[0]);
						return null;
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestAgentAccountEndpointAccess.class),
				ModelService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				AccessTokenPermissions.Module.INSTANCE));
	}

}
