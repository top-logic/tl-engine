/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import jakarta.servlet.ServletContext;
import jakarta.servlet.SessionCookieConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Test of {@link SessionService#secureSessionCookie(HttpServletRequest, String)}: the cookie a login
 * sends has the name and the attributes the application configures for its session cookie, and is
 * secure when HTTPS is used or the application configures it as secure; it replaces the session
 * cookie of the response and keeps its other cookies.
 */
public class TestSecureSessionCookie extends TestCase {

	public void testConfiguredName() {
		assertEquals("TLDEMO=abc; Path=/tl-demo; HttpOnly",
			SessionService.secureSessionCookie(request("http", "/tl-demo", config("TLDEMO", false)), "abc"));
	}

	public void testDefaultName() {
		assertEquals("JSESSIONID=abc; Path=/; HttpOnly; Secure",
			SessionService.secureSessionCookie(request("https", "", config(null, false)), "abc"));
	}

	public void testConfiguredSecureBehindProxy() {
		assertEquals("TLDEMO=abc; Path=/tl-demo; HttpOnly; Secure",
			SessionService.secureSessionCookie(request("http", "/tl-demo", config("TLDEMO", true)), "abc"));
	}

	/**
	 * The path, domain, maximum age and further attributes such as <code>SameSite</code> of the
	 * <code>cookie-config</code> are sent; an attribute the container also lists under its own name
	 * is sent once.
	 */
	public void testConfiguredAttributes() {
		Map<String, Object> config = config("TLDEMO", false);
		config.put("getPath", "/");
		config.put("getDomain", "example.com");
		config.put("getMaxAge", 3600);
		Map<String, String> attributes = new LinkedHashMap<>();
		attributes.put("Path", "/");
		attributes.put("HttpOnly", "");
		attributes.put("SameSite", "Strict");
		attributes.put("Partitioned", "");
		config.put("getAttributes", attributes);

		assertEquals("TLDEMO=abc; Path=/; Domain=example.com; Max-Age=3600; HttpOnly; SameSite=Strict; Partitioned",
			SessionService.secureSessionCookie(request("http", "/tl-demo", config), "abc"));
	}

	/** The session cookie the container sent is replaced; the other cookies of the response stay. */
	public void testOtherCookiesOfTheResponseStay() {
		List<String> cookies = new ArrayList<>(List.of("TLDEMO=old; Path=/tl-demo", "theme=dark; Path=/"));

		SessionService.setSessionCookie(request("http", "/tl-demo", config("TLDEMO", false)), response(cookies),
			"abc");

		assertEquals(List.of("TLDEMO=abc; Path=/tl-demo; HttpOnly", "theme=dark; Path=/"), cookies);
	}

	private static Map<String, Object> config(String cookieName, boolean secure) {
		Map<String, Object> config = new HashMap<>();
		config.put("getName", cookieName);
		config.put("isSecure", secure);
		config.put("getMaxAge", -1);
		config.put("getAttributes", Map.of());
		return config;
	}

	private static HttpServletRequest request(String scheme, String contextPath, Map<String, Object> config) {
		SessionCookieConfig cookieConfig = (SessionCookieConfig) Proxy.newProxyInstance(
			TestSecureSessionCookie.class.getClassLoader(), new Class<?>[] { SessionCookieConfig.class },
			(proxy, method, args) -> config.get(method.getName()));
		ServletContext servletContext = proxy(ServletContext.class, "getSessionCookieConfig", cookieConfig);
		return (HttpServletRequest) Proxy.newProxyInstance(TestSecureSessionCookie.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class }, (proxy, method, args) -> {
				switch (method.getName()) {
					case "getScheme":
						return scheme;
					case "getContextPath":
						return contextPath;
					case "getServletContext":
						return servletContext;
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	/** A response whose <code>Set-Cookie</code> headers are the given list. */
	private static HttpServletResponse response(List<String> cookies) {
		return (HttpServletResponse) Proxy.newProxyInstance(TestSecureSessionCookie.class.getClassLoader(),
			new Class<?>[] { HttpServletResponse.class }, (proxy, method, args) -> {
				if (!"Set-Cookie".equalsIgnoreCase((String) args[0])) {
					throw new UnsupportedOperationException(method.getName() + " " + args[0]);
				}
				switch (method.getName()) {
					case "getHeaders":
						return List.copyOf(cookies);
					case "setHeader":
						cookies.clear();
						cookies.add((String) args[1]);
						return null;
					case "addHeader":
						cookies.add((String) args[1]);
						return null;
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	private static <T> T proxy(Class<T> type, String getter, Object value) {
		return type.cast(Proxy.newProxyInstance(TestSecureSessionCookie.class.getClassLoader(),
			new Class<?>[] { type }, (proxy, method, args) -> {
				if (method.getName().equals(getter)) {
					return value;
				}
				throw new UnsupportedOperationException(method.getName());
			}));
	}

}
