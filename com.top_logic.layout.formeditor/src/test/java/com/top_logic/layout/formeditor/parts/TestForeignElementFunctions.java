/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.formeditor.parts;

import java.io.StringWriter;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.ConfigurationError;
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
import com.top_logic.model.TLObject;

/**
 * Test of the functions configured in {@link ForeignObjects} and {@link ForeignAttributeDefinition}:
 * reading scripts of persisted form definitions, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestForeignElementFunctions extends AbstractSearchExpressionTest {

	private static final String FOREIGN_OBJECTS_TAG = "foreign-objects";

	private static final String FOREIGN_ATTRIBUTE_TAG = "attribute-reference";

	private static final String PERSON_TYPE = "tl.accounts:Person";

	private static final String ITEMS_SCRIPT = "model -> list($model)";

	private static final String LABEL_SCRIPT = "item -> 'Group ' + $item.get(`tl.accounts:Person#name`)";

	private static final String READ_ONLY_SCRIPT = "item -> model -> $item == $model";

	private static final String ITEM_SCRIPT = "account -> $account";

	private static final String UNKNOWN_CLASS = "com.top_logic.layout.formeditor.parts.NoSuchItemsProvider";

	/**
	 * {@link ForeignObjects.ItemsProvider} configured by its class name.
	 */
	public static class ModelOnly implements ForeignObjects.ItemsProvider {
		@Override
		public Collection<? extends TLObject> getItems(TLObject model) {
			return List.of(model);
		}
	}

	public void testScripts() throws ConfigurationException {
		ForeignObjects config = readForeignObjects(foreignObjects(
			attribute(ForeignObjects.ITEMS, ITEMS_SCRIPT)
				+ attribute(ForeignObjects.LABEL, LABEL_SCRIPT)
				+ attribute(ForeignObjects.READ_ONLY, READ_ONLY_SCRIPT)));
		Person root = root();

		assertEquals(List.of(root), List.copyOf(instance(config.getItems()).getItems(root)));
		assertEquals("Group " + root.getName(), instance(config.getLabel()).getLabel(root));
		ForeignObjects.ReadOnlyCondition readOnly = instance(config.getReadOnly());
		assertTrue(readOnly.isReadOnly(root, root));
		assertFalse(readOnly.isReadOnly(root, null));

		ForeignAttributeDefinition attribute = readForeignAttribute(attribute(ForeignAttributeDefinition.ITEM, ITEM_SCRIPT));
		assertSame(root, instance(attribute.getItem()).getItem(root));
		assertNull(instance(attribute.getItem()).getItem(null));
	}

	/**
	 * Script forms found in persisted form definitions: scripts without parameter, a lambda with
	 * fewer parameters than arguments, an empty label, and a script as element content.
	 */
	public void testPersistedScriptForms() throws ConfigurationException {
		Person root = root();
		ForeignObjects constant = readForeignObjects(foreignObjects(
			attribute(ForeignObjects.ITEMS, "all(`tl.accounts:Person`)")
				+ attribute(ForeignObjects.LABEL, "")
				+ attribute(ForeignObjects.READ_ONLY, "item -> $item.get(`tl.accounts:Person#name`) == '"
					+ root.getName() + "'")));
		assertTrue(instance(constant.getItems()).getItems(null).contains(root));
		assertNull("Empty label is no label.", constant.getLabel());
		assertTrue(instance(constant.getReadOnly()).isReadOnly(root, null));

		ForeignObjects element = readForeignObjects("<" + FOREIGN_OBJECTS_TAG
			+ attribute(ForeignObjects.ITEMS, ITEMS_SCRIPT) + attribute(ForeignObjects.TYPE, PERSON_TYPE) + ">"
			+ "<" + ForeignObjects.LABEL + ">item -> 'Element'</" + ForeignObjects.LABEL + ">"
			+ "</" + FOREIGN_OBJECTS_TAG + ">");
		assertEquals("Element", instance(element.getLabel()).getLabel(root));
	}

	public void testInstantiateProvider() throws ConfigurationException {
		ForeignObjects config = readForeignObjects(foreignObjects(
			attribute(ForeignObjects.ITEMS, ITEMS_SCRIPT)
				+ attribute(ForeignObjects.READ_ONLY, READ_ONLY_SCRIPT)));
		assertNotNull(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config));
	}

	public void testRoundTrip() throws Exception {
		ForeignObjects config = readForeignObjects(foreignObjects(
			attribute(ForeignObjects.ITEMS, ITEMS_SCRIPT)
				+ attribute(ForeignObjects.LABEL, LABEL_SCRIPT)
				+ attribute(ForeignObjects.READ_ONLY, READ_ONLY_SCRIPT)));
		String xml = toXML(FOREIGN_OBJECTS_TAG, ForeignObjects.class, config);
		assertAttribute(xml, ForeignObjects.ITEMS, ITEMS_SCRIPT);
		assertAttribute(xml, ForeignObjects.LABEL, LABEL_SCRIPT);
		assertAttribute(xml, ForeignObjects.READ_ONLY, READ_ONLY_SCRIPT);
		assertEquals(config, readForeignObjects(xml));

		ForeignAttributeDefinition attribute = readForeignAttribute(attribute(ForeignAttributeDefinition.ITEM, ITEM_SCRIPT));
		String attributeXML = toXML(FOREIGN_ATTRIBUTE_TAG, ForeignAttributeDefinition.class, attribute);
		assertAttribute(attributeXML, ForeignAttributeDefinition.ITEM, ITEM_SCRIPT);
		assertEquals(attribute, readForeignAttribute(attributeXML));
	}

	public void testJavaImplementation() throws Exception {
		ForeignObjects config =
			readForeignObjects(foreignObjects(attribute(ForeignObjects.ITEMS, ModelOnly.class.getName())));
		Person root = root();
		ForeignObjects.ItemsProvider items = instance(config.getItems());
		assertTrue(items instanceof ModelOnly);
		assertEquals(List.of(root), items.getItems(root));

		ForeignObjects copy = readForeignObjects(toXML(FOREIGN_OBJECTS_TAG, ForeignObjects.class, config));
		assertTrue(instance(copy.getItems()) instanceof ModelOnly);
	}

	public void testUnknownClass() {
		try {
			readForeignObjects(foreignObjects(attribute(ForeignObjects.ITEMS, UNKNOWN_CLASS)));
			fail("An unknown implementation class must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(UNKNOWN_CLASS));
		}
	}

	public void testInvalidScript() {
		try {
			readForeignObjects(foreignObjects(attribute(ForeignObjects.ITEMS, "model -> -> 1")));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	private static String foreignObjects(String attributes) {
		return "<" + FOREIGN_OBJECTS_TAG + attributes + attribute(ForeignObjects.TYPE, PERSON_TYPE) + "/>";
	}

	private static String attribute(String name, String value) {
		return " " + name + "=\"" + value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
			+ "\"";
	}

	/**
	 * Asserts that the given XML contains the given attribute with the given script, in the
	 * escaping of the {@link ConfigurationWriter}.
	 */
	private static void assertAttribute(String xml, String name, String script) {
		assertTrue(xml, xml.contains(attribute(name, script)) || xml.contains(attribute(name, script).replace(">", "&gt;")));
	}

	private static <T> T instance(PolymorphicConfiguration<? extends T> config) {
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	private static ForeignObjects readForeignObjects(String xml) throws ConfigurationException {
		return (ForeignObjects) read(FOREIGN_OBJECTS_TAG, ForeignObjects.class, xml);
	}

	private static ForeignAttributeDefinition readForeignAttribute(String attributes) throws ConfigurationException {
		String xml = attributes.startsWith("<") ? attributes
			: "<" + FOREIGN_ATTRIBUTE_TAG + attributes + attribute(ForeignAttributeDefinition.NAME_ATTRIBUTE, "name")
				+ attribute(ForeignAttributeDefinition.TYPE, PERSON_TYPE) + "/>";
		return (ForeignAttributeDefinition) read(FOREIGN_ATTRIBUTE_TAG, ForeignAttributeDefinition.class, xml);
	}

	private static ConfigurationItem read(String tag, Class<? extends ConfigurationItem> type, String xml)
			throws ConfigurationException {
		Map<String, ConfigurationDescriptor> descriptors =
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type));
		return new ConfigurationReader(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, descriptors)
			.setSource(CharacterContents.newContent(xml)).read();
	}

	private static String toXML(String tag, Class<? extends ConfigurationItem> type, ConfigurationItem config)
			throws Exception {
		StringWriter buffer = new StringWriter();
		try (ConfigurationWriter writer = new ConfigurationWriter(buffer)) {
			writer.write(tag, type, config);
		}
		return buffer.toString();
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
			ServiceTestSetup.createSetup(TestForeignElementFunctions.class, getModules()));
	}

}
