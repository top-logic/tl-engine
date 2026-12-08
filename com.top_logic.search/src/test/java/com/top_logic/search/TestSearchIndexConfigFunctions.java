/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import java.util.Collection;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link SearchIndexConfig#getReadableScopes() readable scopes} of an index: reading
 * scripts, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestSearchIndexConfigFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "index";

	private static final String SCOPES_SCRIPT = "all(`tl.accounts:Person`)";

	/**
	 * {@link SearchIndexConfig.ScopeCandidates} configured by its class name.
	 */
	public static class Root implements SearchIndexConfig.ScopeCandidates {
		@Override
		public Collection<?> candidates() {
			return List.of(root());
		}
	}

	/**
	 * Class that does not implement {@link SearchIndexConfig.ScopeCandidates}.
	 */
	public static class NoCandidates {
		// Not a function.
	}

	public void testScript() throws ConfigurationException {
		SearchIndexConfig config = readIndex(attribute(SearchIndexConfig.READABLE_SCOPES, SCOPES_SCRIPT));
		assertTrue(instance(config.getReadableScopes()).candidates().contains(root()));
	}

	public void testNoReadableScopes() throws ConfigurationException {
		assertNull(instance(readIndex("").getReadableScopes()));
	}

	public void testRoundTrip() throws Exception {
		SearchIndexConfig config = readIndex(attribute(SearchIndexConfig.READABLE_SCOPES, SCOPES_SCRIPT));
		String xml = toXML(TAG, SearchIndexConfig.class, config);
		assertContainsScript(xml, SCOPES_SCRIPT);
		assertEquals(config, read(TAG, SearchIndexConfig.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		SearchIndexConfig config = readIndex(attribute(SearchIndexConfig.READABLE_SCOPES, Root.class.getName()));
		assertEquals(List.of(root()), instance(config.getReadableScopes()).candidates());

		SearchIndexConfig copy = read(TAG, SearchIndexConfig.class, toXML(TAG, SearchIndexConfig.class, config));
		assertTrue(instance(copy.getReadableScopes()) instanceof Root);
	}

	public void testNonImplementingClass() {
		String className = NoCandidates.class.getName();
		try {
			readIndex(attribute(SearchIndexConfig.READABLE_SCOPES, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readIndex(attribute(SearchIndexConfig.READABLE_SCOPES, "all(`tl.accounts:Person`"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static SearchIndexConfig readIndex(String attributes) throws ConfigurationException {
		return read(TAG, SearchIndexConfig.class, "<" + TAG + attributes + "/>");
	}

	/**
	 * The {@link Test} suite of this test case.
	 *
	 * <p>
	 * The functions do not depend on the database, so the default one is enough; the inherited
	 * suite would repeat the test for every configured database.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestSearchIndexConfigFunctions.class, getModules()));
	}

}
