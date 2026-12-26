/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.chatcompletions;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.provider.FixedCredentials;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.LLMProviderServiceFixture;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ReasoningEffort;
import com.top_logic.ai.core.provider.ReasoningSetting;
import com.top_logic.ai.core.provider.anthropic.AnthropicRequestBuilder;
import com.top_logic.ai.core.provider.anthropic.AnthropicRequestBuilder.ThinkingParams;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;
import com.top_logic.ai.core.provider.openai.ChatCompletionsProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAIResponsesRequestBuilder;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

import de.haumacher.msgbuf.json.JsonUtil;

/**
 * Tests how a {@link ReasoningSetting} reaches the requests of the Chat Completions API and the
 * Responses API.
 */
public class TestReasoningInRequests extends TestCase {

	private static final String MODEL = "my-model";

	private static final ReasoningSetting LOW =
		new ReasoningSetting.Level(ReasoningEffort.MINIMAL, ReasoningEffort.LOW, "low");

	private static final ReasoningSetting NONE =
		new ReasoningSetting.Level(ReasoningEffort.NONE, ReasoningEffort.NONE, "none");

	private static final ReasoningSetting OFF = new ReasoningSetting.Off(new ReasoningSetting.Unset(ReasoningEffort.NONE));

	private static final ReasoningSetting BUDGET = new ReasoningSetting.Budget(ReasoningEffort.LOW, 0, null);

	private static final ReasoningSetting UNSET = new ReasoningSetting.Unset(ReasoningEffort.LOW);

	/** Parsing a configuration needs the module system. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestReasoningInRequests.class));
	}

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	/** A level is {@code reasoning_effort}; what the API has no field for is left out. */
	public void testChatCompletions() throws Exception {
		Map<String, Object> plain = chat(null, null);
		assertFalse(plain.containsKey("reasoning_effort"));

		assertEquals("low", chat(LOW, null).get("reasoning_effort"));
		assertEquals("none", chat(NONE, null).get("reasoning_effort"));
		assertEquals(plain, chat(OFF, null));
		assertEquals(plain, chat(BUDGET, null));
		assertEquals(plain, chat(UNSET, null));
	}

	/** The parameters are added to the request only to switch the reasoning off. */
	public void testOffParameters() throws Exception {
		ReasoningOffParameters parameters =
			parse("{\"chat_template_kwargs\": {\"enable_thinking\": false}, \"x\": null}");
		Map<String, Object> off = chat(OFF, parameters);
		assertEquals(Map.of("enable_thinking", Boolean.FALSE), off.get("chat_template_kwargs"));
		assertTrue(off.containsKey("x"));
		off.keySet().removeAll(List.of("chat_template_kwargs", "x"));
		assertEquals(chat(null, null), off);

		for (ReasoningSetting setting : List.of(LOW, NONE, BUDGET, UNSET)) {
			assertEquals(chat(setting, null), chat(setting, parameters));
		}
	}

	/** With a switch and levels, a request that cannot express the switch has the least level. */
	public void testSwitchAndLevels() throws Exception {
		ReasoningSetting off = ReasoningSetting.resolve(ReasoningEffort.NONE,
			new ReasoningOptions(List.of("low", "high", "max"), true, null));

		Map<String, Object> switched = chat(off, parse("{\"thinking\": {\"type\": \"disabled\"}}"));
		assertEquals(Map.of("type", "disabled"), switched.get("thinking"));
		assertFalse(switched.containsKey("reasoning_effort"));

		assertEquals("low", chat(off, null).get("reasoning_effort"));
		assertEquals(Map.of("effort", "low"), responses(Map.of(ProviderRequest.REASONING, off)).get("reasoning"));

		ThinkingParams claude = AnthropicRequestBuilder
			.thinkingParams(request("claude-sonnet-4-6", Map.of(ProviderRequest.REASONING, off)));
		assertEquals(Map.of("type", "disabled"), claude.thinking());
		assertNull(claude.effort());
	}

	/** Only a JSON object without fields of the request is accepted. */
	public void testFormat() throws Exception {
		String text = "{\"thinking\":{\"type\":\"disabled\"}}";
		assertEquals(text, ReasoningOffParametersFormat.INSTANCE.getSpecification(parse(text)));

		for (String invalid : List.of("[]", "1", "thinking", "{", "{} {}", "{\"model\": \"x\"}",
			"{\"thinking\": 1, \"max_tokens\": 5}", "{\"reasoning_effort\": \"none\"}")) {
			try {
				parse(invalid);
				fail("Must be refused: " + invalid);
			} catch (ConfigurationException ex) {
				// Expected.
			}
		}
	}

	/** The parameters of a provider: the configured ones, else those of the vendor. */
	public void testParametersOfProvider() throws Exception {
		assertEquals(Map.of("thinking", Map.of("type", "disabled")),
			ReasoningOffParameters.of(provider(""), "zai").fields());
		assertEquals(Map.of("a", Boolean.TRUE),
			ReasoningOffParameters.of(provider("reasoning-off-parameters='{\"a\": true}'"), "zai").fields());
		assertNull(ReasoningOffParameters.of(provider(""), "other"));
		assertNull(ReasoningOffParameters.of(provider(""), null));
	}

	/** The parameters of a model override win over those of the provider. */
	public void testOverrideWins() throws Exception {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		ModelCatalogConfig catalog = (ModelCatalogConfig) TypedConfiguration.parse(CharacterContents.newContent(
			"<model-catalog xmlns:config='http://www.top-logic.com/ns/config/6.0' config:interface='"
				+ ModelCatalogConfig.class.getName() + "'><model-overrides><model name='" + MODEL
				+ "' reasoning-off-parameters='{\"b\": 1}'/></model-overrides></model-catalog>"));
		config.update(config.descriptor().getProperty(LLMProviderService.Config.MODEL_CATALOG), catalog);
		LLMProviderService service =
			LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestReasoningInRequests.class), config);
		TestedProvider provider = TestResources.closeAfterTest(new TestedProvider());
		try {
			provider.withReasoningOff(new ReasoningOffParameters(Map.of("a", Boolean.TRUE)));

			Map<String, Object> overridden = provider.request(MODEL);
			assertEquals(Long.valueOf(1), overridden.get("b"));
			assertFalse(overridden.containsKey("a"));

			Map<String, Object> other = provider.request("other-model");
			assertEquals(Boolean.TRUE, other.get("a"));
			assertFalse(other.containsKey("b"));
		} finally {
			LLMProviderServiceFixture.stop(service);
		}
	}

	/** The Responses API takes levels only; the summary does not depend on them. */
	public void testResponses() throws Exception {
		assertEquals(Map.of("effort", "low"), responses(Map.of(ProviderRequest.REASONING, LOW)).get("reasoning"));
		assertEquals(Map.of("effort", "none"), responses(Map.of(ProviderRequest.REASONING, NONE)).get("reasoning"));
		assertEquals(Map.of("effort", "low", "summary", "auto"), responses(
			Map.of(ProviderRequest.REASONING, LOW, ProviderRequest.REASONING_SUMMARY, "auto")).get("reasoning"));
		assertEquals(Map.of("summary", "auto"),
			responses(Map.of(ProviderRequest.REASONING_SUMMARY, "auto")).get("reasoning"));

		Map<String, Object> plain = responses(Map.of());
		assertNull(plain.get("reasoning"));
		for (ReasoningSetting setting : List.of(OFF, BUDGET, UNSET)) {
			assertEquals(plain, responses(Map.of(ProviderRequest.REASONING, setting)));
		}
	}

	private static ReasoningOffParameters parse(String json) throws ConfigurationException {
		return ReasoningOffParametersFormat.INSTANCE.getValue("test", json);
	}

	private static ChatCompletionsProviderConfig.Config provider(String attributes) throws ConfigurationException {
		return (ChatCompletionsProviderConfig.Config) (LLMProviderConfig.Config) TypedConfiguration
			.parse(CharacterContents.newContent("<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + ChatCompletionsProviderConfig.Config.class.getName() + "' name='p' base-url='http://localhost' "
				+ attributes + "/>"));
	}

	private static Map<String, Object> chat(ReasoningSetting setting, ReasoningOffParameters parameters)
			throws Exception {
		return json(ChatCompletionsRequestBuilder.buildRequestJson(
			request(MODEL, setting == null ? Map.of() : Map.of(ProviderRequest.REASONING, setting)), null,
			TokenLimitParam.MAX_TOKENS, false, parameters));
	}

	private static Map<String, Object> responses(Map<String, Object> options) throws Exception {
		return json(OpenAIResponsesRequestBuilder.buildRequestJson(request(MODEL, options)));
	}

	private static ProviderRequest request(String model, Map<String, Object> options) {
		return new ProviderRequest(model, "Be brief.", List.of(), List.of(), 512, options);
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> json(String json) throws Exception {
		return (Map<String, Object>) JsonUtil.parseJsonValue(json);
	}

	private static final class TestedProvider extends ChatCompletionsProvider {
		TestedProvider() {
			super(FixedCredentials.bearer("test"), null, "http://localhost", 1, 1, Map.of());
		}

		Map<String, Object> request(String model) throws Exception {
			return json(buildRequestJson(TestReasoningInRequests.request(model, Map.of(ProviderRequest.REASONING, OFF))));
		}
	}
}
