/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.lang.reflect.Proxy;

import junit.framework.TestCase;

import jakarta.servlet.ServletContext;
import jakarta.servlet.SessionCookieConfig;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Test of {@link SessionService#secureSessionCookie(HttpServletRequest, String)}: the cookie a login
 * sends has the name the application configures for its session cookie, and is secure when HTTPS is
 * used or the application configures it as secure.
 */
public class TestSecureSessionCookie extends TestCase {

	public void testConfiguredName() {
		assertEquals("TLDEMO=abc; Path=/tl-demo; HttpOnly",
			SessionService.secureSessionCookie(request("http", "/tl-demo", "TLDEMO", false), "abc"));
	}

	public void testDefaultName() {
		assertEquals("JSESSIONID=abc; Path=/; HttpOnly; Secure",
			SessionService.secureSessionCookie(request("https", "", null, false), "abc"));
	}

	public void testConfiguredSecureBehindProxy() {
		assertEquals("TLDEMO=abc; Path=/tl-demo; HttpOnly; Secure",
			SessionService.secureSessionCookie(request("http", "/tl-demo", "TLDEMO", true), "abc"));
	}

	private static HttpServletRequest request(String scheme, String contextPath, String cookieName,
			boolean secure) {
		SessionCookieConfig cookieConfig = (SessionCookieConfig) Proxy.newProxyInstance(
			TestSecureSessionCookie.class.getClassLoader(), new Class<?>[] { SessionCookieConfig.class },
			(proxy, method, args) -> {
				switch (method.getName()) {
					case "getName":
						return cookieName;
					case "isSecure":
						return secure;
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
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
