/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.net.InetAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import com.top_logic.ai.core.access.AgentEndpointPermissions;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.MCPTransportServlet;
import com.top_logic.ai.mcp.server.authentication.McpAuthenticationFilter;
import com.top_logic.ai.mcp.server.completions.ModuleNameCompletion;
import com.top_logic.ai.mcp.server.resources.InstanceResource;
import com.top_logic.ai.mcp.server.resources.ModuleTypesResource;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.util.TLContextManager;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpClient;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import io.modelcontextprotocol.modern.client.transport.HttpClientMcpTransport;
import io.modelcontextprotocol.modern.client.transport.McpHttpRequestCustomizer;
import io.modelcontextprotocol.modern.client.transport.McpHttpStatusException;

/**
 * The MCP endpoint in the stateless protocol revision {@value McpSchema#LATEST_PROTOCOL_VERSION},
 * spoken by the SDK's own client over HTTP against the servlet and the authentication filter of
 * tl-ai-mcp-server in an embedded servlet container, with personal access tokens of the accounts of
 * the security test bed.
 *
 * <p>
 * What is under test is that the caller the filter authenticated reaches the handlers of this
 * revision, which have no session to remember it by: the tools listed and called, the resources
 * read and the completions are those of the account of the token, and nothing is served without a
 * valid one. The session-based revisions are served under the same URL at the same time.
 * </p>
 */
public class SecDemoMcpStatelessEndpointTest extends SecDemoPersonaTest {

	/** The context path of the application in the servlet container. */
	private static final String CONTEXT_PATH = "/tl-ai-demo";

	/** The header that carries the credential. */
	private static final String AUTHORIZATION_HEADER = "Authorization";

	/** The scheme of a bearer credential in {@link #AUTHORIZATION_HEADER}. */
	private static final String BEARER_PREFIX = "Bearer ";

	/** The header a browser names its origin in. */
	private static final String ORIGIN_HEADER = "Origin";

	/** An origin the demo does not allow. */
	private static final String FOREIGN_ORIGIN = "https://evil.example.org";

	/** The name the demo publishes the query tool under. */
	private static final String QUERY_TOOL_NAME = "query";

	/** The name the demo publishes the module listing under. */
	private static final String LIST_MODULES_TOOL_NAME = "list_modules";

	/** The argument of {@link #QUERY_TOOL_NAME} holding the expression. */
	private static final String EXPRESSION_ARGUMENT = "expression";

	/** All projects of the test bed. */
	private static final String ALL_PROJECTS = "all(`pm:Project`)";

	/** The variable of {@link InstanceResource#URI_PATTERN}. */
	private static final String TID_VARIABLE = "{tid}";

	/** The module of the test bed's projects. */
	private static final String PM_MODULE = "pm";

	/** The field of a read instance holding its ID. */
	private static final String TID_FIELD = "\"tid\"";

	/** The field of a resource answer that reports a failed read. */
	private static final String ERROR_FIELD = "\"error\"";

	/** The permissions of a token for every tool group a persona's roles grant. */
	private static final List<String> AGENT_ENDPOINTS = List.of(
		AgentEndpointPermissions.permissionName(ToolGroups.MODEL_READ),
		AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ),
		AgentEndpointPermissions.permissionName(ToolGroups.SCRIPT));

	/** The permissions of a token for reading the model only. */
	private static final List<String> MODEL_READ_ONLY =
		List.of(AgentEndpointPermissions.permissionName(ToolGroups.MODEL_READ));

	private Server _server;

	private String _base;

	private boolean _startedServletContext;

	private Person _previousPerson;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previousPerson = TLContextManager.getSubSession().getPerson();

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

		_base = "http://" + connector.getHost() + ":" + connector.getLocalPort();

		// The MCP service is off in the test configuration, because it needs the servlet context.
		_startedServletContext = !ServletContextService.Module.INSTANCE.isActive();
		ServletContextService.startUpServletContextService(context.getServletContext());
		ModuleUtil.INSTANCE.startUp(MCPServerService.Module.INSTANCE);
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			ModuleUtil.INSTANCE.shutDown(MCPServerService.Module.INSTANCE);
			if (_startedServletContext) {
				ModuleUtil.INSTANCE.shutDown(ServletContextService.Module.INSTANCE);
			}
			if (_server != null) {
				_server.stop();
			}
		} finally {
			_server = null;
			TLContextManager.getSubSession().setPerson(_previousPerson);
			super.tearDown();
		}
	}

	/**
	 * {@code server/discover} names the revision, the capabilities the endpoint serves, and the
	 * configured instructions.
	 */
	public void testDiscover() {
		McpSchema.DiscoverResult discovered = withClient(token(ANNA, AGENT_ENDPOINTS), McpSyncClient::discover);

		assertEquals(List.of(McpSchema.LATEST_PROTOCOL_VERSION), discovered.supportedVersions());
		McpSchema.ServerCapabilities capabilities = discovered.capabilities();
		assertNotNull("Tools are served.", capabilities.tools());
		assertNotNull("Resources are served.", capabilities.resources());
		assertNotNull("Completions are served.", capabilities.completions());
		assertNotNull("The demo configures instructions.", discovered.instructions());
		Map<?, ?> serverInfo = (Map<?, ?>) discovered.meta().get(McpSchema.MetaKeys.SERVER_INFO);
		assertNotNull("Every answer names the server.", serverInfo);
	}

	/**
	 * {@code tools/list} shows a caller only the published tools its credential and roles allow.
	 */
	public void testToolsListShowsOnlyWhatTheCredentialAllows() {
		Set<String> all = toolNames(token(ANNA, AGENT_ENDPOINTS));
		Set<String> modelOnly = toolNames(token(ANNA, MODEL_READ_ONLY));

		assertTrue(all.toString(), all.contains(QUERY_TOOL_NAME));
		assertTrue(modelOnly.toString(), modelOnly.contains(LIST_MODULES_TOOL_NAME));
		assertFalse("A token for reading the model does not list the data query: " + modelOnly,
			modelOnly.contains(QUERY_TOOL_NAME));
		assertTrue(all.containsAll(modelOnly));
	}

	/**
	 * A tool call acts as the account of the token: the same query answers by that account's model
	 * access rights.
	 */
	public void testAToolCallActsAsTheAccountOfTheToken() {
		String alpha = tidOf(project(ALPHA));
		String beta = tidOf(project(BETA));
		String annasToken = token(ANNA, AGENT_ENDPOINTS);
		String bensToken = token(BEN, AGENT_ENDPOINTS);

		McpSchema.CallToolResult annas = query(annasToken, ALL_PROJECTS);
		assertNull(text(annas), annas.isError());
		assertTrue("Anna partners on Alpha: " + text(annas), text(annas).contains(alpha));
		assertFalse("Anna holds no role on Beta: " + text(annas), text(annas).contains(beta));

		String bens = text(query(bensToken, ALL_PROJECTS));
		assertFalse("Ben holds no Read grant on pm:Project: " + bens, bens.contains(alpha));
		assertFalse("Ben holds no Read grant on pm:Project: " + bens, bens.contains(beta));
	}

	/** A tool that is not published is unknown, whatever the token. */
	public void testAnUnpublishedToolIsUnknown() {
		McpSchema.Tool unpublished = McpSchema.Tool.builder(SCRIPT_TOOL, Map.of()).build();
		try {
			withClient(token(ANNA, AGENT_ENDPOINTS), client -> client.tool(unpublished).call());
			fail("An unpublished tool must not be called.");
		} catch (RuntimeException ex) {
			McpException error = cause(ex, McpException.class);
			assertNotNull(ex.toString(), error);
			assertTrue(error.getMessage(), error.getMessage().contains("Unknown tool"));
		}
	}

	/**
	 * The built-in resource templates are listed, and an instance read discloses an object only to
	 * an account that may read it.
	 */
	public void testAnInstanceReadIsFilteredByTheCallersRights() {
		String annasToken = token(ANNA, AGENT_ENDPOINTS);

		List<String> templates = withClient(annasToken, client -> client.resourceTemplates().list())
			.resourceTemplates().stream().map(McpSchema.ResourceTemplate::uriTemplate).toList();
		assertTrue(templates.toString(), templates.contains(InstanceResource.URI_PATTERN));

		String readable = readInstance(annasToken, tidOf(project(ALPHA)));
		assertTrue("Anna partners on Alpha, so she reads it: " + readable, readable.contains(TID_FIELD));
		assertFalse("A readable object must not come back as an error: " + readable,
			readable.contains(ERROR_FIELD));

		String hidden = readInstance(annasToken, tidOf(project(BETA)));
		assertTrue("Anna holds no role on Beta, so the read must not disclose it: " + hidden,
			hidden.contains(ERROR_FIELD));
	}

	/** The module name of a resource template is completed. */
	public void testTheModuleNameIsCompleted() {
		McpSchema.CompleteResult result = withClient(token(ANNA, AGENT_ENDPOINTS), client -> client
			.completion(new McpSchema.ResourceReference(ModuleTypesResource.URI_TEMPLATE),
				ModuleNameCompletion.PARAMETER_NAME, PM_MODULE.substring(0, 1))
			.complete());

		assertTrue(result.completion().values().toString(), result.completion().values().contains(PM_MODULE));
	}

	/** Without a valid token nothing is served, with the same answer as on the session path. */
	public void testWithoutAValidTokenNothingIsServed() {
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED,
			expectStatus(() -> withClient(null, McpSyncClient::discover)).statusCode());
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED,
			expectStatus(() -> withClient(AccessTokens.PREFIX + "invalid", McpSyncClient::discover)).statusCode());
	}

	/** A request from a browser on an origin the demo does not allow is refused. */
	public void testAForeignOriginIsRefused() {
		String token = token(ANNA, AGENT_ENDPOINTS);
		McpHttpStatusException refused = expectStatus(() -> McpClient.sync(HttpClientMcpTransport.builder(endpoint())
			.requestCustomizer(McpHttpRequestCustomizer.fromSync((request, headers, context) -> {
				headers.set(AUTHORIZATION_HEADER, BEARER_PREFIX + token);
				headers.set(ORIGIN_HEADER, FOREIGN_ORIGIN);
			}))
			.build()).build().discover());

		assertEquals(HttpServletResponse.SC_FORBIDDEN, refused.statusCode());
	}

	/**
	 * One URL serves both revisions to the same account: a client that opens a session and a
	 * stateless client see the same tools. Only the session is owned by the account; the stateless
	 * requests leave no session behind.
	 */
	public void testBothRevisionsAreServedUnderOneUrl() {
		String token = token(ANNA, AGENT_ENDPOINTS);
		int sessionsBefore = MCPServerService.getInstance().getSessionPrincipals().size();

		Set<String> statelessTools = toolNames(token);
		assertEquals("A stateless request opens no session.", sessionsBefore,
			MCPServerService.getInstance().getSessionPrincipals().size());

		Set<String> sessionTools = new HashSet<>();
		try (io.modelcontextprotocol.client.McpSyncClient client = io.modelcontextprotocol.client.McpClient
			.sync(HttpClientStreamableHttpTransport.builder(_base)
				.endpoint(CONTEXT_PATH + MCPServerService.MCP_ENDPOINT)
				.httpRequestCustomizer((builder, method, uri, body, context) -> builder
					.header(AUTHORIZATION_HEADER, BEARER_PREFIX + token))
				.build())
			.build()) {
			client.initialize();
			assertEquals("The session is owned by the account that opened it.", sessionsBefore + 1,
				MCPServerService.getInstance().getSessionPrincipals().size());
			for (io.modelcontextprotocol.spec.McpSchema.Tool tool : client.listTools().tools()) {
				sessionTools.add(tool.name());
			}
		}

		assertEquals(sessionTools, statelessTools);
	}

	private String endpoint() {
		return _base + CONTEXT_PATH + MCPServerService.MCP_ENDPOINT;
	}

	/** A personal access token of the given persona with the given permissions. */
	private static String token(String login, List<String> permissions) {
		return AccessTokens.create(account(login), "Stateless client of " + login, null, permissions, null).plain();
	}

	private <T> T withClient(String token, Function<McpSyncClient, T> call) {
		HttpClientMcpTransport.Builder transport = HttpClientMcpTransport.builder(endpoint());
		if (token != null) {
			transport.requestCustomizer(McpHttpRequestCustomizer
				.fromSync((request, headers, context) -> headers.set(AUTHORIZATION_HEADER, BEARER_PREFIX + token)));
		}
		return call.apply(McpClient.sync(transport.build()).build());
	}

	private Set<String> toolNames(String token) {
		Set<String> names = new HashSet<>();
		for (McpSchema.Tool tool : withClient(token, client -> client.tools().list()).tools()) {
			names.add(tool.name());
		}
		return names;
	}

	private McpSchema.CallToolResult query(String token, String expression) {
		return withClient(token,
			client -> client.tool(QUERY_TOOL_NAME).arguments(Map.of(EXPRESSION_ARGUMENT, expression)).call());
	}

	private String readInstance(String token, String tid) {
		String uri = InstanceResource.URI_PATTERN.replace(TID_VARIABLE, tid);
		McpSchema.ReadResourceResult result = withClient(token, client -> client.resource(uri).read());
		assertEquals("A resource read answers with exactly one content item.", 1, result.contents().size());
		return ((McpSchema.TextResourceContents) result.contents().get(0)).text();
	}

	private static String text(McpSchema.CallToolResult result) {
		List<String> texts = new ArrayList<>();
		for (McpSchema.Content content : result.content()) {
			if (content instanceof McpSchema.TextContent text) {
				texts.add(text.text());
			}
		}
		return String.join("\n", texts);
	}

	private static String tidOf(TLObject object) {
		return object.tId().asString();
	}

	private static McpHttpStatusException expectStatus(Runnable call) {
		try {
			call.run();
		} catch (RuntimeException ex) {
			McpHttpStatusException status = cause(ex, McpHttpStatusException.class);
			if (status != null) {
				return status;
			}
			throw ex;
		}
		throw new AssertionError("The request must be refused.");
	}

	private static <E extends Throwable> E cause(Throwable ex, Class<E> type) {
		for (Throwable current = ex; current != null; current = current.getCause()) {
			if (type.isInstance(current)) {
				return type.cast(current);
			}
		}
		return null;
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(SecDemoMcpStatelessEndpointTest.class, AccessTokenPermissions.Module.INSTANCE,
			OAuthAuthorizationServer.Module.INSTANCE);
	}
}
