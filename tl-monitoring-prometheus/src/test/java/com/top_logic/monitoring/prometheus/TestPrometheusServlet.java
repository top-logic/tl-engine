/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.prometheus;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.servlet.RecordingResponse;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.metrics.MetricsService;

/**
 * Tests {@link PrometheusServlet} with the default configuration of the module.
 */
@SuppressWarnings("javadoc")
public class TestPrometheusServlet extends TestCase {

	/** Name of the secret in the configuration of the module. */
	private static final String SECRET = "tl_metrics_token";

	@Override
	protected void tearDown() throws Exception {
		System.clearProperty(SECRET);
		super.tearDown();
	}

	/** Without a token, the output is switched off, also for a request with a token. */
	public void testNoTokenSet() throws Exception {
		assertEquals(HttpServletResponse.SC_NOT_FOUND, get(null).status());
		assertEquals(HttpServletResponse.SC_NOT_FOUND, get("Bearer null").status());
		assertEquals(HttpServletResponse.SC_NOT_FOUND, get("Bearer ").status());
	}

	public void testRefused() throws Exception {
		String token = setToken();

		RecordingResponse response = get(null);
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.status());
		assertEquals("Bearer", response.header("WWW-Authenticate"));
		assertEquals(0, response.body().length);

		for (String header : new String[] { "", "Bearer", "Bearer ", "Bearer x" + token, "Bearer " + token + "x",
			"Basic " + token, token }) {
			assertEquals(header, HttpServletResponse.SC_UNAUTHORIZED, get(header).status());
		}
	}

	public void testValues() throws Exception {
		String token = setToken();
		String values;
		long timeout = System.currentTimeMillis() + 30000;
		do {
			assertTrue("Value of the script is missing.", System.currentTimeMillis() < timeout);
			Thread.sleep(100);
			RecordingResponse response = get("Bearer " + token);
			assertEquals(HttpServletResponse.SC_OK, response.status());
			assertEquals(PrometheusServlet.CONTENT_TYPE, response.header(RecordingResponse.CONTENT_TYPE));
			values = new String(response.body(), StandardCharsets.UTF_8);
		} while (!values.contains("test_script_metric 42.0"));
		assertTrue(values, values.contains("jvm_memory_used_bytes{area=\"heap\""));
	}

	/** A new token is valid at once, and the former one is not any more. */
	public void testChangedToken() throws Exception {
		String former = setToken();
		assertEquals(HttpServletResponse.SC_OK, get("Bearer " + former).status());
		String current = setToken();
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, get("Bearer " + former).status());
		assertEquals(HttpServletResponse.SC_OK, get("bearer " + current).status());
	}

	/** The personal access token of a user gives no access, even of an administrator. */
	public void testAccessTokenOfUser() throws Exception {
		setToken();
		AccessTokens.Created token = ThreadContext.inSystemContext(TestPrometheusServlet.class,
			() -> AccessTokens.create(PersonManager.getManager().getRoot(), "test", null, List.of("test:read"), null));
		assertNotNull(token.plain());
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, get("Bearer " + token.plain()).status());
	}

	private static String setToken() {
		String token = UUID.randomUUID().toString();
		System.setProperty(SECRET, token);
		return token;
	}

	private static RecordingResponse get(String authorization) throws Exception {
		HttpServletRequest request = (HttpServletRequest) Proxy.newProxyInstance(
			TestPrometheusServlet.class.getClassLoader(), new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> {
				assertEquals("getHeader", method.getName());
				assertEquals(PrometheusServlet.AUTHORIZATION, args[0]);
				return authorization;
			});
		RecordingResponse response = new RecordingResponse();
		new PrometheusServlet().doGet(request, response.response());
		return response;
	}

	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(ServiceTestSetup.createSetup(TestPrometheusServlet.class,
			TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE,
			AccessTokenPermissions.Module.INSTANCE, SearchBuilder.Module.INSTANCE,
			MetricsService.Module.INSTANCE));
	}

}
