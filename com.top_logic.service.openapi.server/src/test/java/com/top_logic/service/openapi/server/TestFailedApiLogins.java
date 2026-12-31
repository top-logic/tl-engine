/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server;

import java.lang.reflect.Proxy;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;

import test.com.top_logic.base.accesscontrol.FailedLoginCounts;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.service.openapi.server.impl.CapturingHttpServletResponse;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.base.accesscontrol.FailedLoginMetric;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.service.openapi.common.authentication.apikey.APIKeySecret;
import com.top_logic.service.openapi.common.conf.HttpMethod;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the {@link OpenApiServer} counts each request with refused credentials once as failed
 * login, however many authentications an operation accepts.
 */
@SuppressWarnings("javadoc")
public class TestFailedApiLogins extends BasicTestCase {

	private static final String PATH = "/ping";

	private static final String LOGIN = "login";

	private static final String KEY = "key";

	private static final String KEY_HEADER = "X-API-Key";

	private static final String VALID_KEY = "valid-key";

	public void testFailedLogins() throws Exception {
		String root = ThreadContext.inSystemContext(TestFailedApiLogins.class,
			() -> PersonManager.getManager().getRoot().getName());
		TestedServer server = new TestedServer(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config());
		server.start();

		try (FailedLoginCounts failedLogins = new FailedLoginCounts()) {
			// The client is only asked for its credentials.
			assertStatus(HttpServletResponse.SC_UNAUTHORIZED, server, Map.of());
			failedLogins.assertNone();

			assertStatus(HttpServletResponse.SC_OK, server, Map.of(KEY_HEADER, VALID_KEY));
			failedLogins.assertNone();

			assertStatus(HttpServletResponse.SC_UNAUTHORIZED, server, Map.of(KEY_HEADER, "wrong-key"));
			failedLogins.assertOne(FailedLoginMetric.API);

			String wrongPassword = AuthorizationUtil.createBasicAuthAuthorizationHeader(root, "wrong-password");
			assertStatus(HttpServletResponse.SC_UNAUTHORIZED, server,
				Map.of(AuthorizationUtil.AUTHORIZATION_HEADER_NAME, wrongPassword));
			failedLogins.assertOne(FailedLoginMetric.API);

			// Refused by both authentications, but one attempt.
			assertStatus(HttpServletResponse.SC_UNAUTHORIZED, server,
				Map.of(AuthorizationUtil.AUTHORIZATION_HEADER_NAME, wrongPassword, KEY_HEADER, "wrong-key"));
			failedLogins.assertOne(FailedLoginMetric.API);

			// One of two credentials is accepted.
			assertStatus(HttpServletResponse.SC_OK, server,
				Map.of(AuthorizationUtil.AUTHORIZATION_HEADER_NAME, wrongPassword, KEY_HEADER, VALID_KEY));
			failedLogins.assertNone();
		}
	}

	private static void assertStatus(int expected, OpenApiServer server, Map<String, String> headers)
			throws Exception {
		CapturingHttpServletResponse response = new CapturingHttpServletResponse();
		server.handleRequest(request(headers), response);
		assertEquals(expected, response.errorSent() ? response.errorStatus() : response.getStatus());
	}

	private static OpenApiServer.Config<?> config() throws Exception {
		String xml = "<instance class='" + OpenApiServer.class.getName() + "' base-url='/api'>"
			+ "<authentications>"
			+ "<basic-authentication domain='" + LOGIN + "' in-user-context='true'/>"
			+ "<api-key-authentication domain='" + KEY + "' parameter-name='" + KEY_HEADER + "' position='header'/>"
			+ "</authentications>"
			+ "<secrets><api-key-server-secret domain='" + KEY + "'>"
			+ FixedSecretSource.element(APIKeySecret.API_KEY, VALID_KEY)
			+ "</api-key-server-secret></secrets>"
			+ "<paths><PathItem path='" + PATH + "'><operations>"
			+ "<operation method='GET' authentication='" + LOGIN + "," + KEY + "'>"
			+ "<implementation><operation>\"pong\"</operation></implementation>"
			+ "</operation></operations></PathItem></paths>"
			+ "</instance>";
		return TypedConfiguration.parse("instance", OpenApiServer.Config.class, CharacterContents.newContent(xml));
	}

	private static HttpServletRequest request(Map<String, String> headers) {
		return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getPathInfo" -> PATH;
				case "getMethod" -> HttpMethod.GET.name();
				case "getHeader" -> headers.get(args[0]);
				default -> throw new UnsupportedOperationException(method.getName());
			});
	}

	/**
	 * {@link OpenApiServer} that can be started without the module system.
	 */
	private static class TestedServer extends OpenApiServer {

		TestedServer(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		void start() {
			startUp();
		}

	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestFailedApiLogins.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TLSecurityDeviceManager.Module.INSTANCE,
				PersonManager.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				ModelService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE));
	}

}
