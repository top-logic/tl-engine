/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.LLMProviderServiceFixture;
import com.top_logic.ai.core.provider.ModelDiscoveryHelper;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.openai.ChatCompletionsProviderConfig;
import com.top_logic.ai.core.provider.openai.ResponsesProviderConfig;
import com.top_logic.basic.col.LazyTypedAnnotatable;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.basic.config.customization.ConfiguredAnnotationCustomizations;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.form.values.DeclarativeFormOptions;
import com.top_logic.layout.provider.label.ClassLabelProvider;

/**
 * Tests the options of adding a provider to {@link LLMProviderService.Config#getProviders()}
 * ({@link ProviderOptions}, {@link CatalogProviderTemplate}) and the models a provider without
 * configured models offers at runtime.
 *
 * <p>
 * A local HTTP server stands in for the model listing of a provider; no request leaves the
 * machine.
 * </p>
 */
public class TestProviderOptions extends TestCase {

	/** A catalog provider speaking the Chat Completions API, with chat models only. */
	private static final String HETZNER = "hetzner";

	/** A catalog provider speaking the Chat Completions API, with chat and embedding models. */
	private static final String STACKIT = "stackit";

	private static final String STACKIT_CHAT_MODEL = "openai/gpt-oss-120b";

	private static final String STACKIT_EMBEDDING_MODEL = "Qwen/Qwen3-VL-Embedding-8B";

	private static final String UNKNOWN_MODEL = "my-own-model";

	private HttpServer _server;

	private final List<String> _requests = new ArrayList<>();

	/** The <code>Authorization</code> headers of the requests, <code>null</code> for none. */
	private final List<String> _authorizations = new ArrayList<>();

	private List<String> _listedModels = List.of();

	private LLMProviderService _service;

	/**
	 * The option function finds the provider classes through the {@link TypeIndex}, the labels need
	 * the resources.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.withThreadContext(
			ServiceTestSetup.createSetup(new TestSuite(TestProviderOptions.class), TypeIndex.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ModelDiscoveryHelper.clearCache();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", this::answer);
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			LLMProviderServiceFixture.stop(_service);
			_service = null;
		}
		_server.stop(0);
		ModelDiscoveryHelper.clearCache();
		super.tearDown();
	}

	private void answer(HttpExchange exchange) throws IOException {
		_requests.add(exchange.getRequestURI().getPath());
		_authorizations.add(exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION));
		String body = "{\"data\": ["
			+ _listedModels.stream().map(id -> "{\"id\": \"" + id + "\"}").collect(Collectors.joining(", "))
			+ "]}";
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		exchange.sendResponseHeaders(200, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	private String serverUrl() {
		return "http://127.0.0.1:" + _server.getAddress().getPort();
	}

	/**
	 * The options are the provider classes and the catalog providers a class serves: not one
	 * without base URL whose interface no class declares a URL for, and not one of a foreign API
	 * interface.
	 */
	public void testOptions() {
		startService();
		List<?> options = options();

		assertTrue(options.contains(ChatCompletionsProviderConfig.class));
		assertTrue(options.contains(ResponsesProviderConfig.class));
		assertTrue(options.contains(AnthropicProviderConfig.class));

		CatalogProviderTemplate hetzner = template(options, HETZNER);
		assertNotNull("A Chat Completions provider of the catalog with base URL is offered.", hetzner);
		assertEquals(ChatCompletionsProviderConfig.class, hetzner.implementation());
		assertEquals("The base URL of the catalog, unchanged.", "https://inference.hetzner.com/v1", hetzner.baseUrl());

		CatalogProviderTemplate zhipuai = template(options, "zhipuai");
		assertNotNull("A provider with another API version is offered.", zhipuai);
		assertEquals("https://open.bigmodel.cn/api/paas/v4", zhipuai.baseUrl());
		assertEquals("https://api.upstage.ai/v1/solar", template(options, "upstage").baseUrl());

		assertNull("No class serves the API interface of groq.", template(options, "groq"));
		assertNull("A foreign API interface is not offered.", template(options, "gitlab"));
		assertNull("AWS Bedrock needs a base URL the catalog does not give.", template(options, "amazon-bedrock"));

		CatalogProviderTemplate openai = template(options, "openai");
		assertNotNull("The vendor's own API without base URL in the catalog, at the URL the class declares.", openai);
		assertEquals(ResponsesProviderConfig.class, openai.implementation());
		assertEquals("https://api.openai.com/v1", openai.baseUrl());

		CatalogProviderTemplate anthropic = template(options, "anthropic");
		assertNotNull("A class with a default base URL serves the catalog provider without one.", anthropic);
		assertNull("The base URL is left to the default of the class.", anthropic.baseUrl());
	}

	/**
	 * A catalog provider whose endpoint cannot be reached is prefilled with the chat models of the
	 * catalog.
	 */
	public void testPrefillFromCatalog() throws IOException {
		startService();
		CatalogProvider hetzner = withApi(catalogProvider(HETZNER), "http://127.0.0.1:" + closedPort() + "/v1");
		CatalogProviderTemplate template = CatalogProviderTemplate.of(hetzner, List.of(ChatCompletionsProviderConfig.class));

		LLMProviderConfig.Config config = template.create();

		assertEquals(ChatCompletionsProviderConfig.class,
			((PolymorphicConfiguration<?>) config).getImplementationClass());
		assertEquals(HETZNER, config.getName());
		assertEquals(HETZNER, config.getCatalogProviderId());
		assertEquals(hetzner.api(), config.getBaseUrl());
		assertEquals(List.of("Aleph-Alpha/Kolibri-1", "zai-org/GLM-5.3", "zai-org/GLM-5.3-Flash", "Qwen/Qwen4-35B-A3B"),
			config.getModels());
		assertEquals("One API key entry.", 1, config.getAuthentication().size());
		ApiKey.Config apiKey = (ApiKey.Config) config.getAuthentication().get(0);
		assertEquals("tl_hetzner_api_key", ((NamedSecretSource.Config) apiKey.getSecret()).getName());

		assertEquals("The preview is the same without asking anybody.", config.getModels(), template.preview().getModels());
	}

	/**
	 * A catalog provider whose endpoint lists its models without credentials is prefilled with
	 * them: without those the catalog knows as models of another kind, with those it does not
	 * know.
	 */
	public void testPrefillFromDiscovery() {
		startService();
		_listedModels = List.of(STACKIT_CHAT_MODEL, STACKIT_EMBEDDING_MODEL, UNKNOWN_MODEL);
		CatalogProvider stackit = withApi(catalogProvider(STACKIT), serverUrl() + "/v1");
		CatalogProviderTemplate template = CatalogProviderTemplate.of(stackit, List.of(ChatCompletionsProviderConfig.class));

		LLMProviderConfig.Config config = template.create();

		assertEquals(List.of("/v1/models"), _requests);
		assertEquals("The discovery is sent without the API key.", Collections.singletonList(null), _authorizations);
		assertEquals(1, config.getAuthentication().size());
		assertEquals(List.of(STACKIT_CHAT_MODEL, UNKNOWN_MODEL), config.getModels());
		assertEquals(stackit.api(), config.getBaseUrl());
	}

	/**
	 * A provider class option creates an empty configuration of the class; a catalog option is
	 * created through the template; an entry's option is its class.
	 */
	public void testMapping() {
		startService();
		ProviderOptions.Mapping mapping = new ProviderOptions.Mapping();

		ConfigurationItem custom = (ConfigurationItem) mapping.toSelection(ChatCompletionsProviderConfig.class);
		assertEquals(ChatCompletionsProviderConfig.class, ((PolymorphicConfiguration<?>) custom).getImplementationClass());
		LLMProviderConfig.Config customConfig = (LLMProviderConfig.Config) custom;
		assertTrue("No base URL.", customConfig.getBaseUrl() == null || customConfig.getBaseUrl().isEmpty());
		assertTrue(customConfig.getModels().isEmpty());
		assertTrue(customConfig.getAuthentication().isEmpty());

		List<?> options = options();
		CatalogProviderTemplate hetzner = template(options, HETZNER);
		LLMProviderConfig.Config preview = (LLMProviderConfig.Config) mapping.previewSelection(hetzner);
		assertEquals("The preview carries the key of the entry.", HETZNER, preview.getName());
		assertTrue("Making a preview asks no provider.", _requests.isEmpty());

		assertEquals(ChatCompletionsProviderConfig.class, mapping.asOption(options, preview));
	}

	/**
	 * A catalog option is labelled by the provider's name, a class option as custom provider of the
	 * class.
	 */
	public void testLabels() {
		startService();
		ProviderOptions.Labels labels = new ProviderOptions.Labels();
		List<?> options = options();

		assertEquals(catalogProvider(HETZNER).name(), labels.getLabel(template(options, HETZNER)));
		String custom = labels.getLabel(ChatCompletionsProviderConfig.class);
		String classLabel = ClassLabelProvider.plainLabel(ChatCompletionsProviderConfig.class);
		assertTrue(custom, custom.contains(classLabel));
		assertFalse(custom, custom.equals(classLabel));
	}

	/**
	 * A provider without configured models offers the models its endpoint lists, without those the
	 * catalog knows as models of another kind for its catalog provider, with those it does not know;
	 * the catalog describes the models it knows.
	 */
	public void testDiscoveredModelsAtRuntime() {
		_listedModels = List.of(STACKIT_EMBEDDING_MODEL, STACKIT_CHAT_MODEL, UNKNOWN_MODEL);
		startService(provider("discovering", STACKIT, List.of()));

		assertEquals(List.of(STACKIT_CHAT_MODEL, UNKNOWN_MODEL), _service.getModelsOf("discovering"));
		assertEquals(List.of("discovering"), _service.getProvidersOf(STACKIT_CHAT_MODEL));
		assertEquals(List.of("discovering"), _service.getProvidersOf(UNKNOWN_MODEL));
		assertEquals(List.of(), _service.getProvidersOf(STACKIT_EMBEDDING_MODEL));
		assertEquals(List.of(STACKIT_CHAT_MODEL, UNKNOWN_MODEL), _service.getModelNames());
		assertTrue(_service.offersDiscoveredModels());
		assertNotNull("The catalog describes a discovered model.", _service.getModel(STACKIT_CHAT_MODEL));

		_service.getModelsOf("discovering");
		assertEquals("The answer of the endpoint is kept.", 1, _requests.size());
	}

	/**
	 * A provider with configured models offers exactly these, in their order, without asking its
	 * endpoint.
	 */
	public void testConfiguredModelsAtRuntime() {
		_listedModels = List.of(STACKIT_CHAT_MODEL);
		startService(provider("configured", STACKIT, List.of(UNKNOWN_MODEL, STACKIT_EMBEDDING_MODEL)));

		assertEquals(List.of(UNKNOWN_MODEL, STACKIT_EMBEDDING_MODEL), _service.getModelsOf("configured"));
		assertFalse(_service.offersDiscoveredModels());
		assertTrue("The endpoint is not asked.", _requests.isEmpty());
	}

	/**
	 * A provider without configured models whose endpoint cannot be reached offers none, and is
	 * not asked again on every use.
	 */
	public void testUnreachableDiscoveryAtRuntime() throws IOException {
		LLMProviderConfig.Config provider = provider("unreachable", STACKIT, List.of());
		set(provider, LLMProviderConfig.Config.BASE_URL, "http://127.0.0.1:" + closedPort());
		startService(provider);

		assertEquals(List.of(), _service.getModelsOf("unreachable"));
		assertEquals(List.of(), _service.getModelsOf("unreachable"));
		assertNull(_service.defaultTarget());
	}

	private LLMProviderConfig.Config provider(String name, String catalogProviderId, List<String> models) {
		ChatCompletionsProviderConfig.Config config =
			TypedConfiguration.newConfigItem(ChatCompletionsProviderConfig.Config.class);
		config.setImplementationClass(ChatCompletionsProviderConfig.class);
		set(config, LLMProviderConfig.Config.NAME_ATTRIBUTE, name);
		config.setBaseUrl(serverUrl());
		set(config, LLMProviderConfig.Config.CATALOG_PROVIDER_ID, catalogProviderId);
		set(config, LLMProviderConfig.Config.MODELS, models);
		return config;
	}

	private static void set(ConfigurationItem config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	private void startService(LLMProviderConfig.Config... providers) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		for (LLMProviderConfig.Config provider : providers) {
			config.getProviders().put(provider.getName(), provider);
		}
		set(config, LLMProviderService.Config.MODEL_CATALOG,
			TypedConfiguration.newConfigItem(LLMProviderService.ModelCatalogConfig.class));
		_service = LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestProviderOptions.class), config);
	}

	private static List<?> options() {
		PropertyDescriptor property = TypedConfiguration.getConfigurationDescriptor(LLMProviderService.Config.class)
			.getProperty(LLMProviderService.Config.PROVIDERS);
		return new ProviderOptions(new TestOptions(property)).apply();
	}

	private static CatalogProviderTemplate template(List<?> options, String providerId) {
		for (Object option : options) {
			if (option instanceof CatalogProviderTemplate template && template.provider().id().equals(providerId)) {
				return template;
			}
		}
		return null;
	}

	private CatalogProvider catalogProvider(String id) {
		CatalogProvider result = _service.getCatalogProvider(id);
		assertNotNull("The bundled catalog lists " + id + ".", result);
		return result;
	}

	private static CatalogProvider withApi(CatalogProvider provider, String api) {
		return new CatalogProvider(provider.id(), provider.name(), provider.npm(), api, provider.env(), provider.doc(),
			provider.models());
	}

	/** A local port nobody listens on. */
	private static int closedPort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
	}

	private static class TestOptions extends LazyTypedAnnotatable implements DeclarativeFormOptions {

		private static final AnnotationCustomizations NO_CUSTOMIZATIONS = new ConfiguredAnnotationCustomizations();

		private final PropertyDescriptor _property;

		TestOptions(PropertyDescriptor property) {
			_property = property;
		}

		@Override
		public PropertyDescriptor getProperty() {
			return _property;
		}

		@Override
		public AnnotationCustomizations getCustomizations() {
			return NO_CUSTOMIZATIONS;
		}
	}
}
