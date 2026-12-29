/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.agent.ServiceConfigFixture;
import com.top_logic.basic.config.DefaultInstantiationContext;

/**
 * Tests that {@link LLMProviderService#getSelectableEfforts(String)} offers
 * {@link ReasoningEffort#NONE} only where a request to the provider can express it.
 */
public class TestSelectableEfforts extends TestCase {

	private static final String CHAT_COMPLETIONS =
		"com.top_logic.ai.core.provider.openai.ChatCompletionsProviderConfig";

	private static final String AZURE = "com.top_logic.ai.core.provider.openai.AzureOpenAIProviderConfig";

	private static final String MISTRAL = "com.top_logic.ai.core.provider.mistral.MistralProviderConfig";

	private static final String RESPONSES = "com.top_logic.ai.core.provider.openai.ResponsesProviderConfig";

	private static final String ANTHROPIC = "com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig";

	private static final String OFF_PARAMETERS = " reasoning-off-parameters='{\"x\": false}'";

	private static final String SWITCH = " reasoning-switch='true'";

	private static final String NO_CATALOG = " catalog-provider-id=''";

	/** Creating the providers needs the module system. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestSelectableEfforts.class));
	}

	/** Chat Completions has no common switch: it depends on the fields known for the model. */
	public void testChatCompletions() throws Exception {
		for (String provider : List.of(CHAT_COMPLETIONS, AZURE, MISTRAL)) {
			assertEfforts("", provider, NO_CATALOG, SWITCH);
			assertEfforts("none", provider, NO_CATALOG + OFF_PARAMETERS, SWITCH);
			assertEfforts("none", provider, NO_CATALOG, OFF_PARAMETERS);
			assertEfforts("none", provider, " catalog-provider-id='zai'", SWITCH);

			String levels = " reasoning-levels='low, high'";
			assertEfforts("low, high", provider, NO_CATALOG, levels + SWITCH);
			assertEfforts("none, low, high", provider, NO_CATALOG + OFF_PARAMETERS, levels + SWITCH);
			assertEfforts("low, high", provider, NO_CATALOG + OFF_PARAMETERS, levels);
		}
	}

	/** The Responses API has no switch, only a level may be {@link ReasoningEffort#NONE}. */
	public void testResponses() throws Exception {
		assertEfforts("", RESPONSES, NO_CATALOG, SWITCH);
		assertEfforts("low, high", RESPONSES, NO_CATALOG, " reasoning-levels='low, high'" + SWITCH);
		assertEfforts("none, low", RESPONSES, NO_CATALOG, " reasoning-levels='none, low'" + SWITCH);
	}

	/** The protocol of Claude has a switch, whatever the catalog calls the provider. */
	public void testAnthropic() throws Exception {
		assertEfforts("none", ANTHROPIC, NO_CATALOG, SWITCH);
		assertEfforts("none, low, high", ANTHROPIC, NO_CATALOG, " reasoning-levels='low, high'" + SWITCH);
	}

	/**
	 * Checks what is offered for a model.
	 *
	 * @param expected
	 *        The names of the efforts, separated by comma.
	 * @param providerClass
	 *        The implementation of the only provider.
	 * @param providerAttributes
	 *        Additional attributes of the provider.
	 * @param modelAttributes
	 *        The attributes of the model override.
	 */
	private static void assertEfforts(String expected, String providerClass, String providerAttributes,
			String modelAttributes) throws Exception {
		String config = ServiceConfigFixture.file(LLMProviderService.class.getName(),
			"<instance class='" + LLMProviderService.class.getName() + "'>"
				+ "<providers><provider class='" + providerClass + "' name='p' models='my-model'"
				+ " base-url='https://llm.example.com'" + providerAttributes + ">"
				+ "<authentication><api-key>"
				+ "<secret class='test.com.top_logic.basic.credential.FixedSecretSource' value='test'/>"
				+ "</api-key></authentication></provider></providers>"
				+ "<model-catalog><model-overrides><model name='my-model'" + modelAttributes
				+ "/></model-overrides></model-catalog></instance>");
		LLMProviderService service =
			LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestSelectableEfforts.class),
				ServiceConfigFixture.read(LLMProviderService.class, config));
		try {
			assertEquals(providerClass + providerAttributes + modelAttributes, expected, String.join(", ",
				service.getSelectableEfforts("my-model").stream().map(ReasoningEffort::getExternalName).toList()));
		} finally {
			LLMProviderServiceFixture.stop(service);
		}
	}
}
