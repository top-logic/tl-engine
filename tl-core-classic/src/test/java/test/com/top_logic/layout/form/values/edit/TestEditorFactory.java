/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.form.values.edit;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.StringValueProvider;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.script.MethodReference;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.config.script.WithImplementedType;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.control.ColorControlProvider;
import com.top_logic.layout.form.format.ColorConfigFormat;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.layout.form.values.DerivedProperty;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.layout.form.values.ScriptImplOptionMapping;
import com.top_logic.layout.form.values.edit.EditorFactory;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.form.values.edit.initializer.InitializerIndex;
import com.top_logic.layout.form.values.edit.initializer.InitializerProvider;
import com.top_logic.util.Resources;

/**
 * Test case for {@link EditorFactory}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestEditorFactory extends TestCase {

	public interface A extends ConfigurationItem {
		String getValue();

		void setValue(String value);
	}

	public interface ColorProperties extends ConfigurationItem {
		@Format(ColorConfigFormat.class)
		Color getColor();

		@Format(StringValueProvider.class)
		String getText();
	}

	@Abstract
	public interface AnyValue extends ConfigurationItem {
		@Abstract
		Object getValue();
	}

	public interface ColorValue extends AnyValue {
		@Override
		@Format(ColorConfigFormat.class)
		Color getValue();
	}

	public void testColorControlProvider() {
		FormGroup group = new FormGroup("group", null);
		ColorProperties model = TypedConfiguration.newConfigItem(ColorProperties.class);
		EditorFactory.initEditorGroup(group, model, new InitializerIndex());

		assertSame("Color property is edited with the color chooser.", ColorControlProvider.INSTANCE,
			group.getField("color").getControlProvider());
		assertNull("Formatted string property has no special control.",
			group.getField("text").getControlProvider());
	}

	public void testColorControlProviderForOverriddenProperty() {
		FormGroup group = new FormGroup("group", null);
		ColorValue model = TypedConfiguration.newConfigItem(ColorValue.class);
		EditorFactory.initEditorGroup(group, model, new InitializerIndex());

		assertSame("Property overridden with a color type is edited with the color chooser.",
			ColorControlProvider.INSTANCE, group.getField("value").getControlProvider());
	}

	public void testFieldsInitiallyNotChanged() {
		FormGroup group = new FormGroup("group", null);
		InitializerProvider init = new InitializerIndex();
		A model = TypedConfiguration.newConfigItem(A.class);
		model.setValue("Hello world!");
		EditorFactory.initEditorGroup(group, model, init);
		assertFalse("Fields initially changed.", group.isChanged());
	}

	/**
	 * Functional interface of {@link FunProperties#getFun()}.
	 */
	public interface Fun {
		Object call(Object arg);
	}

	public interface FunProperties extends ConfigurationItem {
		String FUN = "fun";

		@Name(FUN)
		PolymorphicConfiguration<? extends Fun> getFun();
	}

	/**
	 * Static method implementing {@link Fun}.
	 */
	public static Object echo(Object arg) {
		return arg;
	}

	/**
	 * Static method that does not implement {@link Fun}.
	 */
	public static Object echoTwo(Object first, Object second) {
		return first;
	}

	/**
	 * A property of a functional interface offers a static method as implementation, also without
	 * a provider of script implementations.
	 */
	public void testJavaMethodOption() {
		PropertyDescriptor property =
			TypedConfiguration.getConfigurationDescriptor(FunProperties.class).getProperty(FunProperties.FUN);
		EditorFactory.Config config = ApplicationConfig.getInstance().getConfig(EditorFactory.Config.class);
		EditorFactory editorFactory = new EditorFactory(config, new InitializerIndex());
		DerivedProperty<? extends Iterable<?>> provider =
			PropertyOptions.optionProvider(editorFactory.formOptions(property));
		assertNotNull(provider);
		List<Object> options = new ArrayList<>();
		for (Object option : provider.get(TypedConfiguration.newConfigItem(FunProperties.class))) {
			options.add(option);
		}
		assertTrue(options.toString(), options.contains(MethodReference.class));

		OptionMapping mapping = PropertyOptions.optionMapping(provider);
		assertTrue(mapping instanceof ScriptImplOptionMapping);
		assertTrue(((ScriptImplOptionMapping) mapping).isMethodOption(MethodReference.class));
		assertEquals("Java method",
			Resources.getInstance().getString(((ScriptImplOptionMapping) mapping).getOptionLabel(MethodReference.class)));

		Object selection = mapping.toSelection(MethodReference.class);
		assertTrue(selection instanceof MethodReference.Config<?>);
		assertEquals(Fun.class, ((MethodReference.Config<?>) selection).getImplementedType());
		assertSame(MethodReference.class, mapping.asOption(options, selection));
	}

	/**
	 * The form of a method reference consists of the field for the reference, which reports a
	 * reference that does not resolve.
	 */
	public void testJavaMethodReferenceField() {
		String methods = TestEditorFactory.class.getName();
		PropertyDescriptor property =
			TypedConfiguration.getConfigurationDescriptor(FunProperties.class).getProperty(FunProperties.FUN);
		MethodReference.Config<?> reference = ScriptImplementations.createMethodConfig(property);
		FormGroup group = new FormGroup("group", null);
		EditorFactory.initEditorGroup(group, reference, new InitializerIndex());

		assertFalse("The implemented type is given by the property.",
			group.hasMember(WithImplementedType.IMPLEMENTED_TYPE));
		FormField method = group.getField(MethodReference.Config.METHOD);

		for (String invalid : new String[] { methods + "#echoTwo", methods + "#missing", "no.such.Clazz#echo",
			methods }) {
			method.setValue(invalid);
			assertFalse(invalid, group.checkAll());
			assertTrue(invalid, method.hasError());
		}

		method.setValue(methods + "#echo");
		assertTrue(group.checkAll());
		assertFalse(method.hasError());
		assertEquals(methods + "#echo", reference.getMethod());
	}

	/**
	 * An option function finds the configurations enclosing the edited property from the inside out.
	 */
	public void testEnclosingModels() {
		A outer = TypedConfiguration.newConfigItem(A.class);
		A inner = TypedConfiguration.newConfigItem(A.class);
		FormGroup outerGroup = new FormGroup("outer", null);
		EditorFactory.initEditorGroup(outerGroup, outer, new InitializerIndex());
		FormGroup decoration = new FormGroup("decoration", null);
		outerGroup.addMember(decoration);
		FormGroup innerGroup = new FormGroup("inner", null);
		EditorFactory.initEditorGroup(innerGroup, inner, new InitializerIndex());
		decoration.addMember(innerGroup);

		EditorFactory editorFactory =
			new EditorFactory(ApplicationConfig.getInstance().getConfig(EditorFactory.Config.class), new InitializerIndex());
		PropertyDescriptor property = inner.descriptor().getProperty("value");

		List<ConfigurationItem> enclosing = editorFactory.formOptions(property, innerGroup).getEnclosingModels();
		assertEquals(2, enclosing.size());
		assertSame(inner, enclosing.get(0));
		assertSame(outer, enclosing.get(1));

		assertEquals(List.of(), editorFactory.formOptions(property).getEnclosingModels());
	}

	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(TestEditorFactory.class);
	}
}
