/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.gui.config;

import java.lang.annotation.Annotation;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.config.i18n.Internationalized;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.basic.config.customization.ConfiguredAnnotationCustomizations;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.editor.AllComponents;
import com.top_logic.layout.form.control.IconChooserEditor;
import com.top_logic.layout.form.values.edit.EditorFactory;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay.ItemDisplayType;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.annotation.PropertyEditor;
import com.top_logic.layout.form.values.edit.editor.Editor;
import com.top_logic.layout.form.values.edit.editor.InternationalizationEditor;
import com.top_logic.layout.form.values.edit.editor.InternationalizationEditor.WithTooltipConfiguration;
import com.top_logic.layout.form.values.edit.initializer.InitializerIndex;
import com.top_logic.layout.help.UseHelpEditor;
import com.top_logic.layout.provider.ComponentNameLabelProvider;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.tool.boundsec.InAppSecurityLayoutConfig;
import com.top_logic.util.ResKeyUtil;

/**
 * Test case for {@link ApplicationCustomizations} and the annotations an {@link EditorFactory}
 * resolves through them.
 */
@SuppressWarnings("javadoc")
public class TestApplicationCustomizations extends TestCase {

	/** Configuration with values whose types get their editor from the application configuration. */
	public interface Values extends ConfigurationItem {

		String ICON = "icon";

		String TEXT = "text";

		String COMPONENT = "component";

		@Name(ICON)
		ThemeImage getIcon();

		@Name(TEXT)
		ResKey getText();

		@Name(COMPONENT)
		ComponentName getComponent();
	}

	/** Configuration inheriting a property with configured annotations. */
	public interface Inheriting extends InAppSecurityLayoutConfig, Internationalized {
		// No own properties.
	}

	/** Configuration overriding a property with configured annotations. */
	public interface Overriding extends Inheriting {

		@Override
		String getHelpID();

		@Override
		ResKey getLabel();
	}

	public void testInstanceIsKept() {
		AnnotationCustomizations customizations = ApplicationCustomizations.getInstance();
		assertNotNull(customizations);
		assertSame(customizations, ApplicationCustomizations.getInstance());
	}

	public void testAnnotationsOfValueType() {
		assertEditor(IconChooserEditor.class, Values.class, Values.ICON);
		assertEditor(InternationalizationEditor.class, Values.class, Values.TEXT);
	}

	/** The classic UI offers the components of the layout as options of a component name. */
	public void testOptionsOfComponentName() {
		assertEquals(AllComponents.class, annotation(Values.class, Values.COMPONENT, Options.class).fun());
		assertEquals(ComponentNameLabelProvider.class,
			annotation(Values.class, Values.COMPONENT, OptionLabels.class).value());
	}

	/**
	 * Several configuration files may add annotations to the same type.
	 */
	public void testAnnotationsOfSeveralFiles() {
		assertEquals(ItemDisplayType.MONOMORPHIC, annotation(Values.class, Values.TEXT, ItemDisplay.class).value());
		assertNotNull(annotation(Values.class, Values.TEXT, PropertyEditor.class));
	}

	public void testInheritedProperty() {
		for (Class<? extends ConfigurationItem> type : new Class[] { Inheriting.class, Overriding.class }) {
			assertEditor(UseHelpEditor.class, type, InAppSecurityLayoutConfig.HELP_ID);
			assertFalse(annotation(type, Internationalized.LABEL, WithTooltipConfiguration.class).value());
		}
	}

	/**
	 * Customizations of a form that do not name an editor leave the editor of the application.
	 */
	public void testFormCustomizations() {
		ConfiguredAnnotationCustomizations formCustomizations = new ConfiguredAnnotationCustomizations();
		formCustomizations.addCustomization(ResKeyUtil.createResKeyCustomizationConfig());

		EditorFactory factory = new EditorFactory(new InitializerIndex());
		factory.setCustomizations(formCustomizations);

		PropertyDescriptor text = property(Values.class, Values.TEXT);
		assertEquals(InternationalizationEditor.class, factory.getAnnotation(text, PropertyEditor.class).value());
		assertEquals(ItemDisplayType.MONOMORPHIC, factory.getAnnotation(text, ItemDisplay.class).value());
	}

	private static void assertEditor(Class<? extends Editor> expected, Class<?> type, String property) {
		assertEquals(expected, annotation(type, property, PropertyEditor.class).value());
	}

	private static <A extends Annotation> A annotation(Class<?> type, String property, Class<A> annotationType) {
		A result = new EditorFactory(new InitializerIndex()).getAnnotation(property(type, property), annotationType);
		assertNotNull("No " + annotationType.getSimpleName() + " at '" + property + "'.", result);
		return result;
	}

	private static PropertyDescriptor property(Class<?> type, String property) {
		return TypedConfiguration.getConfigurationDescriptor(type).getProperty(property);
	}

	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestApplicationCustomizations.class, TypeIndex.Module.INSTANCE));
	}

}
