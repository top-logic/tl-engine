/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry.OverrideConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelCapabilities;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelModalities;
import com.top_logic.ai.core.tools.perception.Modality;
import com.top_logic.ai.core.tools.perception.ModelPerception;
import com.top_logic.ai.core.tools.perception.PerceptionSupport;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationSchemaConstants;
import com.top_logic.basic.config.TypedConfiguration;

/**
 * Whether a model with own model data takes attachments: what
 * {@link OverrideConfig#getAttachment()} states, what the catalog says where it states nothing, and
 * what {@link ModelPerception} concludes from the result for images and for PDF.
 */
public class TestOwnModelAttachments extends TestCase {

	private static final String MODEL = "test-model";

	/** Reading a configuration resolves classes through the {@code TypeIndex}. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestOwnModelAttachments.class));
	}

	/**
	 * Own data that only names limits says nothing about the attachments of a model the catalog
	 * does not know: nothing is known, which is not "no".
	 */
	public void testNoStatementWithoutCatalogEntryIsUnknown() {
		ModelInfo info = ModelCatalogEntry.overrideToModelInfo(override(AttachmentStatement.NOT_STATED), null);

		assertNull(info.capabilities().attachment());
		assertSupport(PerceptionSupport.UNKNOWN, PerceptionSupport.UNKNOWN, info);
	}

	/** Own data without a statement keeps what the catalog says, for each kind of file. */
	public void testNoStatementKeepsTheCatalog() {
		ModelInfo imagesOnly = ModelCatalogEntry.overrideToModelInfo(override(AttachmentStatement.NOT_STATED),
			catalog(false, List.of("text", "image")));
		assertSupport(PerceptionSupport.SUPPORTED, PerceptionSupport.UNSUPPORTED, imagesOnly);

		ModelInfo textOnly = ModelCatalogEntry.overrideToModelInfo(override(AttachmentStatement.NOT_STATED),
			catalog(false, List.of("text")));
		assertSupport(PerceptionSupport.UNSUPPORTED, PerceptionSupport.UNSUPPORTED, textOnly);

		ModelInfo flagOnly = ModelCatalogEntry.overrideToModelInfo(override(AttachmentStatement.NOT_STATED), catalog(true, null));
		assertSupport(PerceptionSupport.SUPPORTED, PerceptionSupport.SUPPORTED, flagOnly);
	}

	/** An own "yes" holds for a model the catalog does not know. */
	public void testYesWithoutCatalogEntry() {
		ModelInfo info = ModelCatalogEntry.overrideToModelInfo(override(AttachmentStatement.YES), null);

		assertSupport(PerceptionSupport.SUPPORTED, PerceptionSupport.SUPPORTED, info);
	}

	/** An own "no" holds for a model the catalog does not know. */
	public void testNoWithoutCatalogEntry() {
		ModelInfo info = ModelCatalogEntry.overrideToModelInfo(override(AttachmentStatement.NO), null);

		assertSupport(PerceptionSupport.UNSUPPORTED, PerceptionSupport.UNSUPPORTED, info);
	}

	/** An own "yes" decides for images and for PDF, also where the catalog lists text input only. */
	public void testYesWinsOverTheModalitiesOfTheCatalog() {
		ModelInfo info =
			ModelCatalogEntry.overrideToModelInfo(override(AttachmentStatement.YES), catalog(false, List.of("text")));

		assertSupport(PerceptionSupport.SUPPORTED, PerceptionSupport.SUPPORTED, info);
	}

	/** An own "no" decides for images and for PDF, also where the catalog lists both as input. */
	public void testNoWinsOverTheModalitiesOfTheCatalog() {
		ModelInfo info = ModelCatalogEntry.overrideToModelInfo(override(AttachmentStatement.NO),
			catalog(true, List.of("text", "image", "pdf")));

		assertSupport(PerceptionSupport.UNSUPPORTED, PerceptionSupport.UNSUPPORTED, info);
	}

	/**
	 * Stored own data from before the statement existed loads unchanged and makes no statement; a
	 * stored statement is read back.
	 */
	public void testStoredOwnData() throws ConfigurationException {
		assertEquals(AttachmentStatement.NOT_STATED, read("context-window=\"1000\" max-output=\"100\"").getAttachment());
		assertEquals(AttachmentStatement.NO, read(OverrideConfig.ATTACHMENT + "=\"false\"").getAttachment());

		OverrideConfig stated = override(AttachmentStatement.YES);
		OverrideConfig stored = (OverrideConfig) TypedConfiguration.fromString(TypedConfiguration.toString(stated));
		assertEquals(AttachmentStatement.YES, stored.getAttachment());
	}

	private static void assertSupport(PerceptionSupport image, PerceptionSupport pdf, ModelInfo info) {
		ModelPerception perception = new ModelPerception(MODEL, info);
		assertEquals("Images.", image, perception.support(Modality.IMAGE));
		assertEquals("PDF.", pdf, perception.support(Modality.PDF));
	}

	private static ModelInfo catalog(boolean attachment, List<String> input) {
		ModelModalities modalities = input == null ? null : new ModelModalities(input, List.of("text"));
		return new ModelInfo(MODEL, null, new ModelInfo.ModelLimits(200_000, 64_000, 0),
			new ModelCapabilities(false, true, true, Boolean.valueOf(attachment), false, modalities, null),
			null, null, false, null);
	}

	private static OverrideConfig override(AttachmentStatement attachment) {
		OverrideConfig config = TypedConfiguration.newConfigItem(OverrideConfig.class);
		config.update(config.descriptor().getProperty(OverrideConfig.NAME_ATTRIBUTE), MODEL);
		config.update(config.descriptor().getProperty(OverrideConfig.ATTACHMENT), attachment);
		return config;
	}

	private static OverrideConfig read(String attributes) throws ConfigurationException {
		return (OverrideConfig) TypedConfiguration.fromString("<model xmlns:config=\""
			+ ConfigurationSchemaConstants.CONFIG_NS + "\" config:interface=\"" + OverrideConfig.class.getName()
			+ "\" name=\"" + MODEL + "\" " + attributes + "/>");
	}
}
