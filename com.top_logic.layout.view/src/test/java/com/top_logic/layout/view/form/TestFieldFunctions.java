/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the functions configured for form fields: the {@link TLFreeEntry#getCreate() create
 * function} of free entry and the {@link TextInputControlProvider.Config#getSuggestions()
 * suggestions} of a text field. Reading scripts, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestFieldFunctions extends AbstractConfiguredFunctionTest {

	private static final String SUGGESTIONS_TAG = "text-input";

	private static final String CREATE_SCRIPT = "text -> self -> $text + '!'";

	private static final String SUGGESTIONS_SCRIPT = "self -> text -> caret -> if($self == null, [$text + $caret], [$self])";

	/**
	 * {@link TLFreeEntry.ValueCreator} configured by its class name.
	 */
	public static class UpperCase implements TLFreeEntry.ValueCreator {
		@Override
		public Object createValue(String text, TLObject self) {
			return text.toUpperCase();
		}
	}

	/**
	 * {@link TextInputControlProvider.Config.SuggestionFunction} configured by its class name.
	 */
	public static class Echo implements TextInputControlProvider.Config.SuggestionFunction {
		@Override
		public List<?> getSuggestions(TLObject self, String text, int caret) {
			return List.of(text);
		}
	}

	/**
	 * Class that implements none of the function interfaces.
	 */
	public static class NoFunction {
		// Not a function.
	}

	public void testCreateScript() throws ConfigurationException {
		TLFreeEntry config = readFreeEntry(attribute(TLFreeEntry.CREATE, CREATE_SCRIPT));
		assertEquals("abc!", instance(config.getCreate()).createValue("abc", null));
	}

	/**
	 * Script forms found in model definitions: a function creating a new transient object, a
	 * function without result, and the annotation without function.
	 */
	public void testCreateForms() throws ConfigurationException {
		TLFreeEntry nothing = readFreeEntry(attribute(TLFreeEntry.CREATE, "text -> self -> null"));
		assertNull(instance(nothing.getCreate()).createValue("abc", root()));

		TLFreeEntry newObject = readFreeEntry(attribute(TLFreeEntry.CREATE,
			"text -> self -> new(`tl.accounts:Person`, transient: true)..set(`tl.accounts:Person#name`, $text)"));
		Object created = instance(newObject.getCreate()).createValue("transient-account", null);
		assertTrue(String.valueOf(created), created instanceof TLObject);
		assertEquals("transient-account", ((TLObject) created).tValueByName("name"));

		assertNull(readFreeEntry("").getCreate());
	}

	public void testSuggestionsScript() throws ConfigurationException {
		TextInputControlProvider.Config config =
			readTextInput(attribute(TextInputControlProvider.Config.SUGGESTIONS, SUGGESTIONS_SCRIPT), "");
		TextInputControlProvider.Config.SuggestionFunction suggestions = instance(config.getSuggestions());
		assertEquals(List.of("ab1"), suggestions.getSuggestions(null, "ab", 1));
		assertEquals(List.of(root()), suggestions.getSuggestions(root(), "ab", 1));
		assertNotNull(instance(config));
	}

	/**
	 * Script forms found in views: a function as element content returning dictionaries, and a
	 * function calling a function of TL-Script.
	 */
	public void testSuggestionsForms() throws Exception {
		TextInputControlProvider.Config dictionaries = readTextInput("", "<"
			+ TextInputControlProvider.Config.SUGGESTIONS + "><![CDATA[self -> text -> caret -> {\n"
			+ "  [{\"label\": \"Kitchen\", \"text\": \"@Kitchen\", \"from\": 0, \"to\": $caret}]\n"
			+ "}]]></" + TextInputControlProvider.Config.SUGGESTIONS + ">");
		List<?> entries = instance(dictionaries.getSuggestions()).getSuggestions(null, "@K", 2);
		assertEquals(1, entries.size());
		assertTrue(String.valueOf(entries), entries.get(0) instanceof Map<?, ?>);

		String sqlScript = "self -> text -> caret -> sqlTableSuggestions($text, $caret)";
		TextInputControlProvider.Config sql =
			readTextInput(attribute(TextInputControlProvider.Config.SUGGESTIONS, sqlScript), "");
		assertAttribute(toXML(SUGGESTIONS_TAG, TextInputControlProvider.Config.class, sql),
			TextInputControlProvider.Config.SUGGESTIONS, sqlScript);
	}

	public void testRoundTrip() throws Exception {
		TLFreeEntry freeEntry = readFreeEntry(attribute(TLFreeEntry.CREATE, CREATE_SCRIPT));
		String freeEntryXML = toXML(TLFreeEntry.TAG_NAME, TLFreeEntry.class, freeEntry);
		assertAttribute(freeEntryXML, TLFreeEntry.CREATE, CREATE_SCRIPT);
		assertEquals(freeEntry, read(TLFreeEntry.TAG_NAME, TLFreeEntry.class, freeEntryXML));

		TextInputControlProvider.Config textInput =
			readTextInput(attribute(TextInputControlProvider.Config.SUGGESTIONS, SUGGESTIONS_SCRIPT), "");
		String textInputXML = toXML(SUGGESTIONS_TAG, TextInputControlProvider.Config.class, textInput);
		assertAttribute(textInputXML, TextInputControlProvider.Config.SUGGESTIONS, SUGGESTIONS_SCRIPT);
		assertEquals(textInput, read(SUGGESTIONS_TAG, TextInputControlProvider.Config.class, textInputXML));
	}

	public void testJavaImplementation() throws Exception {
		TLFreeEntry freeEntry = readFreeEntry(attribute(TLFreeEntry.CREATE, UpperCase.class.getName()));
		assertEquals("ABC", instance(freeEntry.getCreate()).createValue("abc", null));
		TLFreeEntry freeEntryCopy =
			read(TLFreeEntry.TAG_NAME, TLFreeEntry.class, toXML(TLFreeEntry.TAG_NAME, TLFreeEntry.class, freeEntry));
		assertTrue(instance(freeEntryCopy.getCreate()) instanceof UpperCase);

		TextInputControlProvider.Config textInput =
			readTextInput(attribute(TextInputControlProvider.Config.SUGGESTIONS, Echo.class.getName()), "");
		assertEquals(List.of("ab"), instance(textInput.getSuggestions()).getSuggestions(null, "ab", 1));
		TextInputControlProvider.Config textInputCopy = read(SUGGESTIONS_TAG, TextInputControlProvider.Config.class,
			toXML(SUGGESTIONS_TAG, TextInputControlProvider.Config.class, textInput));
		assertTrue(instance(textInputCopy.getSuggestions()) instanceof Echo);
	}

	public void testNonImplementingClass() {
		String className = NoFunction.class.getName();
		try {
			readFreeEntry(attribute(TLFreeEntry.CREATE, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
		try {
			readTextInput(attribute(TextInputControlProvider.Config.SUGGESTIONS, className), "");
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readFreeEntry(attribute(TLFreeEntry.CREATE, "text -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
		try {
			readTextInput(attribute(TextInputControlProvider.Config.SUGGESTIONS, "self -> -> 1"), "");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static TLFreeEntry readFreeEntry(String attributes) throws ConfigurationException {
		return read(TLFreeEntry.TAG_NAME, TLFreeEntry.class, "<" + TLFreeEntry.TAG_NAME + attributes + "/>");
	}

	private static TextInputControlProvider.Config readTextInput(String attributes, String content)
			throws ConfigurationException {
		return read(SUGGESTIONS_TAG, TextInputControlProvider.Config.class,
			"<" + SUGGESTIONS_TAG + attributes + ">" + content + "</" + SUGGESTIONS_TAG + ">");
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
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestFieldFunctions.class, getModules()));
	}

}
