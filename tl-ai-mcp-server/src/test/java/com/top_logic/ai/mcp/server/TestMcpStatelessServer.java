/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.mcp.server.publication.McpCompletionDefinition;
import com.top_logic.ai.mcp.server.publication.McpPublication;
import com.top_logic.ai.mcp.server.publication.McpResourceContents;
import com.top_logic.ai.mcp.server.publication.McpResourceTemplateDefinition;
import com.top_logic.ai.mcp.server.publication.McpToolDefinition;
import com.top_logic.ai.mcp.server.publication.McpToolHints;
import com.top_logic.ai.mcp.server.publication.McpToolResult;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpHttp;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpClient;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import io.modelcontextprotocol.modern.client.transport.HttpClientMcpTransport;
import io.modelcontextprotocol.modern.client.transport.McpHttpRequestCustomizer;
import io.modelcontextprotocol.modern.client.transport.McpHttpStatusException;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.modern.server.McpServer;
import io.modelcontextprotocol.modern.server.transport.HttpServletMcpTransport;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.spec.ProtocolVersions;

/**
 * What an MCP client of the stateless protocol revision {@value McpSchema#LATEST_PROTOCOL_VERSION}
 * sees of a configured {@link MCPServerService}, spoken by the SDK's own client over HTTP.
 *
 * <p>
 * Both servers of the endpoint are built by the factories the service starts with
 * ({@link MCPServerService#createServer}, {@link MCPServerService#createStatelessServer}, their
 * transports, and the adapters of one {@link McpPublication}), and they are served under one URL
 * that dispatches by {@link MCPTransportServlet#isStatelessRequest(HttpServletRequest)}, as the
 * servlet of the endpoint does. Authentication is not part of this: the definitions published here
 * ignore their caller. That the caller the authentication filter resolved reaches the handlers of
 * both revisions is asserted against real accounts in {@code tl-ai-demo}'s
 * {@code SecDemoMcpStatelessEndpointTest}.
 * </p>
 */
public class TestMcpStatelessServer extends TestCase {

	private static final String CONTEXT = "/app";

	private static final String INSTRUCTIONS = "Use echo to repeat a word.";

	private static final String SERVER_NAME = "Test MCP Server";

	private static final String SERVER_VERSION = "4.2.0";

	private static final String ALLOWED_ORIGIN = "https://app.example.com";

	private static final String FOREIGN_ORIGIN = "https://evil.example.org";

	/** The header a browser names its origin in. */
	private static final String ORIGIN_HEADER = "Origin";

	/** The JSON-RPC version field of a message. */
	private static final String JSONRPC_FIELD = "jsonrpc";

	/** The id field of a JSON-RPC request. */
	private static final String ID_FIELD = "id";

	/** The method field of a JSON-RPC request. */
	private static final String METHOD_FIELD = "method";

	/** The parameters field of a JSON-RPC request. */
	private static final String PARAMS_FIELD = "params";

	/** The parameter of {@code initialize} naming the protocol version. */
	private static final String PROTOCOL_VERSION_FIELD = "protocolVersion";

	/** The parameter of {@code initialize} naming the capabilities of the client. */
	private static final String CAPABILITIES_FIELD = "capabilities";

	/** The parameter of {@code initialize} describing the client. */
	private static final String CLIENT_INFO_FIELD = "clientInfo";

	/** The name field of an implementation description. */
	private static final String NAME_FIELD = "name";

	/** The version field of an implementation description. */
	private static final String VERSION_FIELD = "version";

	/** The type keyword of a JSON schema. */
	private static final String TYPE_FIELD = "type";

	/** The JSON schema type of an object. */
	private static final String OBJECT_TYPE = "object";

	private static final String ECHO_TOOL = "echo";

	private static final String FAILING_TOOL = "fail";

	private static final String HIDDEN_TOOL = "hidden";

	/** The argument of {@link #ECHO_TOOL}. */
	private static final String WORD_ARGUMENT = "word";

	private static final String INPUT_SCHEMA = "{\"type\":\"object\",\"properties\":{\"" + WORD_ARGUMENT
		+ "\":{\"type\":\"string\"}}}";

	private static final String THING_VARIABLE = "name";

	private static final String THINGS_TEMPLATE = "test://things/{" + THING_VARIABLE + "}";

	private static final String THINGS_TEMPLATE_NAME = "things";

	private static final String TEXT_MIME_TYPE = "text/plain";

	private static final List<String> THING_NAMES = List.of("alpha", "alpine", "beta");

	private Server _jetty;

	private McpSyncServer _sessionServer;

	private HttpServletMcpTransport _statelessTransport;

	private String _endpoint;

	/**
	 * The service's configuration is polymorphic, so creating one needs the type index.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestMcpStatelessServer.class));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		MCPServerService.Config<?> config = TypedConfiguration.newConfigItem(MCPServerService.Config.class);
		set(config, MCPServerService.Config.SERVER_NAME, SERVER_NAME);
		set(config, MCPServerService.Config.SERVER_VERSION, SERVER_VERSION);
		set(config, MCPServerService.Config.INSTRUCTIONS, INSTRUCTIONS);
		set(config, MCPServerService.Config.ALLOWED_ORIGINS, List.of(ALLOWED_ORIGIN));

		McpPublication publication = publication();

		HttpServletStreamableServerTransportProvider sessionTransport = MCPServerService.createTransport(config);
		var sessionBuilder = MCPServerService.createServer(sessionTransport, config);
		McpSessionServerAdapter.install(publication, sessionBuilder);
		_sessionServer = sessionBuilder.build();

		McpServer statelessServer =
			McpStatelessServerAdapter.install(publication, MCPServerService.createStatelessServer(config)).build();
		_statelessTransport = MCPServerService.createStatelessTransport(statelessServer, config);

		_jetty = new Server();
		ServerConnector connector = new ServerConnector(_jetty);
		connector.setHost(InetAddress.getLoopbackAddress().getHostAddress());
		connector.setPort(0);
		_jetty.addConnector(connector);
		ServletContextHandler context = new ServletContextHandler(CONTEXT);
		ServletHolder endpoint = new ServletHolder(new Endpoint(sessionTransport, _statelessTransport));
		endpoint.setAsyncSupported(true);
		context.addServlet(endpoint, MCPServerService.MCP_ENDPOINT + "/*");
		_jetty.setHandler(context);
		_jetty.start();

		_endpoint = "http://" + connector.getHost() + ":" + connector.getLocalPort() + CONTEXT
			+ MCPServerService.MCP_ENDPOINT;
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			_statelessTransport.destroy();
			_sessionServer.close();
			_jetty.stop();
		} finally {
			super.tearDown();
		}
	}

	/**
	 * {@code server/discover} names the revision, the capabilities really served, the instructions
	 * and the server.
	 */
	public void testDiscover() {
		McpSchema.DiscoverResult discovered = withClient(null, McpSyncClient::discover);

		assertEquals(List.of(McpSchema.LATEST_PROTOCOL_VERSION), discovered.supportedVersions());
		assertEquals(MCPServerService.STATELESS_PROTOCOL_VERSIONS, discovered.supportedVersions());
		assertEquals(INSTRUCTIONS, discovered.instructions());

		McpSchema.ServerCapabilities capabilities = discovered.capabilities();
		assertNotNull("Tools are served.", capabilities.tools());
		assertFalse("No tool list change is announced.", Boolean.TRUE.equals(capabilities.tools().listChanged()));
		assertNotNull("Resources are served.", capabilities.resources());
		assertFalse("No subscription is offered.", Boolean.TRUE.equals(capabilities.resources().subscribe()));
		assertFalse("No resource list change is announced.", Boolean.TRUE.equals(capabilities.resources().listChanged()));
		assertNotNull("Completions are served.", capabilities.completions());
		assertNull("No prompts are served.", capabilities.prompts());

		Map<?, ?> serverInfo = (Map<?, ?>) discovered.meta().get(McpSchema.MetaKeys.SERVER_INFO);
		assertEquals(SERVER_NAME, serverInfo.get(NAME_FIELD));
		assertEquals(SERVER_VERSION, serverInfo.get(VERSION_FIELD));
	}

	/**
	 * {@code tools/list} shows the published tools whose visibility admits the caller, with title,
	 * description and annotations.
	 */
	public void testToolsListShowsTheVisibleTools() {
		McpSchema.ListToolsResult tools = withClient(null, client -> client.tools().list());

		assertEquals(List.of(ECHO_TOOL, FAILING_TOOL), names(tools.tools()));
		McpSchema.Tool echo = tools.tools().get(0);
		assertEquals("Echo", echo.title());
		assertEquals("Repeats a word.", echo.description());
		assertEquals(Boolean.TRUE, echo.annotations().readOnlyHint());
		assertEquals(Boolean.FALSE, echo.annotations().destructiveHint());
	}

	/** A call answers the text of the tool; a failed call answers it with {@code isError}. */
	public void testToolCall() {
		McpSchema.CallToolResult echoed = withClient(null,
			client -> client.tool(ECHO_TOOL).arguments(Map.of(WORD_ARGUMENT, "hello")).call());
		assertNull("A successful call sends no isError.", echoed.isError());
		assertEquals("hello", text(echoed));

		McpSchema.CallToolResult failed = withClient(null, client -> client.tool(FAILING_TOOL).call());
		assertEquals(Boolean.TRUE, failed.isError());
		assertEquals("Failed on purpose.", text(failed));
	}

	/** A tool that is not published is unknown. */
	public void testAnUnpublishedToolIsUnknown() {
		McpException error = expectMcpError(() -> withClient(null,
			client -> client.tool(McpSchema.Tool.builder("unknown", Map.of(TYPE_FIELD, OBJECT_TYPE)).build()).call()));
		assertTrue(error.getMessage(), error.getMessage().contains("Unknown tool"));
	}

	/**
	 * The resource templates are listed, and a resource is read by the template it matches - also
	 * with a query the template does not name.
	 */
	public void testResources() {
		McpSchema.ListResourceTemplatesResult templates = withClient(null, client -> client.resourceTemplates().list());
		assertEquals(1, templates.resourceTemplates().size());
		McpSchema.ResourceTemplate template = templates.resourceTemplates().get(0);
		assertEquals(THINGS_TEMPLATE, template.uriTemplate());
		assertEquals(THINGS_TEMPLATE_NAME, template.name());
		assertEquals(TEXT_MIME_TYPE, template.mimeType());

		assertEquals("read test://things/alpha", read("test://things/alpha"));
		assertEquals("read test://things/alpha?limit=10&cursor=x", read("test://things/alpha?limit=10&cursor=x"));

		McpException error = expectMcpError(() -> read("test://other/alpha"));
		assertTrue(error.getMessage(), error.getMessage().contains("Unknown resource"));
	}

	/** A variable of a published template is completed. */
	public void testCompletion() {
		McpSchema.CompleteResult result = withClient(null, client -> client
			.completion(new McpSchema.ResourceReference(THINGS_TEMPLATE), THING_VARIABLE, "alp").complete());

		assertEquals(List.of("alpha", "alpine"), result.completion().values());
		assertEquals(Integer.valueOf(2), result.completion().total());
	}

	/** A request from a browser on a foreign origin is refused, on the paths of both revisions. */
	public void testAForeignOriginIsRefused() throws IOException, InterruptedException {
		McpHttpStatusException stateless = expectStatus(() -> withClient(FOREIGN_ORIGIN, McpSyncClient::discover));
		assertEquals(HttpServletResponse.SC_FORBIDDEN, stateless.statusCode());

		// The session client hides the status of a refused initialize, so the request is sent as is.
		assertEquals(HttpServletResponse.SC_FORBIDDEN, initializeStatus(FOREIGN_ORIGIN));
		assertEquals(HttpServletResponse.SC_OK, initializeStatus(ALLOWED_ORIGIN));
	}

	/**
	 * The HTTP status of an {@code initialize} of a session-based revision sent from the given
	 * origin.
	 */
	private int initializeStatus(String origin) throws IOException, InterruptedException {
		String initialize = McpJsonDefaults.getMapper().writeValueAsString(Map.of(
			JSONRPC_FIELD, io.modelcontextprotocol.spec.McpSchema.JSONRPC_VERSION,
			ID_FIELD, 1,
			METHOD_FIELD, io.modelcontextprotocol.spec.McpSchema.METHOD_INITIALIZE,
			PARAMS_FIELD, Map.of(
				PROTOCOL_VERSION_FIELD, ProtocolVersions.MCP_2025_11_25,
				CAPABILITIES_FIELD, Map.of(),
				CLIENT_INFO_FIELD, Map.of(NAME_FIELD, "test", VERSION_FIELD, "1"))));
		HttpRequest request = HttpRequest.newBuilder(URI.create(_endpoint))
			.header(ORIGIN_HEADER, origin)
			.header(McpHttp.Headers.CONTENT_TYPE, McpHttp.MediaTypes.APPLICATION_JSON)
			.header(McpHttp.Headers.ACCEPT,
				McpHttp.MediaTypes.APPLICATION_JSON + ", " + McpHttp.MediaTypes.TEXT_EVENT_STREAM)
			.POST(HttpRequest.BodyPublishers.ofString(initialize))
			.build();
		return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
	}

	/** A configured origin is served. */
	public void testAnAllowedOriginIsServed() {
		assertNotNull(withClient(ALLOWED_ORIGIN, McpSyncClient::discover));
	}

	/**
	 * One URL serves both revisions: a client that opens a session with {@code initialize} and a
	 * stateless client see the same tools.
	 */
	public void testBothRevisionsAreServedUnderOneUrl() {
		List<String> statelessTools = withClient(null, client -> names(client.tools().list().tools()));

		try (io.modelcontextprotocol.client.McpSyncClient client = sessionClient()) {
			io.modelcontextprotocol.spec.McpSchema.InitializeResult init = client.initialize();
			assertEquals(INSTRUCTIONS, init.instructions());
			List<String> sessionTools = client.listTools().tools().stream()
				.map(io.modelcontextprotocol.spec.McpSchema.Tool::name)
				.collect(Collectors.toList());
			assertEquals(statelessTools, sessionTools);
		}
	}

	private String read(String uri) {
		McpSchema.ReadResourceResult result = withClient(null, client -> client.resource(uri).read());
		assertEquals(1, result.contents().size());
		return ((McpSchema.TextResourceContents) result.contents().get(0)).text();
	}

	private <T> T withClient(String origin, java.util.function.Function<McpSyncClient, T> call) {
		HttpClientMcpTransport.Builder transport = HttpClientMcpTransport.builder(_endpoint);
		if (origin != null) {
			transport.requestCustomizer(McpHttpRequestCustomizer
				.fromSync((request, headers, context) -> headers.set(ORIGIN_HEADER, origin)));
		}
		McpSyncClient client = McpClient.sync(transport.build()).build();
		return call.apply(client);
	}

	private io.modelcontextprotocol.client.McpSyncClient sessionClient() {
		String base = _endpoint.substring(0, _endpoint.length() - (CONTEXT + MCPServerService.MCP_ENDPOINT).length());
		return io.modelcontextprotocol.client.McpClient.sync(HttpClientStreamableHttpTransport.builder(base)
			.endpoint(CONTEXT + MCPServerService.MCP_ENDPOINT)
			.build()).build();
	}

	private static McpException expectMcpError(Runnable call) {
		try {
			call.run();
		} catch (RuntimeException ex) {
			McpException error = cause(ex, McpException.class);
			if (error != null) {
				return error;
			}
			throw ex;
		}
		throw new AssertionError("The call must fail.");
	}

	private static McpHttpStatusException expectStatus(Runnable call) {
		try {
			call.run();
		} catch (RuntimeException ex) {
			McpHttpStatusException error = cause(ex, McpHttpStatusException.class);
			if (error != null) {
				return error;
			}
			throw ex;
		}
		throw new AssertionError("The call must fail.");
	}

	private static <E extends Throwable> E cause(Throwable ex, Class<E> type) {
		for (Throwable current = ex; current != null; current = current.getCause()) {
			if (type.isInstance(current)) {
				return type.cast(current);
			}
		}
		return null;
	}

	private static List<String> names(List<McpSchema.Tool> tools) {
		List<String> names = new ArrayList<>();
		for (McpSchema.Tool tool : tools) {
			names.add(tool.name());
		}
		return names;
	}

	private static String text(McpSchema.CallToolResult result) {
		StringBuilder buffer = new StringBuilder();
		for (McpSchema.Content content : result.content()) {
			if (content instanceof McpSchema.TextContent text) {
				buffer.append(text.text());
			}
		}
		return buffer.toString();
	}

	private static McpPublication publication() {
		McpToolHints readOnly = new McpToolHints("Echo", Boolean.TRUE, Boolean.FALSE, Boolean.TRUE, Boolean.FALSE);
		McpPublication publication = new McpPublication();
		publication.addTool(new McpToolDefinition(ECHO_TOOL, "Echo", "Repeats a word.", INPUT_SCHEMA, readOnly,
			(caller, arguments) -> McpToolResult.of(String.valueOf(arguments.get(WORD_ARGUMENT))),
			caller -> true));
		publication.addTool(new McpToolDefinition(FAILING_TOOL, "Fail", "Fails.", INPUT_SCHEMA, null,
			(caller, arguments) -> McpToolResult.error("Failed on purpose."),
			caller -> true));
		publication.addTool(new McpToolDefinition(HIDDEN_TOOL, "Hidden", "Shown to nobody.", INPUT_SCHEMA, null,
			(caller, arguments) -> McpToolResult.of("hidden"),
			caller -> false));
		publication.addResourceTemplate(new McpResourceTemplateDefinition(THINGS_TEMPLATE, THINGS_TEMPLATE_NAME,
			"Things", "A thing by its name.", TEXT_MIME_TYPE,
			(caller, uri) -> List.of(McpResourceContents.text(uri, TEXT_MIME_TYPE, "read " + uri))));
		publication.addCompletion(new McpCompletionDefinition(THINGS_TEMPLATE,
			(caller, argumentName, value) -> McpCompletionDefinition.Completion.of(
				THING_NAMES.stream().filter(name -> name.startsWith(value)).collect(Collectors.toList()))));
		return publication;
	}

	private static void set(ConfigurationItem config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	/**
	 * The endpoint as {@link MCPTransportServlet} serves it, with the transports of this test
	 * instead of the ones of a started service.
	 */
	private static final class Endpoint extends HttpServlet {

		private final HttpServlet _sessionTransport;

		private final HttpServlet _statelessTransport;

		Endpoint(HttpServlet sessionTransport, HttpServlet statelessTransport) {
			_sessionTransport = sessionTransport;
			_statelessTransport = statelessTransport;
		}

		@Override
		protected void service(HttpServletRequest req, HttpServletResponse resp)
				throws ServletException, IOException {
			HttpServlet transport =
				MCPTransportServlet.isStatelessRequest(req) ? _statelessTransport : _sessionTransport;
			transport.service(MCPTransportServlet.endpointRequest(req), resp);
		}
	}
}
