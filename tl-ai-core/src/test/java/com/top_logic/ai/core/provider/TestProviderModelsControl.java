/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.bedrock.BedrockConverseProviderConfig;
import com.top_logic.ai.core.provider.local.LocalProviderConfig;
import com.top_logic.ai.core.provider.mistral.MistralProviderConfig;
import com.top_logic.ai.core.provider.openai.AzureOpenAIProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAICompatibleProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAIProviderConfig;
import com.top_logic.ai.core.provider.vertex.VertexProviderConfig;
import com.top_logic.ai.core.provider.xai.XAIProviderConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Test that the React configuration form edits the models of an LLM provider with the control of
 * {@link ProviderModelsControlProvider}, and of the models this control offers and stores.
 */
@SuppressWarnings("javadoc")
public class TestProviderModelsControl extends TestCase {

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

	private HttpServer _server;

	private String _modelList;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ModelDiscoveryHelper.clearCache();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", this::handle);
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		super.tearDown();
	}

	private void handle(HttpExchange exchange) throws IOException {
		exchange.getRequestBody().readAllBytes();
		byte[] body = _modelList.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(HttpURLConnection.HTTP_OK, body.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(body);
		}
	}

	/** Without the mapping of the annotation, the models are a plain text field without command. */
	public void testModelsOfEveryProviderTypeGetTheControl() {
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		for (Class<? extends LLMProviderConfig.Config> provider : PROVIDERS) {
			ConfigFieldModel model = modelsField(TypedConfiguration.newConfigItem(provider));

			ReactControl control = ConfigControlService.getInstance().createControl(context, model);

			assertFalse(provider.getName(), control instanceof ReactTextInputControl);
		}
	}

	public void testServerModelsAreOfferedAfterCurrentModels() throws ConfigurationException {
		_modelList = "{\"data\":[{\"id\":\"m2\"},{\"id\":\"mine\"},{\"id\":\"m1\"}]}";

		List<String> options = ModelsEditor.chooserOptions(provider(serverUrl()), List.of("mine", "typed"));

		assertEquals(List.of("mine", "typed", "m2", "m1"), options);
	}

	public void testNothingIsOfferedWithoutModelList() throws ConfigurationException {
		_modelList = "{\"data\":[]}";

		assertEquals(List.of(), ModelsEditor.chooserOptions(provider(serverUrl()), List.of("mine")));
	}

	public void testNothingIsOfferedFromUnreachableServer() throws ConfigurationException {
		String url = serverUrl();
		_server.stop(0);

		assertEquals(List.of(), ModelsEditor.chooserOptions(provider(url), List.of("mine")));
	}

	/** The text field displays the chosen models, the models typed before are replaced. */
	public void testChosenModelsReplaceTheFieldValue() throws ConfigurationException {
		LLMProviderConfig.Config config = provider(serverUrl());
		ConfigFieldModel model = modelsField(config);
		model.setValue("typed, mine");

		assertEquals(List.of("typed", "mine"), ProviderModelsControlProvider.models(model));
		ProviderModelsControlProvider.setModels(model, List.of("mine", "m1"));

		assertEquals(List.of("mine", "m1"), config.getModels());
		assertEquals("mine,m1", model.getValue());
	}

	private static ConfigFieldModel modelsField(LLMProviderConfig.Config config) {
		PropertyDescriptor models = config.descriptor().getProperty(LLMProviderConfig.Config.MODELS);
		return ConfigControlService.getInstance().createModel(config, models);
	}

	private String serverUrl() {
		return "http://127.0.0.1:" + _server.getAddress().getPort();
	}

	private static LLMProviderConfig.Config provider(String baseUrl) throws ConfigurationException {
		String type = LocalProviderConfig.class.getName();
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + type + "$Config' class='" + type + "' name='test' base-url='" + baseUrl + "'/>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	/**
	 * A message to the user has an icon of the theme, also if no user interface displays it.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestProviderModelsControl.class)),
				ResourcesModule.Module.INSTANCE, ThemeFactory.Module.INSTANCE, ConfigControlService.Module.INSTANCE));
	}

}
