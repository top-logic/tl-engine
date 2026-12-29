/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.catalog.ProviderOptions;
import com.top_logic.ai.core.provider.openai.AzureOpenAIProviderConfig;
import com.top_logic.ai.core.provider.openai.ChatCompletionsProviderConfig;
import com.top_logic.ai.core.provider.openai.ResponsesProviderConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.AuthenticationConfig;
import com.top_logic.basic.credential.BasicCredentials;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.NoCredentials;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.configedit.ConfigTypeChoice;
import com.top_logic.layout.configedit.PolymorphicOptions;
import com.top_logic.layout.form.values.edit.AuthenticationImplementations;

/**
 * Test case for the types the editor offers for an entry of the
 * {@link LLMProviderConfig.Config#getAuthentication() authentication} of an LLM provider, see
 * {@link AuthenticationImplementations}.
 */
@SuppressWarnings("javadoc")
public class TestProviderAuthenticationOptions extends TestCase {

	public void testResponses() {
		assertAuthenticationOptions(ResponsesProviderConfig.Config.class);
	}

	public void testChatCompletions() {
		assertAuthenticationOptions(ChatCompletionsProviderConfig.Config.class);
	}

	/**
	 * The option function is declared at {@link LLMProviderConfig.Config}, the Anthropic
	 * configuration re-declares the property.
	 */
	public void testAnthropic() {
		assertAuthenticationOptions(AnthropicProviderConfig.Config.class);
	}

	/**
	 * The option function is declared at {@link LLMProviderConfig.Config}, the Azure configuration
	 * re-declares the property.
	 */
	public void testAzureOpenAI() {
		assertAuthenticationOptions(AzureOpenAIProviderConfig.Config.class);
	}

	/**
	 * The chooser for the first entry of the authentication of a new custom Chat Completions
	 * provider offers an API key first.
	 */
	public void testApiKeyOfferedFirst() {
		ConfigurationItem config = (ConfigurationItem) new ProviderOptions.Mapping()
			.toSelection(ChatCompletionsProviderConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(AuthenticationConfig.AUTHENTICATION);

		ConfigTypeChoice chooser = ConfigTypeChoice.of(PolymorphicOptions.compute(config, property));

		assertTrue(((LLMProviderConfig.Config) config).getAuthentication().isEmpty());
		assertEquals(ApiKey.class, chooser.choices().get(0).option());
	}

	private static void assertAuthenticationOptions(Class<? extends ConfigurationItem> configType) {
		ConfigurationItem config = TypedConfiguration.newConfigItem(configType);
		PropertyDescriptor property = config.descriptor().getProperty(AuthenticationConfig.AUTHENTICATION);

		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);

		List<Object> keys = choices.options();
		assertTrue(keys.toString(), keys.contains(ApiKey.class));
		assertTrue(keys.toString(), keys.contains(HeaderCredentials.class));
		assertTrue(keys.toString(), keys.contains(BasicCredentials.class));
		assertFalse("An empty list already means no authentication: " + keys,
			keys.contains(NoCredentials.class));
		assertEquals(ApiKey.class, choices.validDefault());
	}

	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestProviderAuthenticationOptions.class, TypeIndex.Module.INSTANCE));
	}

}
