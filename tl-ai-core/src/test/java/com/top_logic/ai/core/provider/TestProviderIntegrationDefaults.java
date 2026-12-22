/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import junit.framework.TestCase;

/**
 * Tests for the URL methods of {@link ModelDiscoveryHelper}.
 */
public class TestProviderIntegrationDefaults extends TestCase {

	/** */
	public void testNormalizeBaseUrl() {
		assertEquals("https://api.openai.com",
			ModelDiscoveryHelper.normalizeBaseUrl("https://api.openai.com/v1"));
		assertEquals("http://localhost:11434",
			ModelDiscoveryHelper.normalizeBaseUrl("http://localhost:11434/v1/"));
		assertEquals("http://localhost:8080",
			ModelDiscoveryHelper.normalizeBaseUrl("http://localhost:8080/"));
		assertEquals("https://api.example.com",
			ModelDiscoveryHelper.normalizeBaseUrl("https://api.example.com"));
		assertNull(ModelDiscoveryHelper.normalizeBaseUrl(null));
	}

	/** A base URL with a path is the API root as given, without trailing slashes. */
	public void testApiRootWithPath() {
		assertEquals("https://api.openai.com/v1", ModelDiscoveryHelper.apiRoot("https://api.openai.com/v1"));
		assertEquals("https://api.upstage.ai/v1/solar",
			ModelDiscoveryHelper.apiRoot("https://api.upstage.ai/v1/solar"));
		assertEquals("https://gw.example.com/openai", ModelDiscoveryHelper.apiRoot("https://gw.example.com/openai"));
	}

	/** A version other than <code>/v1</code> is kept. */
	public void testApiRootOtherVersion() {
		assertEquals("https://open.bigmodel.cn/api/paas/v4",
			ModelDiscoveryHelper.apiRoot("https://open.bigmodel.cn/api/paas/v4"));
	}

	/** A base URL without path gets the version <code>/v1</code>. */
	public void testApiRootWithoutPath() {
		assertEquals("https://api.openai.com/v1", ModelDiscoveryHelper.apiRoot("https://api.openai.com"));
		assertEquals("http://localhost:8000/v1", ModelDiscoveryHelper.apiRoot("http://localhost:8000"));
		assertNull(ModelDiscoveryHelper.apiRoot(null));
	}

	/** Trailing slashes are left out, also of a URL without path. */
	public void testApiRootTrailingSlash() {
		assertEquals("http://localhost:11434/v1", ModelDiscoveryHelper.apiRoot("http://localhost:11434/v1/"));
		assertEquals("https://open.bigmodel.cn/api/paas/v4",
			ModelDiscoveryHelper.apiRoot("https://open.bigmodel.cn/api/paas/v4//"));
		assertEquals("http://localhost:8080/v1", ModelDiscoveryHelper.apiRoot("http://localhost:8080/"));
	}
}
