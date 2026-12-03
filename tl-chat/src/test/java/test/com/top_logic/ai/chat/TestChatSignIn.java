/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.KeyGenerator;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.ai.chat.TestChatCancelOwnership.Window;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.chat.api.messages.ChatStatusReply;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.InteractionState;
import com.top_logic.ai.core.execution.model.InteractionType;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.mcp.HttpMcpTransport;
import com.top_logic.ai.core.mcp.McpServerRegistry;
import com.top_logic.ai.core.mcp.McpSignInService;
import com.top_logic.ai.core.mcp.McpSignInTool;
import com.top_logic.ai.core.mcp.TokenSignIn;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The sign-in at an MCP server in the context of the person, which a waiting run asks for and a
 * chat window answers with {@link ChatControl#CMD_SIGN_IN}.
 *
 * <p>
 * The run is set up as in {@link TestChatPendingInteraction}: a state, a store with the sign-in
 * card, and the registration that names the person the run acts for. A local HTTP server plays the
 * MCP server: it accepts the token of Anna, offers her one tool, and refuses every other request.
 * The registry is started with this one server, in the context of the person.
 * </p>
 */
public class TestChatSignIn extends BasicTestCase {

	/** The name of the MCP server of the test. */
	private static final String SERVER = "chat-sign-in-test";

	/** The secret holding the key of the sign-ins, delivered as system property. */
	private static final String KEY_SECRET = "test_chat_mcp_sign_in_key";

	private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\"[^\"]*\"|\\d+)");

	private static final Pattern METHOD = Pattern.compile("\"method\"\\s*:\\s*\"([^\"]*)\"");

	private static final Pattern PROTOCOL_VERSION = Pattern.compile("\"protocolVersion\"\\s*:\\s*\"([^\"]*)\"");

	/** The one tool the server offers Anna. */
	private static final String SERVICE_TOOL = "anna_tool";

	private static final String MODEL = "test-model";

	private static final TokenUsage USAGE = new TokenUsage(100, 20, 0, 0, 0);

	/** How long the test waits for the card of a run and for the run to end. */
	private static final long RUN_SECONDS = 20;

	/** The approvals of a run that a person sees in a chat window. */
	private static final ApprovalCallback IN_A_CHAT = new ApprovalCallback() {
		@Override
		public ApprovalResult requestApproval(ApprovalRequest request) {
			return new ApprovalResult.Approved();
		}

		@Override
		public boolean hasChat() {
			return true;
		}
	};

	private static Person anna;

	private static Person ben;

	private static TLObject annasChat;

	private final List<Window> _windows = new ArrayList<>();

	private final List<String> _authorizations = new ArrayList<>();

	private HttpServer _server;

	/** Whether the server answers every request with an error (HTTP 503). */
	private volatile boolean _unavailable;

	private String _annaToken;

	private Map<String, McpServerRegistry.McpServerConfig> _serversBefore;

	private String _keySecretBefore;

	private Window _windowA;

	private UserInteractionStore _store;

	private UserInteractionRequest _card;

	private String _taskId;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-who-signs-in");
			ben = TestPerson.createPerson("ben-who-may-not-sign-in");
			annasChat = ChatHistoryService.createSession("Annas Chat", anna);
		}
		_annaToken = "token-" + UUID.randomUUID();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", this::handle);
		_server.start();
		startServices();

		_windowA = newWindow(anna);
		_store = new UserInteractionStore();
		AIProcessingState run = new AIProcessingState();
		_taskId = UUID.randomUUID().toString();
		run.setCurrentTaskId(_taskId);
		run.setSessionId(chatId());
		run.setUserInteractionStore(_store);
		_windowA.tracker().addProcessingState(_taskId, run);
		_card = _store.createSignInRequest(new SignInRequest(SERVER, ResKey.text("Test service"), null,
			SignInRequest.METHOD_TOKEN, ResKey.text("Assistant")), "Assistant wants to use Test service.", "Sign-in");
		PendingInteractionRegistry.register(_taskId, anna, _windowA.tracker(), run);
	}

	@Override
	protected void tearDown() throws Exception {
		PendingInteractionRegistry.unregister(_taskId);
		for (Window window : _windows) {
			window.close();
		}
		_windows.clear();
		McpSignInService.getInstance().remove(anna, SERVER);
		McpSignInService.getInstance().remove(ben, SERVER);
		update(registryConfig(), McpServerRegistry.Config.MCP_SERVERS, _serversBefore);
		update(signInConfig(), McpSignInService.Config.KEY_SECRET, _keySecretBefore);
		ModuleUtil.INSTANCE.restart(McpSignInService.Module.INSTANCE);
		ModuleUtil.INSTANCE.restart(McpServerRegistry.Module.INSTANCE);
		_server.stop(0);
		System.clearProperty(KEY_SECRET);
		super.tearDown();
	}

	/**
	 * A token the service accepts is stored, and the card is answered: the run goes on. Another
	 * window of the account than the one of the run may send it.
	 */
	public void testAcceptedTokenAnswersTheCard() throws Exception {
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		String status;
		try {
			status = signIn(newWindow(anna), anna, _annaToken);
		} finally {
			log.deactivate();
		}

		assertEquals(ChatControl.STATUS_OK, status);
		assertEquals(UserInteractionRequest.SIGNED_IN, _card.getFuture().get(5, TimeUnit.SECONDS));
		HistoryUtils.updateSessionRevision();
		assertTrue(McpServerRegistry.getInstance().isSignedIn(anna, SERVER));
		assertNoTokenLogged(log, _annaToken);
	}

	/** A token the service refuses is not stored, and the card waits for the next try. */
	public void testRefusedTokenKeepsTheCardWaiting() throws Exception {
		String wrong = "token-" + UUID.randomUUID();
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		String status;
		try {
			status = signIn(_windowA, anna, wrong);
		} finally {
			log.deactivate();
		}

		assertEquals(ChatControl.STATUS_REJECTED, status);
		assertTrue(_store.isPending(_card.getId()));
		assertFalse(McpServerRegistry.getInstance().isSignedIn(anna, SERVER));
		assertNoTokenLogged(log, wrong);
	}

	/** A service that cannot be asked stores nothing, and the card waits for the next try. */
	public void testUnreachableServiceKeepsTheCardWaiting() throws Exception {
		_unavailable = true;

		assertEquals(ChatControl.STATUS_ERROR, signIn(_windowA, anna, _annaToken));

		assertTrue(_store.isPending(_card.getId()));
		assertFalse(McpServerRegistry.getInstance().isSignedIn(anna, SERVER));
	}

	/**
	 * Another account cannot answer the card, not even with a valid token: the service is not
	 * asked, nothing is stored, and the card waits.
	 */
	public void testAnotherAccountIsIgnored() throws Exception {
		assertEquals(ChatControl.STATUS_IGNORED, signIn(newWindow(ben), ben, _annaToken));

		assertTrue(_store.isPending(_card.getId()));
		assertFalse(McpServerRegistry.getInstance().isSignedIn(ben, SERVER));
		assertFalse(McpServerRegistry.getInstance().isSignedIn(anna, SERVER));
		synchronized (_authorizations) {
			assertFalse("The service was asked with the token.",
				_authorizations.contains(CredentialProvider.BEARER + " " + _annaToken));
		}
	}

	/** An answer to the card with {@link ChatControl#CMD_RESPOND} cancels the sign-in. */
	public void testRespondCancelsTheSignIn() throws Exception {
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(ChatControl.ARG_REQUEST_ID, _card.getId());
		arguments.put(ChatControl.ARG_RESPONSE, "APPROVED");

		assertEquals(ChatControl.STATUS_OK, status(_windowA.command(anna, ChatControl.CMD_RESPOND, arguments)));

		assertEquals(UserInteractionRequest.CANCELLED, _card.getFuture().get(5, TimeUnit.SECONDS));
	}

	/** A sign-in does not answer a request that is no sign-in. */
	public void testSignInDoesNotAnswerAQuestion() throws Exception {
		UserInteractionRequest question = _store.createRequest("Which region?", "Clarify", "text", null, false);

		assertEquals(ChatControl.STATUS_IGNORED, status(_windowA.command(anna, ChatControl.CMD_SIGN_IN,
			signingIn(question.getId(), _annaToken))));

		assertTrue(_store.isPending(question.getId()));
		assertFalse(McpServerRegistry.getInstance().isSignedIn(anna, SERVER));
	}

	/**
	 * The command carries a token: the script recorder does not record it, and it is not offered to
	 * an agent that operates the page.
	 */
	public void testSignInIsNeitherRecordedNorOffered() {
		ChatControl control = _windowA.control();

		assertFalse(control.isRecordable(ChatControl.CMD_SIGN_IN));
		assertFalse(control.scriptingCommands().contains(ChatControl.CMD_SIGN_IN));
	}

	/**
	 * A run that needs the sign-in asks for it in the chat, the window answers with the token, and
	 * the run goes on with the tool of the service. The token is in none of the records of the run:
	 * not in its stored transcript, not in the stored row of its request, not in what the model is
	 * sent, not in the log.
	 */
	public void testTokenIsInNoRecordOfTheRun() throws Exception {
		McpSignInTool signInTool = new McpSignInTool(SERVER, McpServerRegistry.getInstance(), tools -> {
			// The model of the test calls no tool of the service.
		});
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(signInTool);
		catalog.freeze();
		List<String> modelRequests = Collections.synchronizedList(new ArrayList<>());
		AgentLoop loop = new AgentLoop(new AgentParams(MODEL, "You use the test service.", 10,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), callsThenAnswers(signInTool.name(), modelRequests), catalog);
		CancellationToken cancellation = new CancellationToken();
		ToolContext context =
			new ToolContext(SecurityContext.UNRESTRICTED, IN_A_CHAT, TransactionScope.NOOP, cancellation);
		String question = "What is new at the test service?";
		ConversationLog transcript = new ConversationLog();
		transcript.startTurn().setUserParts(List.of(new Part.TextPart("user-1", Instant.now(), question)));
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent(question))));

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		CompletableFuture<AgentResult> run = CompletableFuture.supplyAsync(() -> {
			try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(_store)) {
				return TLContextManager.<AgentResult, RuntimeException, RuntimeException> inPersonContext(anna,
					() -> AgentRunner.run(loop, "sign-in-agent", conversation, context, null, transcript,
						(AgentSession) annasChat, null).result());
			}
		});
		try {
			UserInteractionRequest card = awaitSignInCardOfRun();
			assertEquals(ChatControl.STATUS_OK,
				status(_windowA.command(anna, ChatControl.CMD_SIGN_IN, signingIn(card.getId(), _annaToken))));
			assertEquals(StopReason.COMPLETE, run.get(RUN_SECONDS, TimeUnit.SECONDS).stopReason());
		} finally {
			// Ends the wait of a run whose card the test did not answer.
			cancellation.cancel();
			log.deactivate();
		}

		HistoryUtils.updateSessionRevision();
		String runId = context.executionHandle().runId();
		assertNotNull("The run was recorded.", runId);
		AgentExecution execution = AgentExecutionStore.getInstance().findExecutionByRunId(runId);
		assertNotNull("The run was recorded.", execution);
		assertNotNull("The run has a transcript.", execution.getTranscript());
		assertTrue("The transcript holds the call of the sign-in.",
			execution.getTranscript().contains(signInTool.name()));
		List<InteractionRequest> requests = interactionsOf(execution);
		assertEquals("The sign-in is recorded as one request.", 1, requests.size());
		InteractionRequest request = requests.get(0);
		assertEquals(InteractionType.SIGN_IN_CLASSIFIER, request.getType().getName());
		assertEquals(InteractionState.RESOLVED_CLASSIFIER, request.getState().getName());
		assertNoTokenStored(execution, _annaToken);
		assertNoTokenStored(request, _annaToken);
		synchronized (modelRequests) {
			assertEquals("The model is asked once more after the sign-in.", 2, modelRequests.size());
			assertTrue("The model is told the tool of the service.", modelRequests.get(1).contains(SERVICE_TOOL));
			for (String sent : modelRequests) {
				assertFalse("Token sent to the model.", sent.contains(_annaToken));
			}
		}
		assertNoTokenLogged(log, _annaToken);
	}

	/**
	 * The sign-in card a run puts into {@link #_store}, beside the card {@link #setUp()} created.
	 */
	private UserInteractionRequest awaitSignInCardOfRun() throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(RUN_SECONDS);
		while (System.nanoTime() < deadline) {
			for (UserInteractionRequest pending : _store.getPendingRequests()) {
				if (pending.getSignIn() != null && !pending.getId().equals(_card.getId())) {
					return pending;
				}
			}
			Thread.sleep(20);
		}
		fail("The run did not ask for the sign-in.");
		return null;
	}

	/**
	 * A model that calls the given tool once and then answers, and keeps every request it is sent.
	 */
	private static LLMProvider callsThenAnswers(String tool, List<String> requests) {
		AtomicInteger calls = new AtomicInteger();
		return (request, handler) -> {
			requests.add(String.valueOf(request));
			int call = calls.getAndIncrement();
			List<ContentPart> content;
			if (call == 0) {
				ToolCall signIn = new ToolCall("call-0", tool, "{}");
				handler.onEvent(new StreamEvent.ToolCallStart(0, signIn.id(), signIn.name()));
				handler.onEvent(new StreamEvent.ToolCallDelta(0, signIn.arguments()));
				content = List.of(signIn);
			} else if (call == 1) {
				content = List.of(new TextContent("Done."));
				handler.onEvent(new StreamEvent.TextDelta(0, "Done."));
			} else {
				throw new ProviderException(ProviderException.Kind.INVALID_REQUEST, 400,
					"No more answers (call " + call + ").");
			}
			handler.onEvent(new StreamEvent.MessageComplete("msg-" + call, MODEL,
				call == 0 ? "tool_use" : "end_turn", USAGE, content));
		};
	}

	/** The stored requests of the given run. */
	private static List<InteractionRequest> interactionsOf(AgentExecution execution) {
		return MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getInteractionRequestType(),
			InteractionRequest.class).stream().filter(request -> request.getExecution() == execution).toList();
	}

	/** Fails if a stored attribute of the given object holds the token. */
	private static void assertNoTokenStored(TLObject object, String token) {
		for (TLStructuredTypePart part : object.tType().getAllParts()) {
			if (!part.isDerived()) {
				assertFalse("Token stored in " + part.getName() + ".",
					String.valueOf(object.tValue(part)).contains(token));
			}
		}
	}

	private String signIn(Window window, Person caller, String token) {
		return status(window.command(caller, ChatControl.CMD_SIGN_IN, signingIn(_card.getId(), token)));
	}

	private static Map<String, Object> signingIn(String requestId, String token) {
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(ChatControl.ARG_REQUEST_ID, requestId);
		arguments.put(ChatControl.ARG_TOKEN, token);
		return arguments;
	}

	private static void assertNoTokenLogged(CollectingLogListener log, String token) {
		for (LogEntry entry : log.getLogEntries()) {
			assertFalse("Token in log: " + entry.getMessage(), entry.getMessage().contains(token));
			if (entry.getException().hasValue()) {
				for (Throwable cause = entry.getException().get(); cause != null; cause = cause.getCause()) {
					assertFalse("Token in logged error: " + cause, String.valueOf(cause).contains(token));
				}
			}
		}
	}

	/**
	 * Starts the sign-in service with a key of its own and the registry with the one server of the
	 * test, keeping what was configured for {@link #tearDown()}.
	 */
	private void startServices() throws Exception {
		KeyGenerator generator = KeyGenerator.getInstance("AES");
		generator.init(256);
		System.setProperty(KEY_SECRET,
			new String(Base64.getEncoder().encode(generator.generateKey().getEncoded()), StandardCharsets.US_ASCII));
		McpSignInService.Config<?> signIn = signInConfig();
		_keySecretBefore = signIn.getKeySecret();
		update(signIn, McpSignInService.Config.KEY_SECRET, KEY_SECRET);

		String xml = "<server xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + McpServerRegistry.McpServerConfig.class.getName() + "'"
			+ " name='" + SERVER + "'>"
			+ "<transport class='" + HttpMcpTransport.class.getName() + "' url='http://127.0.0.1:"
			+ _server.getAddress().getPort() + "/mcp'>"
			+ "<sign-in class='" + TokenSignIn.class.getName() + "' description='A test service.'/>"
			+ "</transport></server>";
		McpServerRegistry.McpServerConfig server =
			(McpServerRegistry.McpServerConfig) TypedConfiguration.parse(CharacterContents.newContent(xml));
		McpServerRegistry.Config<?> registry = registryConfig();
		_serversBefore = new HashMap<>(registry.getMcpServers());
		update(registry, McpServerRegistry.Config.MCP_SERVERS, Map.of(SERVER, server));

		ModuleUtil.INSTANCE.restart(McpSignInService.Module.INSTANCE);
		ModuleUtil.INSTANCE.restart(McpServerRegistry.Module.INSTANCE);
	}

	private static McpSignInService.Config<?> signInConfig() throws Exception {
		return (McpSignInService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(McpSignInService.class);
	}

	private static McpServerRegistry.Config<?> registryConfig() throws Exception {
		return (McpServerRegistry.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(McpServerRegistry.class);
	}

	private static void update(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	/**
	 * Plays the MCP server: answers the requests that carry the token of Anna, refuses all others.
	 */
	private void handle(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		String authorization = exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION);
		synchronized (_authorizations) {
			_authorizations.add(String.valueOf(authorization));
		}
		if (_unavailable) {
			reply(exchange, HttpURLConnection.HTTP_UNAVAILABLE, null);
			return;
		}
		if (!(CredentialProvider.BEARER + " " + _annaToken).equals(authorization)) {
			reply(exchange, HttpURLConnection.HTTP_UNAUTHORIZED, null);
			return;
		}
		Matcher method = METHOD.matcher(body);
		Matcher id = ID.matcher(body);
		if (!"POST".equals(exchange.getRequestMethod())) {
			reply(exchange, HttpURLConnection.HTTP_BAD_METHOD, null);
		} else if (!method.find() || !id.find()) {
			reply(exchange, HttpURLConnection.HTTP_ACCEPTED, null);
		} else if ("initialize".equals(method.group(1))) {
			Matcher version = PROTOCOL_VERSION.matcher(body);
			String protocolVersion = version.find() ? version.group(1) : "2025-06-18";
			exchange.getResponseHeaders().set("Mcp-Session-Id", "session-" + UUID.randomUUID());
			reply(exchange, HttpURLConnection.HTTP_OK, "{\"jsonrpc\":\"2.0\",\"id\":" + id.group(1)
				+ ",\"result\":{\"protocolVersion\":\"" + protocolVersion + "\",\"capabilities\":{\"tools\":{}},"
				+ "\"serverInfo\":{\"name\":\"mock\",\"version\":\"1.0.0\"}}}");
		} else {
			reply(exchange, HttpURLConnection.HTTP_OK, "{\"jsonrpc\":\"2.0\",\"id\":" + id.group(1)
				+ ",\"result\":{\"tools\":[{\"name\":\"" + SERVICE_TOOL + "\",\"description\":\"A tool of Anna.\","
				+ "\"inputSchema\":{\"type\":\"object\",\"properties\":{}}}]}}");
		}
	}

	private static void reply(HttpExchange exchange, int status, String json) throws IOException {
		if (json == null) {
			exchange.sendResponseHeaders(status, -1);
			exchange.close();
			return;
		}
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	private Window newWindow(Person account) throws Exception {
		Window window = new Window(account, "sign-in-" + getName() + "-" + _windows.size());
		_windows.add(window);
		return window;
	}

	private static String status(Map<String, Object> reply) {
		return (String) reply.get(ChatStatusReply.STATUS__PROP);
	}

	private static String chatId() {
		return annasChat.tHandle().getObjectName().toExternalForm();
	}

	/**
	 * Creates the test suite: the chat commands and the sign-ins need persons and their model.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatSignIn.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE,
				SecretStoreService.Module.INSTANCE,
				McpSignInService.Module.INSTANCE,
				McpServerRegistry.Module.INSTANCE));
	}
}
