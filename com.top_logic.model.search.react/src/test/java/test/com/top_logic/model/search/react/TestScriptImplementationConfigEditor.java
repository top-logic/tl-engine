/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.react;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.ConfigurationWriter;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.script.MethodReference;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.ScriptFunction1;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.configedit.ConfigFieldIndex;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigValidation;
import com.top_logic.layout.configedit.PolymorphicItemControl;
import com.top_logic.layout.configedit.PolymorphicOptions;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.configedit.ConfigTypeChoice;
import com.top_logic.layout.form.values.edit.Labels;
import com.top_logic.layout.form.values.ScriptImplOptionMapping;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.TooltipContent;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.form.ScriptFunction1Impl;
import com.top_logic.model.search.script.ScriptImplementation;
import com.top_logic.model.search.script.ScriptImplementationType;
import com.top_logic.model.search.script.WithScriptSecurity;
import com.top_logic.model.search.form.WithExpression;
import com.top_logic.model.search.react.TLScriptEditorReactControl;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Test of the React configuration editor ({@link ConfigEditorControl}) for properties that are
 * implemented either by a Java class or by TL-Script.
 *
 * <p>
 * Such a property is a polymorphic item: a {@link PolymorphicItemControl} offers the Java
 * implementations and TL-Script as choice when the value is created, displays the kind of
 * implementation of a value, and a TL-Script implementation is edited in a nested form with one
 * TL-Script editor per method.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestScriptImplementationConfigEditor extends BasicTestCase {

	private static final String ROOT_TAG = "a";

	/**
	 * Interface implemented in Java or in TL-Script.
	 */
	public interface Greeter {

		/** Property name of the TL-Script implementation of {@link #greet(Object)}. */
		String GREET = "greet";

		/**
		 * The greeting for the given object.
		 */
		String greet(Object x);
	}

	/**
	 * Java implementation of {@link Greeter}.
	 */
	public static class FixedGreeter implements Greeter {

		/**
		 * Configuration of a {@link FixedGreeter}.
		 */
		public interface Config<I extends FixedGreeter> extends PolymorphicConfiguration<I> {

			/** Property name of {@link #getText()}. */
			String TEXT = "text";

			@Name(TEXT)
			String getText();

			void setText(String value);
		}

		private final String _text;

		@CalledByReflection
		public FixedGreeter(InstantiationContext context, Config<?> config) {
			_text = config.getText();
		}

		@Override
		public String greet(Object x) {
			return _text;
		}
	}

	public interface ScriptProperties extends ConfigurationItem {

		/** Property name of {@link #getGreeter()}. */
		String GREETER = "greeter";

		/** Property name of {@link #getFunction()}. */
		String FUNCTION = "function";

		@Name(GREETER)
		@Mandatory
		PolymorphicConfiguration<? extends Greeter> getGreeter();

		@Name(FUNCTION)
		@Mandatory
		ScriptFunction1<Object, Object> getFunction();
	}

	public void testOptionsIncludeTLScript() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);

		List<Object> greeterOptions = PolymorphicOptions.compute(config, greeter(config)).options();
		assertTrue(greeterOptions.contains(ScriptImplementation.class));
		assertTrue(greeterOptions.contains(FixedGreeter.class));

		List<Object> functionOptions = PolymorphicOptions.compute(config, function(config)).options();
		assertTrue(functionOptions.contains(ScriptFunction1Impl.class));
	}

	public void testScriptOptionIsLabelledWithoutClassName() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		for (PropertyDescriptor property : List.of(greeter(config), function(config))) {
			PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);
			Object scriptOption = ((ScriptImplOptionMapping) choices.mapping()).getScriptOption();
			assertEquals("TL-Script", choices.labelOf(scriptOption));
		}

		PolymorphicOptions.Choices greeterChoices = PolymorphicOptions.compute(config, greeter(config));
		assertEquals("A Java implementation keeps its label.", PolymorphicOptions.labelFor(FixedGreeter.class),
			greeterChoices.labelOf(FixedGreeter.class));
	}

	public void testMandatoryNullOffersTheChoice() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		ConfigEditorControl editor = editor(config, new ConfigFieldIndex());

		for (PropertyDescriptor property : List.of(greeter(config), function(config))) {
			PolymorphicItemControl poly = polymorphic(editor, property);
			assertNotNull("Choice for '" + property.getPropertyName() + "'.", chooseButton(poly));
			assertNull(poly.getNestedEditor());
			assertNull(typeDisplay(poly));
		}
	}

	public void testScriptOnlyOptionShowsTheType() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		PolymorphicOptions.Choices computed = PolymorphicOptions.compute(config, greeter(config));
		PolymorphicOptions.Choices scriptOnly =
			new PolymorphicOptions.Choices(List.of(ScriptImplementation.class), computed.mapping());
		assertFalse("A single option is no choice.", scriptOnly.offersChoice());
		assertTrue("TL-Script as only option is shown as type of the value.", scriptOnly.showsType());
	}

	public void testSelectScriptYieldsCodeEditors() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		ConfigEditorControl editor = editor(config, index);

		PolymorphicItemControl greeter = polymorphic(editor, greeter(config));
		choose(greeter, ScriptImplementation.class);

		PolymorphicConfiguration<? extends Greeter> script = config.getGreeter();
		assertNotNull(script);
		assertNotNull("Script configuration.", ScriptImplementationType.forDescriptor(script.descriptor()));
		assertEquals(Set.of(WithScriptSecurity.WITHOUT_SECURITY, Greeter.GREET), Set.copyOf(propertyNames(index, script)));
		List<TLScriptEditorReactControl> greetEditors = scriptEditors(greeter.getNestedEditor());
		assertEquals(1, greetEditors.size());
		assertEquals("Skeleton with the arguments of the method.", "x -> null", value(greetEditors.get(0)));

		PolymorphicItemControl function = polymorphic(editor, function(config));
		choose(function, ScriptFunction1Impl.class);
		assertTrue(config.getFunction() instanceof ScriptFunction1Impl.Config<?, ?>);
		assertEquals(Set.of(WithScriptSecurity.WITHOUT_SECURITY, WithExpression.EXPRESSION), Set.copyOf(propertyNames(index, config.getFunction())));
		assertEquals(1, scriptEditors(function.getNestedEditor()).size());
	}

	/**
	 * Static method implementing {@link Greeter}.
	 */
	public static String hello(Object x) {
		return "hello " + x;
	}

	/**
	 * Static method that does not implement {@link Greeter}.
	 */
	public static String helloTwo(Object x, Object y) {
		return "hello " + x + y;
	}

	private static final String HELLO = TestScriptImplementationConfigEditor.class.getName() + "#hello";

	public void testOptionsIncludeJavaMethod() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);

		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, greeter(config));
		assertTrue(choices.options().contains(MethodReference.class));
		assertEquals("Java method", choices.labelOf(MethodReference.class));

		List<Object> functionOptions = PolymorphicOptions.compute(config, function(config)).options();
		assertFalse("A script function is a configuration type of its own.",
			functionOptions.contains(MethodReference.class));
	}

	public void testSelectJavaMethodAndEnterReference() throws Exception {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		ConfigEditorControl editor = editor(config, index);

		PolymorphicItemControl greeter = polymorphic(editor, greeter(config));
		choose(greeter, MethodReference.class);

		PolymorphicConfiguration<? extends Greeter> reference = config.getGreeter();
		assertTrue(reference instanceof MethodReference.Config<?>);
		assertEquals(Greeter.class, ((MethodReference.Config<?>) reference).getImplementedType());
		assertEquals("Only the reference is edited.", List.of(MethodReference.Config.METHOD),
			propertyNames(index, reference));
		assertEquals(0, scriptEditors(greeter.getNestedEditor()).size());

		ConfigFieldModel method = methodField(index, reference);
		method.setValue(HELLO);
		assertEquals(HELLO, ((MethodReference.Config<?>) reference).getMethod());
		assertEquals(List.of(), ConfigValidation.recheck(reference, index));
		assertFalse(index.hasVisibleError());

		String written = write(config);
		assertTrue("Reference written as text: " + written, written.contains("greeter=\"" + HELLO + "\""));
		assertEquals("hello x",
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(reference).greet("x"));
	}

	public void testInvalidJavaMethodIsReportedAtField() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		ConfigEditorControl editor = editor(config, index);
		choose(polymorphic(editor, greeter(config)), MethodReference.class);
		PolymorphicConfiguration<? extends Greeter> reference = config.getGreeter();
		ConfigFieldModel method = methodField(index, reference);

		for (String invalid : List.of(HELLO + "Two", HELLO + "Missing", "no.such.Clazz#hello",
			TestScriptImplementationConfigEditor.class.getName())) {
			method.setValue(invalid);
			List<ConfigValidation.Violation> violations = ConfigValidation.recheck(reference, index);
			assertEquals(invalid, 1, violations.size());
			assertSame(reference, violations.get(0).item());
			assertEquals(MethodReference.Config.METHOD, violations.get(0).property().getPropertyName());
			assertEquals("Reported at the field of the reference: " + invalid, List.of(method),
				index.fieldsWithVisibleError(reference));
		}

		method.setValue(HELLO);
		assertEquals(List.of(), ConfigValidation.recheck(reference, index));
		assertEquals(List.of(), index.fieldsWithVisibleError(reference));
	}

	public void testMethodValueMapsToMethodOption() throws ConfigurationException {
		ScriptProperties config = read("<a greeter=\"" + HELLO + "\" function=\"x -> $x\"/>");
		ConfigFieldIndex index = new ConfigFieldIndex();
		ConfigEditorControl editor = editor(config, index);

		PolymorphicItemControl greeter = polymorphic(editor, greeter(config));
		assertEquals(typeLabel(config, greeter(config), MethodReference.class), typeDisplay(greeter));
		assertEquals(HELLO, methodField(index, config.getGreeter()).getValue());

		choose(greeter, ScriptImplementation.class);
		assertNotNull(ScriptImplementationType.forDescriptor(config.getGreeter().descriptor()));
	}

	private static ConfigFieldModel methodField(ConfigFieldIndex index, ConfigurationItem reference) {
		ConfigFieldModel result =
			index.lookup(reference, reference.descriptor().getProperty(MethodReference.Config.METHOD));
		assertNotNull("No field for the reference.", result);
		return result;
	}

	public void testScriptValueMapsToScriptOption() throws ConfigurationException {
		ScriptProperties config = read("<a greeter=\"x -> 'hello'\" function=\"x -> $x\"/>");
		ConfigEditorControl editor = editor(config, new ConfigFieldIndex());

		PolymorphicItemControl greeter = polymorphic(editor, greeter(config));
		assertEquals(typeLabel(config, greeter(config), ScriptImplementation.class), typeDisplay(greeter));
		List<TLScriptEditorReactControl> greetEditors = scriptEditors(greeter.getNestedEditor());
		assertEquals(1, greetEditors.size());
		assertEquals("x -> 'hello'", value(greetEditors.get(0)));

		PolymorphicItemControl function = polymorphic(editor, function(config));
		assertEquals(typeLabel(config, function(config), ScriptFunction1Impl.class), typeDisplay(function));
		List<TLScriptEditorReactControl> expressionEditors = scriptEditors(function.getNestedEditor());
		assertEquals(1, expressionEditors.size());
		assertEquals("x -> $x", value(expressionEditors.get(0)));
	}

	public void testEditedScriptIsStored() throws Exception {
		ScriptProperties config = read("<a greeter=\"x -> 'hello'\" function=\"x -> $x\"/>");
		ConfigEditorControl editor = editor(config, new ConfigFieldIndex());

		TLScriptEditorReactControl greet = scriptEditors(polymorphic(editor, greeter(config)).getNestedEditor()).get(0);
		greet.executeCommand("valueChanged", Map.of("value", "x -> 'bye'"));

		String written = write(config);
		assertTrue("Script written as text: " + written, written.contains("greeter=\"x -&gt; 'bye'\""));
	}

	public void testJavaValueUnchanged() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		@SuppressWarnings("unchecked")
		FixedGreeter.Config<FixedGreeter> java = TypedConfiguration.newConfigItem(FixedGreeter.Config.class);
		java.setImplementationClass(FixedGreeter.class);
		java.setText("hi");
		config.update(greeter(config), java);
		ConfigFieldIndex index = new ConfigFieldIndex();
		ConfigEditorControl editor = editor(config, index);

		PolymorphicItemControl greeter = polymorphic(editor, greeter(config));
		assertEquals(typeLabel(config, greeter(config), FixedGreeter.class), typeDisplay(greeter));
		assertEquals(List.of(FixedGreeter.Config.TEXT), propertyNames(index, java));
		assertEquals(0, scriptEditors(greeter.getNestedEditor()).size());
	}

	public void testSwitchBetweenScriptAndJava() throws ConfigurationException {
		ScriptProperties config = read("<a greeter=\"x -> 'hello'\" function=\"x -> $x\"/>");
		ConfigFieldIndex index = new ConfigFieldIndex();
		ConfigEditorControl editor = editor(config, index);
		PolymorphicItemControl greeter = polymorphic(editor, greeter(config));

		choose(greeter, FixedGreeter.class);
		assertEquals(FixedGreeter.class, config.getGreeter().getImplementationClass());
		assertEquals(List.of(FixedGreeter.Config.TEXT), propertyNames(index, config.getGreeter()));

		choose(greeter, ScriptImplementation.class);
		assertNotNull(ScriptImplementationType.forDescriptor(config.getGreeter().descriptor()));
		assertEquals(1, scriptEditors(greeter.getNestedEditor()).size());
	}

	/**
	 * A static method or a script picked after a Java class has been removed is a value of the
	 * picked kind: a polymorphic item control built afterwards for the value displays the picked
	 * option.
	 */
	public void testSwitchFromJavaClassToMethodAndScript() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		PolymorphicItemControl greeter = polymorphic(editor(config, index), greeter(config));
		String methodLabel = typeLabel(config, greeter(config), MethodReference.class);
		String javaLabel = typeLabel(config, greeter(config), FixedGreeter.class);
		String scriptLabel = typeLabel(config, greeter(config), ScriptImplementation.class);

		choose(greeter, FixedGreeter.class);
		choose(greeter, MethodReference.class);
		assertEquals(MethodReference.class, config.getGreeter().getImplementationClass());
		assertEquals(methodLabel, displayedType(config));

		choose(greeter, FixedGreeter.class);
		assertEquals(javaLabel, displayedType(config));
		choose(greeter, ScriptImplementation.class);
		assertEquals(ScriptImplementation.class, config.getGreeter().getImplementationClass());
		assertEquals(scriptLabel, displayedType(config));

		choose(greeter, MethodReference.class);
		assertEquals(methodLabel, displayedType(config));
	}

	/**
	 * The type a polymorphic item control built for the greeter of the given configuration
	 * displays.
	 */
	private static String displayedType(ScriptProperties config) {
		return typeDisplay(polymorphic(editor(config, new ConfigFieldIndex()), greeter(config)));
	}

	/**
	 * The choice offers the Java classes by label, then the static method, then the script.
	 */
	public void testMethodAndScriptOptionFollowTheClasses() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, greeter(config));
		List<Object> options = new ArrayList<>();
		List<String> labels = new ArrayList<>();
		for (ConfigTypeChoice.Choice choice : ConfigTypeChoice.of(choices).choices()) {
			options.add(choice.option());
			labels.add(choice.label());
		}

		int size = options.size();
		assertTrue(size > 2);
		assertEquals(MethodReference.class, options.get(size - 2));
		assertEquals(ScriptImplementation.class, options.get(size - 1));
		List<String> classes = labels.subList(0, size - 2);
		List<String> byLabel = new ArrayList<>(classes);
		Collections.sort(byLabel);
		assertEquals(byLabel, classes);
	}

	/**
	 * Interface with two methods, implemented by a script with one script per method.
	 */
	public interface Converter {

		/** Property name of the TL-Script implementation of {@link #first(Object)}. */
		String FIRST = "first";

		/** Property name of the TL-Script implementation of {@link #second(String, List)}. */
		String SECOND = "second";

		/**
		 * The first conversion.
		 */
		String first(Object x);

		/**
		 * The second conversion.
		 */
		Integer second(String a, List<String> b);
	}

	public interface ConverterProperties extends ConfigurationItem {

		/** Property name of {@link #getConverter()}. */
		String CONVERTER = "converter";

		@Name(CONVERTER)
		PolymorphicConfiguration<? extends Converter> getConverter();
	}

	public void testSingleScriptCarriesTheOwnersLabelAndSignature() {
		ScriptProperties config = TypedConfiguration.newConfigItem(ScriptProperties.class);
		ConfigEditorControl editor = editor(config, new ConfigFieldIndex());

		PolymorphicItemControl greeter = polymorphic(editor, greeter(config));
		choose(greeter, ScriptImplementation.class);
		ReactFormFieldChromeControl greet = chromeOf(greeter, scriptEditors(greeter.getNestedEditor()).get(0));
		assertEquals(Labels.propertyLabel(greeter(config), false), label(greet));
		assertSignature(tooltip(greet), "String", "x", "Object");

		PolymorphicItemControl function = polymorphic(editor, function(config));
		choose(function, ScriptFunction1Impl.class);
		ReactFormFieldChromeControl expression = chromeOf(function, scriptEditors(function.getNestedEditor()).get(0));
		assertEquals(Labels.propertyLabel(function(config), false), label(expression));
		assertSignature(tooltip(expression), "Object", "arg", "Object");
	}

	public void testSeveralScriptsKeepTheirMethodLabels() {
		ConverterProperties config = TypedConfiguration.newConfigItem(ConverterProperties.class);
		PropertyDescriptor converter = config.descriptor().getProperty(ConverterProperties.CONVERTER);
		ConfigFieldIndex index = new ConfigFieldIndex();
		ConfigEditorControl editor = new ConfigEditorControl(createContext(), config, Set.of(), false, index);

		PolymorphicItemControl poly = find(editor, PolymorphicItemControl.class).get(0);
		choose(poly, ScriptImplementation.class);
		ConfigurationItem script = config.getConverter();

		List<TLScriptEditorReactControl> scripts = scriptEditors(poly.getNestedEditor());
		assertEquals(2, scripts.size());
		for (TLScriptEditorReactControl control : scripts) {
			ReactFormFieldChromeControl chrome = chromeOf(poly, control);
			String label = label(chrome);
			if (label.equals(Labels.propertyLabel(script.descriptor().getProperty(Converter.FIRST), false))) {
				assertSignature(tooltip(chrome), "String", "x", "Object");
				assertEquals("x -> null", value(control));
			} else {
				assertEquals(Labels.propertyLabel(script.descriptor().getProperty(Converter.SECOND), false), label);
				assertSignature(tooltip(chrome), "Integer", "a", "String", "b", "List&lt;String&gt;");
				assertEquals("a -> b -> null", value(control));
			}
		}
	}

	/**
	 * Asserts that the given tooltip lists the given arguments (name and type, alternating) and
	 * the given result type.
	 */
	private static void assertSignature(String tooltip, String result, String... arguments) {
		assertNotNull(tooltip);
		for (int n = 0; n < arguments.length; n += 2) {
			String argument = "<li><code>" + arguments[n] + "</code>: <code>" + arguments[n + 1] + "</code>";
			assertTrue(tooltip, tooltip.contains(argument));
		}
		String resultLabel = Resources.getInstance()
			.getString(com.top_logic.layout.form.values.edit.I18NConstants.SCRIPT_RESULT);
		assertTrue(tooltip, tooltip.contains("<b>" + resultLabel + ":</b> <code>" + result + "</code>"));
	}

	/**
	 * The chrome below the given root that displays the given field.
	 */
	private static ReactFormFieldChromeControl chromeOf(ReactControl root, ReactControl field) {
		for (ReactFormFieldChromeControl chrome : find(root, ReactFormFieldChromeControl.class)) {
			if (find(chrome, field.getClass()).contains(field)) {
				return chrome;
			}
		}
		fail("No chrome around: " + field);
		return null;
	}

	private static String label(ReactFormFieldChromeControl chrome) {
		return (String) chrome.scriptingScalarState().get("label");
	}

	private static String tooltip(ReactFormFieldChromeControl chrome) {
		TooltipContent content = chrome.getTooltipContent("tooltip");
		assertNotNull("No tooltip.", content);
		return content.getHtml();
	}

	private static PropertyDescriptor greeter(ConfigurationItem config) {
		return config.descriptor().getProperty(ScriptProperties.GREETER);
	}

	private static PropertyDescriptor function(ConfigurationItem config) {
		return config.descriptor().getProperty(ScriptProperties.FUNCTION);
	}

	private static ConfigEditorControl editor(ConfigurationItem config, ConfigFieldIndex index) {
		return new ConfigEditorControl(createContext(), config, Set.of(), false, index);
	}

	/**
	 * The names of the properties of the given item that the editor built a field for.
	 */
	private static List<String> propertyNames(ConfigFieldIndex index, ConfigurationItem item) {
		List<String> result = new ArrayList<>();
		for (ConfigFieldModel model : index.fieldsOf(item)) {
			result.add(model.getProperty().getPropertyName());
		}
		return result;
	}

	/**
	 * The {@link PolymorphicItemControl} the given editor built for the given property.
	 */
	private static PolymorphicItemControl polymorphic(ConfigEditorControl editor, PropertyDescriptor property) {
		for (PolymorphicItemControl control : find(editor, PolymorphicItemControl.class)) {
			if (control.getProperty() == property) {
				return control;
			}
		}
		fail("No polymorphic item control for '" + property.getPropertyName() + "'.");
		return null;
	}

	/**
	 * Creates the value of the given control from the given option, as the user does: removes the
	 * value it has, if any, and picks the option in the button offering the options - or, where
	 * the option is the only one, presses the button creating the value.
	 */
	private static void choose(PolymorphicItemControl control, Object option) {
		String removeLabel = Resources.getInstance()
			.getString(com.top_logic.layout.configedit.I18NConstants.REMOVE_VALUE);
		for (ReactControl child : control.displayedChildren()) {
			if (child instanceof ReactButtonControl button
				&& removeLabel.equals(button.scriptingScalarState().get("label"))) {
				button.executeCommand("click", Map.of());
			}
		}
		ReactDropdownSelectControl chooser = chooseButton(control);
		if (chooser == null) {
			for (ReactControl child : control.getCreateField().displayedChildren()) {
				if (child instanceof ReactButtonControl button) {
					button.executeCommand("click", Map.of());
					return;
				}
			}
			fail("Nothing offered to create the value.");
		}
		chooser.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		String id = chooser.objectIdentities().idOf(option);
		assertNotNull("Not offered: " + option, id);
		chooser.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, List.of(id)));
	}

	/**
	 * The button offering the options of the given control, {@code null} if it offers none.
	 */
	private static ReactDropdownSelectControl chooseButton(PolymorphicItemControl control) {
		if (control.getCreateField() == null) {
			return null;
		}
		for (ReactControl child : control.getCreateField().displayedChildren()) {
			if (ConfigTypeChoice.CHOOSE_BUTTON_NAME.equals(child.scriptingName())) {
				return (ReactDropdownSelectControl) child;
			}
		}
		return null;
	}

	/**
	 * The type the given control displays for its value, {@code null} if it displays none.
	 */
	private static String typeDisplay(PolymorphicItemControl control) {
		for (ReactFormFieldChromeControl chrome : find(control, ReactFormFieldChromeControl.class)) {
			if (ConfigTypeChoice.TYPE_DISPLAY_NAME.equals(chrome.scriptingName())) {
				return (String) chrome.displayedChildren().get(0).scriptingScalarState().get("text");
			}
		}
		return null;
	}

	/**
	 * The label the given property gives the given option.
	 */
	private static String typeLabel(ConfigurationItem config, PropertyDescriptor property, Object option) {
		return PolymorphicOptions.compute(config, property).labelOf(option);
	}

	private static List<TLScriptEditorReactControl> scriptEditors(ReactControl root) {
		return find(root, TLScriptEditorReactControl.class);
	}

	private static <T extends ReactControl> List<T> find(ReactControl root, Class<T> type) {
		List<T> result = new ArrayList<>();
		collect(root, type, result);
		return result;
	}

	private static <T extends ReactControl> void collect(ReactControl control, Class<T> type, List<T> result) {
		if (control == null) {
			return;
		}
		if (type.isInstance(control)) {
			result.add(type.cast(control));
		}
		for (ReactControl child : control.displayedChildren()) {
			collect(child, type, result);
		}
	}

	private static Object value(TLScriptEditorReactControl editor) {
		return editor.scriptingScalarState().get("value");
	}

	private static ScriptProperties read(String xml) throws ConfigurationException {
		return (ScriptProperties) new ConfigurationReader(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(ScriptProperties.class)))
				.setSource(CharacterContents.newContent(xml)).read();
	}

	private static String write(ConfigurationItem config) throws Exception {
		StringWriter buffer = new StringWriter();
		try (ConfigurationWriter writer = new ConfigurationWriter(buffer)) {
			writer.write(ROOT_TAG, config.descriptor(), config);
		}
		return buffer.toString();
	}

	private static ReactContext createContext() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestScriptImplementationConfigEditor.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ConfigControlService.Module.INSTANCE));
	}

}
