/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import java.io.StringWriter;
import java.util.Collections;
import java.util.Map;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.ConfigurationWriter;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;

/**
 * Base class for tests of function properties of configurations: reading configurations from XML,
 * instantiating their functions and writing them back.
 */
public abstract class AbstractConfiguredFunctionTest extends AbstractSearchExpressionTest {

	/**
	 * The root account, an object that exists in every test application.
	 */
	protected static Person root() {
		return PersonManager.getManager().getRoot();
	}

	/**
	 * An XML attribute with the given name and value, preceded by a space.
	 */
	protected static String attribute(String name, String value) {
		return " " + name + "=\"" + value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
			+ "\"";
	}

	/**
	 * Asserts that the given XML contains the given attribute with the given script, in the
	 * escaping of the {@link ConfigurationWriter}.
	 */
	protected static void assertAttribute(String xml, String name, String script) {
		String attribute = attribute(name, script);
		assertTrue(xml, xml.contains(attribute) || xml.contains(attribute.replace(">", "&gt;")));
	}

	/**
	 * Asserts that the given XML contains the given script, as attribute value or as element
	 * content, in the escaping of the {@link ConfigurationWriter} or literally in a CDATA section.
	 */
	protected static void assertContainsScript(String xml, String script) {
		String text = xml.replace("&gt;", ">").replace("&lt;", "<").replace("&quot;", "\"").replace("&amp;", "&");
		assertTrue(xml, text.contains(script) || xml.contains(script));
	}

	/**
	 * Instantiates the given configuration.
	 */
	protected static <T> T instance(PolymorphicConfiguration<? extends T> config) {
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * Reads a configuration of the given type from the given XML with the given root tag.
	 */
	protected static <C extends ConfigurationItem> C read(String tag, Class<C> type, String xml)
			throws ConfigurationException {
		Map<String, ConfigurationDescriptor> descriptors =
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type));
		return type.cast(new ConfigurationReader(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, descriptors)
			.setSource(CharacterContents.newContent(xml)).read());
	}

	/**
	 * Writes the given configuration as XML with the given root tag.
	 */
	protected static String toXML(String tag, Class<? extends ConfigurationItem> type, ConfigurationItem config)
			throws Exception {
		StringWriter buffer = new StringWriter();
		try (ConfigurationWriter writer = new ConfigurationWriter(buffer)) {
			writer.write(tag, type, config);
		}
		return buffer.toString();
	}

}
