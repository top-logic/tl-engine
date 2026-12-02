/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import junit.framework.TestCase;

/**
 * Test of {@link GrantedScopes}: what an authenticator reports is read back, nothing reported is
 * <code>null</code>, and clearing removes an earlier report.
 */
public class TestGrantedScopes extends TestCase {

	/** Reported scopes are read back. */
	public void testReportedScopesAreRead() {
		HttpServletRequest req = request();

		GrantedScopes.report(req, List.of("a", "b", "a"));

		assertEquals(Set.of("a", "b"), GrantedScopes.reported(req));
	}

	/** An empty report is not the same as no report. */
	public void testEmptyReport() {
		HttpServletRequest req = request();

		GrantedScopes.report(req, List.of());

		assertEquals(Set.of(), GrantedScopes.reported(req));
	}

	/** Nothing reported reads as <code>null</code>, also after clearing an earlier report. */
	public void testNothingReported() {
		HttpServletRequest req = request();
		assertNull(GrantedScopes.reported(req));

		GrantedScopes.report(req, List.of("a"));
		GrantedScopes.clear(req);

		assertNull(GrantedScopes.reported(req));
	}

	private static HttpServletRequest request() {
		Map<String, Object> attributes = new HashMap<>();
		return (HttpServletRequest) Proxy.newProxyInstance(TestGrantedScopes.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getAttribute" -> attributes.get(args[0]);
				case "setAttribute" -> attributes.put((String) args[0], args[1]);
				case "removeAttribute" -> attributes.remove(args[0]);
				default -> throw new UnsupportedOperationException(method.getName());
			});
	}
}
