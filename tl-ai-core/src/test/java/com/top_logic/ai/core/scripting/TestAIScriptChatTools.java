/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.provider.ScriptedProviderOverride;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The tools of a TL-Script call of {@code aiChat}: a known tool is offered to the model, unknown
 * names fail the call before a request is sent, and a tool the acting account may not use is left to
 * the tool access policy.
 *
 * <p>
 * The tools and the policy are the shipped ones. The scripts are evaluated as an account without
 * roles, which has what the delivered policy grants all users: it may read the model, but not run scripts.
 * </p>
 */
public class TestAIScriptChatTools extends BasicTestCase {

	private static final String MODEL = "test-default-model";

	private static final String ANSWER = "The scripted answer.";

	/** A tool of the group {@link ToolGroups#MODEL_READ}, which the delivered policy grants all users. */
	private static final String PERMITTED_TOOL = "listModules";

	private static final String PERMITTED_TOOL_NAME = "model-browser." + PERMITTED_TOOL;

	/** A tool of the group {@link ToolGroups#SCRIPT}, which the policy grants no account. */
	private static final String FORBIDDEN_TOOL = "changeData";

	private static final String FORBIDDEN_TOOL_NAME = "script-exec." + FORBIDDEN_TOOL;

	private static final String UNKNOWN_NAME = "model-browser.noSuchTool";

	private static final String OTHER_UNKNOWN_NAME = "no-such-factory.listModules";

	/** An account with no role. */
	private static Person clerk;

	private ScriptedProviderOverride _providers;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (clerk == null) {
			clerk = TestPerson.createPerson("ai-chat-tools-clerk");
		}
		_providers = ScriptedProviderOverride.install(MODEL, List.of(MODEL));
		ScriptedProvider.install((request, turn) -> Reply.text(ANSWER));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_providers != null) {
			_providers.restore();
			_providers = null;
		}
		super.tearDown();
	}

	/** Precondition: the tools exist, and the account is one the policy restricts. */
	public void testFixture() {
		ToolRegistryService registry = ToolRegistryService.getInstance();
		assertNotNull(registry.getTool(PERMITTED_TOOL_NAME));
		assertNotNull(registry.getTool(FORBIDDEN_TOOL_NAME));
		assertNull(registry.getTool(UNKNOWN_NAME));
		assertNull(registry.getTool(OTHER_UNKNOWN_NAME));
		assertFalse("The account must not be an administrator, who is never restricted.", clerk.isAdmin());
	}

	/** An unknown name fails the call before the model is asked. */
	public void testUnknownToolIsRefused() {
		assertRefused(I18NConstants.ERROR_UNKNOWN_TOOLS__NAMES.fill(UNKNOWN_NAME), chatWithTools(UNKNOWN_NAME));
	}

	/** Beside a known tool, the error names only the unknown one. */
	public void testUnknownBesideKnownTool() {
		assertRefused(I18NConstants.ERROR_UNKNOWN_TOOLS__NAMES.fill(UNKNOWN_NAME),
			chatWithTools(PERMITTED_TOOL_NAME, UNKNOWN_NAME));
	}

	/** One error names all unknown tools. */
	public void testAllUnknownToolsAreNamed() {
		assertRefused(I18NConstants.ERROR_UNKNOWN_TOOLS__NAMES.fill(UNKNOWN_NAME + ", " + OTHER_UNKNOWN_NAME),
			chatWithTools(UNKNOWN_NAME, PERMITTED_TOOL_NAME, OTHER_UNKNOWN_NAME));
	}

	/** The model is offered a known tool, in both forms of its name. */
	public void testKnownToolIsOffered() {
		assertEquals(ANSWER, eval(chatWithTools(PERMITTED_TOOL_NAME)));
		assertEquals(ANSWER, eval(chatWithTools(ToolRegistryService.toProviderName(PERMITTED_TOOL_NAME))));
		assertEquals(List.of(List.of(PERMITTED_TOOL), List.of(PERMITTED_TOOL)), offeredTools());
	}

	/** An empty list of tools is a call without tools. */
	public void testNoTools() {
		assertEquals(ANSWER, eval(chatWithTools()));
		assertEquals(List.of(List.of()), offeredTools());
	}

	/**
	 * A tool the account may not use does not fail the call: the policy does not offer it to the
	 * model, and answers a call of it with the missing capability.
	 */
	public void testForbiddenToolIsLeftToThePolicy() {
		ScriptedProvider.install(Script.of(
			Reply.of(new ToolCall("call-1", FORBIDDEN_TOOL, "{\"script\":\"1\"}"))
				.withFinishReason(ScriptedModel.TOOL_USE),
			Reply.text(ANSWER)));

		assertEquals(ANSWER, eval(chatWithTools(PERMITTED_TOOL_NAME, FORBIDDEN_TOOL_NAME)));

		assertEquals("The policy withholds the tool from the model.",
			List.of(List.of(PERMITTED_TOOL), List.of(PERMITTED_TOOL)), offeredTools());
		List<ToolResultMessage> results = ScriptedProvider.requests().get(1).messages().stream()
			.filter(ToolResultMessage.class::isInstance)
			.map(ToolResultMessage.class::cast)
			.toList();
		assertEquals(1, results.size());
		ToolState state = results.get(0).state();
		assertTrue("The call must be refused: " + state, state instanceof ToolState.Failed);
		String error = ((ToolState.Failed) state).error();
		assertTrue("The refusal must be the one of the policy: " + error,
			error.startsWith("Permission denied") && error.contains("'" + ToolGroups.SCRIPT + "'"));
	}

	/** Nobody confirms the calls of a script, so a tool that asks at every call is refused. */
	public void testToolConfirmedAtEveryCall() {
		assertEquals("Pong.", eval("aiCallTool('confirmed-test.ping', null)"));
		String refused = (String) eval("aiCallTool('confirmed-test.send', null)");
		assertTrue(refused, refused.contains("nobody can confirm a call in this run"));

		assertEquals(ANSWER, eval(chatWithTools("confirmed-test.ping", "confirmed-test.send")));
		assertEquals(List.of(List.of("ping")), offeredTools());
	}

	/** An invalid response format fails the call before the model is asked. */
	public void testInvalidResponseFormatIsRefused() {
		assertRefused(I18NConstants.ERROR_UNKNOWN_RESPONSE_FORMAT__VALUE.fill("yaml"),
			"aiChat(['Hello'], responseFormat: 'yaml')");
	}

	private static String chatWithTools(String... names) {
		String list = names.length == 0 ? "" : "'" + String.join("', '", names) + "'";
		return "aiChat(['Hello'], tools: [" + list + "])";
	}

	/** Asserts that the script fails with the given error and sends no request to the model. */
	private static void assertRefused(ResKey expected, String script) {
		try {
			Object answer = eval(script);
			fail("Expected '" + script + "' to fail, but it answered '" + answer + "'.");
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey());
		}
		assertEquals("No request may reach the model.", List.of(), ScriptedProvider.requests());
	}

	/** The names of the tools offered in each request since the script was installed. */
	private static List<List<String>> offeredTools() {
		return ScriptedProvider.requests().stream()
			.map(ProviderRequest::tools)
			.map(tools -> tools.stream().map(ToolSchema::name).toList())
			.toList();
	}

	/** Evaluates the script as {@link #clerk}. */
	private static Object eval(String script) {
		QueryExecutor executor;
		try {
			executor = QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script));
		} catch (ConfigurationException ex) {
			throw new AssertionError("The test script does not parse: " + script, ex);
		}
		return TLContextManager.inPersonContext(clerk,
			() -> PersistencyLayer.getKnowledgeBase().withoutModifications(
				() -> executor.executeWith(executor.context(), Args.none())));
	}

	/**
	 * The policy service, the tools, the providers and the runtime with its default model, and the
	 * accounts.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAIScriptChatTools.class),
				ModelService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE));
	}
}
