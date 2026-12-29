/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.execution.AgentEnvironment;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.RecordedTurns;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ReasoningEffort;
import com.top_logic.ai.core.provider.ReasoningSetting;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.provider.ScriptedProviderOverride;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * How much a call of {@code aiChat} asks the model to reason (the argument
 * {@value AIScriptFunctions#REASONING_EFFORT_ARGUMENT}), and what the {@link AgentExecutionStore}
 * records of the call.
 */
public class TestAIScriptChatRecording extends BasicTestCase {

	/** A model with the effort levels none, low and high. */
	private static final String LEVELS_MODEL = "test-levels-model";

	/** A model the catalog does not describe. */
	private static final String UNKNOWN_MODEL = "test-unknown-model";

	private static final String ANSWER = "The scripted answer.";

	private static final String THINKING = "The scripted thinking.";

	private static final String TOOL = "listModules";

	private static final String TOOL_NAME = "model-browser." + TOOL;

	private ScriptedProviderOverride _providers;

	private Set<Object> _runsBefore;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		LLMProviderService.ModelCatalogConfig catalog =
			TypedConfiguration.newConfigItem(LLMProviderService.ModelCatalogConfig.class);
		ModelCatalogEntry.OverrideConfig override =
			TypedConfiguration.newConfigItem(ModelCatalogEntry.OverrideConfig.class);
		set(override, ModelCatalogEntry.OverrideConfig.NAME_ATTRIBUTE, LEVELS_MODEL);
		set(override, ModelCatalogEntry.OverrideConfig.REASONING_LEVELS, List.of("none", "low", "high"));
		catalog.getModelOverrides().put(LEVELS_MODEL, override);

		_providers = ScriptedProviderOverride.install(LEVELS_MODEL,
			List.of(ScriptedProviderOverride.scriptedProvider(List.of(LEVELS_MODEL, UNKNOWN_MODEL))), null, catalog);
		ScriptedProvider.install((request, turn) -> thinkingAnswer(null));
		_runsBefore = new HashSet<>(runs());
	}

	@Override
	protected void tearDown() throws Exception {
		if (_providers != null) {
			_providers.restore();
			_providers = null;
		}
		super.tearDown();
	}

	/** A level of the model reaches the request as it is. */
	public void testExactLevel() {
		assertEquals(ANSWER, eval("aiChat(['Hello'], reasoningEffort: 'none')"));
		assertEquals(new ReasoningSetting.Level(ReasoningEffort.NONE, ReasoningEffort.NONE, "none"), sentSetting());
	}

	/** A model without the wished level gets the nearest one. */
	public void testNearestLevel() {
		assertEquals(ANSWER, eval("aiChat(['Hello'], reasoningEffort: 'medium')"));
		assertEquals(new ReasoningSetting.Level(ReasoningEffort.MEDIUM, ReasoningEffort.LOW, "low"), sentSetting());
	}

	/** A model without known options is asked without a setting. */
	public void testUnknownModel() {
		assertEquals(ANSWER, eval("aiChat(['Hello'], '" + UNKNOWN_MODEL + "', reasoningEffort: 'low')"));
		assertEquals(new ReasoningSetting.Unset(ReasoningEffort.LOW), sentSetting());
	}

	/** Without a wish, the request states none. */
	public void testNoWish() {
		assertEquals(ANSWER, eval("aiChat(['Hello'])"));
		assertNull(sentSetting());

		assertEquals(ANSWER, eval("aiChat(['Hello'], reasoningEffort: null)"));
		assertNull(sentSetting());
	}

	/** A value outside the scale is refused with every model, without a request and without a record. */
	public void testUnknownEffortIsRefused() {
		for (String model : List.of(LEVELS_MODEL, UNKNOWN_MODEL)) {
			ResKey error = failureOf("aiChat(['Hello'], '" + model + "', reasoningEffort: 'bogus')");
			try {
				ReasoningEffort.parse("bogus");
				fail("The scale has no such effort.");
			} catch (TopLogicException expected) {
				assertEquals(expected.getErrorKey(), error);
			}
		}
		assertEquals("No request may reach the model.", List.of(), ScriptedProvider.requests());
		assertEquals("A refused call leaves no record.", List.of(), recordedRuns());
	}

	/** The record holds the question, the thinking, the answer and the tokens. */
	public void testRecord() {
		assertEquals(ANSWER, eval("aiChat(['Hello'])"));

		AgentExecution run = recordedRun();
		assertEquals(AIScriptFunctions.CHAT_AGENT_NAME, run.getAgentName());
		assertEquals(ExecutionStatus.COMPLETE.name(), run.getStatus().getName());
		assertEquals(ANSWER, run.getResponse());
		assertEquals(Long.valueOf(30), run.getThinkingTokens());
		assertNull(run.getEnvironment());

		Turn turn = onlyTurn(run);
		assertEquals(List.of("Hello"), texts(turn.userParts()));
		assertEquals(LEVELS_MODEL, turn.model());
		assertEquals(List.of(THINKING, ANSWER), texts(turn.assistantParts()));
		assertTrue(turn.assistantParts().get(0) instanceof Part.ThinkingPart);
	}

	/** Earlier messages are turns of the record, and the system message is its environment. */
	public void testRecordOfAConversation() {
		assertEquals(ANSWER, eval("aiChat(["
			+ "{'role': 'system', 'content': 'Be brief.'},"
			+ "'First question', 'and its rest',"
			+ "{'role': 'assistant', 'content': 'First answer'},"
			+ "'Second question'])"));

		AgentExecution run = recordedRun();
		assertEquals("Be brief.", run.getEnvironment());
		List<Turn> turns = RecordedTurns.of(run);
		assertEquals(2, turns.size());
		assertEquals(List.of("First question", "and its rest"), texts(turns.get(0).userParts()));
		assertEquals(List.of("First answer"), texts(turns.get(0).assistantParts()));
		assertEquals(List.of("Second question"), texts(turns.get(1).userParts()));
		assertEquals(List.of(THINKING, ANSWER), texts(turns.get(1).assistantParts()));
		assertEquals("The tokens belong to the turn the model answered.", 0,
			turns.get(0).cumulativeUsage().totalTokens());
	}

	/** An answer cut off at the output limit is recorded with its thinking. */
	public void testRecordAtTheOutputLimit() {
		ScriptedProvider.install((request, turn) -> thinkingAnswer(ScriptedModel.MAX_TOKENS));

		assertEquals(I18NConstants.ERROR_OUTPUT_LIMIT_REACHED__TOKENS_THINKING.fill(Integer.valueOf(40),
			Integer.valueOf(30)), failureOf("aiChat(['Hello'], maxTokens: 40)"));

		AgentExecution run = recordedRun();
		assertEquals(StopReason.OUTPUT_LIMIT.name(), run.getStopReason());
		Turn turn = onlyTurn(run);
		assertEquals(List.of("Hello"), texts(turn.userParts()));
		assertEquals(List.of(THINKING, ANSWER), texts(turn.assistantParts()));
	}

	/** A call that the provider refuses is recorded with its question and the error. */
	public void testRecordOfAFailure() {
		ScriptedProvider.install((request, turn) -> {
			throw new ProviderException(ProviderException.Kind.AUTHENTICATION, 401, "Wrong key.");
		});

		failureOf("aiChat(['Hello'])");

		AgentExecution run = recordedRun();
		assertEquals(ExecutionStatus.ERROR.name(), run.getStatus().getName());
		assertEquals("Wrong key.", run.getErrorMessage());
		Turn turn = onlyTurn(run);
		assertEquals(List.of("Hello"), texts(turn.userParts()));
		assertTrue("Parts: " + turn.assistantParts(),
			turn.assistantParts().stream().anyMatch(Part.ErrorPart.class::isInstance));
	}

	/** A tool call is recorded with its result, between the thinking and the answer. */
	public void testRecordOfToolCalls() {
		ScriptedProvider.install(Script.of(
			Reply.of(new ThinkingContent(THINKING, null), new ToolCall("call-1", TOOL, "{}")),
			Reply.text(ANSWER)));

		assertEquals(ANSWER, eval("aiChat(['Hello'], tools: ['" + TOOL_NAME + "'])"));

		List<Part> parts = onlyTurn(recordedRun()).assistantParts();
		Part.ToolCallPart call = parts.stream().filter(Part.ToolCallPart.class::isInstance)
			.map(Part.ToolCallPart.class::cast).findFirst().orElseThrow();
		assertEquals(TOOL, call.toolName());
		assertEquals("The call ended: " + call, Part.ToolCallStatus.COMPLETED, call.status());
		assertNotNull(call.result());
		assertEquals(List.of(THINKING, ANSWER), texts(parts));
	}

	/** Of an attachment, only the name and the content type are recorded. */
	public void testAttachmentContentIsNotRecorded() {
		String secret = "The confidential content.";
		Object notes = BinaryDataFactory.createBinaryData(secret.getBytes(StandardCharsets.UTF_8), "text/plain",
			"notes.txt");
		byte[] pdfBytes = "%PDF-1.4 confidential".getBytes(StandardCharsets.US_ASCII);
		Object pdf = BinaryDataFactory.createBinaryData(pdfBytes, "application/pdf", "offer.pdf");

		assertEquals(ANSWER, eval("content -> aiChat([{'role': 'user', 'content': $content}])",
			Arrays.asList("Compare.", notes, pdf)));

		assertTrue("The model gets the content.", ScriptedProvider.requests().get(0).messages().toString()
			.contains(secret));
		AgentExecution run = recordedRun();
		assertEquals(
			List.of("Compare.\n[Text document: notes.txt, text/plain]\n[PDF document: offer.pdf, application/pdf]"),
			texts(onlyTurn(run).userParts()));
		String json = ConversationLogSerializer.dtosToJson(AgentExecutionStore.getInstance().readTurns(run));
		assertFalse(json, json.contains(secret));
		assertFalse(json, json.contains(Base64.getEncoder().encodeToString(pdfBytes)));
	}

	/** A call inside another run has a record of its own and writes nothing to the log of that run. */
	public void testCallInsideAnotherRun() {
		try (AgentEnvironment outer = AgentEnvironment.openEphemeral()) {
			Turn outerTurn = outer.logListener().log().startTurn();

			assertEquals(ANSWER, eval("aiChat(['Hello'])"));

			assertEquals(List.of(outerTurn), outer.logListener().log().turns());
			assertEquals(List.of(), outerTurn.assistantParts());
			assertSame(outerTurn, outer.logListener().log().currentTurn());
		}
		assertEquals(List.of("Hello"), texts(onlyTurn(recordedRun()).userParts()));
	}

	/** An answer with thinking, of 40 tokens of which 30 are thinking. */
	private static Reply thinkingAnswer(String finishReason) {
		return new Reply(List.of(new ThinkingContent(THINKING, null), new TextContent(ANSWER)), finishReason,
			new TokenUsage(100, 40, 30, 0, 0));
	}

	/** The reasoning setting of the last request. */
	private static ReasoningSetting sentSetting() {
		List<ProviderRequest> requests = ScriptedProvider.requests();
		return ReasoningSetting.of(requests.get(requests.size() - 1).modelOptions());
	}

	private static List<String> texts(List<Part> parts) {
		return parts.stream()
			.filter(part -> part instanceof Part.TextPart || part instanceof Part.ThinkingPart)
			.map(part -> part instanceof Part.TextPart text ? text.text() : ((Part.ThinkingPart) part).text())
			.toList();
	}

	private static Turn onlyTurn(AgentExecution run) {
		List<Turn> turns = RecordedTurns.of(run);
		assertEquals(1, turns.size());
		return turns.get(0);
	}

	private AgentExecution recordedRun() {
		List<AgentExecution> runs = recordedRuns();
		assertEquals(1, runs.size());
		return runs.get(0);
	}

	/** The runs recorded since {@link #setUp()}. */
	private List<AgentExecution> recordedRuns() {
		return runs().stream().filter(run -> !_runsBefore.contains(run)).map(AgentExecution.class::cast).toList();
	}

	/** All recorded runs, those the writer thread of the store committed last included. */
	private static Collection<?> runs() {
		try {
			HistoryUtils.updateSessionRevision();
		} catch (com.top_logic.knowledge.service.merge.MergeConflictException ex) {
			throw new AssertionError(ex);
		}
		return (Collection<?>) eval("all(`tl.ai.execution:AgentExecution`)");
	}

	private static ResKey failureOf(String script) {
		Object answer;
		try {
			answer = eval(script);
		} catch (TopLogicException ex) {
			return ex.getErrorKey();
		}
		throw new AssertionError("Expected '" + script + "' to fail, but it answered '" + answer + "'.");
	}

	/** Evaluates the script as the administrator, whom the model access policy does not restrict. */
	private static Object eval(String script, Object... arguments) {
		QueryExecutor executor;
		try {
			executor = QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script));
		} catch (ConfigurationException ex) {
			throw new AssertionError("The test script does not parse: " + script, ex);
		}
		return TLContextManager.inPersonContext(PersonManager.getManager().getRoot(),
			() -> PersistencyLayer.getKnowledgeBase().withoutModifications(
				() -> executor.executeWith(executor.context(), Args.some(arguments))));
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	/**
	 * The store that records the runs, the policy service, the tools, the providers and the runtime
	 * with its default model, and the accounts.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAIScriptChatRecording.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE));
	}
}
