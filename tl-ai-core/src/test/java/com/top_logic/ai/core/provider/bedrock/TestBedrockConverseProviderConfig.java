/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.bedrock;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.provider.LLMProvider;

/**
 * Tests for {@link BedrockConverseProviderConfig}.
 */
public class TestBedrockConverseProviderConfig extends TestCase {

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	/**
	 * Instantiating the credentials of a provider resolves their configuration types through the
	 * <code>TypeIndex</code>, which needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestBedrockConverseProviderConfig.class)));
	}

	/** */
	public void testCreateProviderReturnsBedrockConverseProvider() {
		BedrockConverseProviderConfig.Config config =
			TypedConfiguration.newConfigItem(BedrockConverseProviderConfig.Config.class);
		config.setBaseUrl("https://gateway.example.com");
		config.getAuthentication().add(ApiKey.config(FixedSecretSource.config("test-key")));
		config.setModels(List.of("claude-sonnet-4.6"));

		BedrockConverseProviderConfig providerConfig =
			new BedrockConverseProviderConfig(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		LLMProvider provider = TestResources.closeAfterTest(providerConfig.createProvider());

		assertInstanceOf(BedrockConverseProvider.class, provider);
	}

	/** */
	public void testGetConfiguredModels() {
		BedrockConverseProviderConfig.Config config =
			TypedConfiguration.newConfigItem(BedrockConverseProviderConfig.Config.class);
		config.setBaseUrl("https://gateway.example.com");
		config.setModels(List.of("claude-sonnet-4.6"));

		BedrockConverseProviderConfig providerConfig =
			new BedrockConverseProviderConfig(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		assertEquals(List.of("claude-sonnet-4.6"), providerConfig.getConfiguredModels());
	}

	/** */
	public void testDiscoverModelsReturnsEmpty() {
		BedrockConverseProviderConfig.Config config =
			TypedConfiguration.newConfigItem(BedrockConverseProviderConfig.Config.class);
		config.setBaseUrl("https://bedrock-runtime.us-east-1.amazonaws.com");

		BedrockConverseProviderConfig providerConfig =
			new BedrockConverseProviderConfig(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		assertTrue("discoverModels() must return empty list", providerConfig.discoverModels().isEmpty());
	}

	private static void assertInstanceOf(Class<?> expectedType, Object actual) {
		assertTrue(
			"Expected instance of " + expectedType.getSimpleName()
				+ " but got " + (actual == null ? "null" : actual.getClass().getSimpleName()),
			expectedType.isInstance(actual));
	}
}
