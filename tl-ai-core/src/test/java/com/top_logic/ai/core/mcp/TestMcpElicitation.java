/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import static com.top_logic.ai.core.mcp.McpTestSupport.awaitElicitation;
import static com.top_logic.ai.core.mcp.McpTestSupport.chat;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecret;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecretLogged;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ElicitationRequest;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.ServiceSignInPrompt;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.util.model.ModelService;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.modern.McpSchema.CallToolRequest;
import io.modelcontextprotocol.modern.McpSchema.ElicitFormRequest;
import io.modelcontextprotocol.modern.McpSchema.ElicitResult;
import io.modelcontextprotocol.modern.McpSchema.InputRequiredResult;
import io.modelcontextprotocol.modern.server.InputResponses;

/**
 * Tests the questions of an MCP server to the person during a call: {@link McpTool} asks them in the
 * chat of the run and goes on with the answers.
 *
 * <p>
 * The server is a {@link StatelessTestServer}, which takes no sign-in. The tests play the window of
 * the person: they wait for the question in the {@link UserInteractionStore} of the run and end it
 * as the chat does.
 * </p>
 */
public class TestMcpElicitation extends BasicTestCase {

	private static final String SERVER = "test";

	/** The tool of the server that asks. */
	private static final String TOOL = "ask";

	private static final String QUESTION = "q";

	private static final String FIELD = "city";

	/** What the person enters. No log line, no record and no answer to the agent may hold it. */
	private static final String SECRET = "Entenhausen-4711";

	private static final String NO_REPEAT = "Do not repeat the call";

	private static final Duration LONG_WAIT = Duration.ofSeconds(30);

	/** A timeout of the tool that is over long before a person answers. */
	private static final int TOOL_TIMEOUT_SECONDS = 2;

	private StatelessTestServer _server;

	private McpServerRegistry _registry;

	private Person _person;

	/** The calls of {@link #TOOL} the server received. */
	private final List<CallToolRequest> _calls = Collections.synchronizedList(new ArrayList<>());

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_person = TestPerson.createPerson("mcp-elicitation-" + UUID.randomUUID());
		_server = new StatelessTestServer();
		_server.addTool(TOOL, request -> {
			_calls.add(request);
			ElicitResult answer = answer(request, QUESTION);
			if (answer == null) {
				return form("In which **city**?", "state-1");
			}
			return StatelessTestServer.text(answer.action() + " " + (answer.content() != null));
		});
		String xml = "<registry xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + McpServerRegistry.Config.class.getName() + "'"
			+ " class='" + McpServerRegistry.class.getName() + "'>"
			+ "<servers><server name='" + SERVER + "' tool-timeout-seconds='" + TOOL_TIMEOUT_SECONDS + "'>"
			+ "<transport url='" + _server.url() + "'/>"
			+ "</server></servers></registry>";
		_registry = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(
			(McpServerRegistry.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(xml)));
		_registry.startUp();
	}

	@Override
	protected void tearDown() throws Exception {
		_registry.shutDown();
		_server.close();
		TestPerson.deletePersonAndUser(_person);
		super.tearDown();
	}

	/**
	 * The person answers, later than the timeout of the tool: the call goes on with the values and
	 * the state of the server. The record of the run names the server, the question and the
	 * decision. What the person entered is in no log line, in no record and not in the result.
	 */
	public void testAccept() throws Exception {
		AgentExecutionStore executions = AgentExecutionStore.getInstance();
		ToolContext context = chat(new CancellationToken());
		context.executionHandle().set(executions.beginExecution(
			executions.createSession(SessionKind.CHAT, null, "elicitation"), "run-" + UUID.randomUUID(), "agent",
			"model", null, null));
		UserInteractionStore store = new UserInteractionStore();
		List<UserInteractionRequest> cards = new ArrayList<>();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		ToolResult result;
		try {
			result = call(store, context, card -> {
				cards.add(card);
				sleep(TimeUnit.SECONDS.toMillis(TOOL_TIMEOUT_SECONDS) + 500);
				accept(store, card, Map.of(FIELD, SECRET));
			});
		} finally {
			log.deactivate();
		}

		assertFalse(result.text(), result.failed());
		assertTrue(result.text(), result.text().contains("ACCEPT true"));
		assertFalse(result.text(), result.text().contains(NO_REPEAT));
		assertEquals(1, cards.size());
		UserInteractionRequest card = cards.get(0);
		assertEquals(UserInteractionRequest.TYPE_ELICITATION, card.getType());
		assertEquals(SERVER, card.getElicitation().getServer());
		assertEquals("In which **city**?", card.getElicitation().getMessage());
		assertEquals(2, _calls.size());
		assertNull("The first call has no state.", _calls.get(0).requestState());
		assertEquals("state-1", _calls.get(1).requestState());
		assertEquals(Map.of(FIELD, SECRET), answer(_calls.get(1), QUESTION).content());

		InteractionRequest record = record(card.getId());
		assertEquals(InteractionType.ELICITATION.name(), record.getType().getName());
		assertEquals(InteractionState.RESOLVED.name(), record.getState().getName());
		assertEquals(ElicitationRequest.ACCEPTED, record.getResolution());
		assertEquals("In which **city**?", record.getPrompt());
		assertEquals(SERVER, record.getPayload());
		for (String text : List.of(result.text(), String.valueOf(card), String.valueOf(card.getElicitation()),
			String.valueOf(record.getHeader()), record.getResolution())) {
			assertNoSecret("record or result", text, SECRET);
		}
		assertNoSecretLogged(log, SECRET);
	}

	/** The person declines: the server learns it, and the agent is told not to repeat the call. */
	public void testDecline() throws Exception {
		UserInteractionStore store = new UserInteractionStore();

		ToolResult result = call(store, chat(new CancellationToken()), card -> decline(store, card));

		assertTrue(result.text(), result.text().contains("DECLINE false"));
		assertTrue(result.text(), result.text().contains("declined"));
		assertTrue(result.text(), result.text().contains(NO_REPEAT));
		assertEquals("The hint is not marked as text of the server.", -1,
			result.text().indexOf("</", result.text().indexOf(NO_REPEAT)));
	}

	/** The person closes the question. */
	public void testCancel() throws Exception {
		UserInteractionStore store = new UserInteractionStore();

		ToolResult result = call(store, chat(new CancellationToken()),
			card -> store.end(card.getId(), InteractionAnswer.cancelled(), null));

		assertTrue(result.text(), result.text().contains("CANCEL false"));
		assertTrue(result.text(), result.text().contains(NO_REPEAT));
	}

	/** Nobody answers in time: for the server, the question is cancelled. */
	public void testTimeout() throws Exception {
		UserInteractionStore store = new UserInteractionStore();

		ToolResult result = McpTestSupport.execute(_person, store, tool(Duration.ofMillis(200)),
			chat(new CancellationToken()));

		assertTrue(result.text(), result.text().contains("CANCEL false"));
		assertTrue(result.text(), result.text().contains("did not answer in time"));
		assertTrue(result.text(), result.text().contains(NO_REPEAT));
		assertEquals(List.of(), store.getPendingRequests());
	}

	/** The stop of the run ends the wait at once, and nothing more is sent to the server. */
	public void testStop() throws Exception {
		UserInteractionStore store = new UserInteractionStore();
		CancellationToken run = new CancellationToken();
		long start = System.nanoTime();
		try {
			call(store, chat(run), card -> run.cancel());
			fail("A stopped run must end.");
		} catch (CancellationException expected) {
			// The run ends.
		}
		assertTrue(System.nanoTime() - start < LONG_WAIT.toNanos() / 2);
		assertEquals(List.of(), store.getPendingRequests());
		assertEquals(1, _calls.size());
	}

	/**
	 * The server asks twice. Each answer goes back with the state of its own question, and only with
	 * the call it belongs to: the next call starts without state and answers.
	 */
	public void testTwoRounds() throws Exception {
		_server.addTool(TOOL, request -> {
			_calls.add(request);
			if (request.requestState() == null) {
				return form("First?", "state-1");
			}
			if ("state-1".equals(request.requestState())) {
				return form("Second?", "state-2");
			}
			return StatelessTestServer.text("done with " + request.requestState());
		});
		UserInteractionStore store = new UserInteractionStore();
		List<String> asked = new ArrayList<>();

		for (int n = 0; n < 2; n++) {
			ToolResult result = call(store, chat(new CancellationToken()), card -> {
				asked.add(card.getElicitation().getMessage());
				accept(store, card, Map.of(FIELD, "a"));
				UserInteractionRequest second = awaitElicitation(store, card.getId());
				asked.add(second.getElicitation().getMessage());
				accept(store, second, Map.of(FIELD, "b"));
			});
			assertTrue(result.text(), result.text().contains("done with state-2"));
		}

		assertEquals(List.of("First?", "Second?", "First?", "Second?"), asked);
		assertEquals(6, _calls.size());
		assertEquals("b", answer(_calls.get(2), QUESTION).content().get(FIELD));
		assertNull("A new call has no state of the call before.", _calls.get(3).requestState());
		assertNull("A new call has no answers of the call before.", _calls.get(3).inputResponses());
	}

	/** Several questions of one round are asked one after the other and answered together. */
	public void testTwoQuestionsOfOneRound() throws Exception {
		_server.addTool(TOOL, request -> {
			_calls.add(request);
			if (request.inputResponses() == null) {
				return InputRequiredResult.builder().elicit("a", formRequest("A?")).elicit("b", formRequest("B?")).build();
			}
			return StatelessTestServer.text(answer(request, "a").action() + " " + answer(request, "b").action());
		});
		UserInteractionStore store = new UserInteractionStore();

		ToolResult result = call(store, chat(new CancellationToken()), card -> {
			assertEquals("One question at a time.", 1, store.getPendingRequests().size());
			accept(store, card, Map.of(FIELD, "x"));
			decline(store, awaitElicitation(store, card.getId()));
		});

		assertEquals(2, _calls.size());
		assertTrue(result.text(),
			result.text().contains("ACCEPT DECLINE") || result.text().contains("DECLINE ACCEPT"));
	}

	/** A server that asks nothing gets its call again at once; one without an end is stopped. */
	public void testRoundsWithoutQuestions() throws Exception {
		AtomicInteger rounds = new AtomicInteger();
		_server.addTool(TOOL, request -> rounds.incrementAndGet() < 4
			? InputRequiredResult.builder().requestState("s" + rounds.get()).build()
			: StatelessTestServer.text("after " + request.requestState()));
		UserInteractionStore store = new UserInteractionStore();

		ToolResult result =
			McpTestSupport.execute(_person, store, tool(LONG_WAIT), chat(new CancellationToken()));

		assertTrue(result.text(), result.text().contains("after s3"));

		rounds.set(0);
		_server.addTool(TOOL, request -> InputRequiredResult.builder().requestState("s" + rounds.incrementAndGet()).build());
		ToolResult endless =
			McpTestSupport.execute(_person, store, tool(LONG_WAIT), chat(new CancellationToken()));

		assertTrue(endless.failed());
		assertEquals("The first call and ten repeats.", 11, rounds.get());
	}

	/** Values that do not fit the schema of the server are not sent; the question stays open. */
	public void testInvalidAnswerIsNotSent() throws Exception {
		UserInteractionStore store = new UserInteractionStore();

		ToolResult result = call(store, chat(new CancellationToken()), card -> {
			assertEquals(1, card.getElicitation().check(Map.of()).size());
			assertEquals(1, card.getElicitation().check(Map.of(FIELD, "x".repeat(100))).size());
			assertTrue("The question stays open.", store.isPending(card.getId()));
			assertEquals("Nothing is sent.", 1, _calls.size());
			accept(store, card, Map.of(FIELD, "ok"));
		});

		assertFalse(result.text(), result.failed());
		assertEquals(2, _calls.size());
	}

	/** A text as answer, e.g. of an agent that drives the run, is no answer of the person. */
	public void testForeignAnswerCountsAsCancelled() throws Exception {
		UserInteractionStore store = new UserInteractionStore();

		ToolResult result = call(store, chat(new CancellationToken()), card -> store.end(card.getId(),
			InteractionAnswer.resolved(ElicitationRequest.ACCEPTED, null, null, "agent"), null));

		assertTrue(result.text(), result.text().contains("CANCEL false"));
	}

	/** The person opens a page: the server learns only that the person agreed. */
	public void testPage() throws Exception {
		_server.addTool(TOOL, request -> {
			_calls.add(request);
			return request.inputResponses() == null
				? InputRequiredResult.builder().elicitUrl(QUESTION, "Pay", "https://pay.example.com/secret-token").build()
				: StatelessTestServer.text(answer(request, QUESTION).action() + " " + answer(request, QUESTION).content());
		});
		UserInteractionStore store = new UserInteractionStore();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		ToolResult result;
		try {
			result = call(store, chat(new CancellationToken()), card -> {
				assertEquals("https://pay.example.com/secret-token", card.getElicitation().getUrl());
				accept(store, card, Map.of());
			});
		} finally {
			log.deactivate();
		}

		assertTrue(result.text(), result.text().contains("ACCEPT null"));
		assertNoSecretLogged(log, "secret-token");
	}

	/** An address that is not allowed, and a form that cannot be shown: the person sees no question. */
	public void testQuestionThatCannotBeShown() throws Exception {
		for (InputRequiredResult question : List.of(
			InputRequiredResult.builder().elicitUrl(QUESTION, "Pay", "http://pay.example.com/").build(),
			InputRequiredResult.builder().elicitUrl(QUESTION, "Pay", "javascript:alert(1)").build(),
			InputRequiredResult.builder().elicit(QUESTION, new ElicitFormRequest("?",
				Map.of("type", "object", "properties", Map.of("f", Map.of("type", "object"))), null)).build())) {
			AtomicInteger calls = new AtomicInteger();
			_server.addTool(TOOL, request -> {
				calls.incrementAndGet();
				return question;
			});
			UserInteractionStore store = new UserInteractionStore();

			ToolResult result =
				McpTestSupport.execute(_person, store, tool(Duration.ofMillis(200)), chat(new CancellationToken()));

			assertTrue(result.failed());
			assertTrue(result.text(), result.text().contains("cannot show"));
			assertEquals("The question was not asked.", 1, calls.get());
		}
	}

	/** A run without a chat: nobody is asked, and the agent learns that the server wants to ask. */
	public void testRunWithoutChat() throws Exception {
		_server.addAskingTool(TOOL, request -> {
			_calls.add(request);
			return form("Where?", null);
		});
		ToolContext autoApproved = new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE,
			TransactionScope.NOOP, new CancellationToken());
		for (ToolContext context : List.of(autoApproved, chat(new CancellationToken()).unattended())) {
			UserInteractionStore store = new UserInteractionStore();

			ToolResult result = McpTestSupport.execute(_person, store, tool(LONG_WAIT), context);

			assertTrue(result.failed());
			assertTrue(result.text(), result.text().contains("wants to ask a person"));
			assertEquals(List.of(), store.getPendingRequests());
			assertEquals("The server learns at once that nobody can answer.", List.of(), _calls);
		}
	}

	/** Two chats of the same person at the same server: each question and each answer stays in its chat. */
	public void testTwoChatsAtTheSameTime() throws Exception {
		_server.addTool(TOOL, request -> {
			String chat = String.valueOf(request.arguments().get("chat"));
			ElicitResult answer = answer(request, QUESTION);
			return answer == null
				? form("For " + chat + "?", "state of " + chat)
				: StatelessTestServer.text(chat + ": " + answer.content().get(FIELD) + ", " + request.requestState());
		});
		UserInteractionStore first = new UserInteractionStore();
		UserInteractionStore second = new UserInteractionStore();
		CompletableFuture<ToolResult> firstResult = callInBackground(first, "first");
		CompletableFuture<ToolResult> secondResult = callInBackground(second, "second");

		UserInteractionRequest firstCard = awaitElicitation(first, null);
		UserInteractionRequest secondCard = awaitElicitation(second, null);
		assertEquals("For first?", firstCard.getElicitation().getMessage());
		assertEquals("For second?", secondCard.getElicitation().getMessage());
		assertEquals(1, first.getPendingRequests().size());
		assertEquals(1, second.getPendingRequests().size());
		assertFalse("No chat answers the question of another.",
			first.end(secondCard.getId(), InteractionAnswer.cancelled(), null));

		accept(second, secondCard, Map.of(FIELD, "two"));
		String answered = secondResult.get(10, TimeUnit.SECONDS).text();
		assertTrue(answered, answered.contains("second: two, state of second"));
		assertTrue("The other question stays open.", first.isPending(firstCard.getId()));

		accept(first, firstCard, Map.of(FIELD, "one"));
		answered = firstResult.get(10, TimeUnit.SECONDS).text();
		assertTrue(answered, answered.contains("first: one, state of first"));
	}

	private CompletableFuture<ToolResult> callInBackground(UserInteractionStore store, String chat) {
		return CompletableFuture.supplyAsync(() -> McpTestSupport.execute(_person, store, tool(LONG_WAIT),
			chat(new CancellationToken()), Map.of("chat", chat)));
	}

	private McpTool tool(Duration wait) {
		return new McpTool(SERVER, TOOL, "Asks.", "{}", _registry, new ServiceSignInPrompt(() -> wait),
			new McpElicitationPrompt(() -> wait));
	}

	/** Calls the tool while the given window handles the first question. */
	private ToolResult call(UserInteractionStore store, ToolContext context, Consumer<UserInteractionRequest> window)
			throws Exception {
		CompletableFuture<Void> person =
			CompletableFuture.runAsync(() -> window.accept(awaitElicitation(store, null)));
		try {
			return McpTestSupport.execute(_person, store, tool(LONG_WAIT), context);
		} finally {
			person.get(10, TimeUnit.SECONDS);
		}
	}

	private static void accept(UserInteractionStore store, UserInteractionRequest card, Map<String, Object> values) {
		assertTrue(store.end(card.getId(), InteractionAnswer.resolved(ElicitationRequest.ACCEPTED, null, null, "test"),
			() -> card.getElicitation().accept(values)));
	}

	private static void decline(UserInteractionStore store, UserInteractionRequest card) {
		assertTrue(store.end(card.getId(), InteractionAnswer.resolved(ElicitationRequest.DECLINED, null, null, "test"),
			() -> card.getElicitation().decline()));
	}

	private static ElicitResult answer(CallToolRequest request, String question) {
		return InputResponses.get(request.inputResponses(), question, ElicitResult.class, McpJsonDefaults.getMapper());
	}

	private static ElicitFormRequest formRequest(String question) {
		return new ElicitFormRequest(question, Map.of("type", "object", "required", List.of(FIELD), "properties",
			Map.of(FIELD, Map.of("type", "string", "maxLength", 50))), null);
	}

	private static InputRequiredResult form(String question, String state) {
		return InputRequiredResult.builder().elicit(QUESTION, formRequest(question)).requestState(state).build();
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	private static InteractionRequest record(String requestId) {
		HistoryUtils.updateSessionRevision();
		for (TLObject object : MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getInteractionRequestType(),
			TLObject.class)) {
			InteractionRequest request = (InteractionRequest) object;
			if (requestId.equals(request.getRequestId())) {
				return request;
			}
		}
		throw new AssertionError("No record of " + requestId);
	}

	/** The persons and the record of the runs need the model. */
	public static Test suite() {
		Test test = new TestSuite(TestMcpElicitation.class);
		test = ServiceTestSetup.createSetup(test, ModelService.Module.INSTANCE, ServiceSignInService.Module.INSTANCE,
			SecretStoreService.Module.INSTANCE, AgentExecutionStore.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
