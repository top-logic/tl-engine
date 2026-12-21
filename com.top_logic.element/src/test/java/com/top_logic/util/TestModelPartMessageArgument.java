/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.TLI18NKey;
import com.top_logic.model.visit.I18NConstants;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link Resources#transformMessageArgument(Object)} for the elements of the application
 * model: a message shows the label the user sees everywhere else, but in the language of the message.
 */
@SuppressWarnings("javadoc")
public class TestModelPartMessageArgument extends BasicTestCase {

	private static final List<Locale> LOCALES = List.of(Locale.ENGLISH, Locale.GERMAN);

	/** In the language of the session, the argument is the label of the {@link MetaLabelProvider}. */
	public void testSameLabelInLanguageOfSession() throws Exception {
		for (Locale locale : LOCALES) {
			Map<TLModelPart, String> expected = sessionLabels(locale);
			executeInLocale(locale, () -> assertArguments(expected, Resources.getInstance()));
		}
	}

	/**
	 * In a message of another language, the argument is the label a session in that language shows.
	 */
	public void testLabelInLanguageOfMessage() throws Exception {
		Map<TLModelPart, String> english = sessionLabels(Locale.ENGLISH);
		Map<TLModelPart, String> german = sessionLabels(Locale.GERMAN);

		Set<ModelKind> translated = new TreeSet<>();
		for (TLModelPart part : english.keySet()) {
			if (!english.get(part).equals(german.get(part))) {
				translated.add(part.getModelKind());
			}
		}
		assertTrue("Translated labels only of: " + translated, translated.containsAll(Set.of(ModelKind.MODULE,
			ModelKind.CLASS, ModelKind.PROPERTY, ModelKind.REFERENCE, ModelKind.ENUMERATION, ModelKind.CLASSIFIER)));

		executeInLocale(Locale.GERMAN, () -> assertArguments(english, Resources.getInstance(Locale.ENGLISH)));
		executeInLocale(Locale.ENGLISH, () -> assertArguments(german, Resources.getInstance(Locale.GERMAN)));
	}

	/** A label given by an annotation is used as well. */
	public void testAnnotatedLabel() throws Exception {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			List<TLModelPart> annotated = new ArrayList<>();
			for (ModelKind kind : List.of(ModelKind.MODULE, ModelKind.CLASS, ModelKind.PROPERTY, ModelKind.ENUMERATION,
				ModelKind.CLASSIFIER)) {
				TLModelPart part = modelParts().stream().filter(p -> p.getModelKind() == kind).findFirst().get();
				TLI18NKey annotation = TypedConfiguration.newConfigItem(TLI18NKey.class);
				annotation.setValue(I18NConstants.MODEL_NAME);
				part.setAnnotation(annotation);
				annotated.add(part);
			}

			for (Locale locale : LOCALES) {
				Resources resources = Resources.getInstance(locale);
				String expected = resources.getString(I18NConstants.MODEL_NAME);
				for (TLModelPart part : annotated) {
					assertEquals(part.toString(), expected, resources.transformMessageArgument(part));
				}
				Map<TLModelPart, String> labels = sessionLabels(locale);
				for (TLModelPart part : annotated) {
					assertEquals(part.toString(), expected, labels.get(part));
				}
			}
			tx.rollback();
		}
	}

	private static void assertArguments(Map<TLModelPart, String> expected, Resources resources) {
		for (Entry<TLModelPart, String> entry : expected.entrySet()) {
			assertEquals(entry.getKey().toString(), entry.getValue(),
				resources.transformMessageArgument(entry.getKey()));
		}
	}

	/** The labels a session in the given language shows. */
	private static Map<TLModelPart, String> sessionLabels(Locale locale) throws Exception {
		Map<TLModelPart, String> result = new LinkedHashMap<>();
		executeInLocale(locale, () -> {
			for (TLModelPart part : modelParts()) {
				result.put(part, MetaLabelProvider.INSTANCE.getLabel(part));
			}
		});
		return result;
	}

	private static List<TLModelPart> modelParts() {
		List<TLModelPart> result = new ArrayList<>();
		result.add(ModelService.getApplicationModel());
		for (TLModule module : ModelService.getApplicationModel().getModules()) {
			result.add(module);
			for (TLType type : module.getTypes()) {
				result.add(type);
				if (type instanceof TLEnumeration enumeration) {
					result.addAll(enumeration.getClassifiers());
				} else if (type instanceof TLStructuredType structured) {
					result.addAll(structured.getLocalParts());
				}
			}
		}
		return result;
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestModelPartMessageArgument.class, LabelProviderService.Module.INSTANCE));
	}

}
