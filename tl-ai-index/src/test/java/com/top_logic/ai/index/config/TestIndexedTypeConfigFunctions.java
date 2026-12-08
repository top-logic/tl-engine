/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.index.config;

import java.util.Collection;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the functions of an {@link IndexedTypeConfig}: the {@link IndexedTypeConfig#getScope()
 * scope}, the {@link IndexedTypeConfig.TextPart#getScript() text} and the
 * {@link IndexedTypeConfig.Keyword#getScript() keyword values}, reading scripts, writing them back,
 * and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestIndexedTypeConfigFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "type";

	private static final String SCOPE_SCRIPT = "p -> $p";

	private static final String TEXT_SCRIPT = "p -> $p.get(`tl.accounts:Person#name`)";

	private static final String KEYWORD_SCRIPT = "p -> list('a', 'b')";

	/**
	 * {@link IndexedTypeConfig.Scope}, {@link IndexedTypeConfig.TextPart.Text} and
	 * {@link IndexedTypeConfig.Keyword.Values} configured by its class name.
	 */
	public static class Self
			implements IndexedTypeConfig.Scope, IndexedTypeConfig.TextPart.Text, IndexedTypeConfig.Keyword.Values {
		@Override
		public Collection<?> scopes(TLObject object) {
			return List.of(object);
		}

		@Override
		public Object text(TLObject object) {
			return "text";
		}

		@Override
		public Collection<?> values(TLObject object) {
			return List.of("value");
		}
	}

	/**
	 * Class that implements none of the function interfaces.
	 */
	public static class NoFunction {
		// Not a function.
	}

	public void testScripts() throws ConfigurationException {
		IndexedTypeConfig config = readType(SCOPE_SCRIPT, TEXT_SCRIPT, KEYWORD_SCRIPT);
		assertEquals(List.of(root()), List.copyOf(instance(config.getScope()).scopes(root())));
		assertEquals("root", instance(config.getTexts().get(0).getScript()).text(root()));
		assertEquals(List.of("a", "b"),
			List.copyOf(instance(config.getKeywords().get(0).getScript()).values(root())));
	}

	/**
	 * A scope function answering a single object instead of a list.
	 */
	public void testSingleScope() throws ConfigurationException {
		IndexedTypeConfig config = readType("p -> $p.singleElement()", TEXT_SCRIPT, KEYWORD_SCRIPT);
		assertEquals(List.of(root()), List.copyOf(instance(config.getScope()).scopes(root())));
	}

	public void testNoScope() throws ConfigurationException {
		IndexedTypeConfig config = readType(null, TEXT_SCRIPT, KEYWORD_SCRIPT);
		assertNull(instance(config.getScope()));
	}

	public void testRoundTrip() throws Exception {
		IndexedTypeConfig config = readType(SCOPE_SCRIPT, TEXT_SCRIPT, KEYWORD_SCRIPT);
		String xml = toXML(TAG, IndexedTypeConfig.class, config);
		assertContainsScript(xml, SCOPE_SCRIPT);
		assertContainsScript(xml, TEXT_SCRIPT);
		assertContainsScript(xml, KEYWORD_SCRIPT);
		assertEquals(config, read(TAG, IndexedTypeConfig.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		String self = Self.class.getName();
		IndexedTypeConfig config = readType(self, self, self);
		assertEquals(List.of(root()), instance(config.getScope()).scopes(root()));
		assertEquals("text", instance(config.getTexts().get(0).getScript()).text(root()));
		assertEquals(List.of("value"), instance(config.getKeywords().get(0).getScript()).values(root()));

		IndexedTypeConfig copy = read(TAG, IndexedTypeConfig.class, toXML(TAG, IndexedTypeConfig.class, config));
		assertTrue(instance(copy.getScope()) instanceof Self);
		assertTrue(instance(copy.getTexts().get(0).getScript()) instanceof Self);
		assertTrue(instance(copy.getKeywords().get(0).getScript()) instanceof Self);
	}

	public void testNonImplementingClass() {
		String className = NoFunction.class.getName();
		try {
			readType(className, TEXT_SCRIPT, KEYWORD_SCRIPT);
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readType(SCOPE_SCRIPT, TEXT_SCRIPT, "p -> -> 1");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static IndexedTypeConfig readType(String scope, String text, String keyword)
			throws ConfigurationException {
		return read(TAG, IndexedTypeConfig.class,
			"<" + TAG + attribute(IndexedTypeConfig.NAME, "tl.accounts:Person")
				+ (scope == null ? "" : attribute(IndexedTypeConfig.SCOPE, scope)) + ">"
				+ "<text" + attribute(IndexedTypeConfig.TextPart.NAME, "login")
				+ attribute(IndexedTypeConfig.TextPart.SCRIPT, text)
				+ attribute(IndexedTypeConfig.TextPart.READS, "name") + "/>"
				+ "<" + IndexedTypeConfig.KEYWORDS + "><keyword"
				+ attribute(IndexedTypeConfig.Keyword.NAME, "kind")
				+ attribute(IndexedTypeConfig.Keyword.SCRIPT, keyword)
				+ attribute(IndexedTypeConfig.Keyword.READS, "name") + "/></" + IndexedTypeConfig.KEYWORDS + ">"
				+ "</" + TAG + ">");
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
			ServiceTestSetup.createSetup(TestIndexedTypeConfigFunctions.class, getModules()));
	}

}
