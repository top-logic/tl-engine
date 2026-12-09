/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.bedrock.BedrockConverseProviderConfig;
import com.top_logic.ai.core.provider.local.LocalProviderConfig;
import com.top_logic.ai.core.provider.mistral.MistralProviderConfig;
import com.top_logic.ai.core.provider.openai.AzureOpenAIProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAICompatibleProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAIProviderConfig;
import com.top_logic.ai.core.provider.vertex.VertexProviderConfig;
import com.top_logic.ai.core.provider.xai.XAIProviderConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.layout.configedit.ConfigPropertyOptions;
import com.top_logic.layout.form.values.edit.annotation.Advanced;

/**
 * Tests the order in which the configuration form of an LLM provider displays its properties.
 */
public class TestProviderDisplayOrder extends TestCase {

	private static final List<Class<? extends LLMProviderConfig.Config>> PROVIDERS = List.of(
		AnthropicProviderConfig.Config.class,
		AzureOpenAIProviderConfig.Config.class,
		BedrockConverseProviderConfig.Config.class,
		LocalProviderConfig.Config.class,
		MistralProviderConfig.Config.class,
		OpenAICompatibleProviderConfig.Config.class,
		OpenAIProviderConfig.Config.class,
		VertexProviderConfig.Config.class,
		XAIProviderConfig.Config.class);

	/**
	 * The display order of a provider names each of its properties, also the inherited ones. An
	 * inherited property that is not named is displayed after all others, a property of the
	 * provider itself that is not named is not displayed at all.
	 */
	public void testDisplayOrderNamesEveryProperty() {
		for (Class<? extends LLMProviderConfig.Config> provider : PROVIDERS) {
			Set<String> ordered = Set.of(provider.getAnnotation(DisplayOrder.class).value());
			for (PropertyDescriptor property : TypedConfiguration.getConfigurationDescriptor(provider).getProperties()) {
				if (property.kind() == PropertyKind.DERIVED || property.getAnnotation(Hidden.class) != null) {
					continue;
				}
				String name = property.getPropertyName();
				if (name.equals(NamedConfigMandatory.NAME_ATTRIBUTE)) {
					// The name is the key of the provider. The list of the providers displays it.
					continue;
				}
				assertTrue(provider.getName() + ": " + name, ordered.contains(name));
			}
		}
	}

	/**
	 * The settings every provider has but few need are displayed in the group of the advanced
	 * properties, also in a provider that overrides one of them, e.g. to give it a default.
	 */
	public void testCommonRarelyNeededPropertiesAreAdvanced() {
		List<String> rarelyNeeded = List.of(
			LLMProviderConfig.Config.CATALOG_PROVIDER_ID,
			LLMProviderConfig.Config.CONNECT_TIMEOUT,
			LLMProviderConfig.Config.REQUEST_TIMEOUT,
			LLMProviderConfig.Config.CREDENTIALS,
			ClientTLSConfig.TLS,
			LLMProviderConfig.Config.CUSTOM_HEADERS);
		for (Class<? extends LLMProviderConfig.Config> provider : PROVIDERS) {
			ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(provider);
			for (String name : rarelyNeeded) {
				PropertyDescriptor property = descriptor.getProperty(name);
				assertNotNull(provider.getName() + ": " + name,
					ConfigPropertyOptions.customizations().getAnnotation(property, Advanced.class));
				assertFalse(provider.getName() + ": " + name, property.isMandatory());
			}
		}
	}

	/**
	 * Resolving the configuration interfaces of the providers needs the module system.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestProviderDisplayOrder.class));
	}

}
