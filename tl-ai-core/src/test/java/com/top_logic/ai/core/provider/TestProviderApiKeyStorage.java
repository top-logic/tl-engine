/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.File;
import java.io.IOException;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.bedrock.BedrockConverseProviderConfig;
import com.top_logic.ai.core.provider.mistral.MistralProviderConfig;
import com.top_logic.ai.core.provider.openai.AzureOpenAIProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAICompatibleProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAIProviderConfig;
import com.top_logic.ai.core.provider.vertex.VertexProviderConfig;
import com.top_logic.ai.core.provider.xai.XAIProviderConfig;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.layout.configedit.PolymorphicOptions;
import com.top_logic.util.autoconf.InAppServiceConfigStore;

/**
 * Tests that an LLM provider whose API key is referenced by name through a
 * {@link NamedSecretSource} is stored by the service editor in the form it was read, holding only
 * the name of the secret. The default secret store reads the secret from the variable of that
 * name.
 */
public class TestProviderApiKeyStorage extends TestCase {

	/** The system property holding the API key. */
	private static final String VARIABLE = "test_provider_api_key_storage";

	/** The API key in {@link #VARIABLE}. */
	private static final String API_KEY = "sk-test-0123456789";

	/** The variable of the provider {@link #MISTRAL}, which is not set. */
	private static final String UNSET_VARIABLE = "test_provider_api_key_storage_unset";

	/** The model of the provider {@link #ANTHROPIC}. */
	private static final String MODEL = "claude-sonnet-4-6";

	/** The provider whose key is in {@link #VARIABLE}. */
	private static final String ANTHROPIC = "anthropic";

	/** The provider that has no API key. */
	private static final String WITHOUT_KEY = "without-key";

	/** The provider whose key is in {@link #UNSET_VARIABLE}. */
	private static final String MISTRAL = "mistral";

	/**
	 * A stored configuration naming the variables holding the API keys.
	 */
	private static final String STORED = """
		<?xml version="1.0" encoding="utf-8" ?>

		<application config:interface="com.top_logic.basic.config.ApplicationConfig$Config"
			xmlns:config="http://www.top-logic.com/ns/config/6.0"
		>
			<services>
				<config service-class="com.top_logic.ai.core.provider.LLMProviderService"
					config:override="true"
				>
					<instance class="com.top_logic.ai.core.provider.LLMProviderService">
						<providers>
							<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig"
								models="claude-sonnet-4-6"
								name="anthropic"
							>
								<api-key name="test_provider_api_key_storage"/>
							</provider>
							<provider class="com.top_logic.ai.core.provider.mistral.MistralProviderConfig"
								name="mistral"
							>
								<api-key name="test_provider_api_key_storage_unset"/>
							</provider>
						</providers>
						<model-catalog/>
					</instance>
				</config>
			</services>
		</application>""";

	/**
	 * A stored configuration with a provider that has no API key.
	 */
	private static final String STORED_WITHOUT_API_KEY = """
		<?xml version="1.0" encoding="utf-8" ?>

		<application config:interface="com.top_logic.basic.config.ApplicationConfig$Config"
			xmlns:config="http://www.top-logic.com/ns/config/6.0"
		>
			<services>
				<config service-class="com.top_logic.ai.core.provider.LLMProviderService"
					config:override="true"
				>
					<instance class="com.top_logic.ai.core.provider.LLMProviderService">
						<providers>
							<provider class="com.top_logic.ai.core.provider.openai.OpenAIProviderConfig"
								models="gpt-4o"
								name="without-key"
							/>
						</providers>
						<model-catalog/>
					</instance>
				</config>
			</services>
		</application>""";

	/** The configurations of the providers that have an API key. */
	private static final List<Class<? extends LLMProviderConfig.Config>> PROVIDERS_WITH_API_KEY = List.of(
		AnthropicProviderConfig.Config.class,
		AzureOpenAIProviderConfig.Config.class,
		BedrockConverseProviderConfig.Config.class,
		MistralProviderConfig.Config.class,
		OpenAICompatibleProviderConfig.Config.class,
		OpenAIProviderConfig.Config.class,
		VertexProviderConfig.Config.class,
		XAIProviderConfig.Config.class);

	private File _file;

	/**
	 * Parsing provider configurations resolves their nested configuration types through the
	 * <code>TypeIndex</code>, which needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
			ServiceTestSetup.withThreadContext(new TestSuite(TestProviderApiKeyStorage.class)), SecretStoreService.Module.INSTANCE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(VARIABLE, API_KEY);
		_file = BasicTestCase.createNamedTestFile(getName() + InAppServiceConfigStore.FILE_SUFFIX);
	}

	@Override
	protected void tearDown() throws Exception {
		System.clearProperty(VARIABLE);
		_file.delete();
		super.tearDown();
	}

	/**
	 * Reading and writing the stored configuration again produces the same text, which names the
	 * variable and never contains the API key.
	 */
	public void testEnvironmentApiKeyRoundTrip() throws IOException, ConfigurationException {
		FileUtilities.writeStringToFile(STORED, _file, StringServices.UTF8);

		ApplicationConfig.Config config = InAppServiceConfigStore.read(_file);
		String written = storeEffective(_file, LLMProviderService.class);

		assertTrue(written, written.contains("name=\"" + VARIABLE + "\""));
		assertFalse(written, written.contains(API_KEY));
		assertEquals(written, storeEffective(_file, LLMProviderService.class));

		AnthropicProviderConfig.Config provider =
			(AnthropicProviderConfig.Config) service(config).getProviders().get(ANTHROPIC);
		assertEquals(API_KEY, secretSource(provider.getApiKey()).getSecret());
		assertEquals(VARIABLE, ((NamedSecretSource.Config) provider.getApiKey()).getName());
	}

	/**
	 * A provider without API key is stored without one and is read again. The configuration form
	 * relies on this: it shows the secret by name for the API key of a provider and stores nothing
	 * as long as no name is entered.
	 */
	public void testProviderWithoutApiKeyRoundTrip() throws IOException, ConfigurationException {
		FileUtilities.writeStringToFile(STORED_WITHOUT_API_KEY, _file, StringServices.UTF8);

		String written = storeEffective(_file, LLMProviderService.class);

		assertFalse(written, written.contains(OpenAIProviderConfig.Config.API_KEY));
		ApplicationConfig.Config effective =
			InAppServiceConfigStore.readOnto(InAppServiceConfigStore.readBase(_file), _file);
		OpenAIProviderConfig.Config provider =
			(OpenAIProviderConfig.Config) service(effective).getProviders().get(WITHOUT_KEY);
		assertNull(provider.getApiKey());
	}

	/**
	 * The API key of every provider is optional and its default implementation is the secret by
	 * name: the configuration form of a provider shows the name of the secret without a choice of
	 * the type.
	 */
	public void testFormShowsSecretByNameForApiKey() {
		for (Class<? extends LLMProviderConfig.Config> type : PROVIDERS_WITH_API_KEY) {
			LLMProviderConfig.Config provider = TypedConfiguration.newConfigItem(type);
			PropertyDescriptor apiKey = provider.descriptor().getProperty(OpenAIProviderConfig.Config.API_KEY);

			assertFalse(type.getName(), apiKey.isMandatory());
			Object shown = PolymorphicOptions.defaultImplementation(PolymorphicOptions.compute(provider, apiKey), apiKey);
			assertEquals(type.getName(), NamedSecretSource.class.getName(), PolymorphicOptions.keyFor(shown));
		}
	}

	/**
	 * A provider whose variable is not set does not keep the service from starting; reading its
	 * key fails, naming the variable.
	 */
	public void testUnsetVariableFailsOnUse() throws IOException, ConfigurationException {
		assertNull(System.getProperty(UNSET_VARIABLE));
		assertNull(System.getenv(UNSET_VARIABLE));
		FileUtilities.writeStringToFile(STORED, _file, StringServices.UTF8);

		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) service(InAppServiceConfigStore.read(_file));
		ModelCatalogConfig catalog = config.getModelCatalog();
		catalog.update(catalog.descriptor().getProperty(ModelCatalogConfig.FETCH_REMOTE_CATALOG), false);

		LLMProviderService service =
			new LLMProviderService(new DefaultInstantiationContext(TestProviderApiKeyStorage.class), config);
		service.startUp();
		try {
			assertEquals(List.of(ANTHROPIC), service.getProvidersOf(MODEL));
			assertNotNull(service.buildProvider(new ModelRef(ANTHROPIC, MODEL)));
		} finally {
			service.shutDown();
		}

		MistralProviderConfig.Config mistral = (MistralProviderConfig.Config) config.getProviders().get(MISTRAL);
		SecretSource unset = secretSource(mistral.getApiKey());
		try {
			unset.getSecret();
			fail("An unset variable has no secret.");
		} catch (I18NRuntimeException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(UNSET_VARIABLE));
		}
	}

	private static SecretSource secretSource(PolymorphicConfiguration<? extends SecretSource> config) {
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	private static LLMProviderService.Config<?> service(ApplicationConfig.Config config) {
		return (LLMProviderService.Config<?>) config.getServices().get(LLMProviderService.class).getInstance();
	}


	/**
	 * Stores the configuration of the given service in effect with the given stored file, in the
	 * same way as the service editor does, and answers the written file.
	 */
	private static String storeEffective(File file, Class<? extends ManagedClass> service)
			throws IOException, ConfigurationException {
		ApplicationConfig.Config effective =
			InAppServiceConfigStore.readOnto(InAppServiceConfigStore.readBase(file), file);
		InAppServiceConfigStore.store(file, service, effective.getServices().get(service).getInstance());
		return FileUtilities.readFileToString(file);
	}

}
