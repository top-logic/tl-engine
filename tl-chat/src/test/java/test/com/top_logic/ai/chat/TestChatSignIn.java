/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.ai.chat.TestChatCancelOwnership.Window;
import test.com.top_logic.ai.chat.TestChatPendingInteraction.Watching;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.servletunit.ServletRunner;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.chat.api.messages.ChatStatusReply;
import com.top_logic.ai.chat.api.messages.SignInStartReply;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatRuns;
import com.top_logic.ai.chat.layout.ChatWindowsInteractionListener;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.chat.view.I18NConstants;
import com.top_logic.ai.core.agent.AgentCapabilities;
import com.top_logic.ai.core.agent.AgentDefinition;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.AgentSource;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.SkillDefinition;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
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
import com.top_logic.ai.core.execution.model.Turn;
import com.top_logic.ai.core.mcp.HttpMcpTransport;
import com.top_logic.ai.core.mcp.McpServerRegistry;
import com.top_logic.ai.core.mcp.McpSignInTool;
import com.top_logic.ai.core.mcp.McpTool;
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
import com.top_logic.ai.core.tools.DynamicToolCatalog;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.execution.ScriptDeletion;
import com.top_logic.ai.core.tools.ToolRegistry;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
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
import com.top_logic.basic.thread.ThreadContext;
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
import com.top_logic.service.signin.OAuthSignIn;
import com.top_logic.service.signin.PersonalService;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.ServiceSignInServlet;
import com.top_logic.service.signin.SignIn;
import com.top_logic.service.signin.SignInCheck;
import com.top_logic.service.signin.SignInCredentials;
import com.top_logic.service.signin.SignInTarget;
import com.top_logic.service.signin.TokenSignIn;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The sign-in at an MCP server in the context of the person, which a waiting run asks for and a
 * chat window answers with {@link ChatControl#CMD_SIGN_IN}, or starts at the page of the service
 * with {@link ChatControl#CMD_START_SIGN_IN}.
 *
 * <p>
 * The run is set up as in {@link TestChatPendingInteraction}: a state, a store with the sign-in
 * card, and the registration that names the person the run acts for. A local HTTP server plays the
 * MCP server: it accepts the token of Anna, offers her one tool, and refuses every other request.
 * It also plays the authorization server of a second MCP server, whose sign-in uses OAuth. The
 * registry is started with these two servers, in the context of the person.
 * </p>
 */
public class TestChatSignIn extends BasicTestCase {

	/** The name of the MCP server of the test. */
	private static final String SERVER = "chat-sign-in-test";

	/** The name of the MCP server of the test whose sign-in uses OAuth. */
	private static final String OAUTH_SERVER = "chat-oauth-test";

	/** The path of the issuer of the authorization server of {@link #OAUTH_SERVER}. */
	private static final String REALM_PATH = "/realm";

	/** The secret holding the key of the sign-ins, delivered as system property. */
	private static final String KEY_SECRET = "test_chat_service_sign_in_key";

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
			return new ApprovalResult.Approved(null);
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

	/** The recording chat UIs of the test, unregistered when it ends. */
	private final List<Watching> _watching = new ArrayList<>();

	private final List<String> _authorizations = new ArrayList<>();

	private HttpServer _server;

	/** Whether the server answers every request with an error (HTTP 503). */
	private volatile boolean _unavailable;

	/** The forms of the token requests the authorization server received. */
	private final List<Map<String, String>> _tokenRequests = Collections.synchronizedList(new ArrayList<>());

	/** How often the metadata of the authorization server were read. */
	private final AtomicInteger _metadataRequests = new AtomicInteger();

	/** The PKCE challenge of the login the page of the service issued a code for. */
	private volatile String _challenge;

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
		_server.createContext("/.well-known/oauth-authorization-server" + REALM_PATH, this::handleMetadata);
		_server.createContext("/token", this::handleToken);
		_server.start();
		startServices();

		_windowA = newWindow(anna);
		_store = new UserInteractionStore();
		_store.addListener(new ChatWindowsInteractionListener(anna, ConversationRuntimes.of(chatId())));
		AIProcessingState run = new AIProcessingState();
		_taskId = UUID.randomUUID().toString();
		run.setCurrentTaskId(_taskId);
		run.setSessionId(chatId());
		run.setUserInteractionStore(_store);
		ChatRuns.add(ConversationRuntimes.of(chatId()), run);
		_card = _store.createSignInRequest(new SignInRequest(SERVER, ResKey.text("Test service"), null,
			SignInRequest.METHOD_TOKEN, ResKey.text("Assistant"), false, false, null), "Assistant wants to use Test service.", "Sign-in");
		PendingInteractionRegistry.register(_taskId, anna, ConversationRuntimes.of(run.getSessionId()), run);
	}

	@Override
	protected void tearDown() throws Exception {
		PendingInteractionRegistry.unregister(_taskId);
		ConversationRuntimes.of(chatId()).removeRun(_taskId);
		for (Watching watching : _watching) {
			watching.close();
		}
		_watching.clear();
		for (Window window : _windows) {
			window.close();
		}
		_windows.clear();
		ServiceSignInService.getInstance().remove(anna, SERVER, null);
		ServiceSignInService.getInstance().remove(ben, SERVER, null);
		ServiceSignInService.getInstance().remove(anna, OAUTH_SERVER, null);
		update(registryConfig(), McpServerRegistry.Config.MCP_SERVERS, _serversBefore);
		update(signInConfig(), ServiceSignInService.Config.KEY_SECRET, _keySecretBefore);
		ModuleUtil.INSTANCE.restart(ServiceSignInService.Module.INSTANCE);
		ModuleUtil.INSTANCE.restart(McpServerRegistry.Module.INSTANCE);
		_server.stop(0);
		System.clearProperty(KEY_SECRET);
		super.tearDown();
	}

	/**
	 * A token the service accepts is stored, and the card is answered: the run goes on. Another
	 * window of the account than the one of the run may send it. Every window of the account showing
	 * the chat is then told, the run's own and the sending one.
	 */
	public void testAcceptedTokenAnswersTheCard() throws Exception {
		Window sending = newWindow(anna);
		Watching runWindow = watching(_windowA);
		Watching sendingWindow = watching(sending);
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		String status;
		try {
			status = signIn(sending, anna, _annaToken);
		} finally {
			log.deactivate();
		}

		assertEquals(ChatControl.STATUS_OK, status);
		assertSignedIn(_card);
		HistoryUtils.updateSessionRevision();
		assertTrue(McpServerRegistry.getInstance().isSignedIn(anna, SERVER));
		assertNoTokenLogged(log, _annaToken);
		assertEquals("The card in the window of the run stays open.", List.of(resolved(_card)), runWindow.resolved());
		assertEquals(List.of(resolved(_card)), sendingWindow.resolved());
	}

	/**
	 * A token sent from the window of the run answers the card: that window and the account's other
	 * windows are told.
	 */
	public void testAcceptedTokenFromTheWindowOfTheRun() throws Exception {
		Watching runWindow = watching(_windowA);
		Watching otherWindow = watching(newWindow(anna));

		assertEquals(ChatControl.STATUS_OK, signIn(_windowA, anna, _annaToken));

		assertSignedIn(_card);
		assertEquals(List.of(resolved(_card)), runWindow.resolved());
		assertEquals(List.of(resolved(_card)), otherWindow.resolved());
	}

	/**
	 * A token the service refuses is answered as refused, and the card waits for the next try. That
	 * nothing is stored then is the rule of the registry, checked in tl-ai-core.
	 */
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
	 * At a service that takes several accounts of a person, the person names the account on the card.
	 * The sign-in belongs to this account only.
	 */
	public void testAccountOfTheCardIsSignedIn() throws Exception {
		MailboxService service = new MailboxService(McpServerRegistry.getInstance().getSignIn(SERVER), _annaToken);
		ServiceSignInService signIns = ServiceSignInService.getInstance();
		signIns.register(service);
		try {
			UserInteractionRequest card = _store.createSignInRequest(new SignInRequest(service.name(), service.kind(),
				null, SignInRequest.METHOD_TOKEN, ResKey.text("Assistant"), true, true, null), "Assistant wants to use a mailbox.",
				"Sign-in");
			Map<String, Object> arguments = signingIn(card.getId(), _annaToken);
			arguments.put(ChatControl.ARG_ACCOUNT, "anna@example.com");

			assertEquals(ChatControl.STATUS_OK, status(_windowA.command(anna, ChatControl.CMD_SIGN_IN, arguments)));

			assertSignedIn(card);
			HistoryUtils.updateSessionRevision();
			assertNotNull(signIns.getSignIn(anna, service.name(), "anna@example.com"));
			assertNull(signIns.getSignIn(anna, service.name(), "support@example.com"));

			// The shared account, with the same own account to sign in with.
			UserInteractionRequest shared = _store.createSignInRequest(card.getSignIn(), "Once more.", "Sign-in");
			arguments.put(ChatControl.ARG_REQUEST_ID, shared.getId());
			arguments.put(ChatControl.ARG_SHARED_ACCOUNT, "support@example.com");

			assertEquals(ChatControl.STATUS_OK, status(_windowA.command(anna, ChatControl.CMD_SIGN_IN, arguments)));

			assertSignedIn(shared);
			assertEquals("anna@example.com",
				signIns.requireCredentials(anna, SignInTarget.of(service, "support@example.com")).user());
		} finally {
			signIns.remove(anna, service.name(), "support@example.com");
			signIns.remove(anna, service.name(), "anna@example.com");
			signIns.unregister(service);
		}
	}

	/** A service at which a person can have several accounts, accepting one token. */
	private record MailboxService(SignIn<?> signIn, String token) implements PersonalService {

		@Override
		public String name() {
			return "chat-mailbox-test";
		}

		@Override
		public ResKey kind() {
			return ResKey.text("Mailbox");
		}

		@Override
		public String address() {
			return "https://mail.example.com/";
		}

		@Override
		public boolean multipleAccounts() {
			return true;
		}

		@Override
		public boolean sharedAccounts() {
			return true;
		}

		@Override
		public SignInCheck check(Person person, String account, SignInCredentials credentials) {
			return token.equals(credentials.secret()) ? SignInCheck.ACCEPTED : SignInCheck.REJECTED;
		}

		@Override
		public void disconnect(Person person, String account) {
			// Holds no connection.
		}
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

	/**
	 * An answer to the card with {@link ChatControl#CMD_RESPOND} cancels the sign-in. Sent from
	 * another window of the account, the run's own window and the answering window are told.
	 */
	public void testRespondCancelsTheSignIn() throws Exception {
		Window answering = newWindow(anna);
		Watching runWindow = watching(_windowA);
		Watching answeringWindow = watching(answering);
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(ChatControl.ARG_REQUEST_ID, _card.getId());
		arguments.put(ChatControl.ARG_RESPONSE, "APPROVED");

		assertEquals(ChatControl.STATUS_OK, status(answering.command(anna, ChatControl.CMD_RESPOND, arguments)));

		assertEquals(AgentExecutionStore.InteractionState.CANCELLED, answer(_card).state());
		assertEquals("The card in the window of the run stays open.", List.of(cancelled(_card)), runWindow.resolved());
		assertEquals(List.of(cancelled(_card)), answeringWindow.resolved());
	}

	/** A sign-in does not answer a request that is no sign-in. */
	public void testSignInDoesNotAnswerAQuestion() throws Exception {
		UserInteractionRequest question = _store.createRequest("Which region?", "Clarify", "text", List.of(), false);

		assertEquals(ChatControl.STATUS_IGNORED, status(_windowA.command(anna, ChatControl.CMD_SIGN_IN,
			signingIn(question.getId(), _annaToken))));

		assertTrue(_store.isPending(question.getId()));
		assertFalse(McpServerRegistry.getInstance().isSignedIn(anna, SERVER));
	}

	/**
	 * The commands carry a token or answer the address of a login: the script recorder does not
	 * record them, and they are not offered to an agent that operates the page.
	 */
	public void testSignInIsNeitherRecordedNorOffered() {
		ChatControl control = _windowA.control();

		for (String command : List.of(ChatControl.CMD_SIGN_IN, ChatControl.CMD_START_SIGN_IN)) {
			assertFalse(command, control.isRecordable(command));
			assertFalse(command, control.scriptingCommands().contains(command));
		}
	}

	/**
	 * A sign-in that does not come from the browser of the person, e.g. from a script or an agent
	 * that sends the command anyway, is refused: the service is not asked, nothing is stored, and
	 * the card waits.
	 */
	public void testSignInNotFromTheBrowserIsRefused() throws Exception {
		try {
			_windowA.commandNotFromBrowser(anna, ChatControl.CMD_SIGN_IN, signingIn(_card.getId(), _annaToken));
			fail("Only the browser of the person signs in.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SIGN_IN_ONLY_IN_BROWSER, ex.getDetails());
		}

		assertTrue(_store.isPending(_card.getId()));
		assertFalse(McpServerRegistry.getInstance().isSignedIn(anna, SERVER));
		synchronized (_authorizations) {
			assertFalse("The service was asked with the token.",
				_authorizations.contains(CredentialProvider.BEARER + " " + _annaToken));
		}
	}

	/**
	 * The start of a sign-in at the page of the service that does not come from the browser of the
	 * person is refused: it answers no address of a login.
	 */
	public void testStartSignInNotFromTheBrowserIsRefused() throws Exception {
		UserInteractionRequest card = oauthCard();

		try {
			_windowA.commandNotFromBrowser(anna, ChatControl.CMD_START_SIGN_IN, starting(card.getId()));
			fail("Only the browser of the person starts a sign-in.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SIGN_IN_ONLY_IN_BROWSER, ex.getDetails());
		}

		assertTrue(_store.isPending(card.getId()));
		assertEquals("No login was started.", 0, _metadataRequests.get());
	}

	/**
	 * The start of a sign-in with OAuth answers the address of the page of the service and answers
	 * nothing yet. When the service sends the browser of the person back, the sign-in is stored and
	 * the card is answered: the run goes on, and every window of the account showing the chat is told,
	 * the run's own window among them.
	 */
	public void testReturnFromThePageOfTheServiceAnswersTheCard() throws Exception {
		UserInteractionRequest card = oauthCard();
		Watching runWindow = watching(_windowA);
		Watching otherWindow = watching(newWindow(anna));

		Map<String, Object> reply = _windowA.command(anna, ChatControl.CMD_START_SIGN_IN, starting(card.getId()));

		assertEquals(ChatControl.STATUS_OK, status(reply));
		URI page = URI.create((String) reply.get(SignInStartReply.URL__PROP));
		Map<String, String> query = parseForm(page.getRawQuery());
		assertEquals("code", query.get("response_type"));
		assertEquals("S256", query.get("code_challenge_method"));
		assertTrue("Nothing is answered before the return.", _store.isPending(card.getId()));
		assertFalse(McpServerRegistry.getInstance().isSignedIn(anna, OAUTH_SERVER));

		// The page of the service: Anna signs in there, and the service sends her browser back.
		_challenge = query.get("code_challenge");
		String code = "code-" + UUID.randomUUID();
		int status = callback("http://localhost" + ServiceSignInServlet.CALLBACK_PATH + "?state=" + query.get("state")
			+ "&code=" + code, anna);

		assertEquals(HttpServletResponse.SC_OK, status);
		assertSignedIn(card);
		HistoryUtils.updateSessionRevision();
		assertTrue(McpServerRegistry.getInstance().isSignedIn(anna, OAUTH_SERVER));
		assertEquals(1, _tokenRequests.size());
		assertEquals(code, _tokenRequests.get(0).get("code"));
		assertEquals("The card in the window of the run stays open.", List.of(resolved(card)), runWindow.resolved());
		assertEquals(List.of(resolved(card)), otherWindow.resolved());
	}

	/**
	 * A person who refuses at the page of the service cancels the card: the run goes on without the
	 * service at once instead of waiting until its time runs out.
	 */
	public void testRefusalAtThePageOfTheServiceCancelsTheCard() throws Exception {
		UserInteractionRequest card = oauthCard();
		Watching runWindow = watching(_windowA);
		Map<String, Object> reply = _windowA.command(anna, ChatControl.CMD_START_SIGN_IN, starting(card.getId()));
		URI page = URI.create((String) reply.get(SignInStartReply.URL__PROP));
		String state = parseForm(page.getRawQuery()).get("state");

		int status = callback("http://localhost" + ServiceSignInServlet.CALLBACK_PATH + "?state=" + state
			+ "&error=access_denied", anna);

		assertEquals(HttpServletResponse.SC_OK, status);
		assertEquals(AgentExecutionStore.InteractionState.CANCELLED, answer(card).state());
		assertFalse(McpServerRegistry.getInstance().isSignedIn(anna, OAUTH_SERVER));
		assertEquals(List.of(), _tokenRequests);
		assertEquals("The card in the window of the run stays open.", List.of(cancelled(card)), runWindow.resolved());
	}

	/**
	 * A card for a token, and a card of another account, start no sign-in at the page of a
	 * service.
	 */
	public void testStartSignInOnlyForAnOAuthCardOfTheAccount() throws Exception {
		UserInteractionRequest card = oauthCard();

		assertEquals(ChatControl.STATUS_IGNORED,
			status(_windowA.command(anna, ChatControl.CMD_START_SIGN_IN, starting(_card.getId()))));
		Map<String, Object> other = newWindow(ben).command(ben, ChatControl.CMD_START_SIGN_IN, starting(card.getId()));
		assertEquals(ChatControl.STATUS_IGNORED, status(other));
		assertNull(other.get(SignInStartReply.URL__PROP));

		assertEquals("No login was started.", 0, _metadataRequests.get());
		assertTrue(_store.isPending(card.getId()));
		assertTrue(_store.isPending(_card.getId()));
	}

	/** How the given card ended, taken as the waiting run takes it. */
	private InteractionAnswer answer(UserInteractionRequest card) {
		return _store.await(card.getId(), Duration.ofSeconds(5));
	}

	private void assertSignedIn(UserInteractionRequest card) {
		InteractionAnswer answer = answer(card);
		assertEquals(AgentExecutionStore.InteractionState.RESOLVED, answer.state());
		assertEquals(UserInteractionRequest.SIGNED_IN, answer.response());
	}

	/** What a window is told when the given card ended with a sign-in. */
	private static String resolved(UserInteractionRequest card) {
		return card.getId() + " " + AgentExecutionStore.InteractionState.RESOLVED;
	}

	/** What a window is told when the given card was cancelled. */
	private static String cancelled(UserInteractionRequest card) {
		return card.getId() + " " + AgentExecutionStore.InteractionState.CANCELLED;
	}

	/** A card in the store of the run that asks for the sign-in with OAuth. */
	private UserInteractionRequest oauthCard() {
		return _store.createSignInRequest(new SignInRequest(OAUTH_SERVER, ResKey.text("OAuth service"), null,
			SignInRequest.METHOD_OAUTH, ResKey.text("Assistant"), false, false, null), "Assistant wants to use OAuth service.",
			"Sign-in");
	}

	private static Map<String, Object> starting(String requestId) {
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(ChatControl.ARG_REQUEST_ID, requestId);
		return arguments;
	}

	/**
	 * The return of the browser from the page of the service to the given address, in a session
	 * logged in as the given person.
	 *
	 * @return The HTTP status of the answer.
	 */
	private static int callback(String url, Person person) throws Exception {
		int[] status = { HttpServletResponse.SC_OK };
		StringWriter body = new StringWriter();
		HttpServletResponse response = (HttpServletResponse) Proxy.newProxyInstance(
			HttpServletResponse.class.getClassLoader(), new Class<?>[] { HttpServletResponse.class },
			(proxy, method, args) -> {
				switch (method.getName()) {
					case "sendError":
					case "setStatus":
						status[0] = ((Integer) args[0]).intValue();
						return null;
					case "getWriter":
						return new PrintWriter(body, true);
					case "getHeaders":
						return List.of();
					default:
						return null;
				}
			});
		ServletRunner runner = new ServletRunner();
		// Makes the path info of a request "/callback", as in the application.
		runner.registerServlet("service-sign-in/*", ServiceSignInServlet.class.getName());
		HttpServletRequest request = runner.newClient().newInvocation(new GetMethodWebRequest(url)).getRequest();
		ThreadContext.withoutSecurityChecks(() -> {
			SessionService.getInstance().loginUser(request, response, person);
		});
		new Callback().get(request, response);
		return status[0];
	}

	/** The servlet of the return from the page of the service, its dispatch exposed to the test. */
	static final class Callback extends ServiceSignInServlet {

		void get(HttpServletRequest request, HttpServletResponse response) throws IOException {
			doGet(request, response);
		}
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
		CompletableFuture<AgentResult> run =
			startRun(loop, conversation, context, transcript, (AgentSession) annasChat);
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
		List<Turn> turns = AgentExecutionStore.getInstance().turnsOf(execution);
		assertFalse("The run has recorded turns.", turns.isEmpty());
		assertTrue("A turn holds the call of the sign-in.",
			turns.stream().anyMatch(turn -> turn.getContent() != null && turn.getContent().contains(signInTool.name())));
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
	 * The chat is deleted with TL-Script while its run waits for a sign-in: the card is taken back in
	 * every window of the account, and the run ends.
	 */
	public void testChatDeletedDuringTheWait() throws Exception {
		assertSignInOfADeletedChat(false);
	}

	/**
	 * The person signs in after the chat was deleted, before the run has noticed it: the run does not
	 * use the service any more.
	 */
	public void testSignInAfterTheChatWasDeleted() throws Exception {
		assertSignInOfADeletedChat(true);
	}

	private void assertSignInOfADeletedChat(boolean signIn) throws Exception {
		AgentSession chat = (AgentSession) ChatHistoryService.createSession("Deleted chat", anna);
		HistoryUtils.updateSessionRevision();
		AtomicInteger appended = new AtomicInteger();
		McpSignInTool signInTool =
			new McpSignInTool(SERVER, McpServerRegistry.getInstance(), tools -> appended.incrementAndGet());
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(signInTool);
		catalog.freeze();
		List<String> modelRequests = Collections.synchronizedList(new ArrayList<>());
		AgentLoop loop = new AgentLoop(new AgentParams(MODEL, "You use the test service.", 10,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), callsThenAnswers(signInTool.name(), modelRequests), catalog);
		CancellationToken cancellation = new CancellationToken();
		ToolContext context =
			new ToolContext(SecurityContext.UNRESTRICTED, IN_A_CHAT, TransactionScope.NOOP, cancellation);
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("What is new?"))));
		Watching first = watching(_windowA);
		Watching second = watching(newWindow(anna));

		CompletableFuture<AgentResult> run = startRun(loop, conversation, context, new ConversationLog(), chat);
		try {
			UserInteractionRequest card = awaitSignInCardOfRun();
			ScriptDeletion.delete(chat);
			if (signIn) {
				assertEquals(ChatControl.STATUS_OK,
					status(_windowA.command(anna, ChatControl.CMD_SIGN_IN, signingIn(card.getId(), _annaToken))));
			}
			assertEquals(StopReason.ABORTED, run.get(RUN_SECONDS, TimeUnit.SECONDS).stopReason());

			assertEquals("The model is not asked again.", 1, modelRequests.size());
			assertEquals("The service is not used.", 0, appended.get());
			for (Watching window : List.of(first, second)) {
				assertEquals(List.of(signIn ? resolved(card) : cancelled(card)), window.resolved());
			}
		} finally {
			cancellation.cancel();
		}
	}

	/** Runs the given loop for Anna in the given chat, with {@link #_store} for what it asks. */
	private CompletableFuture<AgentResult> startRun(AgentLoop loop, Conversation conversation, ToolContext context,
			ConversationLog transcript, AgentSession chat) {
		return CompletableFuture.supplyAsync(() -> {
			try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(_store)) {
				return TLContextManager.<AgentResult, RuntimeException, RuntimeException> inPersonContext(anna,
					() -> AgentRunner.run(loop, "sign-in-agent", conversation, context, null, transcript, chat, null)
						.result());
			}
		});
	}

	/**
	 * An MCP server in the context of the person that gives no answer when the agent is built still
	 * gets its placeholder, through which the run asks for its tools later.
	 */
	public void testSilentServerGetsAPlaceholder() throws Exception {
		_unavailable = true;

		ToolRegistry catalog = catalogOfRun(anna);

		assertNotNull(catalog.getTool(new McpSignInTool(SERVER, McpServerRegistry.getInstance(), tools -> {
			// Only its name is asked.
		}).name()));
	}

	/**
	 * The catalog of a run offers the tools that the account of the run may use. A run of another
	 * account in the same conversation does not take it over.
	 */
	public void testCatalogServesOnlyTheAccountOfItsRun() throws Exception {
		DynamicToolCatalog catalog = (DynamicToolCatalog) catalogOfRun(anna);

		assertTrue(catalog.serves(anna.tIdLocal()));
		assertFalse(catalog.serves(ben.tIdLocal()));
		assertFalse(catalog.serves(null));
	}

	/**
	 * An agent that reaches a server only through its placeholder before the sign-in reaches the
	 * placeholder, so that a delegation to it is not judged unusable for want of tools.
	 */
	public void testPlaceholderIsAReachableTool() throws Exception {
		AgentCapabilities capabilities = new AgentCapabilities(name -> null, SecurityContext.UNRESTRICTED);

		Collection<Tool> reachable = TLContextManager.<Collection<Tool>, RuntimeException, RuntimeException> inPersonContext(
			anna, () -> capabilities.reachableTools(signInAgent()));

		assertEquals(List.of(McpSignInTool.nameOf(SERVER)), reachable.stream().map(Tool::name).toList());
	}

	/**
	 * The self-inspection of an agent lists the tools that the server of a sign-in appended while
	 * the agent ran.
	 */
	public void testListToolsShowsToolsAppendedLater() throws Exception {
		DynamicToolCatalog catalog = (DynamicToolCatalog) catalogOfRun(anna);
		Tool added = new McpTool(SERVER, "added_later", "Appended after the build.", "{}",
			McpServerRegistry.getInstance());
		ToolCatalog overlay = new ToolCatalog();
		overlay.register(added);
		catalog.addServerOverlay(SERVER, overlay.freeze());

		String listing = TLContextManager.<String, RuntimeException, RuntimeException> inPersonContext(anna,
			() -> catalog.getTool("listTools")
				.execute(Map.of(), new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE))
				.text());

		assertTrue(listing, listing.contains(added.name()));
	}

	/** An agent using {@link #SERVER}. */
	private static AgentDefinition signInAgent() {
		return new AgentDefinition("sign-in-agent", null, "Uses the test service.", null, "",
			List.of(), List.of(SERVER), List.of(), List.of(), AgentSource.CONFIG);
	}

	/**
	 * The tool catalog that {@link AgentFactory} builds for a run of the given account with an agent
	 * using {@link #SERVER}.
	 */
	private static ToolRegistry catalogOfRun(Person account) {
		AgentDefinition agent = signInAgent();
		AgentCapabilities capabilities = new AgentCapabilities(name -> null, SecurityContext.UNRESTRICTED,
			new AgentCapabilities.AgentGraph() {
				@Override
				public AgentDefinition agent(String name) {
					return null;
				}

				@Override
				public SkillDefinition skill(String name) {
					return null;
				}

				@Override
				public List<Tool> mcpTools(String serverName) {
					return null;
				}
			});

		return TLContextManager.<ToolRegistry, RuntimeException, RuntimeException> inPersonContext(
			account, () -> AgentFactory.getInstance().buildToolCatalog(agent, capabilities));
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
		arguments.put(ChatControl.ARG_SECRET, token);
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
		ServiceSignInService.Config<?> signIn = signInConfig();
		_keySecretBefore = signIn.getKeySecret();
		update(signIn, ServiceSignInService.Config.KEY_SECRET, KEY_SECRET);

		String xml = "<server xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + McpServerRegistry.McpServerConfig.class.getName() + "'"
			+ " name='" + SERVER + "'>"
			+ "<transport class='" + HttpMcpTransport.class.getName() + "' url='http://127.0.0.1:"
			+ _server.getAddress().getPort() + "/mcp'>"
			+ "<sign-in class='" + TokenSignIn.class.getName() + "' description='A test service.'/>"
			+ "</transport></server>";
		McpServerRegistry.McpServerConfig server =
			(McpServerRegistry.McpServerConfig) TypedConfiguration.parse(CharacterContents.newContent(xml));
		String oauthXml = "<server xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + McpServerRegistry.McpServerConfig.class.getName() + "'"
			+ " name='" + OAUTH_SERVER + "'>"
			+ "<transport class='" + HttpMcpTransport.class.getName() + "' url='http://127.0.0.1:"
			+ _server.getAddress().getPort() + "/oauth-mcp'>"
			+ "<sign-in class='" + OAuthSignIn.class.getName() + "' description='A test service with OAuth.'"
			+ " client-id='tl-app' issuer='http://127.0.0.1:" + _server.getAddress().getPort() + REALM_PATH + "'/>"
			+ "</transport></server>";
		McpServerRegistry.McpServerConfig oauthServer =
			(McpServerRegistry.McpServerConfig) TypedConfiguration.parse(CharacterContents.newContent(oauthXml));
		McpServerRegistry.Config<?> registry = registryConfig();
		_serversBefore = new HashMap<>(registry.getMcpServers());
		update(registry, McpServerRegistry.Config.MCP_SERVERS, Map.of(SERVER, server, OAUTH_SERVER, oauthServer));

		ModuleUtil.INSTANCE.restart(ServiceSignInService.Module.INSTANCE);
		ModuleUtil.INSTANCE.restart(McpServerRegistry.Module.INSTANCE);
	}

	private static ServiceSignInService.Config<?> signInConfig() throws Exception {
		return (ServiceSignInService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(ServiceSignInService.class);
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

	/** Plays the metadata of the authorization server of {@link #OAUTH_SERVER} (RFC 8414). */
	private void handleMetadata(HttpExchange exchange) throws IOException {
		_metadataRequests.incrementAndGet();
		String base = "http://127.0.0.1:" + _server.getAddress().getPort();
		reply(exchange, HttpURLConnection.HTTP_OK, "{\"issuer\":\"" + base + REALM_PATH + "\","
			+ "\"authorization_endpoint\":\"" + base + "/authorize\","
			+ "\"token_endpoint\":\"" + base + "/token\","
			+ "\"code_challenge_methods_supported\":[\"S256\"]}");
	}

	/**
	 * Plays the token endpoint of the authorization server of {@link #OAUTH_SERVER}: exchanges a
	 * code whose verifier belongs to the {@link #_challenge}.
	 */
	private void handleToken(HttpExchange exchange) throws IOException {
		Map<String, String> form =
			parseForm(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
		_tokenRequests.add(form);
		String challenge = _challenge;
		if (!"authorization_code".equals(form.get("grant_type")) || challenge == null
			|| !challenge.equals(s256(form.get("code_verifier")))) {
			reply(exchange, HttpURLConnection.HTTP_BAD_REQUEST, "{\"error\":\"invalid_grant\"}");
			return;
		}
		reply(exchange, HttpURLConnection.HTTP_OK, "{\"access_token\":\"access-" + UUID.randomUUID()
			+ "\",\"token_type\":\"Bearer\",\"expires_in\":3600,\"refresh_token\":\"refresh-"
			+ UUID.randomUUID() + "\"}");
	}

	private static Map<String, String> parseForm(String encoded) {
		Map<String, String> result = new HashMap<>();
		if (encoded == null || encoded.isEmpty()) {
			return result;
		}
		for (String pair : encoded.split("&")) {
			int separator = pair.indexOf('=');
			String name = separator < 0 ? pair : pair.substring(0, separator);
			String value = separator < 0 ? "" : pair.substring(separator + 1);
			result.put(URLDecoder.decode(name, StandardCharsets.UTF_8), URLDecoder.decode(value, StandardCharsets.UTF_8));
		}
		return result;
	}

	/** The PKCE challenge of the given verifier with the method S256. */
	private static String s256(String verifier) {
		if (verifier == null) {
			return null;
		}
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
		} catch (Exception ex) {
			throw new AssertionError(ex);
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

	/** A chat UI of Anna in the given window that records which requests it was told are answered. */
	private Watching watching(Window window) {
		Watching watching = TestChatPendingInteraction.watch(anna, chatId());
		_watching.add(watching);
		return watching;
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
				ConversationRuntimes.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE,
				SecretStoreService.Module.INSTANCE,
				ServiceSignInService.Module.INSTANCE,
				McpServerRegistry.Module.INSTANCE));
	}
}
