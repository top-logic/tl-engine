/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.perception;

import java.nio.charset.StandardCharsets;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.LLMProviderServiceFixture;
import com.top_logic.ai.core.provider.PdfInput;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.provider.openai.OpenAICompatibleProviderConfig;
import com.top_logic.ai.tool.api.ToolContent;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * Tests that {@link ModelPerception#forModel(String)} answers PDF support through the provider
 * serving the model: a provider that converts PDFs can give one to every model, a provider that
 * sends the file leaves the answer to the model catalog.
 *
 * <p>
 * Each provider exposes a model the catalog describes as taking no attachments (a model override)
 * and a model the catalog has no entry for.
 * </p>
 */
public class TestModelPerception extends TestCase {

	private static final byte[] PDF_BYTES = "%PDF-1.7\nfake pdf body".getBytes(StandardCharsets.UTF_8);

	/** Chat Completions provider without setting: converts. */
	private static final String CHAT = "chat";

	/** Chat Completions provider with <code>pdf-input="file"</code>. */
	private static final String CHAT_FILE = "chat-file";

	/** Anthropic provider with <code>pdf-input="convert"</code>. */
	private static final String ANTHROPIC_CONVERT = "anthropic-convert";

	/** Anthropic provider without setting: sends the file. */
	private static final String ANTHROPIC_FILE = "anthropic-file";

	/** A model exposed by {@link #CHAT} and {@link #ANTHROPIC_FILE}, which disagree. */
	private static final String DISPUTED_MODEL = "disputed-model";

	/** The phrase of the refusal of {@link BinaryPerception} for a model that cannot view PDFs. */
	private static final String CANNOT_VIEW = "cannot view";

	/** The phrase of the hint of {@link BinaryPerception} for a model the catalog does not know. */
	private static final String UNVERIFIED = "unverified";

	private LLMProviderService _service;

	/**
	 * Parsing provider configurations resolves their nested configuration types through the
	 * <code>TypeIndex</code>, which needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestModelPerception.class)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_service = LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestModelPerception.class),
			serviceConfig(
				chatCompletions(CHAT, "", listed(CHAT) + "," + unlisted(CHAT) + "," + DISPUTED_MODEL),
				chatCompletions(CHAT_FILE, "pdf-input='file'", listed(CHAT_FILE) + "," + unlisted(CHAT_FILE)),
				anthropic(ANTHROPIC_CONVERT, "pdf-input='convert'",
					listed(ANTHROPIC_CONVERT) + "," + unlisted(ANTHROPIC_CONVERT)),
				anthropic(ANTHROPIC_FILE, "",
					listed(ANTHROPIC_FILE) + "," + unlisted(ANTHROPIC_FILE) + "," + DISPUTED_MODEL)));
	}

	@Override
	protected void tearDown() throws Exception {
		LLMProviderServiceFixture.stop(_service);
		_service = null;
		super.tearDown();
	}

	/**
	 * The effective PDF input of a model is the one of its provider.
	 */
	public void testPdfInputOfModel() {
		assertEquals(PdfInput.CONVERT, _service.getPdfInput(listed(CHAT)));
		assertEquals(PdfInput.FILE, _service.getPdfInput(listed(CHAT_FILE)));
		assertEquals(PdfInput.CONVERT, _service.getPdfInput(listed(ANTHROPIC_CONVERT)));
		assertEquals(PdfInput.FILE, _service.getPdfInput(listed(ANTHROPIC_FILE)));
		assertNull("Providers disagree.", _service.getPdfInput(DISPUTED_MODEL));
		assertNull("No provider exposes the model.", _service.getPdfInput("unknown-model"));
	}

	/**
	 * A Chat Completions provider without setting converts, so every model of it is given a PDF,
	 * although the catalog says the model takes no attachments or has no entry for it.
	 */
	public void testChatCompletionsConverts() {
		assertPdfShown(listed(CHAT));
		assertPdfShown(unlisted(CHAT));
	}

	/**
	 * An Anthropic provider with <code>pdf-input="convert"</code> gives every model a PDF.
	 */
	public void testAnthropicConvert() {
		assertPdfShown(listed(ANTHROPIC_CONVERT));
		assertPdfShown(unlisted(ANTHROPIC_CONVERT));
	}

	/**
	 * An Anthropic provider without setting sends the file, so the catalog decides: a model taking
	 * no attachments is refused, a model without entry gets the PDF with a hint.
	 */
	public void testAnthropicFileCatalogDecides() {
		assertPdfRefused(listed(ANTHROPIC_FILE));
		assertPdfWithHint(unlisted(ANTHROPIC_FILE));
	}

	/**
	 * A Chat Completions provider with <code>pdf-input="file"</code> leaves the decision to the
	 * catalog.
	 */
	public void testChatCompletionsFileCatalogDecides() {
		assertPdfRefused(listed(CHAT_FILE));
		assertPdfWithHint(unlisted(CHAT_FILE));
	}

	/**
	 * A model whose providers disagree on the PDF input gets the catalog's answer.
	 */
	public void testDisagreeingProvidersCatalogDecides() {
		assertPdfWithHint(DISPUTED_MODEL);
	}

	/**
	 * The PDF input does not change what the catalog says about images.
	 */
	public void testImageSupportUnchanged() {
		for (String provider : new String[] { CHAT, CHAT_FILE, ANTHROPIC_CONVERT, ANTHROPIC_FILE }) {
			for (String model : new String[] { listed(provider), unlisted(provider) }) {
				ModelPerception perception = ModelPerception.forModel(model);
				assertEquals(model, new ModelPerception(model, perception.modelInfo()).support(Modality.IMAGE),
					perception.support(Modality.IMAGE));
			}
		}
		assertEquals(PerceptionSupport.UNSUPPORTED,
			ModelPerception.forModel(listed(CHAT)).support(Modality.IMAGE));
		assertEquals(PerceptionSupport.UNKNOWN,
			ModelPerception.forModel(unlisted(ANTHROPIC_CONVERT)).support(Modality.IMAGE));
	}

	private static void assertPdfShown(String model) {
		ModelPerception perception = ModelPerception.forModel(model);
		assertEquals(model, PerceptionSupport.SUPPORTED, perception.support(Modality.PDF));

		BinaryPerception.Plan plan = plan(perception);
		assertTrue(model, plan.attaches());
		assertTrue(model, plan.attachment() instanceof ToolContent.Document);
		assertFalse(plan.message(), plan.message().contains(CANNOT_VIEW));
		assertFalse(plan.message(), plan.message().contains(UNVERIFIED));
	}

	private static void assertPdfRefused(String model) {
		ModelPerception perception = ModelPerception.forModel(model);
		assertEquals(model, PerceptionSupport.UNSUPPORTED, perception.support(Modality.PDF));

		BinaryPerception.Plan plan = plan(perception);
		assertFalse(model, plan.attaches());
		assertTrue(plan.message(), plan.message().contains(CANNOT_VIEW));
	}

	private static void assertPdfWithHint(String model) {
		ModelPerception perception = ModelPerception.forModel(model);
		assertEquals(model, PerceptionSupport.UNKNOWN, perception.support(Modality.PDF));

		BinaryPerception.Plan plan = plan(perception);
		assertTrue(model, plan.attaches());
		assertTrue(plan.message(), plan.message().contains(UNVERIFIED));
	}

	private static BinaryPerception.Plan plan(ModelPerception perception) {
		return BinaryPerception.plan("report.pdf", PDF_BYTES, "application/pdf", perception);
	}

	/** The model of the given provider that the catalog describes as taking no attachments. */
	private static String listed(String provider) {
		return provider + "-listed";
	}

	/** The model of the given provider that the catalog has no entry for. */
	private static String unlisted(String provider) {
		return provider + "-unlisted";
	}

	private static LLMProviderConfig.Config chatCompletions(String name, String attributes, String models)
			throws ConfigurationException {
		return parse(OpenAICompatibleProviderConfig.Config.class, OpenAICompatibleProviderConfig.class, name,
			attributes + " models='" + models + "'",
			FixedSecretSource.element(OpenAICompatibleProviderConfig.Config.API_KEY, "key"));
	}

	private static LLMProviderConfig.Config anthropic(String name, String attributes, String models)
			throws ConfigurationException {
		return parse(AnthropicProviderConfig.Config.class, AnthropicProviderConfig.class, name,
			attributes + " models='" + models + "'",
			FixedSecretSource.element(AnthropicProviderConfig.Config.API_KEY, "key"));
	}

	private static LLMProviderConfig.Config parse(Class<?> configInterface, Class<?> implementation, String name,
			String attributes, String content) throws ConfigurationException {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + configInterface.getName() + "'"
			+ " class='" + implementation.getName() + "' name='" + name + "'"
			+ " base-url='http://127.0.0.1:1' "
			+ attributes + ">" + content + "</provider>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	/**
	 * A service with the given providers, whose catalog describes the {@link #listed(String) listed}
	 * model of each provider by an override, which takes no attachments.
	 */
	private static LLMProviderService.Config<?> serviceConfig(LLMProviderConfig.Config... providers) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> result =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		set(catalog, ModelCatalogConfig.FETCH_REMOTE_CATALOG, Boolean.FALSE);
		for (LLMProviderConfig.Config provider : providers) {
			result.getProviders().put(provider.getName(), provider);
			String listed = listed(provider.getName());
			ModelCatalogEntry.OverrideConfig override =
				TypedConfiguration.newConfigItem(ModelCatalogEntry.OverrideConfig.class);
			set(override, ModelCatalogEntry.OverrideConfig.NAME_ATTRIBUTE, listed);
			catalog.getModelOverrides().put(listed, override);
		}
		set(result, LLMProviderService.Config.MODEL_CATALOG, catalog);
		return result;
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}
}
