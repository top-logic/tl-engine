/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResKey;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAICompatibleProviderConfig;
import com.top_logic.ai.core.provider.vertex.VertexProviderConfig;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the {@link ModelRef written form} of a model reference and its
 * {@link LLMProviderService#resolve(ModelRef) resolution} against the configured providers.
 */
public class TestModelRefResolution extends TestCase {

	private static final String OPUS = "claude-opus-5-5";

	private static final String LLAMA = "meta-llama/llama-4";

	private static final String EU_URL = "https://eu.example.com";

	private LLMProviderService _service;

	/**
	 * Instantiating a provider configuration resolves its implementation class through the
	 * {@code TypeIndex}, which needs the module system.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestModelRefResolution.class));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			LLMProviderServiceFixture.stop(_service);
			_service = null;
		}
		super.tearDown();
	}

	/** The written form is split at the first separator only, and reads back as it was written. */
	public void testWrittenForm() {
		ModelRef qualified = ModelRef.parse(" vertex/" + OPUS + " ");
		assertEquals("vertex", qualified.provider());
		assertEquals(OPUS, qualified.model());
		assertTrue(qualified.isQualified());
		assertEquals("vertex/" + OPUS, qualified.toString());
		assertEquals(new ModelRef("vertex", OPUS), qualified);

		ModelRef plain = ModelRef.parse(OPUS);
		assertNull(plain.provider());
		assertFalse(plain.isQualified());
		assertEquals(OPUS, plain.toString());

		ModelRef nested = ModelRef.parse("gateway/" + LLAMA);
		assertEquals("gateway", nested.provider());
		assertEquals(LLAMA, nested.model());
		assertEquals(nested, ModelRef.of("gateway", LLAMA));
		assertEquals("A model name is not split.", LLAMA, ModelRef.of(null, LLAMA).model());
		assertEquals(LLAMA, ModelRef.of(null, LLAMA).toString());

		assertEquals("/" + OPUS, ModelRef.parse("/" + OPUS).toString());
		assertNull(ModelRef.parse("/" + OPUS).provider());
		assertNull(ModelRef.parse("  "));
		assertNull(ModelRef.parse(null));
		assertNull(ModelRef.of("vertex", " "));
		assertEquals(ModelRef.parse(OPUS), ModelRef.of(" ", OPUS));
	}

	/** The configuration format reads and writes the written form. */
	public void testFormat() throws ConfigurationException {
		ModelRefFormat format = ModelRefFormat.INSTANCE;
		assertEquals(new ModelRef("vertex", OPUS), format.getValue("model", "vertex/" + OPUS));
		assertEquals("vertex/" + OPUS, format.getSpecification(new ModelRef("vertex", OPUS)));
		assertEquals(OPUS, format.getSpecification(format.getValue("model", OPUS)));
		assertNull(format.getValue("model", ""));
		assertEquals("", format.getSpecification(null));
	}

	/** The provider before the separator decides who serves a model two providers offer. */
	public void testQualifiedReferenceSelectsTheProvider() throws ConfigurationException {
		start(anthropic("anthropic", null, OPUS), vertex("vertex", OPUS));

		ModelRef target = _service.resolve(ModelRef.parse("vertex/" + OPUS));
		assertEquals(new ModelRef("vertex", OPUS), target);
		assertTrue(_service.getProvider(target.provider()) instanceof VertexProviderConfig);

		assertEquals(new ModelRef("anthropic", OPUS), _service.resolve(ModelRef.parse("anthropic/" + OPUS)));
		assertNull(_service.refusal(ModelRef.parse("vertex/" + OPUS)));
	}

	/**
	 * An abbreviation of a model two providers offer is refused with both references, instead of
	 * picking one.
	 */
	public void testAbbreviationOfAModelTwoProvidersOfferIsRefused() throws ConfigurationException {
		start(anthropic("anthropic", null, OPUS), vertex("vertex", OPUS));

		ResKey expected = I18NConstants.ERROR_MODEL_REF_AMBIGUOUS__MODEL_REFS.fill(OPUS,
			"anthropic/" + OPUS + ", vertex/" + OPUS);
		assertEquals(expected, _service.refusal(ModelRef.parse(OPUS)));
		try {
			_service.resolve(ModelRef.parse(OPUS));
			fail("An ambiguous abbreviation must not resolve.");
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey());
		}
		try {
			_service.buildProvider(ModelRef.parse(OPUS));
			fail("An ambiguous abbreviation must not be served.");
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey());
		}
	}

	/** An abbreviation of a model only one provider offers is served by that provider. */
	public void testAbbreviationOfAModelOneProviderOffers() throws ConfigurationException {
		start(anthropic("anthropic", null, OPUS));

		assertEquals(new ModelRef("anthropic", OPUS), _service.resolve(ModelRef.parse(OPUS)));
		assertNotNull(_service.buildProvider(ModelRef.parse(OPUS)));
	}

	/**
	 * A model name containing the separator stays a model name when the part before it is not a
	 * configured provider.
	 */
	public void testModelNameWithSeparator() throws ConfigurationException {
		start(gateway("gateway", LLAMA), anthropic("anthropic", null, OPUS));

		ModelRef ref = ModelRef.parse(LLAMA);
		assertTrue("Syntactically, the prefix looks like a provider.", ref.isQualified());
		assertEquals(new ModelRef("gateway", LLAMA), _service.resolve(ref));
		assertEquals(new ModelRef("gateway", LLAMA), _service.resolve(ModelRef.parse("gateway/" + LLAMA)));
		assertEquals("A resolved reference resolves to itself.", new ModelRef("gateway", LLAMA),
			_service.resolve(new ModelRef("gateway", LLAMA)));
		assertEquals(new ModelRef("gateway", LLAMA), _service.resolve(ModelRef.of(null, LLAMA)));
		assertTrue(_service.getProvider("gateway") instanceof OpenAICompatibleProviderConfig);
	}

	/** A configured provider that does not offer the model is refused, naming what would work. */
	public void testModelTheNamedProviderDoesNotOfferIsRefused() throws ConfigurationException {
		start(anthropic("anthropic", null, OPUS), vertex("vertex", OPUS));

		ResKey expected = I18NConstants.ERROR_MODEL_REF_NOT_OFFERED__PROVIDER_MODEL_REFS.fill("vertex", "unbekannt",
			"vertex/" + OPUS);
		assertEquals(expected, _service.refusal(ModelRef.parse("vertex/unbekannt")));
		try {
			_service.resolve(ModelRef.parse("vertex/unbekannt"));
			fail("A model the named provider does not offer must not resolve.");
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey());
		}
	}

	/**
	 * A model the named provider does not offer is refused with the references to that model at
	 * the providers that do.
	 */
	public void testRefusalNamesTheProvidersOfferingTheModel() throws ConfigurationException {
		start(anthropic("anthropic", null, OPUS), vertex("vertex", "claude-sonnet-5-5"));

		assertEquals(I18NConstants.ERROR_MODEL_REF_NOT_OFFERED__PROVIDER_MODEL_REFS.fill("vertex", OPUS,
			"anthropic/" + OPUS), _service.refusal(ModelRef.parse("vertex/" + OPUS)));
	}

	/** A model no provider offers is refused, naming the configured references. */
	public void testUnknownModelIsRefused() throws ConfigurationException {
		start(anthropic("anthropic", null, OPUS), vertex("vertex", OPUS));

		assertEquals(
			I18NConstants.ERROR_MODEL_REF_UNKNOWN__MODEL_REFS.fill("vertx/" + OPUS,
				"anthropic/" + OPUS + ", vertex/" + OPUS),
			_service.refusal(ModelRef.parse("vertx/" + OPUS)));
	}

	/** Two entries of the same provider class are two providers, told apart by their names. */
	public void testTwoEntriesOfOneClass() throws ConfigurationException {
		start(anthropic("anthropic", null, OPUS), anthropic("anthropic-eu", EU_URL, OPUS));

		assertEquals(new ModelRef("anthropic-eu", OPUS), _service.resolve(ModelRef.parse("anthropic-eu/" + OPUS)));
		assertEquals(EU_URL, ((AbstractStreamingProvider) _service.routeProvider(new ModelRef("anthropic-eu", OPUS)))._baseUrl);
		assertEquals(new ModelRef("anthropic", OPUS), _service.resolve(ModelRef.parse("anthropic/" + OPUS)));
		assertNotNull(_service.refusal(ModelRef.parse(OPUS)));
	}

	// ---- Fixture ----

	private void start(LLMProviderConfig.Config... providers) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		for (LLMProviderConfig.Config provider : providers) {
			config.getProviders().put(provider.getName(), provider);
		}
		_service = LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestModelRefResolution.class),
			config);
	}

	private static LLMProviderConfig.Config anthropic(String name, String baseUrl, String models)
			throws ConfigurationException {
		return provider(AnthropicProviderConfig.Config.class, AnthropicProviderConfig.class, name,
			(baseUrl == null ? "" : " base-url='" + baseUrl + "'"),
			FixedSecretSource.element(AnthropicProviderConfig.Config.API_KEY, "key"), models);
	}

	private static LLMProviderConfig.Config vertex(String name, String models) throws ConfigurationException {
		return provider(VertexProviderConfig.Config.class, VertexProviderConfig.class, name,
			" project='my-project' location='eu'",
			FixedSecretSource.element(VertexProviderConfig.Config.API_KEY, "key"), models);
	}

	private static LLMProviderConfig.Config gateway(String name, String models) throws ConfigurationException {
		return provider(OpenAICompatibleProviderConfig.Config.class, OpenAICompatibleProviderConfig.class, name,
			" base-url='https://gateway.example.com/v1'",
			FixedSecretSource.element(OpenAICompatibleProviderConfig.Config.API_KEY, "key"), models);
	}

	private static LLMProviderConfig.Config provider(Class<?> configInterface, Class<?> implementation, String name,
			String attributes, String content, String models) throws ConfigurationException {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + configInterface.getName() + "'"
			+ " class='" + implementation.getName() + "' name='" + name + "'"
			+ attributes + " models='" + models + "'>" + content + "</provider>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}
}
