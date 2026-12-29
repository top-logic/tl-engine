/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.formeditor;

import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.element.layout.formeditor.definition.FieldDefinition;
import com.top_logic.element.layout.formeditor.definition.GroupDefinition;
import com.top_logic.element.layout.formeditor.definition.OtherAttributes;
import com.top_logic.element.layout.formeditor.definition.TLFormDefinition;
import com.top_logic.element.layout.formeditor.definition.TabbarDefinition;
import com.top_logic.element.layout.formeditor.definition.TabbarDefinition.TabDefinition;
import com.top_logic.element.layout.formeditor.definition.TitleDefinition;
import com.top_logic.element.layout.formeditor.implementation.FieldDefinitionTemplateProvider;
import com.top_logic.element.layout.formeditor.implementation.GroupDefinitionTemplateProvider;
import com.top_logic.element.layout.formeditor.implementation.OtherAttributesTemplateProvider;
import com.top_logic.element.layout.formeditor.implementation.TabDefinitionTemplateProvider;
import com.top_logic.element.layout.formeditor.implementation.TabbarDefinitionTemplateProvider;
import com.top_logic.element.layout.formeditor.implementation.TitleDefinitionTemplateProvider;
import com.top_logic.gui.config.ApplicationCustomizations;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.model.form.definition.ColumnsDefinition;
import com.top_logic.model.form.definition.EmptyCellDefinition;
import com.top_logic.model.form.definition.FormDefinition;
import com.top_logic.model.form.definition.FrameDefinition;
import com.top_logic.model.form.definition.SeparatorDefinition;
import com.top_logic.model.form.implementation.ColumnsDefinitionTemplateProvider;
import com.top_logic.model.form.implementation.EmptyCellDefinitionTemplateProvider;
import com.top_logic.model.form.implementation.FormDefinitionTemplateProvider;
import com.top_logic.model.form.implementation.FrameDefinitionTemplateProvider;
import com.top_logic.model.form.implementation.SeparatorDefinitionTemplateProvider;

/**
 * Test of the persistent format of {@link FormDefinition}s.
 * 
 * <p>
 * Form definitions are stored in the database, the XML read and written must therefore not change.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestFormDefinitionFormat extends TestCase {

	private static final String XML_HEADER = "<?xml version=\"1.0\" ?>";

	private static final String NAMESPACE = " xmlns:config=\"http://www.top-logic.com/ns/config/6.0\"";

	private static final String CONTENT = ""
		+ "<title level=\"H2\"><label><en>Title</en></label></title>"
		+ "<field attribute=\"name\" visibility=\"read-only\"><annotations><multi-line></multi-line></annotations></field>"
		+ "<columnsLayout columns=\"THREE\" lineBreak=\"false\"><field attribute=\"a\"></field><emptyCell></emptyCell></columnsLayout>"
		+ "<group collapsible=\"false\">"
		+ "<frame showBorder=\"false\" cssClass=\"x\"><field attribute=\"b\"></field><separator visible=\"false\"></separator></frame>"
		+ "<label><en>Group</en></label></group>"
		+ "<tabbar uuid=\"0815\"><tabs>"
		+ "<tab><field attribute=\"c\"></field><label><en>Tab</en></label></tab>"
		+ "</tabs></tabbar>"
		+ "<other-attributes showBorder=\"false\"></other-attributes>";

	private static final String FIELD_A = "<field attribute=\"a\"></field>";

	private static final String CUSTOM_FIELD =
		"<field class=\"" + CustomField.class.getName() + "\" attribute=\"b\"></field>";

	/** Special display of a field. */
	public static class CustomField extends FieldDefinitionTemplateProvider {

		/** Creates a {@link CustomField}. */
		public CustomField(InstantiationContext context, FieldDefinition config) {
			super(context, config);
		}
	}

	/** Special display of a form. */
	public static class CustomForm extends FormDefinitionTemplateProvider {

		/** Creates a {@link CustomForm}. */
		public CustomForm(InstantiationContext context, FormDefinition config) {
			super(context, config);
		}
	}

	public void testRoundTrip() throws ConfigurationException {
		assertRoundTrip(CONTENT);
	}

	public void testRoundTripCustomClass() throws ConfigurationException {
		assertRoundTrip(FIELD_A + CUSTOM_FIELD);

		String customForm = document(" class=\"" + CustomForm.class.getName() + "\"", FIELD_A);
		assertEquals(customForm, rewrite(FormDefinition.class, customForm));
	}

	/**
	 * The default implementation class is not written, even if it was given explicitly.
	 */
	public void testExplicitDefaultClass() throws ConfigurationException {
		String input = "<field class=\"" + FieldDefinitionTemplateProvider.class.getName() + "\" attribute=\"a\"/>";
		assertEquals(annotation("", FIELD_A), rewrite(TLFormDefinition.class, annotation("", input)));
		assertEquals(document("", FIELD_A), rewrite(FormDefinition.class,
			document(" class=\"" + FormDefinitionTemplateProvider.class.getName() + "\"", input)));
	}

	/**
	 * A content element may be given by its implementation class only.
	 */
	public void testContentByClass() throws ConfigurationException {
		String input = "<content>"
			+ "<entry class=\"" + FieldDefinitionTemplateProvider.class.getName() + "\" attribute=\"a\"/>"
			+ "<entry class=\"" + CustomField.class.getName() + "\" attribute=\"b\"/>"
			+ "</content>";
		assertEquals(annotation("", FIELD_A + CUSTOM_FIELD), rewrite(TLFormDefinition.class, annotation("", input)));
	}

	/**
	 * Without a context defining its type, the type and the implementation class are written.
	 */
	public void testWithoutContext() throws ConfigurationException {
		String xml = TypedConfiguration.toStringRaw(read(FormDefinition.class, document("", FIELD_A)));
		assertEquals(XML_HEADER + "<config" + NAMESPACE + " config:interface=\"" + FormDefinition.class.getName()
			+ "\" class=\"" + FormDefinitionTemplateProvider.class.getName() + "\" columns=\"TWO\">" + FIELD_A + "</config>",
			xml);
		assertEquals(xml, TypedConfiguration.toStringRaw(TypedConfiguration.fromString(xml)));
	}

	public void testDefaultImplementations() {
		assertImplementation(FormDefinitionTemplateProvider.class, FormDefinition.class);
		assertImplementation(ColumnsDefinitionTemplateProvider.class, ColumnsDefinition.class);
		assertImplementation(EmptyCellDefinitionTemplateProvider.class, EmptyCellDefinition.class);
		assertImplementation(FrameDefinitionTemplateProvider.class, FrameDefinition.class);
		assertImplementation(SeparatorDefinitionTemplateProvider.class, SeparatorDefinition.class);
		assertImplementation(FieldDefinitionTemplateProvider.class, FieldDefinition.class);
		assertImplementation(GroupDefinitionTemplateProvider.class, GroupDefinition.class);
		assertImplementation(OtherAttributesTemplateProvider.class, OtherAttributes.class);
		assertImplementation(TabbarDefinitionTemplateProvider.class, TabbarDefinition.class);
		assertImplementation(TabDefinitionTemplateProvider.class, TabbarDefinition.TabDefinition.class);
		assertImplementation(TitleDefinitionTemplateProvider.class, TitleDefinition.class);
	}

	private static void assertImplementation(Class<?> expected,
			Class<? extends PolymorphicConfiguration<?>> configType) {
		assertEquals(expected, TypedConfiguration.newConfigItem(configType).getImplementationClass());
	}

	private static String annotation(String attributes, String content) {
		return XML_HEADER + "<form-definition" + NAMESPACE + "><form" + attributes + " columns=\"TWO\">" + content
			+ "</form></form-definition>";
	}

	private static String document(String attributes, String content) {
		return XML_HEADER + "<form" + NAMESPACE + attributes + " columns=\"TWO\">" + content + "</form>";
	}

	private static void assertRoundTrip(String content) throws ConfigurationException {
		String annotation = annotation("", content);
		assertEquals(annotation, rewrite(TLFormDefinition.class, annotation));

		String document = document("", content);
		assertEquals(document, rewrite(FormDefinition.class, document));
	}

	private static String rewrite(Class<? extends ConfigurationItem> type, String xml) throws ConfigurationException {
		return TypedConfiguration.toStringRaw(rootTag(type), type, read(type, xml));
	}

	private static <T extends ConfigurationItem> T read(Class<T> type, String xml) throws ConfigurationException {
		return TypedConfiguration.parse(rootTag(type), type, CharacterContents.newContent(xml));
	}

	private static String rootTag(Class<?> type) {
		return type.getAnnotation(TagName.class).value();
	}

	/**
	 * An editor offers exactly the implementations displaying the element expected by the property.
	 */
	public void testOfferedImplementations() {
		assertOffered(TabbarDefinition.class, TabDefinition.class, TabDefinitionTemplateProvider.class);
		assertOffered(TLFormDefinition.class, FormDefinition.class, FormDefinitionTemplateProvider.class, CustomForm.class);
	}

	private static void assertOffered(Class<?> container, Class<?> elementType, Class<?>... expected) {
		PropertyDescriptor property = TypedConfiguration.getConfigurationDescriptor(container).getProperties().stream()
			.filter(p -> p.getElementType() == elementType)
			.findFirst().get();
		assertEquals(Set.of(expected),
			Set.copyOf(PropertyOptions.implementationOptions(ApplicationCustomizations.getInstance(), property)));
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestFormDefinitionFormat.class, TypeIndex.Module.INSTANCE));
	}

}
