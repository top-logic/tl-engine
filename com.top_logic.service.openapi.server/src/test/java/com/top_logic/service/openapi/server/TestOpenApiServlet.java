/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.base.accesscontrol.ApplicationPages;

/**
 * Test of the redirect with which {@link OpenApiServlet} completes its own URL by a slash.
 */
public class TestOpenApiServlet extends TestCase {

	/**
	 * The URL of the API is completed by a slash.
	 */
	public void testRedirectToFolder() throws Exception {
		assertRedirect("/api/", "", "/api");
		assertRedirect("/app/api/", "/app", "/app/api");
	}

	/**
	 * The redirect does not lead to another host, whatever URL the client has sent.
	 */
	public void testRedirectStaysInApplication() throws Exception {
		String startPage = ApplicationPages.getInstance().getStartPage();
		assertRedirect(startPage, "", "//host/..;/api");
		assertRedirect("/app" + startPage, "/app", "//host/..;/app/api");
		assertRedirect("/app" + startPage, "/app", "/app//host/..;/api");
	}

	private static void assertRedirect(String expected, String contextPath, String requestURI) throws Exception {
		HttpServletRequest request = proxy(HttpServletRequest.class, (method, argument) -> switch (method) {
			case "getContextPath" -> contextPath;
			case "getRequestURI" -> requestURI;
			case "getPathInfo" -> null;
			default -> throw new UnsupportedOperationException(method);
		});
		List<Object> locations = new ArrayList<>();
		HttpServletResponse response = proxy(HttpServletResponse.class, (method, argument) -> {
			assertEquals("sendRedirect", method);
			locations.add(argument);
			return null;
		});

		new OpenApiServlet().doService(request, response);

		assertEquals(List.of(expected), locations);
	}

	private interface Handler {
		Object call(String method, Object argument);
	}

	private static <T> T proxy(Class<T> type, Handler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
			(proxy, method, arguments) -> handler.call(method.getName(), arguments == null ? null : arguments[0])));
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestOpenApiServlet.class);
	}

}
