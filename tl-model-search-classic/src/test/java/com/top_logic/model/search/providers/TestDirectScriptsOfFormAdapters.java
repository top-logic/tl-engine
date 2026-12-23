/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.element.layout.formeditor.definition.GroupDefinition;
import com.top_logic.element.layout.instances.export.CustomResolver;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.layout.form.values.edit.EditorFactory;
import com.top_logic.layout.form.values.edit.initializer.InitializerIndex;
import com.top_logic.layout.table.model.ColumnBaseConfig;
import com.top_logic.layout.table.model.ColumnConfig;
import com.top_logic.model.annotate.ui.TLColumnInfo;
import com.top_logic.model.form.definition.FormDefinition;
import com.top_logic.model.instance.annotation.TLInstanceResolver;
import com.top_logic.model.instance.importer.resolver.InstanceResolver;
import com.top_logic.model.instance.importer.schema.ObjectsConf;
import com.top_logic.model.search.script.ScriptImplementation;
import com.top_logic.tool.execution.service.ConfiguredApprovalRule;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.config.script.MethodProperty;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.config.annotation.TLOptions;
import com.top_logic.layout.Accessor;
import com.top_logic.layout.table.model.WithColumnCssClasses;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.annotate.TLConstraints;
import com.top_logic.model.annotate.TLDynamicVisibility;
import com.top_logic.model.annotate.ui.CssClassProvider;
import com.top_logic.model.annotate.ui.TLCssClass;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.annotate.util.ConstraintCheck.ConstraintType;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.script.ScriptImplementationType;
import com.top_logic.model.util.Pointer;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.SecurityObjectProvider;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.error.TopLogicException;

/**
 * Test that the interfaces of form and security related script adapters are implemented by a
 * TL-Script directly, with the result of the adapter.
 */
@SuppressWarnings("javadoc")
public class TestDirectScriptsOfFormAdapters extends AbstractSearchExpressionTest {

	private static final String TYPE = "TestSearchExpression:A";

	private static final String NAME = "name";

	private static final String STR = "str";

	private static final String INT = "int";

	private static final String CONSTRAINTS_TAG = "constraints";

	private static final String VISIBILITY_TAG = "dynamic-visibility";

	private static final String CSS_TAG = "css-class";

	private static final String USES_TAG = "uses";

	/**
	 * Configuration with properties of interfaces whose shipped properties have a format of their
	 * own.
	 */
	public interface Uses extends ConfigurationItem {
		@Name("security-object")
		PolymorphicConfiguration<? extends SecurityObjectProvider> getSecurityObject();

		@Name("accessor")
		PolymorphicConfiguration<? extends Accessor<Object>> getAccessor();
	}

	public void testAcceptance() {
		assertAcceptsScript(true, TLConstraints.class, "constraints");
		assertAcceptsScript(true, TLDynamicVisibility.class, "mode-selector");
		assertAcceptsScript(true, TLCssClass.class, "dynamic-css-class");
		assertAcceptsScript(false, WithColumnCssClasses.class, "cssClassProvider");
		for (Class<? extends ConfigurationItem> column : List.of(TLColumnInfo.class, ColumnConfig.class)) {
			assertAcceptsScript(false, column, ColumnBaseConfig.HEAD_CONTROL_PROVIDER);
			assertAcceptsScript(false, column, ColumnBaseConfig.CONTROL_PROVIDER);
			assertAcceptsScript(false, column, ColumnBaseConfig.EDIT_CONTROL_PROVIDER);
			assertAcceptsScript(false, column, ColumnBaseConfig.CELL_RENDERER);
			assertAcceptsScript(false, column, ColumnBaseConfig.FIELD_PROVIDER);
			assertAcceptsScript(false, column, ColumnBaseConfig.FILTER_PROVIDER);
			assertAcceptsScript(false, column, ColumnBaseConfig.CONFIGURATORS);
		}
		assertAcceptsScript(false, FormDefinition.class, "content");
		assertAcceptsScript(false, TLOptions.class, "generator");
		assertAcceptsScript(true, GroupDefinition.class, "dynamicVisibility");
		assertAcceptsScript(true, ColumnBaseConfig.class, ColumnBaseConfig.ACCESSOR);
		assertAcceptsScript(true, TLInstanceResolver.class, "impl");
		assertAcceptsScript(true, CustomResolver.Config.class, "resolver");
		assertAcceptsScript(true, ObjectsConf.ResolverDef.class, ObjectsConf.ResolverDef.IMPL);
	}

	private static void assertAcceptsScript(boolean expected, Class<? extends ConfigurationItem> type,
			String propertyName) {
		PropertyDescriptor property = TypedConfiguration.getConfigurationDescriptor(type).getProperty(propertyName);
		assertNotNull(propertyName, property);
		assertEquals(propertyName, expected, ScriptImplementations.acceptsScript(property));
	}

	public void testConstraintCheck() throws Exception {
		ConstraintCheck direct = constraint("<constraint check=\"object -> attribute -> $object.get($attribute)\"/>");
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		ConstraintCheck adapter = constraint("<constraint-by-expression check=\"value -> object -> $value\"/>");
		assertTrue(adapter instanceof ConstraintCheckByExpression);
		assertSame(ConstraintType.ERROR, direct.type());

		assertNull(direct.check(newA(null), part(STR)));
		assertEquals(ResKey.text("failed"), direct.check(newA("failed"), part(STR)));
		assertEquals(adapter.check(newA("failed"), part(STR)), direct.check(newA("failed"), part(STR)));

		for (String result : new String[] { "null", "true", "false", "42", "'text'", "#('A'@en, 'B'@de)" }) {
			ConstraintCheck directResult = constraint("<constraint check=\"object -> attribute -> " + result + "\"/>");
			ConstraintCheck adapterResult =
				constraint("<constraint-by-expression check=\"value -> object -> " + result + "\"/>");
			assertEquals(result, adapterResult.check(newA("x"), part(STR)), directResult.check(newA("x"), part(STR)));
		}
		assertNull(constraint("<constraint check=\"true\"/>").check(newA("x"), part(STR)));
		assertNotNull(constraint("<constraint check=\"false\"/>").check(newA("x"), part(STR)));
	}

	public void testConstraintCheckType() throws Exception {
		ConstraintCheck warning = constraint("<constraint type=\"warning\" check=\"object -> attribute -> null\"/>");
		assertSame(ConstraintType.WARNING, warning.type());
	}

	public void testConstraintCheckWithoutSecurity() throws Exception {
		ScriptImplementationType type = ScriptImplementationType.of(ConstraintCheck.class);
		MethodProperty check = type.getFunctionalMethod();
		assertEquals("check", check.getMethod().getName());
		assertTrue(check.isWithoutSecurity());
		assertEquals("Tracing and the type are no scripts.", 1,
			type.getMethods().stream().filter(method -> !type.isValue(method)).count());
	}

	public void testConstraintCheckArity() {
		try {
			constraint("<constraint check=\"value -> object -> attribute -> null\"/>");
			fail("More parameters than arguments.");
		} catch (Throwable ex) {
			assertMessage(ex, "Expected parameters: (object, attribute)");
		}
	}

	/**
	 * The default tracing of a script reports what the tracer of the adapter reports.
	 */
	public void testConstraintCheckTracing() throws Exception {
		assertSameConstraintTrace("$object.get(`TestSearchExpression:A#int`) == null",
			"$object.get(`TestSearchExpression:A#int`) == null");
		assertSameConstraintTrace("$value == 'a' ? $object.get(`TestSearchExpression:A#int`) : null",
			"$object.get($attribute) == 'a' ? $object.get(`TestSearchExpression:A#int`) : null");
		assertSameConstraintTrace("$value == 'b' ? null : $object.get(`TestSearchExpression:A#double`)",
			"$object.get($attribute) == 'b' ? null : $object.get(`TestSearchExpression:A#double`)");
		// The value of the referenced object is read from its overlay.
		assertSameConstraintTrace(
			"$object.get(`TestSearchExpression:A#other`).get(`TestSearchExpression:A#str`) == $value ? $object.get(`TestSearchExpression:A#int`) : null",
			"$object.get(`TestSearchExpression:A#other`).get(`TestSearchExpression:A#str`) == $object.get($attribute) ? $object.get(`TestSearchExpression:A#int`) : null");
		assertSameConstraintTrace(
			"all(`TestSearchExpression:A`).filter(x -> $x.get(`TestSearchExpression:A#str`) == $value).size() > $object.get(`TestSearchExpression:A#int`)",
			"all(`TestSearchExpression:A`).filter(x -> $x.get(`TestSearchExpression:A#str`) == $object.get($attribute)).size() > $object.get(`TestSearchExpression:A#int`)");
	}

	private void assertSameConstraintTrace(String adapterBody, String directBody) throws Exception {
		ConstraintCheck direct = constraint("<constraint><check><![CDATA[object -> attribute -> " + directBody
			+ "]]></check></constraint>");
		ConstraintCheck adapter = constraint("<constraint-by-expression><check><![CDATA[value -> object -> "
			+ adapterBody + "]]></check></constraint-by-expression>");

		// The checked object is the overlay of the edited object, it refers to an object that is
		// edited, too.
		TLObject checked = newA("a");
		checked.tUpdateByName(INT, Integer.valueOf(1));
		TLObject other = newA("b");
		TLObject otherOverlay = newA("a");
		checked.tUpdateByName("other", other);

		for (OverlayLookup overlays : new OverlayLookup[] { null, lookup(other, otherOverlay) }) {
			Set<Pointer> expected = new HashSet<>();
			adapter.traceDependencies(checked, part(STR), expected::add, overlays);
			Set<Pointer> actual = new HashSet<>();
			direct.traceDependencies(checked, part(STR), actual::add, overlays);

			assertFalse(directBody, expected.isEmpty());
			// The script reads the checked value itself.
			expected.add(Pointer.create(checked, part(STR)));
			actual.add(Pointer.create(checked, part(STR)));
			assertEquals(directBody, expected, actual);
		}
	}

	private static OverlayLookup lookup(TLObject base, TLObject overlay) {
		return new OverlayLookup() {
			@Override
			public TLObject getExistingOverlay(TLObject object) {
				return object == base ? overlay : null;
			}

			@Override
			public Iterable<? extends TLObject> getOverlays() {
				return List.of(overlay);
			}
		};
	}

	private ConstraintCheck constraint(String entry) throws Exception {
		TLConstraints config =
			read(TLConstraints.class, CONSTRAINTS_TAG, "<" + CONSTRAINTS_TAG + ">" + entry + "</" + CONSTRAINTS_TAG + ">");
		return TypedConfigUtil.createInstance(config.getConstraints().get(0));
	}

	public void testModeSelector() throws Exception {
		ModeSelector direct = selector("<" + VISIBILITY_TAG
			+ " mode-selector=\"object -> attribute -> editMode -> $editMode ? $object.get(`TestSearchExpression:A#str`) : $attribute == null\"/>");
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		ModeSelector adapter = selector("<" + VISIBILITY_TAG + "><mode-selector class=\"" + ModeSelectorByExpression.class.getName()
			+ "\" function=\"object -> editMode -> $editMode ? $object.get(`TestSearchExpression:A#str`) : false\"/></"
			+ VISIBILITY_TAG + ">");
		assertTrue(adapter instanceof ModeSelectorByExpression);

		for (String mode : new String[] { null, "hidden", "READ-ONLY", "mandatory" }) {
			TLObject object = newA(mode);
			assertEquals(mode, adapter.getMode(object, part(NAME), true), direct.getMode(object, part(NAME), true));
			assertEquals(mode, adapter.getMode(object, part(NAME), false), direct.getMode(object, part(NAME), false));
		}
		assertSame(FormVisibility.DEFAULT, direct.getMode(newA(null), part(NAME), true));
		assertSame(FormVisibility.HIDDEN, direct.getMode(newA(null), part(NAME), false));
		assertSame(FormVisibility.READ_ONLY, direct.getMode(newA("Read-Only"), part(NAME), true));
		assertSame(FormVisibility.EDITABLE, selector("<" + VISIBILITY_TAG + " mode-selector=\"object -> true\"/>")
			.getMode(newA(null), part(NAME), true));

		try {
			direct.getMode(newA("no mode"), part(NAME), true);
			fail("No mode.");
		} catch (TopLogicException ex) {
			assertMessage(ex, "no mode");
		}
	}

	public void testModeSelectorArity() {
		try {
			selector("<" + VISIBILITY_TAG + " mode-selector=\"object -> attribute -> editMode -> x -> true\"/>");
			fail("More parameters than arguments.");
		} catch (Throwable ex) {
			assertMessage(ex, "Expected parameters: (object, attribute, editMode)");
		}
	}

	/**
	 * The default tracing of a script reports what the tracer of the adapter reports.
	 */
	public void testModeSelectorTracing() throws Exception {
		ModeSelector direct = selector("<" + VISIBILITY_TAG
			+ " mode-selector=\"object -> attribute -> editMode -> if($editMode, $object.get(`TestSearchExpression:A#str`), $object.get(`TestSearchExpression:A#int`)) != null\"/>");
		ModeSelector adapter = selector("<" + VISIBILITY_TAG + "><mode-selector class=\"" + ModeSelectorByExpression.class.getName()
			+ "\" function=\"object -> editMode -> if($editMode, $object.get(`TestSearchExpression:A#str`), $object.get(`TestSearchExpression:A#int`)) != null\"/></"
			+ VISIBILITY_TAG + ">");

		TLObject base = newA("a");
		TLObject overlay = newA(null);
		overlay.tUpdateByName(INT, Integer.valueOf(2));
		for (OverlayLookup overlays : new OverlayLookup[] { null, lookup(base, overlay) }) {
			for (boolean editMode : new boolean[] { true, false }) {
				Set<Pointer> expected = new HashSet<>();
				adapter.traceDependencies(base, part(NAME), editMode, expected::add, overlays);
				Set<Pointer> actual = new HashSet<>();
				direct.traceDependencies(base, part(NAME), editMode, actual::add, overlays);
				assertFalse(expected.isEmpty());
				assertEquals(expected, actual);
			}
		}
	}

	private ModeSelector selector(String xml) throws Exception {
		return TypedConfigUtil.createInstance(read(TLDynamicVisibility.class, VISIBILITY_TAG, xml).getModeSelector());
	}

	public void testCssClassProvider() throws Exception {
		CssClassProvider direct = cssClass("<" + CSS_TAG
			+ " dynamic-css-class=\"object -> attribute -> value -> $attribute == null ? null : $value\"/>");
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		CssClassProvider adapter = cssClass(
			"<" + CSS_TAG + "><cell-class-by-expression css-classes=\"value -> $value\"/></" + CSS_TAG + ">");
		assertTrue(adapter instanceof CellClassProviderByExpression);

		for (Object value : new Object[] { null, "", "tl-info", List.of("tl-info", "", "tl-lighter"), List.of() }) {
			assertEquals(String.valueOf(value), adapter.getCssClass(null, part(STR), value),
				direct.getCssClass(null, part(STR), value));
		}
		assertEquals("tl-info tl-lighter", direct.getCssClass(null, part(STR), List.of("tl-info", "tl-lighter")));
		assertNull(direct.getCssClass(null, part(STR), ""));
		assertNull("The attribute is passed.", direct.getCssClass(null, null, "tl-info"));
	}

	private CssClassProvider cssClass(String xml) throws Exception {
		return TypedConfigUtil.createInstance(read(TLCssClass.class, CSS_TAG, xml).getDynamicCssClass());
	}

	/**
	 * The script option of a property is offered whatever classifiers the property accepts, an
	 * adapter classified for another use is not.
	 */
	public void testOptionsWithClassifiers() {
		List<Object> cssOptions = options(TLCssClass.class, "dynamic-css-class");
		assertTrue(cssOptions.toString(), cssOptions.contains(ScriptImplementation.class));
		assertFalse(cssOptions.toString(), cssOptions.contains(CellClassProviderByExpression.class));

		List<Object> columnOptions = options(ColumnConfig.class, WithColumnCssClasses.CSS_CLASS_PROVIDER);
		assertTrue(columnOptions.toString(), columnOptions.contains(CellClassProviderByExpression.class));
		assertFalse(columnOptions.toString(), columnOptions.contains(ScriptImplementation.class));

		List<Object> approvalOptions =
			options(ConfiguredApprovalRule.Config.class, ConfiguredApprovalRule.Config.EXECUTABILITY);
		assertTrue(approvalOptions.toString(), approvalOptions.contains(ScriptImplementation.class));
	}

	private static List<Object> options(Class<? extends ConfigurationItem> type, String propertyName) {
		EditorFactory.Config config = ApplicationConfig.getInstance().getConfig(EditorFactory.Config.class);
		EditorFactory editorFactory = new EditorFactory(config, new InitializerIndex());
		PropertyDescriptor property = TypedConfiguration.getConfigurationDescriptor(type).getProperty(propertyName);
		var provider = PropertyOptions.optionProvider(editorFactory.formOptions(property));
		assertNotNull(propertyName, provider);
		List<Object> options = new ArrayList<>();
		for (Object option : provider.get(TypedConfiguration.newConfigItem(type))) {
			options.add(option);
		}
		return options;
	}

	public void testInstanceResolverEmptyId() throws Exception {
		TLInstanceResolver direct = read(TLInstanceResolver.class, "instance-resolver",
			"<instance-resolver><impl build-id=\"object -> null\" resolve=\"context -> kind -> id -> null\"/></instance-resolver>");
		TLInstanceResolver adapter = read(TLInstanceResolver.class, "instance-resolver",
			"<instance-resolver><resolver-by-expression identity=\"object -> null\" resolver=\"id -> null\"/></instance-resolver>");
		InstanceResolver directResolver = TypedConfigUtil.createInstance(direct.getImpl());
		InstanceResolver adapterResolver = TypedConfigUtil.createInstance(adapter.getImpl());
		assertEquals("", adapterResolver.buildId(newA("x")));
		assertEquals(adapterResolver.buildId(newA("x")), directResolver.buildId(newA("x")));
		InstanceResolver number = TypedConfigUtil.createInstance(read(TLInstanceResolver.class, "instance-resolver",
			"<instance-resolver><impl build-id=\"object -> 42\" resolve=\"context -> kind -> id -> null\"/></instance-resolver>")
				.getImpl());
		assertEquals("42", number.buildId(newA("x")));
	}

	public void testSecurityObjectProvider() throws Exception {
		Uses uses = read(Uses.class, USES_TAG, "<" + USES_TAG + "><security-object"
			+ " get-security-object=\"model -> group -> $group == 'Read' ? $model : null\""
			+ " get-possible-security-object-types=\"" + TYPE + "\"/></" + USES_TAG + ">");
		SecurityObjectProvider direct = TypedConfigUtil.createInstance(uses.getSecurityObject());
		assertTrue(Proxy.isProxyClass(direct.getClass()));

		BoundObject object = (BoundObject) Proxy.newProxyInstance(BoundObject.class.getClassLoader(),
			new Class<?>[] { BoundObject.class }, (proxy, method, args) -> switch (method.getName()) {
				case "equals" -> Boolean.valueOf(proxy == args[0]);
				case "hashCode" -> Integer.valueOf(System.identityHashCode(proxy));
				default -> "security object";
			});
		assertSame(object, direct.getSecurityObject(null, object, SimpleBoundCommandGroup.READ));
		assertNull("The identifier of the command group is passed.",
			direct.getSecurityObject(null, object, SimpleBoundCommandGroup.WRITE));
		assertEquals(Set.of(type()), direct.getPossibleSecurityObjectTypes());

		try {
			direct.getSecurityObject(null, "no bound object", SimpleBoundCommandGroup.READ);
			fail("No security object.");
		} catch (TopLogicException ex) {
			// Expected.
		}

		MethodProperty method = ScriptImplementationType.of(SecurityObjectProvider.class).getFunctionalMethod();
		assertTrue(method.isWithoutSecurity());

		SecurityObjectProvider textForm = TypedConfigUtil.createInstance(read(Uses.class, USES_TAG,
			"<" + USES_TAG + " security-object=\"model -> $model\"/>").getSecurityObject());
		assertSame(object, textForm.getSecurityObject(null, object, SimpleBoundCommandGroup.WRITE));
		assertEquals("Every object.", Set.of(TLModelUtil.tlObjectType(type().getModel())),
			textForm.getPossibleSecurityObjectTypes());
	}

	public void testSecurityObjectProviderErrors() {
		try {
			read(Uses.class, USES_TAG, "<" + USES_TAG + " security-object=\"checker -> model -> group -> $model\"/>");
			fail("More parameters than arguments.");
		} catch (Throwable ex) {
			assertMessage(ex, "Expected parameters: (model, commandGroup)");
		}
	}

	public void testAccessor() throws Exception {
		Accessor<Object> readOnly = TypedConfigUtil.createInstance(read(Uses.class, USES_TAG,
			"<" + USES_TAG + " accessor=\"object -> property -> toString($object, '.', $property)\"/>").getAccessor());
		assertTrue(Proxy.isProxyClass(readOnly.getClass()));
		assertEquals("a.b", readOnly.getValue("a", "b"));
		try {
			readOnly.setValue("a", "b", "c");
			fail("No setter.");
		} catch (UnsupportedOperationException ex) {
			assertMessage(ex, "'b' can not be updated");
		}

		Accessor<Object> direct = TypedConfigUtil.createInstance(read(Uses.class, USES_TAG,
			"<" + USES_TAG + "><accessor get-value=\"object -> property -> $object\""
				+ " set-value=\"object -> property -> value -> throw(toString($object, '.', $property, '=', $value))\"/></"
				+ USES_TAG + ">").getAccessor());
		Accessor<Object> adapter = TypedConfigUtil.createInstance(read(Uses.class, USES_TAG,
			"<" + USES_TAG + "><accessor class=\"" + AccessorByExpression.class.getName()
				+ "\" getter=\"object -> property -> $object\""
				+ " setter=\"object -> value -> property -> throw(toString($object, '.', $property, '=', $value))\"/></"
				+ USES_TAG + ">").getAccessor());
		assertEquals(adapter.getValue("a", "b"), direct.getValue("a", "b"));
		assertEquals("a.b=c", report(() -> direct.setValue("a", "b", "c")));
		assertEquals(report(() -> adapter.setValue("a", "b", "c")), report(() -> direct.setValue("a", "b", "c")));
	}

	private static String report(Runnable call) {
		try {
			call.run();
			return null;
		} catch (TopLogicException ex) {
			return ex.getMessage();
		}
	}

	private static void assertMessage(Throwable ex, String expected) {
		StringBuilder messages = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			messages.append(cause.getMessage()).append('\n');
		}
		assertTrue(messages.toString(), messages.toString().contains(expected));
	}

	private static TLObject newA(String str) {
		TLObject result = TransientObjectFactory.INSTANCE.createObject(type());
		result.tUpdateByName(STR, str);
		return result;
	}

	private static TLStructuredTypePart part(String name) {
		return type().getPart(name);
	}

	private static TLClass type() {
		return (TLClass) TLModelUtil.findType(TYPE);
	}

	@SuppressWarnings("unchecked")
	private static <T extends ConfigurationItem> T read(Class<T> type, String tag, String xml) throws Exception {
		Map<String, ConfigurationDescriptor> descriptors =
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type));
		Protocol log = new AssertProtocol();
		ConfigurationItem result = new ConfigurationReader(new DefaultInstantiationContext(log), descriptors)
			.setSource(CharacterContents.newContent(xml)).read();
		log.checkErrors();
		return (T) result;
	}

	public static Test suite() {
		return suite(TestDirectScriptsOfFormAdapters.class);
	}

}
