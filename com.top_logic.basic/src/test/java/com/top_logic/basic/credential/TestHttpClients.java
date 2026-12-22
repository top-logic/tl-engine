/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import junit.framework.TestCase;

/**
 * Tests for {@link HttpClients}.
 */
public class TestHttpClients extends TestCase {

	/** A trailing version path is stripped. */
	public void testNormalizeBaseUrlStripsVersion() {
		assertEquals("https://api.openai.com", HttpClients.normalizeBaseUrl("https://api.openai.com/v1"));
	}

	/** Trailing slashes are stripped. */
	public void testNormalizeBaseUrlStripsSlashes() {
		assertEquals("http://localhost:8080", HttpClients.normalizeBaseUrl("http://localhost:8080/"));
		assertEquals("http://localhost:8080", HttpClients.normalizeBaseUrl("http://localhost:8080//"));
	}

	/** A version path followed by a slash is stripped, too. */
	public void testNormalizeBaseUrlStripsVersionAndSlash() {
		assertEquals("http://localhost:11434", HttpClients.normalizeBaseUrl("http://localhost:11434/v1/"));
	}

	/** An address without version path and trailing slash is kept, without surrounding white space. */
	public void testNormalizeBaseUrlKeepsPlainAddress() {
		assertEquals("https://api.example.com", HttpClients.normalizeBaseUrl("https://api.example.com"));
		assertEquals("https://api.example.com", HttpClients.normalizeBaseUrl(" https://api.example.com "));
		assertEquals("https://api.example.com/v1x", HttpClients.normalizeBaseUrl("https://api.example.com/v1x"));
	}

	/** No address stays no address, an empty one stays empty. */
	public void testNormalizeBaseUrlWithoutAddress() {
		assertNull(HttpClients.normalizeBaseUrl(null));
		assertEquals("", HttpClients.normalizeBaseUrl(""));
	}

}
