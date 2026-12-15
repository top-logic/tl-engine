/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test of the storage attribute of an {@link AttributeWithFallbackStorage}: which attributes the
 * model editor offers, and how a storage attribute that is never empty is recognized and reported.
 */
@SuppressWarnings("javadoc")
public class TestFallbackStorageAttribute extends TestWithModelExtension {

	private static final String MODULE = TestFallbackStorageAttribute.class.getName();

	private static final String STRING = "tl.core:String";

	private static final String FLAG = "flag";

	private static final String BOOLEAN = "booleanStorage";

	private static final String TRISTATE = "tristateStorage";

	private static final String FALLBACK = "booleanFallback";

	private static final String TEXT = "text";

	private static final String OTHER_TEXT = "otherText";

	private TLModule _module;

	private TLClass _type;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_module = addModule(MODULE);
		_type = addClass(_module, "Holder");
		try (Transaction tx = beginTX()) {
			addProperty(_type, BOOLEAN, TypeSpec.BOOLEAN_TYPE);
			addProperty(_type, TRISTATE, TypeSpec.TRISTATE_TYPE);
			addProperty(_type, FALLBACK, TypeSpec.BOOLEAN_TYPE);
			addProperty(_type, TEXT, STRING);
			addProperty(_type, OTHER_TEXT, STRING);
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		delete(_module);
		super.tearDown();
	}

	/**
	 * A boolean attribute can store its explicit value in a tristate attribute, which is offered
	 * first, and in a boolean attribute. All other attributes store their explicit value in an
	 * attribute of their own type.
	 */
	public void testStorageOptions() throws Exception {
		assertEquals(List.of(TRISTATE, BOOLEAN, FALLBACK), storageOptions(TypeSpec.BOOLEAN_TYPE, false));
		assertEquals(List.of(TRISTATE), storageOptions(TypeSpec.TRISTATE_TYPE, false));
		assertEquals(List.of(TEXT, OTHER_TEXT), storageOptions(STRING, false));
		assertEquals(List.of(), storageOptions(TypeSpec.BOOLEAN_TYPE, true));
	}

	/**
	 * The fallback value is the value of the attribute and therefore comes from an attribute of the
	 * same type.
	 */
	public void testFallbackOptions() throws Exception {
		assertEquals(List.of(BOOLEAN, FALLBACK), options(AttributeWithFallbackStorage.Config.FALLBACK_ATTRIBUTE,
			TypeSpec.BOOLEAN_TYPE, false));
	}

	public void testCanInherit() {
		try (Transaction tx = beginTX()) {
			assertTrue(canInherit(addFallbackProperty(_type, FLAG, TypeSpec.BOOLEAN_TYPE, TRISTATE)));
			assertFalse(canInherit(addFallbackProperty(_type, "filled", TypeSpec.BOOLEAN_TYPE, BOOLEAN)));
			assertTrue(canInherit(addFallbackProperty(_type, "label", STRING, TEXT)));

			TLProperty nullable = addProperty(_type, "nullable", TypeSpec.BOOLEAN_TYPE);
			nullable.setAnnotation(nullableStorage());
			assertTrue("The mapping of the storage attribute decides, not its type.",
				canInherit(addFallbackProperty(_type, "nullableFlag", TypeSpec.BOOLEAN_TYPE, "nullable")));
			// The changes are not committed.
		}
	}

	/**
	 * The load of a model reports an attribute whose storage attribute is never empty once and names
	 * the remedy. An override of this attribute and the models of the engine are not reported.
	 */
	public void testLoadReportsStorageNeverEmpty() {
		try (Transaction tx = beginTX()) {
			addFallbackProperty(_type, FLAG, TypeSpec.BOOLEAN_TYPE, TRISTATE);
			addFallbackProperty(_type, "filled", TypeSpec.BOOLEAN_TYPE, BOOLEAN);
			TLClass specialization = TLModelUtil.addClass(_module, "Specialization");
			specialization.getGeneralizations().add(_type);
			addProperty(specialization, "filled", TypeSpec.BOOLEAN_TYPE);

			BufferingProtocol log = new BufferingProtocol();
			DynamicModelService.logAttributesWithoutInheritance(log, ModelService.getApplicationModel());

			assertEquals(List.of(), log.getErrors());
			List<String> warnings = log.getInfos();
			assertEquals(warnings.toString(), 1, warnings.size());
			String warning = warnings.get(0);
			assertTrue(warning, warning.contains("'" + TLModelUtil.qualifiedName(_type) + "#filled'"));
			assertTrue(warning, warning.contains("'" + TLModelUtil.qualifiedName(_type) + "#" + BOOLEAN + "'"));
			assertTrue(warning, warning.contains("'" + TypeSpec.TRISTATE_TYPE + "'"));
		}
	}

	private List<String> storageOptions(String typeSpec, boolean multiple) throws Exception {
		return options(AttributeWithFallbackStorage.Config.STORAGE_ATTRIBUTE, typeSpec, multiple);
	}

	/**
	 * The names of the attributes the model editor offers for the given property of the storage of an
	 * attribute of the given type.
	 */
	private List<String> options(String configProperty, String typeSpec, boolean multiple) throws Exception {
		Options options = TypedConfiguration.getConfigurationDescriptor(AttributeWithFallbackStorage.Config.class)
			.getProperty(configProperty).getAnnotation(Options.class);
		AttributeWithFallbackStorage.Config.CompatibleAttributes function =
			(AttributeWithFallbackStorage.Config.CompatibleAttributes) options.fun().getConstructor().newInstance();
		return function.apply(null, _type, TLModelUtil.findType(typeSpec), multiple).stream()
			.map(TLStructuredTypePart::getName).toList();
	}

	private static boolean canInherit(TLStructuredTypePart part) {
		return ((StorageWithFallback) part.getStorageImplementation()).canInherit();
	}

	private static TLProperty addProperty(TLClass type, String name, String typeSpec) {
		return TLModelUtil.addProperty(type, name, TLModelUtil.findType(typeSpec));
	}

	private static TLProperty addFallbackProperty(TLClass type, String name, String typeSpec,
			String storageAttribute) {
		AttributeWithFallbackStorage.Config<?> storage =
			TypedConfiguration.newConfigItem(AttributeWithFallbackStorage.Config.class);
		storage.update(storage.descriptor().getProperty(AttributeWithFallbackStorage.Config.STORAGE_ATTRIBUTE),
			storageAttribute);
		storage.update(storage.descriptor().getProperty(AttributeWithFallbackStorage.Config.FALLBACK_ATTRIBUTE),
			STRING.equals(typeSpec) ? OTHER_TEXT : FALLBACK);
		TLProperty result = addProperty(type, name, typeSpec);
		result.setAnnotation(storage(storage));
		return result;
	}

	/**
	 * A primitive storage whose own mapping keeps an empty value, whatever the type of the attribute
	 * does.
	 */
	private static TLStorage nullableStorage() {
		DirectMapping.Config<Boolean> mapping = TypedConfiguration.newConfigItem(DirectMapping.Config.class);
		mapping.update(mapping.descriptor().getProperty(DirectMapping.Config.APPLICATION_TYPE), Boolean.class);
		mapping.setImplementationClass(directMapping());
		PrimitiveStorage.Config<?> storage = TypedConfiguration.newConfigItem(PrimitiveStorage.Config.class);
		storage.setStorageMapping(mapping);
		return storage(storage);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static Class<DirectMapping<Boolean>> directMapping() {
		return (Class) DirectMapping.class;
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static TLStorage storage(PolymorphicConfiguration<?> config) {
		TLStorage annotation = TypedConfiguration.newConfigItem(TLStorage.class);
		annotation.setImplementation((PolymorphicConfiguration) config);
		return annotation;
	}

	public static Test suite() {
		return suite(TestFallbackStorageAttribute.class);
	}

}
