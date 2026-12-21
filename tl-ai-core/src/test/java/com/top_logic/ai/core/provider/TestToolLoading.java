/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.skills.Skill;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolReferenceContent;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.anthropic.AnthropicRequestBuilder;
import com.top_logic.ai.core.provider.anthropic.ToolLoadingConfig;
import com.top_logic.ai.core.provider.bedrock.BedrockConverseProviderConfig;
import com.top_logic.ai.core.provider.bedrock.BedrockConverseRequestBuilder;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsRequestBuilder;
import com.top_logic.ai.core.provider.openai.ChatCompletionsProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAIResponsesRequestBuilder;
import com.top_logic.ai.core.provider.vertex.VertexProviderConfig;
import com.top_logic.ai.core.tools.SkillCatalogs;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

import de.haumacher.msgbuf.json.JsonUtil;

/**
 * Tests {@link ToolLoading how the tools of skills are offered} to a model: which way the configuration
 * of a provider answers, and the requests of a run that loads a skill.
 */
public class TestToolLoading extends TestCase {

	private static final String CLAUDE = "claude-sonnet-5-5";

	private static final String CLAUDE_ON_BEDROCK = "eu.anthropic.claude-opus-5-5";

	private static final String NOVA = "amazon.nova-pro-v1:0";

	private static final String OTHER = "other-model";

	private static final String API_KEY =
		FixedSecretSource.element(AnthropicProviderConfig.Config.API_KEY, "key");

	private ScriptedProviderOverride _providers;

	/** Tool execution needs the thread context, the run the provider service. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(ServiceTestSetup.createSetup(
				new TestSuite(TestToolLoading.class), AgentRuntimeService.Module.INSTANCE)));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_providers != null) {
			_providers.restore();
		}
		super.tearDown();
	}

	/** Claude on the Anthropic API and on Vertex AI gets deferred tools if its version supports them. */
	public void testDefaultOfAnthropicAndVertex() throws Exception {
		install(anthropic("claude", CLAUDE + ",claude-opus-4-1,claude-opus-4-20250514,my-model", ""),
			vertex("vertex", "claude-haiku-4-5@20251001", ""));
		LLMProviderService service = LLMProviderService.getInstance();

		assertEquals(ToolLoading.DEFERRED, service.getToolLoading(CLAUDE));
		assertEquals(ToolLoading.DEFERRED, service.getToolLoading(new ModelRef("claude", CLAUDE)));
		assertEquals(ToolLoading.APPEND, service.getToolLoading("claude-opus-4-1"));
		assertEquals(ToolLoading.APPEND, service.getToolLoading("claude-opus-4-20250514"));
		assertEquals(ToolLoading.APPEND, service.getToolLoading("my-model"));
		assertEquals(ToolLoading.DEFERRED, service.getToolLoading("claude-haiku-4-5@20251001"));
		assertEquals(ToolLoading.APPEND, service.getToolLoading("unknown"));
		assertEquals(ToolLoading.APPEND, service.getToolLoading(new ModelRef("unknown", CLAUDE)));
	}

	/** The configured way wins over the one that fits the name of the model. */
	public void testConfigured() throws Exception {
		install(anthropic("gateway", CLAUDE, loading(ToolLoading.APPEND)),
			anthropic("renamed", "my-model", loading(ToolLoading.DEFERRED)),
			vertex("vertex", "claude-opus-5-5", loading(ToolLoading.UPFRONT)));
		LLMProviderService service = LLMProviderService.getInstance();

		assertEquals(ToolLoading.APPEND, service.getToolLoading(CLAUDE));
		assertEquals(ToolLoading.DEFERRED, service.getToolLoading("my-model"));
		assertEquals(ToolLoading.UPFRONT, service.getToolLoading("claude-opus-5-5"));
	}

	/** Two providers of the same model that differ agree on what every provider accepts. */
	public void testDisagreeingProviders() throws Exception {
		install(anthropic("claude", "my-model," + CLAUDE, ""), anthropic("gateway", CLAUDE, loading(ToolLoading.UPFRONT)));
		assertEquals(ToolLoading.APPEND, LLMProviderService.getInstance().getToolLoading(CLAUDE));
	}

	/** Bedrock has no deferred tools: Claude gets all tools up front, every other model as appended ones. */
	public void testBedrock() throws Exception {
		install(bedrock());
		assertEquals(ToolLoading.UPFRONT, LLMProviderService.getInstance().getToolLoading(CLAUDE_ON_BEDROCK));
		assertEquals(ToolLoading.APPEND, LLMProviderService.getInstance().getToolLoading(NOVA));
	}

	/**
	 * The requests to the Anthropic API and to Vertex AI: the same tools before and after the load, those
	 * of the skills deferred; the result of the load holds the references only, its text follows.
	 */
	public void testRequestsWithDeferredTools() throws Exception {
		install(anthropic("claude", CLAUDE, ""), vertex("vertex", "claude-opus-5-5", ""));
		for (String model : List.of(CLAUDE, "claude-opus-5-5")) {
			List<ProviderRequest> requests = loadSkill(model);
			String version = model.equals(CLAUDE) ? null : VertexProviderConfig.DEFAULT_ANTHROPIC_VERSION;
			Map<String, Object> before = json(AnthropicRequestBuilder.buildRequestJson(requests.get(0), version));
			Map<String, Object> after = json(AnthropicRequestBuilder.buildRequestJson(requests.get(1), version));

			assertEquals(before.get("tools"), after.get("tools"));
			List<Map<String, Object>> tools = list(after.get("tools"));
			assertEquals(List.of("read", "loadSkill", "alphaTool", "betaTool"),
				tools.stream().map(tool -> tool.get("name")).toList());
			assertEquals(List.of("alphaTool", "betaTool"), tools.stream()
				.filter(tool -> Boolean.TRUE.equals(tool.get("defer_loading"))).map(tool -> tool.get("name")).toList());
			assertEquals("The breakpoint is on the last tool that is not deferred.", List.of("loadSkill"),
				tools.stream().filter(tool -> tool.containsKey("cache_control")).map(tool -> tool.get("name")).toList());

			List<Map<String, Object>> messages = list(after.get("messages"));
			List<Map<String, Object>> results = list(messages.get(messages.size() - 1).get("content"));
			assertEquals(List.of("tool_result", "tool_result", "text"),
				results.stream().map(block -> block.get("type")).toList());
			assertEquals(List.of(Map.of("type", "tool_reference", "tool_name", "alphaTool")),
				results.get(0).get("content"));
			assertEquals("read result", results.get(1).get("content"));
			assertTrue(results.get(2).get("text").toString().contains("Alpha instructions."));
			assertEquals("The breakpoint is on the last block of the message.", List.of("text"), results.stream()
				.filter(block -> block.containsKey("cache_control")).map(block -> block.get("type")).toList());
		}
	}

	/** The requests to Claude on Bedrock: the same ordinary tools before and after the load, no references. */
	public void testRequestsWithToolsUpfront() throws Exception {
		install(bedrock());
		List<ProviderRequest> requests = loadSkill(CLAUDE_ON_BEDROCK);
		String after = BedrockConverseRequestBuilder.buildRequestJson(requests.get(1));
		assertEquals(json(BedrockConverseRequestBuilder.buildRequestJson(requests.get(0))).get("toolConfig"),
			json(after).get("toolConfig"));
		assertEquals(List.of("read", "loadSkill", "alphaTool", "betaTool"), toolNames(requests.get(1)));
		assertEquals(4, requests.get(1).stableToolCount());
		assertNoReferences(requests.get(1));
	}

	/** With tools up front, the model may call the tool of a skill it did not load. */
	public void testToolOfUnloadedSkillUpfront() throws Exception {
		install(bedrock());
		ScriptedModel model = new ScriptedModel(Script.inOrder(
			Reply.of(new ToolCall("c1", "betaTool", "{}")), Reply.text("Done.")));
		List<ProviderRequest> requests = run(CLAUDE_ON_BEDROCK, model);
		assertTrue(requests.get(1).messages().toString().contains("beta result"));
	}

	/**
	 * Every other model: the tools of the skill are appended, and the request is byte for byte the one
	 * for a conversation whose results never contained a reference.
	 */
	public void testRequestsWithAppendedTools() throws Exception {
		install(local());
		List<ProviderRequest> requests = loadSkill(OTHER);
		assertEquals(List.of("read", "loadSkill"), toolNames(requests.get(0)));
		assertEquals(List.of("read", "loadSkill", "alphaTool"), toolNames(requests.get(1)));
		assertEquals(2, requests.get(1).stableToolCount());
		assertNoReferences(requests.get(1));

		ProviderRequest request = requests.get(1);
		ProviderRequest plain = request.withMessages(request.messages().stream().map(TestToolLoading::textOnly).toList());
		assertEquals(ChatCompletionsRequestBuilder.buildRequestJson(plain),
			ChatCompletionsRequestBuilder.buildRequestJson(request));
		assertEquals(OpenAIResponsesRequestBuilder.buildRequestJson(plain),
			OpenAIResponsesRequestBuilder.buildRequestJson(request));
		assertEquals(BedrockConverseRequestBuilder.buildRequestJson(plain),
			BedrockConverseRequestBuilder.buildRequestJson(request));
		assertEquals(AnthropicRequestBuilder.buildRequestJson(plain), AnthropicRequestBuilder.buildRequestJson(request));
	}

	private static Message textOnly(Message message) {
		return message instanceof ToolResultMessage result && result.state() instanceof ToolState.Completed completed
			? new ToolResultMessage(result.id(), result.timestamp(), result.toolCallId(), result.toolName(),
				new ToolState.Completed(completed.result(), completed.startTime(), completed.endTime(), false))
			: message;
	}

	private static void assertNoReferences(ProviderRequest request) {
		assertEquals(Set.of(), request.deferredTools());
		assertEquals(Set.of(), ToolReferenceContent.namesIn(request.messages()));
	}

	/** The requests of a run that loads the skill alpha, in parallel with another call. */
	private static List<ProviderRequest> loadSkill(String model) {
		return run(model, new ScriptedModel(Script.inOrder(
			Reply.of(new ToolCall("c1", "loadSkill", "{\"skillId\":\"alpha\"}"), new ToolCall("c2", "read", "{}")),
			Reply.text("Done."))));
	}

	private static List<ProviderRequest> run(String modelName, ScriptedModel model) {
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Do the alpha thing."))));
		List<Skill> skills = List.of(
			new Skill("alpha", "", "Alpha instructions.", List.of("alphaTool")),
			new Skill("beta", "", "Beta instructions.", List.of("betaTool")));
		new AgentLoop(new AgentParams(modelName, "You are a test assistant.", 5, 1024), model,
			SkillCatalogs.catalog(List.of(ToolStubs.tool("read", ToolMode.READ, "read result")), skills,
				name -> ToolStubs.tool(name, ToolMode.READ, name.replace("Tool", " result")), null, null))
					.run(conversation, event -> {
						// Nothing to observe here.
					});
		assertEquals(2, model.requests().size());
		return model.requests();
	}

	private static List<String> toolNames(ProviderRequest request) {
		return request.tools().stream().map(ToolSchema::name).toList();
	}

	private void install(LLMProviderConfig.Config... providers) throws Exception {
		_providers = ScriptedProviderOverride.install(providers[0].getModels().get(0), List.of(providers), null);
	}

	private static String loading(ToolLoading loading) {
		return ToolLoadingConfig.TOOL_LOADING + "='" + loading.getExternalName() + "'";
	}

	private static LLMProviderConfig.Config anthropic(String name, String models, String attributes) throws Exception {
		return provider(AnthropicProviderConfig.Config.class, AnthropicProviderConfig.class, name, models, attributes,
			API_KEY);
	}

	private static LLMProviderConfig.Config vertex(String name, String models, String attributes) throws Exception {
		return provider(VertexProviderConfig.Config.class, VertexProviderConfig.class, name, models,
			"project='test' " + attributes, API_KEY);
	}

	private static LLMProviderConfig.Config bedrock() throws Exception {
		return provider(BedrockConverseProviderConfig.Config.class, BedrockConverseProviderConfig.class, "bedrock",
			CLAUDE_ON_BEDROCK + "," + NOVA, "base-url='https://bedrock.example.com'", API_KEY);
	}

	private static LLMProviderConfig.Config local() throws Exception {
		return provider(ChatCompletionsProviderConfig.Config.class, ChatCompletionsProviderConfig.class, "local", OTHER,
			"base-url='http://localhost:1'", "");
	}

	private static LLMProviderConfig.Config provider(Class<? extends LLMProviderConfig.Config> config,
			Class<? extends LLMProviderConfig> implementation, String name, String models, String attributes,
			String content) throws Exception {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + config.getName() + "' class='" + implementation.getName() + "'"
			+ " name='" + name + "' models='" + models + "' " + attributes + ">"
			+ content + "</provider>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> json(String json) throws Exception {
		return (Map<String, Object>) JsonUtil.parseJsonValue(json);
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> list(Object value) {
		return (List<Map<String, Object>>) value;
	}
}
