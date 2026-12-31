/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.KeyGenerator;

import jakarta.servlet.DispatcherType;

import junit.framework.Test;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import com.top_logic.ai.core.access.AgentEndpointPermissions;
import com.top_logic.ai.core.mcp.McpServerRegistry;
import com.top_logic.service.signin.PersonalService;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.SignInAccount;
import com.top_logic.service.signin.SignInCheck;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.MCPTransportServlet;
import com.top_logic.ai.mcp.server.authentication.McpAuthenticationFilter;
import com.top_logic.ai.mcp.server.discovery.AccessTokenCreatedPage;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.model.ModelService;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * The sign-in with a personal access token at the MCP server of the demo file
 * <code>mcp-sign-in-demo.config.xml</code>, without a language model.
 *
 * <p>
 * The MCP endpoint of the demo runs in an embedded servlet container, and the server of the demo
 * file is pointed at it. Two persons sign in with a token of their own and send the same query: the
 * member of the group <code>accounting</code> gets the invoice, the other account gets none. Each
 * request carries the token of the person the agent works for, so the endpoint answers with the
 * rights of that person.
 * </p>
 */
public class DemoMcpSignInTest extends SecDemoPersonaTest {

	/** The demo file that declares the server. */
	private static final String SIGN_IN_CONFIG = "/WEB-INF/conf/mcp-sign-in-demo.config.xml";

	/** The alias of the address of the application in {@link #SIGN_IN_CONFIG}. */
	private static final String APPLICATION_ALIAS = "%MCP_SIGN_IN_DEMO_APP%";

	/** The name of the server in {@link #SIGN_IN_CONFIG}. */
	private static final String SERVER = "events-token";

	/** The context path of the application in the servlet container. */
	private static final String CONTEXT_PATH = "/tl-ai-demo";

	/** The key secret of the sign-ins in the test configuration <code>tl-ai-demo.test.config.xml</code>. */
	private static final String KEY_SECRET = "test_service_sign_in_key";

	/** A member of the group {@link #ACCOUNTING_GROUP}. */
	private static final String ACCOUNTANT = "mcpaccountant";

	/** An account outside the group {@link #ACCOUNTING_GROUP}. */
	private static final String PLANNER = "mcpplanner";

	private static final String ACCOUNTING_GROUP = "accounting";

	private static final String INVOICE_NUMBER = "MCP-SIGN-IN-1";

	/** The name the demo publishes the query tool under. */
	private static final String QUERY_TOOL = "query";

	/** The argument of {@link #QUERY_TOOL} holding the expression. */
	private static final String EXPRESSION_ARGUMENT = "expression";

	private static final String INVOICE_NUMBERS =
		"all(`demo.events:Invoice`).map(i -> $i.get(`demo.events:Invoice#invoiceNumber`))";

	/** The token permissions the token dialog preselects: reading the model and the data. */
	private static final List<String> READING = List.of(
		AgentEndpointPermissions.permissionName(ToolGroups.MODEL_READ),
		AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ));

	/**
	 * A permission of another endpoint, contributed by the test configuration
	 * <code>tl-ai-demo.test.config.xml</code>.
	 */
	private static final String OTHER_ENDPOINT_PERMISSION = "test-ui";

	/** The session a token with {@link #OTHER_ENDPOINT_PERMISSION} is bound to. */
	private static final String SESSION_KEY = "test-session";

	private Server _server;

	private boolean _startedServletContext;

	private AutoCloseable _regularPolicy;

	private DemoRegistry _registry;

	/** The server of the running application, which the one of the test stands in for. */
	private PersonalService _applicationServer;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(KEY_SECRET, newKey());
		_regularPolicy = DemoMcpWriteTest.useRegularPolicy();
		ThreadContext.inSystemContext(DemoMcpSignInTest.class, DemoMcpSignInTest::ensureFixture);

		_server = new Server();
		ServerConnector connector = new ServerConnector(_server);
		connector.setHost(InetAddress.getLoopbackAddress().getHostAddress());
		connector.setPort(0);
		_server.addConnector(connector);
		ServletContextHandler context = new ServletContextHandler(CONTEXT_PATH);
		context.setBaseResourceAsPath(Path.of(".").toAbsolutePath().normalize());
		// As the web fragment of tl-ai-mcp-server registers them.
		String mcpMapping = MCPServerService.MCP_ENDPOINT + "/*";
		context.addFilter(McpAuthenticationFilter.class, mcpMapping, EnumSet.of(DispatcherType.REQUEST))
			.setAsyncSupported(true);
		context.addServlet(MCPTransportServlet.class, mcpMapping).setAsyncSupported(true);
		_server.setHandler(context);
		_server.start();

		// The MCP service is off in the test configuration, because it needs the servlet context.
		_startedServletContext = !ServletContextService.Module.INSTANCE.isActive();
		ServletContextService.startUpServletContextService(context.getServletContext());
		ModuleUtil.INSTANCE.startUp(MCPServerService.Module.INSTANCE);

		String application = "http://" + connector.getHost() + ":" + connector.getLocalPort() + CONTEXT_PATH;
		McpServerRegistry.Config<?> config = (McpServerRegistry.Config<?>) DemoMcpWriteTest.serviceConfig(
			SIGN_IN_CONFIG, McpServerRegistry.class, element -> element.replace(APPLICATION_ALIAS, application));
		_applicationServer = ServiceSignInService.getInstance().getService(SERVER);
		if (_applicationServer != null) {
			ServiceSignInService.getInstance().unregister(_applicationServer);
		}
		_registry = new DemoRegistry(config);
		_registry.start();
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			if (_registry != null) {
				_registry.stop();
			}
			if (_applicationServer != null) {
				ServiceSignInService.getInstance().register(_applicationServer);
			}
			ModuleUtil.INSTANCE.shutDown(MCPServerService.Module.INSTANCE);
			if (_startedServletContext) {
				ModuleUtil.INSTANCE.shutDown(ServletContextService.Module.INSTANCE);
			}
			if (_server != null) {
				_server.stop();
			}
			_regularPolicy.close();
		} finally {
			_registry = null;
			_applicationServer = null;
			_server = null;
			System.clearProperty(KEY_SECRET);
			super.tearDown();
		}
	}

	/**
	 * A wrong token is refused and stores nothing. With a token of their own, the member of the group
	 * accounting gets the invoice and the other account gets none for the same query. No log line
	 * holds a token.
	 */
	public void testEachPersonGetsTheAnswerOfTheirOwnRights() throws Exception {
		Person accountant = Person.byName(ACCOUNTANT);
		Person planner = Person.byName(PLANNER);
		String accountantToken = AccessTokens.create(accountant, "MCP sign-in demo", null, READING, null).plain();
		String plannerToken = AccessTokens.create(planner, "MCP sign-in demo", null, READING, null).plain();
		String wrongToken = AccessTokens.PREFIX + UUID.randomUUID();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		String accountantAnswer;
		String plannerAnswer;
		try {
			ServiceSignInService signIns = ServiceSignInService.getInstance();
			assertEquals(SignInCheck.REJECTED, signIns.signInWithSecret(planner, SERVER, SignInAccount.NONE, wrongToken));
			assertFalse("A refused token stores nothing.", _registry.isSignedIn(planner, SERVER));

			assertEquals(SignInCheck.ACCEPTED, signIns.signInWithSecret(accountant, SERVER, SignInAccount.NONE, accountantToken));
			assertEquals(SignInCheck.ACCEPTED, signIns.signInWithSecret(planner, SERVER, SignInAccount.NONE, plannerToken));

			accountantAnswer = query(accountant);
			plannerAnswer = query(planner);
		} finally {
			log.deactivate();
		}

		assertTrue(accountantAnswer, accountantAnswer.contains(INVOICE_NUMBER));
		assertFalse(plannerAnswer, plannerAnswer.contains(INVOICE_NUMBER));
		for (String token : List.of(accountantToken, plannerToken, wrongToken)) {
			for (LogEntry entry : log.getLogEntries()) {
				assertFalse("Token in log: " + entry.getMessage(), entry.getMessage().contains(token));
			}
		}
	}

	/** Sends {@link #INVOICE_NUMBERS} as the given person and returns the text of the answer. */
	private String query(Person person) {
		McpSchema.CallToolResult result =
			_registry.callTool(person, SERVER, QUERY_TOOL, Map.of(EXPRESSION_ARGUMENT, INVOICE_NUMBERS));
		String text = ((McpSchema.TextContent) result.content().get(0)).text();
		assertFalse("The query must succeed: " + text, Boolean.TRUE.equals(result.isError()));
		return text;
	}

	/** Creates the two accounts and the invoice, unless they exist. */
	private static void ensureFixture() {
		if (Person.byName(ACCOUNTANT) != null) {
			return;
		}
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			Person.create(kb, ACCOUNTANT, null);
			Person.create(kb, PLANNER, null);
			tx.commit();
		}
		try (Transaction tx = kb.beginTransaction()) {
			Group.getGroupByName(ACCOUNTING_GROUP).addMember(Person.byName(ACCOUNTANT));
			TLObject invoice = ModelService.getInstance().getFactory()
				.createObject((TLClass) TLModelUtil.findType("demo.events:Invoice"));
			invoice.tUpdateByName("invoiceNumber", INVOICE_NUMBER);
			invoice.tUpdateByName("invoiceDate", new Date());
			invoice.tUpdateByName("direction", TLModelUtil.findPart("demo.events:InvoiceDirection#INCOMING"));
			tx.commit();
		}
	}

	private static String newKey() throws Exception {
		KeyGenerator generator = KeyGenerator.getInstance("AES");
		generator.init(256);
		return new String(Base64.getEncoder().encode(generator.generateKey().getEncoded()), StandardCharsets.US_ASCII);
	}

	/**
	 * The dialog showing a new token tells how to connect Claude Code for a token with a tool group
	 * only, and the command names the endpoint and the token.
	 */
	public void testTheDialogTellsHowToConnectWithANewToken() {
		Person owner = Person.byName(PLANNER);
		String agentToken = AccessTokens.create(owner, "agent", null, READING, null).plain();
		String otherToken =
			AccessTokens.create(owner, "other", null, List.of(OTHER_ENDPOINT_PERMISSION), SESSION_KEY).plain();

		assertTrue(AccessTokenCreatedPage.acceptsAccessToken(newToken(agentToken)));
		assertFalse("No tool group.", AccessTokenCreatedPage.acceptsAccessToken(newToken(otherToken)));
		assertFalse("Not stored.", AccessTokenCreatedPage.acceptsAccessToken(newToken(AccessTokens.newToken())));
		assertFalse("No token.", AccessTokenCreatedPage.acceptsAccessToken(newToken(null)));

		String command = AccessTokenCreatedPage.claudeCommand(newToken(agentToken));
		assertTrue(command, command.contains(MCPServerService.MCP_ENDPOINT));
		assertTrue(command, command.contains("Bearer " + agentToken));
		assertNull("No token.", AccessTokenCreatedPage.claudeCommand(newToken(null)));
	}

	private static InputValues newToken(String token) {
		return InputValues.of(List.of(AccessTokenCreatedPage.TOKEN), token);
	}

	/** The registry of the demo file, started and stopped by the test instead of the module system. */
	private static final class DemoRegistry extends McpServerRegistry {

		DemoRegistry(McpServerRegistry.Config<?> config) {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		}

		void start() {
			startUp();
		}

		void stop() {
			shutDown();
		}
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(DemoMcpSignInTest.class, AccessTokenPermissions.Module.INSTANCE,
			OAuthAuthorizationServer.Module.INSTANCE, SecretStoreService.Module.INSTANCE,
			ServiceSignInService.Module.INSTANCE);
	}
}
