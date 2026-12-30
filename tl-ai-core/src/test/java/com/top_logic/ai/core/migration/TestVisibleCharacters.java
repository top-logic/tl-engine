/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.util.Map;
import java.util.TreeMap;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.migration.model.AddTLAnnotations;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Tests the migration {@value #VERSION}: it gives a stored model the input controls and the definition
 * of the transcript the model of the conversations declares.
 */
public class TestVisibleCharacters extends BasicTestCase {

	private static final String VERSION = "Ticket_31057_visible_characters";

	/** The attributes with an input control are the ones of the migration, with the same control. */
	public void testMigrationAddsWhatTheModelDeclares() throws Exception {
		Map<String, String> migrated = new TreeMap<>();
		for (PolymorphicConfiguration<?> processor : TestDeleteRecordedSessions.readMigration(VERSION)
			.getProcessors()) {
			AddTLAnnotations.Config added = (AddTLAnnotations.Config) processor;
			TLInputControl control = added.getAnnotation(TLInputControl.class);
			if (control != null) {
				migrated.put(added.getName(), control(control));
			}
		}

		assertEquals(declared(), migrated);
	}

	/** The definition of the transcript of a run is the one the model declares. */
	public void testMigrationUpdatesTheTranscript() {
		TLStructuredTypePart shipped = TlAiExecutionFactory.getTranscriptHtmlAgentExecutionAttr();
		AddTLAnnotations.Config added = TestDeleteRecordedSessions.readMigration(VERSION).getProcessors().stream()
			.map(AddTLAnnotations.Config.class::cast)
			.filter(config -> TLModelUtil.qualifiedName(shipped).equals(config.getName()))
			.findFirst().get();

		assertEquals(storage(shipped.getAnnotation(TLStorage.class)), storage(added.getAnnotation(TLStorage.class)));
	}

	private static String storage(TLStorage annotation) {
		return TestDeleteRecordedSessions.normalized(TypedConfiguration.toString(annotation));
	}

	/** Repeated, the migration changes nothing. */
	public void testRepeated() throws Exception {
		CommittedMigration.runVersion(VERSION);
		CommittedMigration.runVersion(VERSION);
	}

	/** The controls of the attributes the model declares, by their qualified names. */
	private static Map<String, String> declared() {
		Map<String, String> result = new TreeMap<>();
		for (TLType type : DynamicModelService.getApplicationModel()
			.getModule(TlAiExecutionFactory.TL_AI_EXECUTION_STRUCTURE).getTypes()) {
			if (type instanceof TLClass tlClass) {
				for (TLStructuredTypePart part : tlClass.getLocalParts()) {
					TLInputControl control = part.getAnnotation(TLInputControl.class);
					if (control != null) {
						result.put(TLModelUtil.qualifiedName(part), control(control));
					}
				}
			}
		}
		return result;
	}

	private static String control(TLInputControl annotation) {
		return TypedConfiguration.toString(annotation.getImpl());
	}

	/** The suite, against a knowledge base with the model. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestVisibleCharacters.class),
				ModelService.Module.INSTANCE));
	}

}
