/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.formeditor.parts;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.formeditor.parts.template.LinkDefinition;
import com.top_logic.layout.formeditor.parts.template.UIAction;
import com.top_logic.layout.formeditor.parts.template.UICallback;
import com.top_logic.layout.formeditor.parts.template.ValueComputation;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of the functions configured in {@link FormTableDefinition} and in the template variables
 * {@link ValueComputation}, {@link LinkDefinition}, {@link UIAction} and {@link UICallback}:
 * reading scripts in the forms used by persisted form definitions, writing them back, and Java
 * implementations.
 */
@SuppressWarnings("javadoc")
public class TestFormTableAndTemplateFunctions extends AbstractConfiguredFunctionTest {

	private static final String FORM_TABLE_TAG = "formTable";

	private static final String VALUE_COMPUTATION_TAG = "value-computation";

	private static final String LINK_DEFINITION_TAG = "link-definition";

	private static final String UI_ACTION_TAG = "ui-action";

	private static final String UI_CALLBACK_TAG = "ui-callback";

	private static final String PERSON_TYPE = "tl.accounts:Person";

	private static final String NAME_ATTRIBUTE = "name";

	private static final String VARIABLE_NAME = "v";

	private static final String ROWS_SCRIPT = "x -> list($x)";

	private static final String DYNAMIC_LABEL_SCRIPT = "model -> label -> 'Table of ' + $model.get(`tl.accounts:Person#name`)";

	private static final String FUNCTION_SCRIPT = "t -> $t.get(`tl.accounts:Person#name`)";

	private static final String TARGET_SCRIPT = "model -> list($model, $model)";

	private static final String CALLBACK_SCRIPT = "model -> args -> $model.set(`tl.accounts:Person#name`, $args[1])";

	/**
	 * {@link FormTableDefinition.RowsProvider} configured by its class name.
	 */
	public static class ModelRow implements FormTableDefinition.RowsProvider {
		@Override
		public List<? extends TLObject> getRows(TLObject model) {
			return List.of(model);
		}
	}

	/**
	 * {@link ValueComputation.Config.ValueFunction}, which is no
	 * {@link FormTableDefinition.RowsProvider}.
	 */
	public static class Constant implements ValueComputation.Config.ValueFunction {
		@Override
		public Object compute(Object model) {
			return "constant";
		}
	}

	/**
	 * {@link UICallback.Config.CallbackAction} recording its last call.
	 */
	public static class Recording implements UICallback.Config.CallbackAction {

		static Object _lastArguments;

		@Override
		public void execute(Object model, Object arguments) {
			_lastArguments = arguments;
		}
	}

	public void testFormTable() throws ConfigurationException {
		Person root = root();
		FormTableDefinition config = readFormTable(formTable(
			attribute(FormTableDefinition.ROWS, ROWS_SCRIPT) + attribute(FormTableDefinition.DYNAMIC_LABEL, DYNAMIC_LABEL_SCRIPT)));
		assertEquals(List.of(root), instance(config.getRows()).getRows(root));
		assertEquals(ResKey.text("Table of " + root.getName()),
			instance(config.getDynamicLabel()).getLabel(root, null));
		assertNotNull("Provider instantiates its functions.", instance(config));
	}

	/**
	 * A dynamic label returning the static label keeps the {@link ResKey}.
	 */
	public void testDynamicLabelResKey() throws ConfigurationException {
		FormTableDefinition config = readFormTable(formTable(
			attribute(FormTableDefinition.ROWS, ROWS_SCRIPT)
				+ attribute(FormTableDefinition.DYNAMIC_LABEL, "model -> label -> $label")));
		ResKey label = I18NConstants.FOREIGN_OBJECTS_LABEL;
		assertSame(label, instance(config.getDynamicLabel()).getLabel(root(), label));
	}

	/**
	 * Script forms found in persisted form tables: a lambda without spaces, and a script as element
	 * content.
	 */
	public void testPersistedFormTableForms() throws ConfigurationException {
		Person root = root();
		FormTableDefinition compact = readFormTable(formTable(attribute(FormTableDefinition.ROWS, "x->list($x)")));
		assertEquals(List.of(root), instance(compact.getRows()).getRows(root));
		assertNull(compact.getDynamicLabel());

		FormTableDefinition element = readFormTable("<" + FORM_TABLE_TAG + attribute(FormTableDefinition.TYPE, PERSON_TYPE)
			+ "><" + FormTableDefinition.ROWS + ">" + ROWS_SCRIPT + "</" + FormTableDefinition.ROWS + "></"
			+ FORM_TABLE_TAG + ">");
		assertEquals(List.of(root), instance(element.getRows()).getRows(root));
	}

	public void testValueComputation() throws ConfigurationException {
		Person root = root();
		ValueComputation.Config attribute = read(VALUE_COMPUTATION_TAG, ValueComputation.Config.class,
			variable(VALUE_COMPUTATION_TAG, attribute(ValueComputation.Config.FUNCTION, FUNCTION_SCRIPT)));
		assertEquals(root.getName(), instance(attribute).eval(null, null, root));

		// A multi-line script as element content, as in HTML templates.
		ValueComputation.Config element = read(VALUE_COMPUTATION_TAG, ValueComputation.Config.class,
			"<" + VALUE_COMPUTATION_TAG + attribute(ValueComputation.Config.NAME, VARIABLE_NAME) + "><"
				+ ValueComputation.Config.FUNCTION + "><![CDATA[t -> switch ($t.get(`tl.accounts:Person#name`)) {\n"
				+ "  '" + root.getName() + "': \"#FFCC00\";\n"
				+ "  default: \"#0000FF\";\n"
				+ "}]]></" + ValueComputation.Config.FUNCTION + "></" + VALUE_COMPUTATION_TAG + ">");
		assertEquals("#FFCC00", instance(element).eval(null, null, root));
	}

	public void testClickTargets() throws ConfigurationException {
		Person root = root();
		LinkDefinition.Config link = read(LINK_DEFINITION_TAG, LinkDefinition.Config.class,
			variable(LINK_DEFINITION_TAG, attribute(LinkDefinition.Config.TARGET_OBJECT, TARGET_SCRIPT)));
		assertEquals(List.of(root, root), instance(link.getTargetObject()).getTarget(root));
		assertNotNull(instance(link));

		LinkDefinition.Config defaultLink =
			read(LINK_DEFINITION_TAG, LinkDefinition.Config.class, variable(LINK_DEFINITION_TAG, ""));
		assertNull(defaultLink.getTargetObject());
		assertNotNull(instance(defaultLink));

		UIAction.Config action = read(UI_ACTION_TAG, UIAction.Config.class,
			variable(UI_ACTION_TAG, attribute(UIAction.Config.TARGET_OBJECT, TARGET_SCRIPT)));
		assertEquals(List.of(root, root), instance(action.getTargetObject()).getTarget(root));
		assertNotNull(instance(action));
	}

	public void testCallback() throws ConfigurationException {
		TLObject model = TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType(PERSON_TYPE));
		UICallback.Config attribute = read(UI_CALLBACK_TAG, UICallback.Config.class,
			variable(UI_CALLBACK_TAG, attribute(UICallback.Config.ACTION, CALLBACK_SCRIPT)));
		instance(attribute.getAction()).execute(model, List.of("first", "second"));
		assertEquals("second", model.tValueByName(NAME_ATTRIBUTE));
		assertNotNull(instance(attribute));

		// A lambda with fewer parameters than arguments, as in HTML templates.
		UICallback.Config single = read(UI_CALLBACK_TAG, UICallback.Config.class,
			variable(UI_CALLBACK_TAG,
				attribute(UICallback.Config.ACTION, "m -> $m.set(`tl.accounts:Person#name`, 'single')")));
		instance(single.getAction()).execute(model, List.of("ignored"));
		assertEquals("single", model.tValueByName(NAME_ATTRIBUTE));

		// A multi-line script with two parameters as element content.
		UICallback.Config element = read(UI_CALLBACK_TAG, UICallback.Config.class,
			"<" + UI_CALLBACK_TAG + attribute(UICallback.Config.NAME, VARIABLE_NAME) + "><" + UICallback.Config.ACTION
				+ "><![CDATA[m -> args -> {\n    n = $args[0];\n    $m.set(`tl.accounts:Person#name`, $n)\n}]]></"
				+ UICallback.Config.ACTION + "></" + UI_CALLBACK_TAG + ">");
		instance(element.getAction()).execute(model, List.of("element"));
		assertEquals("element", model.tValueByName(NAME_ATTRIBUTE));
	}

	public void testRoundTrip() throws Exception {
		FormTableDefinition table = readFormTable(formTable(
			attribute(FormTableDefinition.ROWS, ROWS_SCRIPT) + attribute(FormTableDefinition.DYNAMIC_LABEL, DYNAMIC_LABEL_SCRIPT)));
		String tableXML = toXML(FORM_TABLE_TAG, FormTableDefinition.class, table);
		assertAttribute(tableXML, FormTableDefinition.ROWS, ROWS_SCRIPT);
		assertAttribute(tableXML, FormTableDefinition.DYNAMIC_LABEL, DYNAMIC_LABEL_SCRIPT);
		assertEquals(table, readFormTable(tableXML));

		assertVariableRoundTrip(VALUE_COMPUTATION_TAG, ValueComputation.Config.class, ValueComputation.Config.FUNCTION,
			FUNCTION_SCRIPT);
		assertVariableRoundTrip(LINK_DEFINITION_TAG, LinkDefinition.Config.class, LinkDefinition.Config.TARGET_OBJECT,
			TARGET_SCRIPT);
		assertVariableRoundTrip(UI_ACTION_TAG, UIAction.Config.class, UIAction.Config.TARGET_OBJECT, TARGET_SCRIPT);
		assertVariableRoundTrip(UI_CALLBACK_TAG, UICallback.Config.class, UICallback.Config.ACTION, CALLBACK_SCRIPT);
	}

	public void testJavaImplementation() throws Exception {
		Person root = root();
		FormTableDefinition table =
			readFormTable(formTable(attribute(FormTableDefinition.ROWS, ModelRow.class.getName())));
		assertTrue(instance(table.getRows()) instanceof ModelRow);
		assertEquals(List.of(root), instance(table.getRows()).getRows(root));
		FormTableDefinition copy = readFormTable(toXML(FORM_TABLE_TAG, FormTableDefinition.class, table));
		assertTrue(instance(copy.getRows()) instanceof ModelRow);

		ValueComputation.Config computation = read(VALUE_COMPUTATION_TAG, ValueComputation.Config.class,
			variable(VALUE_COMPUTATION_TAG, attribute(ValueComputation.Config.FUNCTION, Constant.class.getName())));
		assertEquals("constant", instance(computation).eval(null, null, root));

		UICallback.Config callback = read(UI_CALLBACK_TAG, UICallback.Config.class,
			variable(UI_CALLBACK_TAG, attribute(UICallback.Config.ACTION, Recording.class.getName())));
		List<String> arguments = List.of("a");
		instance(callback.getAction()).execute(root, arguments);
		assertSame(arguments, Recording._lastArguments);
	}

	public void testNotImplementingClass() {
		try {
			readFormTable(formTable(attribute(FormTableDefinition.ROWS, Constant.class.getName())));
			fail("A class not implementing the rows interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(Constant.class.getName()));
		}
	}

	public void testInvalidScript() {
		try {
			read(VALUE_COMPUTATION_TAG, ValueComputation.Config.class,
				variable(VALUE_COMPUTATION_TAG, attribute(ValueComputation.Config.FUNCTION, "t -> -> 1")));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static <C extends ConfigurationItem> void assertVariableRoundTrip(String tag,
			Class<C> type, String property, String script) throws Exception {
		C config = read(tag, type, variable(tag, attribute(property, script)));
		String xml = toXML(tag, type, config);
		assertAttribute(xml, property, script);
		assertEquals(config, read(tag, type, xml));
	}

	private static String formTable(String attributes) {
		return "<" + FORM_TABLE_TAG + attributes + attribute(FormTableDefinition.TYPE, PERSON_TYPE) + "/>";
	}

	private static String variable(String tag, String attributes) {
		return "<" + tag + attribute(ValueComputation.Config.NAME, VARIABLE_NAME) + attributes + "/>";
	}

	private static FormTableDefinition readFormTable(String xml) throws ConfigurationException {
		return read(FORM_TABLE_TAG, FormTableDefinition.class, xml);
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
			ServiceTestSetup.createSetup(TestFormTableAndTemplateFunctions.class, getModules()));
	}

}
