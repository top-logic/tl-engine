/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.view.list.DataListElement.Config;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the functions of a row configured in a {@link DataListElement}: reading scripts, writing
 * them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestDataListFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "data-list";

	private static final String GROUP_BY_SCRIPT = "r -> $r.get(`tl.accounts:Person#name`).subString(0, 1)";

	private static final String CSS_CLASS_SCRIPT = "t -> 'is-done'";

	private static final String NAME_SCRIPT = "m -> $m.get(`tl.accounts:Person#name`)";

	private static final String IMAGE_SCRIPT = "m -> if($m == null, null, 'css:bi bi-box')";

	private static final String TRAILING_SCRIPT = "c -> 3";

	private static final String LINE_SCRIPT = "c -> list('a', 'b').join(' ')";

	private static final String SELECTABLE_SCRIPT = "row -> name -> $row.get(`tl.accounts:Person#name`) != $name";

	/**
	 * {@link Config.RowValue} configured by its class name.
	 */
	public static class Constant implements Config.RowValue {
		@Override
		public Object getValue(TLObject row, Object... inputs) {
			return "constant";
		}
	}

	/**
	 * Class that does not implement {@link Config.RowValue}.
	 */
	public static class NoFunction {
		// Not a function.
	}

	public void testScripts() throws ConfigurationException {
		Config config = readAllFunctions();
		TLObject root = root();

		assertEquals("r", instance(config.getGroupBy()).getValue(root));
		assertEquals("is-done", instance(config.getRowCssClass()).getCssClass(root));
		assertEquals("root", instance(config.getLeading().getName()).getValue(root));
		ThemeImage image = instance(config.getLeading().getImage()).getImage(root);
		assertEquals("css:bi bi-box", image.toEncodedForm());
		assertNull(instance(config.getLeading().getImage()).getImage(null));
		assertEquals(3, ((Number) instance(config.getTrailing().getValue()).getValue(root)).intValue());
		assertEquals("a b", instance(config.getLines().getLines().get(0).getValue()).getValue(root));
		Config.RowCondition selectable = instance(config.getSelectable());
		assertTrue(selectable.test(root, "other"));
		assertFalse("The input follows the row.", selectable.test(root, "root"));
		assertNull("A line without value.", config.getLines().getLines().get(1).getValue());

		assertNotNull("The element instantiates its functions.", instance(config));
	}

	/**
	 * Script forms found in views: functions as attribute values and as element content.
	 */
	public void testElementContent() throws ConfigurationException {
		Config config = readList("", "<" + Config.GROUP_BY + "><![CDATA[" + GROUP_BY_SCRIPT + "]]></" + Config.GROUP_BY
			+ "><" + Config.ROW_CSS_CLASS + ">" + CSS_CLASS_SCRIPT + "</" + Config.ROW_CSS_CLASS + ">");
		assertEquals("r", instance(config.getGroupBy()).getValue(root()));
		assertEquals("is-done", instance(config.getRowCssClass()).getCssClass(root()));
	}

	public void testRoundTrip() throws Exception {
		Config config = readAllFunctions();
		String xml = toXML(TAG, Config.class, config);
		assertAttribute(xml, Config.GROUP_BY, GROUP_BY_SCRIPT);
		assertAttribute(xml, Config.ROW_CSS_CLASS, CSS_CLASS_SCRIPT);
		assertAttribute(xml, Config.SELECTABLE, SELECTABLE_SCRIPT);
		assertAttribute(xml, DataListElement.LeadingConfig.NAME, NAME_SCRIPT);
		assertAttribute(xml, DataListElement.LeadingConfig.IMAGE, IMAGE_SCRIPT);
		assertAttribute(xml, DataListElement.TrailingConfig.VALUE, TRAILING_SCRIPT);
		assertAttribute(xml, DataListElement.LineConfig.VALUE, LINE_SCRIPT);
		assertEquals(config, read(TAG, Config.class, xml));
	}

	/**
	 * A condition on the row alone ignores the inputs; no result is not fulfilled.
	 */
	public void testSelectable() throws ConfigurationException {
		assertTrue(instance(readSelectable("row -> true").getSelectable()).test(root(), "a", "b"));
		assertFalse(instance(readSelectable("row -> null").getSelectable()).test(root()));
		assertNull(readList("", "").getSelectable());
	}

	/**
	 * A function of the row alone ignores the values of the inputs passed after it.
	 */
	public void testFunctionsOfTheRowAlone() throws ConfigurationException {
		assertFunctions(readAllFunctions(), "r", "is-done", "root", "css:bi bi-box", "3", "a b", "a", "b");
	}

	/**
	 * Every function sees the values of the inputs after the row, in their order, and may leave out
	 * the last ones.
	 */
	public void testFunctionsOfTheInputs() throws ConfigurationException {
		String both = "row -> first -> second -> $row.get(`tl.accounts:Person#name`) + '-' + $first + '-' + $second";
		String image = "row -> first -> second -> 'css:bi bi-' + $first + $second";
		assertFunctions(readFunctions(both, both, both, image, both, both),
			"root-a-b", "root-a-b", "root-a-b", "css:bi bi-ab", "root-a-b", "root-a-b", "a", "b");

		String first = "row -> first -> $first";
		assertFunctions(readFunctions(first, first, first, "row -> first -> 'css:bi bi-' + $first", first, first),
			"a", "a", "a", "css:bi bi-a", "a", "a", "a", "b");
	}

	private void assertFunctions(Config config, String group, String cssClass, String name, String image,
			String trailing, String line, Object... inputs) throws ConfigurationException {
		TLObject root = root();
		assertEquals(group, instance(config.getGroupBy()).getValue(root, inputs));
		assertEquals(cssClass, instance(config.getRowCssClass()).getCssClass(root, inputs));
		assertEquals(name, instance(config.getLeading().getName()).getValue(root, inputs));
		assertEquals(image, instance(config.getLeading().getImage()).getImage(root, inputs).toEncodedForm());
		assertEquals(trailing, label(instance(config.getTrailing().getValue()).getValue(root, inputs)));
		assertEquals(line, instance(config.getLines().getLines().get(0).getValue()).getValue(root, inputs));
	}

	/** The text of a value, a number without fraction. */
	private static String label(Object value) {
		return value instanceof Number number ? String.valueOf(number.intValue()) : (String) value;
	}

	private static Config readSelectable(String script) throws ConfigurationException {
		return readList(attribute(Config.SELECTABLE, script), "");
	}

	public void testJavaImplementation() throws Exception {
		Config config = readList(attribute(Config.GROUP_BY, Constant.class.getName()), "");
		assertEquals("constant", instance(config.getGroupBy()).getValue(root()));

		Config copy = read(TAG, Config.class, toXML(TAG, Config.class, config));
		assertTrue(instance(copy.getGroupBy()) instanceof Constant);
	}

	public void testNonImplementingClass() {
		String className = NoFunction.class.getName();
		try {
			readList(attribute(Config.GROUP_BY, className), "");
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readList(attribute(Config.ROW_CSS_CLASS, "r -> -> 1"), "");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static Config readAllFunctions() throws ConfigurationException {
		return readFunctions(GROUP_BY_SCRIPT, CSS_CLASS_SCRIPT, NAME_SCRIPT, IMAGE_SCRIPT, TRAILING_SCRIPT,
			LINE_SCRIPT);
	}

	private static Config readFunctions(String groupBy, String cssClass, String name, String image, String trailing,
			String line) throws ConfigurationException {
		return readList(attribute(Config.GROUP_BY, groupBy) + attribute(Config.ROW_CSS_CLASS, cssClass)
			+ attribute(Config.SELECTABLE, SELECTABLE_SCRIPT),
			"<" + Config.LEADING
				+ attribute(DataListElement.LeadingConfig.NAME, name)
				+ attribute(DataListElement.LeadingConfig.IMAGE, image) + "/>"
				+ "<" + Config.TRAILING + attribute(DataListElement.TrailingConfig.VALUE, trailing) + "/>"
				+ "<" + Config.LINES + ">"
				+ "<line" + attribute(DataListElement.LineConfig.VALUE, line) + "/>"
				+ "<line" + attribute(DataListElement.LineConfig.ATTRIBUTE, "name") + "/>"
				+ "</" + Config.LINES + ">");
	}

	private static Config readList(String attributes, String content) throws ConfigurationException {
		return read(TAG, Config.class, "<" + TAG + attributes + ">"
			+ "<" + Config.ROWS + ">all(`tl.accounts:Person`)</" + Config.ROWS + ">"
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
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestDataListFunctions.class, getModules()));
	}

}
