/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.meta.form.FieldProviders;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ConfigType;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.annotate.RenderWholeLineAnnotation;
import com.top_logic.model.annotate.ui.MultiLine;
import com.top_logic.model.annotate.ui.ReferenceDisplay;
import com.top_logic.model.annotate.ui.ReferencePresentation;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.CompatibilityService;

/**
 * Test that {@link AttributeOperations#renderWholeLine(TLStructuredTypePart, com.top_logic.element.meta.form.EditContext)}
 * and the fields of the classic UI use the whole line for the same attributes.
 */
@SuppressWarnings("javadoc")
public class TestRenderWholeLine extends TestCase {

	private static final List<Boolean> OPTIONAL_BOOLEAN = Arrays.asList(null, Boolean.TRUE, Boolean.FALSE);

	private static final List<ReferencePresentation> OPTIONAL_PRESENTATION =
		Arrays.asList(null, ReferencePresentation.TABLE, ReferencePresentation.POP_UP);

	private TLModule _module;

	private int _nextId;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TLModel model = new TLModelImpl();
		_module = TLModelUtil.addModule(model, "test");
	}

	@Override
	protected void tearDown() throws Exception {
		_module = null;
		super.tearDown();
	}

	public void testSameDecisionInAllUIs() {
		Set<String> wide = new TreeSet<>();
		Set<String> multiLineWide = new TreeSet<>();
		Set<String> compositionWide = new TreeSet<>();
		AttributeSettings.Config settings = ApplicationConfig.getInstance().getConfig(AttributeSettings.Config.class);
		for (String configType : settings.getAttributeSettings().keySet()) {
			for (boolean configTypeAtPart : new boolean[] { true, false }) {
				for (Boolean multiLine : OPTIONAL_BOOLEAN) {
					for (Boolean wholeLine : OPTIONAL_BOOLEAN) {
						TLStructuredTypePart property = property(configType, configTypeAtPart);
						annotate(property, multiLine, wholeLine, null);
						boolean result = assertSameDecision(configType, property);

						if (wholeLine != null) {
							assertEquals(wholeLine.booleanValue(), result);
						} else if (result) {
							(multiLine == Boolean.TRUE ? multiLineWide : wide).add(configType);
						}
						for (ReferencePresentation presentation : OPTIONAL_PRESENTATION) {
							for (boolean composite : new boolean[] { true, false }) {
								TLStructuredTypePart reference = reference(configType, configTypeAtPart, composite);
								annotate(reference, multiLine, wholeLine, presentation);
								boolean referenceResult = assertSameDecision(configType, reference);
								if (wholeLine == null && multiLine == null && presentation == null && composite
									&& referenceResult) {
									compositionWide.add(configType);
								}
							}
						}
					}
				}
			}
		}
		assertEquals(Set.of("COMPOSITION", "WEBFOLDER"), wide);
		assertEquals(Set.of("COMPOSITION", "WEBFOLDER", "STRING", "NAME", "URL"), multiLineWide);
		assertEquals(Set.of("COMPOSITION", "WEBFOLDER", "REFERENCE"), compositionWide);
	}

	public void testWithoutConfigType() {
		for (boolean composite : new boolean[] { true, false }) {
			assertFalse(assertSameDecision("no type", reference(null, false, composite)));
		}
	}

	private boolean assertSameDecision(String message, TLStructuredTypePart part) {
		SimpleEditContext context = SimpleEditContext.createContext(part);
		boolean result = AttributeOperations.renderWholeLine(part, context);
		assertEquals(message, FieldProviders.renderWholeLine(part, context), result);
		return result;
	}

	private void annotate(TLStructuredTypePart part, Boolean multiLine, Boolean wholeLine,
			ReferencePresentation presentation) {
		if (multiLine != null) {
			MultiLine annotation = TypedConfiguration.newConfigItem(MultiLine.class);
			annotation.setValue(multiLine);
			part.setAnnotation(annotation);
		}
		if (wholeLine != null) {
			RenderWholeLineAnnotation annotation = TypedConfiguration.newConfigItem(RenderWholeLineAnnotation.class);
			annotation.setValue(wholeLine);
			part.setAnnotation(annotation);
		}
		if (presentation != null) {
			ReferenceDisplay annotation = TypedConfiguration.newConfigItem(ReferenceDisplay.class);
			annotation.setValue(presentation);
			part.setAnnotation(annotation);
		}
	}

	private TLStructuredTypePart property(String configType, boolean configTypeAtPart) {
		TLClass owner = TLModelUtil.addClass(_module, newName());
		TLPrimitive type = TLModelUtil.addDatatype(_module, _module, newName(), Kind.STRING);
		TLStructuredTypePart part = TLModelUtil.addProperty(owner, "part", type);
		(configTypeAtPart ? part : type).setAnnotation(configType(configType));
		return part;
	}

	private TLReference reference(String configType, boolean configTypeAtPart, boolean composite) {
		TLClass owner = TLModelUtil.addClass(_module, newName());
		TLClass type = TLModelUtil.addClass(_module, newName());
		TLReference part = TLModelUtil.addReference(owner, "part",
			TLModelUtil.addForwardReferenceEnd(owner, "part", type, composite));
		if (configType != null) {
			(configTypeAtPart ? part : type).setAnnotation(configType(configType));
		}
		return part;
	}

	private ConfigType configType(String value) {
		ConfigType result = TypedConfiguration.newConfigItem(ConfigType.class);
		result.setValue(value);
		return result;
	}

	private String newName() {
		return "name" + _nextId++;
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestRenderWholeLine.class, CompatibilityService.Module.INSTANCE));
	}

}
