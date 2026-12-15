/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.wysiwyg;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link Mention.Config#getOptions() options} of a {@link Mention}: reading scripts,
 * writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestMentionFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "mention";

	private static final String OPTIONS_SCRIPT = "self -> query -> if($query == 'none', list(), $self)";

	/**
	 * {@link Mention.Config.MentionOptions} configured by its class name.
	 */
	public static class Nothing implements Mention.Config.MentionOptions {
		@Override
		public List<?> getOptions(TLObject self, String query) {
			return List.of();
		}
	}

	/**
	 * Class that does not implement {@link Mention.Config.MentionOptions}.
	 */
	public static class NoOptions {
		// Not a function.
	}

	public void testScript() throws ConfigurationException {
		Mention.Config config = readMention(attribute(Mention.Config.OPTIONS, OPTIONS_SCRIPT), "");
		Mention.Config.MentionOptions options = instance(config.getOptions());
		assertEquals(List.of(root()), options.getOptions(root(), "r"));
		assertEquals(List.of(), options.getOptions(root(), "none"));

		Mention mention = new Mention(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		assertEquals(List.of(root()), mention.options(root(), "r"));
		assertEquals(List.of(), mention.options(null, "r"));
	}

	/**
	 * Script form found in model definitions: a multi-line function as element content, skipping
	 * values that are no objects.
	 */
	public void testElementContent() throws ConfigurationException {
		Mention.Config config = readMention("", "<" + Mention.Config.OPTIONS + "><![CDATA[self -> query -> {\n"
			+ "  result = list($self, 'no object');\n"
			+ "  $result\n"
			+ "}]]></" + Mention.Config.OPTIONS + ">");
		Mention mention = new Mention(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		assertEquals(List.of(root()), mention.options(root(), ""));
	}

	public void testRoundTrip() throws Exception {
		Mention.Config config = readMention(attribute(Mention.Config.OPTIONS, OPTIONS_SCRIPT), "");
		String xml = toXML(TAG, Mention.Config.class, config);
		assertAttribute(xml, Mention.Config.OPTIONS, OPTIONS_SCRIPT);
		assertEquals(config, read(TAG, Mention.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		Mention.Config config = readMention(attribute(Mention.Config.OPTIONS, Nothing.class.getName()), "");
		assertTrue(instance(config.getOptions()) instanceof Nothing);

		Mention.Config copy = read(TAG, Mention.Config.class, toXML(TAG, Mention.Config.class, config));
		assertTrue(instance(copy.getOptions()) instanceof Nothing);
	}

	public void testNonImplementingClass() {
		String className = NoOptions.class.getName();
		try {
			readMention(attribute(Mention.Config.OPTIONS, className), "");
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readMention(attribute(Mention.Config.OPTIONS, "self -> -> 1"), "");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static Mention.Config readMention(String attributes, String content) throws ConfigurationException {
		return read(TAG, Mention.Config.class, "<" + TAG + attribute(Mention.Config.TRIGGER, "@") + attributes + ">"
			+ content + "</" + TAG + ">");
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
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestMentionFunctions.class, getModules()));
	}

}
