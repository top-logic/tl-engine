/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;

import junit.framework.Test;

import org.eclipse.jetty.ee11.servlet.FilterHolder;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import com.top_logic.ai.core.access.AgentEndpointPermissions;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.MCPTransportServlet;
import com.top_logic.ai.mcp.server.authentication.McpAuthenticationFilter;
import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpPublication;
import com.top_logic.ai.mcp.server.publication.McpToolDefinition;
import com.top_logic.ai.mcp.server.publication.McpToolResult;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.modern.client.McpClient;
import io.modelcontextprotocol.modern.client.transport.HttpClientMcpTransport;
import io.modelcontextprotocol.modern.client.transport.McpHttpRequestCustomizer;

/**
 * The context a tool call over the MCP endpoint runs in, over HTTP with the
 * {@link McpAuthenticationFilter} in front of the {@link MCPTransportServlet}, for the session-based
 * and the stateless protocol revisions.
 *
 * <p>
 * A tool finds the absolute address of the application in {@link DiscoveryContext#current()},
 * because the context belongs to the request. The thread of the servlet container gets rid of the
 * context with the request, whether it succeeds or fails.
 * </p>
 */
public class SecDemoMcpApplicationAddressTest extends SecDemoPersonaTest {

	/** The context path of the application in the servlet container. */
	private static final String CONTEXT_PATH = "/tl-ai-demo";

	private static final String AUTHORIZATION_HEADER = "Authorization";

	private static final String BEARER_PREFIX = "Bearer ";

	/** The tool answering what {@link ContextTool} sees. */
	private static final String CONTEXT_TOOL = "show_context";

	/** A schema of a tool without arguments. */
	private static final String NO_ARGUMENTS = "{\"type\":\"object\",\"properties\":{}}";

	/** The header of a request the {@link FailingFilter} fails. */
	private static final String FAIL_HEADER = "X-Test-Fail";

	/** The variable the configured {@link AliasManager#HOST} is read from. */
	private static final String HOST_VARIABLE = "tl_host";

	private static final String CONFIGURED_HOST = "https://public.example.com";

	private static final long TIMEOUT_SECONDS = 30;

	private Server _server;

	private String _base;

	private boolean _startedServletContext;

	private Person _previousPerson;

	private TestedService _service;

	private final ContextTool _tool = new ContextTool();

	private final ObservingFilter _observer = new ObservingFilter();

	private final FailingFilter _failure = new FailingFilter();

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
		String mcpMapping = MCPServerService.MCP_ENDPOINT + "/*";
		addFilter(context, new FilterHolder(_observer), mcpMapping);
		// As the web fragment of tl-ai-mcp-server registers them.
		addFilter(context, new FilterHolder(McpAuthenticationFilter.class), mcpMapping);
		addFilter(context, new FilterHolder(_failure), mcpMapping);
		context.addServlet(MCPTransportServlet.class, mcpMapping).setAsyncSupported(true);
		_server.setHandler(context);
		_server.start();
		_base = "http://" + connector.getHost() + ":" + connector.getLocalPort();

		_startedServletContext = !ServletContextService.Module.INSTANCE.isActive();
		ServletContextService.startUpServletContextService(context.getServletContext());
		_service = new TestedService((MCPServerService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(MCPServerService.class), _tool);
		_service.start();
	}

	private static void addFilter(ServletContextHandler context, FilterHolder filter, String mapping) {
		filter.setAsyncSupported(true);
		context.addFilter(filter, mapping, EnumSet.of(DispatcherType.REQUEST));
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			if (_service != null) {
				_service.stop();
			}
			if (_startedServletContext) {
				ModuleUtil.INSTANCE.shutDown(ServletContextService.Module.INSTANCE);
			}
			if (_server != null) {
				_server.stop();
			}
		} finally {
			_service = null;
			_server = null;
			TLContextManager.getSubSession().setPerson(_previousPerson);
			super.tearDown();
		}
	}

	/** A tool called through a session sees the address the request was sent to. */
	public void testSessionProtocol() throws Exception {
		assertNoConfiguredHost();
		callInSession(token());
		assertCalledInContextOfRequest(_base + CONTEXT_PATH);
	}

	/** A tool called without a session sees the address the request was sent to. */
	public void testStatelessProtocol() throws Exception {
		assertNoConfiguredHost();
		callStateless(token());
		assertCalledInContextOfRequest(_base + CONTEXT_PATH);
	}

	/** The configured host wins over the one of the request, on both paths. */
	public void testConfiguredHost() throws Exception {
		String token = token();
		String previous = System.getProperty(HOST_VARIABLE);
		System.setProperty(HOST_VARIABLE, CONFIGURED_HOST);
		AliasManager.getInstance().reload();
		try {
			callStateless(token);
			assertCalledInContextOfRequest(CONFIGURED_HOST + CONTEXT_PATH);

			_tool.reset();
			callInSession(token);
			assertCalledInContextOfRequest(CONFIGURED_HOST + CONTEXT_PATH);
		} finally {
			if (previous == null) {
				System.clearProperty(HOST_VARIABLE);
			} else {
				System.setProperty(HOST_VARIABLE, previous);
			}
			AliasManager.getInstance().reload();
		}
	}

	/** A failure behind the filter leaves neither an interaction nor an open session behind. */
	public void testFailingRequest() throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create(_base + CONTEXT_PATH + MCPServerService.MCP_ENDPOINT))
			.header(AUTHORIZATION_HEADER, BEARER_PREFIX + token())
			.header(FAIL_HEADER, "true")
			.POST(HttpRequest.BodyPublishers.noBody())
			.build();
		HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

		assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, response.statusCode());
		assertTrue("The chain was run in the context of the account.", _failure._reached);
		assertUnbound(_failure._unbound);
		Observation observation = _observer.lastRequest();
		assertTrue("The failure passed the authentication filter.", observation.failed());
		assertNoInteractionLeft(observation);
	}

	private void assertNoConfiguredHost() {
		String host = AliasManager.getInstance().getAlias(AliasManager.HOST);
		assertTrue("Precondition: no host is configured: " + host, host == null || host.isEmpty());
	}

	private void assertCalledInContextOfRequest(String applicationUrl) throws Exception {
		assertEquals(applicationUrl, _tool._applicationUrl);
		assertEquals(ANNA, _tool._account);
		assertFalse("The call must not open a session in the servlet container.", _tool._httpSession);
		assertUnbound(_tool._unbound);
		assertNoInteractionLeft(_observer.request(_tool._request));
	}

	private static void assertUnbound(CompletableFuture<Void> unbound) throws Exception {
		unbound.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
	}

	private static void assertNoInteractionLeft(Observation observation) {
		assertFalse("The thread was free before the request.", observation.interactionBefore());
		assertFalse("The thread is free after the request.", observation.interactionAfter());
	}

	private static String token() {
		return AccessTokens.create(account(ANNA), "Application address", null,
			List.of(AgentEndpointPermissions.permissionName(ToolGroups.MODEL_READ)), null).plain();
	}

	private void callStateless(String token) {
		var transport = HttpClientMcpTransport.builder(_base + CONTEXT_PATH + MCPServerService.MCP_ENDPOINT)
			.requestCustomizer(McpHttpRequestCustomizer
				.fromSync((request, headers, context) -> headers.set(AUTHORIZATION_HEADER, BEARER_PREFIX + token)))
			.build();
		var result = McpClient.sync(transport).build().tool(CONTEXT_TOOL).arguments(Map.of()).call();
		assertFalse(result.toString(), Boolean.TRUE.equals(result.isError()));
	}

	private void callInSession(String token) {
		try (var client = io.modelcontextprotocol.client.McpClient
			.sync(HttpClientStreamableHttpTransport.builder(_base)
				.endpoint(CONTEXT_PATH + MCPServerService.MCP_ENDPOINT)
				.httpRequestCustomizer((builder, method, uri, body, context) -> builder
					.header(AUTHORIZATION_HEADER, BEARER_PREFIX + token))
				.build())
			.build()) {
			client.initialize();
			var result = client.callTool(io.modelcontextprotocol.spec.McpSchema.CallToolRequest.builder()
				.name(CONTEXT_TOOL).arguments(Map.of()).build());
			assertFalse(result.toString(), Boolean.TRUE.equals(result.isError()));
		}
	}

	/** Completes when the session of the current interaction is unbound. */
	private static CompletableFuture<Void> whenUnbound() {
		CompletableFuture<Void> result = new CompletableFuture<>();
		TLContextManager.getSession().addHttpSessionBindingListener(new HttpSessionBindingListener() {
			@Override
			public void valueUnbound(HttpSessionBindingEvent event) {
				result.complete(null);
			}
		});
		return result;
	}

	/** Records the context it is called in. */
	private static final class ContextTool implements McpToolDefinition.Handler {

		volatile String _applicationUrl;

		volatile String _account;

		volatile boolean _httpSession;

		volatile String _request;

		volatile CompletableFuture<Void> _unbound;

		ContextTool() {
			super();
		}

		void reset() {
			_applicationUrl = null;
			_account = null;
			_request = null;
			_unbound = null;
		}

		@Override
		public McpToolResult call(McpCaller caller, Map<String, Object> arguments) {
			return caller.inContext(() -> {
				_applicationUrl = DiscoveryContext.current().applicationUrl();
				_account = TLContext.currentUser().getName();
				HttpServletRequest request = ThreadContextManager.getInteraction().asRequest();
				if (request != null) {
					_httpSession = request.getSession(false) != null;
					_request = (String) request.getAttribute(ObservingFilter.REQUEST_ID);
				}
				_unbound = whenUnbound();
				return McpToolResult.of(_applicationUrl);
			});
		}
	}

	/**
	 * What {@link ObservingFilter} saw of a request.
	 */
	private record Observation(boolean interactionBefore, boolean interactionAfter, boolean failed) {
		// Pure data.
	}

	/** Records, in front of the {@link McpAuthenticationFilter}, what a request leaves on its thread. */
	private static final class ObservingFilter implements Filter {

		static final String REQUEST_ID = ObservingFilter.class.getName() + ".id";

		private final Map<String, CompletableFuture<Observation>> _requests =
			new ConcurrentHashMap<>();

		private volatile String _last;

		ObservingFilter() {
			super();
		}

		@Override
		public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
				throws IOException, ServletException {
			String id = UUID.randomUUID().toString();
			request.setAttribute(REQUEST_ID, id);
			CompletableFuture<Observation> observation = new CompletableFuture<>();
			_requests.put(id, observation);
			_last = id;
			boolean before = ThreadContextManager.getInteraction() != null;
			boolean failed = true;
			try {
				chain.doFilter(request, response);
				failed = false;
			} finally {
				observation
					.complete(new Observation(before, ThreadContextManager.getInteraction() != null, failed));
			}
		}

		Observation request(String id) throws Exception {
			return _requests.get(id).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		}

		Observation lastRequest() throws Exception {
			return request(_last);
		}
	}

	/** Fails a request with the header {@link #FAIL_HEADER} behind the {@link McpAuthenticationFilter}. */
	private static final class FailingFilter implements Filter {

		volatile boolean _reached;

		volatile CompletableFuture<Void> _unbound;

		FailingFilter() {
			super();
		}

		@Override
		public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
				throws IOException, ServletException {
			if (((HttpServletRequest) request).getHeader(FAIL_HEADER) != null) {
				_reached = TLContext.currentUser() != null;
				_unbound = whenUnbound();
				throw new ServletException("Failed on purpose.");
			}
			chain.doFilter(request, response);
		}
	}

	/** The service of the demo, which publishes the {@link ContextTool} in addition. */
	private static final class TestedService extends MCPServerService {

		private final ContextTool _tool;

		TestedService(Config<?> config, ContextTool tool) {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
			_tool = tool;
		}

		@Override
		protected void configurePublication(McpPublication publication) {
			super.configurePublication(publication);
			publication.addTool(new McpToolDefinition(CONTEXT_TOOL, "Show context",
				"Answers the address of the application.", NO_ARGUMENTS, null, _tool, caller -> true));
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
		return suite(SecDemoMcpApplicationAddressTest.class, AccessTokenPermissions.Module.INSTANCE,
			OAuthAuthorizationServer.Module.INSTANCE);
	}
}
