/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.meta.form.tag.StringTagProvider;
import com.top_logic.element.meta.form.tag.TagProviderAnnotation;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ConfigType;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.annotate.util.AttributeSettings.AttributeSetting;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.io.annotation.TLExportBinding;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.CompatibilityService;

/**
 * Test of the {@link AttributeSettings} with the configuration of this module.
 */
@SuppressWarnings("javadoc")
public class TestAttributeSettings extends TestCase {

	private static final String STRING = LegacyTypeCodes.IMPLEMENTATION_STRING;

	private TLModule _module;

	private TLPrimitive _type;

	private TLStructuredTypePart _part;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_module = TLModelUtil.addModule(new TLModelImpl(), "test");
		_type = TLModelUtil.addDatatype(_module, _module, "Text", Kind.STRING);
		TLClass owner = TLModelUtil.addClass(_module, "Owner");
		_part = TLModelUtil.addProperty(owner, "part", _type);
	}

	@Override
	protected void tearDown() throws Exception {
		_part = null;
		_type = null;
		_module = null;
		super.tearDown();
	}

	/**
	 * The export binding is configured in <code>tl-element</code>, the tag provider in this module.
	 */
	public void testMergedFromTwoFiles() {
		AttributeSetting setting = AttributeSettings.getSetting(STRING);
		assertNotNull(setting.getAnnotation(TLExportBinding.class));
		assertNotNull(setting.getAnnotation(TagProviderAnnotation.class));
	}

	public void testUnknownKind() {
		assertNull(AttributeSettings.getSetting("unknown"));
		annotate(_part, "unknown");
		assertNull(_part.getAnnotation(TLExportBinding.class));
	}

	public void testDefaultsOfAttribute() {
		assertNull(_part.getAnnotation(TagProviderAnnotation.class));

		annotate(_part, STRING);
		assertStringDefaults(_part);
		assertNull(_type.getAnnotation(TagProviderAnnotation.class));
	}

	public void testDefaultsOfType() {
		annotate(_type, STRING);
		assertStringDefaults(_type);
		assertStringDefaults(_part);
	}

	/** The annotation of the attribute itself wins over the settings of its kind. */
	public void testOwnAnnotation() {
		annotate(_part, STRING);
		TagProviderAnnotation own = TypedConfiguration.newConfigItem(TagProviderAnnotation.class);
		_part.setAnnotation(own);
		assertSame(own, _part.getAnnotation(TagProviderAnnotation.class));
	}

	/** An enumeration has its kind without annotation. */
	public void testEnumeration() {
		TLEnumeration enumeration = TLModelUtil.addEnumeration(_module, "Enum");
		assertEquals(AttributeSettings.CLASSIFICATION, AttributeSettings.getConfigType(enumeration));
		assertNotNull(enumeration.getAnnotation(TagProviderAnnotation.class));
	}

	@SuppressWarnings("deprecation")
	public void testTypeCode() {
		annotate(_type, STRING);
		assertEquals("Constant", LegacyTypeCodes.TYPE_STRING, AttributeOperations.getMetaAttributeType(_part));
		annotate(_part, "NAME");
		assertEquals("Configured", LegacyTypeCodes.TYPE_STRING, AttributeOperations.getMetaAttributeType(_part));
		annotate(_part, "0x0004");
		assertEquals("Number", LegacyTypeCodes.TYPE_LONG, AttributeOperations.getMetaAttributeType(_part));
		annotate(_part, "unknown");
		try {
			AttributeOperations.getMetaAttributeType(_part);
			fail("There is no type code.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
		assertEquals(STRING, LegacyTypeCodes.getTypeName(LegacyTypeCodes.TYPE_STRING));
	}

	private static void assertStringDefaults(TLModelPart part) {
		assertNotNull(part.getAnnotation(TLExportBinding.class));
		assertSame(StringTagProvider.class,
			part.getAnnotation(TagProviderAnnotation.class).getImpl().getImplementationClass());
	}

	private static void annotate(TLModelPart part, String configType) {
		ConfigType annotation = TypedConfiguration.newConfigItem(ConfigType.class);
		annotation.setValue(configType);
		part.setAnnotation(annotation);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestAttributeSettings.class, CompatibilityService.Module.INSTANCE));
	}

}
