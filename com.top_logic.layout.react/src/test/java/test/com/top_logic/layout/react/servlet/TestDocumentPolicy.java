/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.servlet;

import junit.framework.TestCase;

import com.top_logic.layout.react.servlet.ReactServlet;

/**
 * Test of {@link ReactServlet#contentSecurityPolicy(String)}: a document the data endpoint serves
 * loads nothing from another origin.
 */
public class TestDocumentPolicy extends TestCase {

	public void testDocumentsGetThePolicy() {
		assertEquals(ReactServlet.DOCUMENT_POLICY, ReactServlet.contentSecurityPolicy("text/html; charset=UTF-8"));
		assertEquals(ReactServlet.DOCUMENT_POLICY, ReactServlet.contentSecurityPolicy("TEXT/HTML"));
		assertEquals(ReactServlet.DOCUMENT_POLICY, ReactServlet.contentSecurityPolicy("application/xhtml+xml"));
		assertEquals(ReactServlet.DOCUMENT_POLICY, ReactServlet.contentSecurityPolicy("image/svg+xml"));
	}

	public void testXmlDocumentsGetThePolicy() {
		assertEquals(ReactServlet.DOCUMENT_POLICY, ReactServlet.contentSecurityPolicy("text/xml"));
		assertEquals(ReactServlet.DOCUMENT_POLICY, ReactServlet.contentSecurityPolicy("application/xml; charset=UTF-8"));
		assertEquals(ReactServlet.DOCUMENT_POLICY, ReactServlet.contentSecurityPolicy("application/rss+xml"));
	}

	public void testOtherFilesGetNone() {
		assertNull(ReactServlet.contentSecurityPolicy("application/pdf"));
		assertNull(ReactServlet.contentSecurityPolicy("image/png"));
		assertNull(ReactServlet.contentSecurityPolicy(null));
	}

	public void testPolicyAllowsNoForeignOrigin() {
		String policy = ReactServlet.DOCUMENT_POLICY;
		assertTrue(policy, policy.startsWith("default-src 'none'"));
		for (String directive : policy.split(";")) {
			String sources = directive.strip();
			assertFalse(sources, sources.contains("http") || sources.contains("*"));
		}
	}

}
