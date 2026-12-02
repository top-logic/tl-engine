/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import jakarta.servlet.DispatcherType;

import junit.framework.Test;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import com.top_logic.ai.core.access.AgentEndpointPermissions;
import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.agent.SkillDefinition;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.MCPTransportServlet;
import com.top_logic.ai.mcp.server.McpSkillsFeature;
import com.top_logic.ai.mcp.server.authentication.McpAuthenticationFilter;
import com.top_logic.ai.mcp.server.publication.McpSkill;
import com.top_logic.ai.mcp.server.skills.ExposedSkill;
import com.top_logic.ai.mcp.server.skills.McpSkillExposure;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.util.TLContextManager;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.modern.McpHttp;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpClient;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import io.modelcontextprotocol.modern.client.transport.HttpClientMcpTransport;
import io.modelcontextprotocol.modern.client.transport.McpHttpRequestCustomizer;

/**
 * The skills the MCP endpoint publishes from the running application, through the servlet and the
 * authentication filter of tl-ai-mcp-server in an embedded servlet container, with personal access
 * tokens of the accounts of the security test bed.
 *
 * <p>
 * The service runs with the demo's configuration as shipped, which publishes the engine skill
 * {@link #QUERYING_SKILL} and every tool it uses. The skills are looked up as the service does it,
 * through {@link AgentDefinitionQuery} for the account of the token. A skill withheld because it uses
 * an unpublished tool is tested in {@code tl-ai-mcp-server}'s {@code TestMcpSkills}.
 * </p>
 */
public class SecDemoMcpSkillsTest extends SecDemoPersonaTest {

	/** The engine skill the demo publishes. */
	private static final String QUERYING_SKILL = "TL_queryingData";

	/** The name {@link #QUERYING_SKILL} is published under by default. */
	private static final String QUERYING_NAME = "tl-querying-data";

	/** The file of {@link #QUERYING_SKILL}. */
	private static final String QUERYING_URI = "skill://" + QUERYING_NAME + "/SKILL.md";

	/** A skill the demo does not publish. */
	private static final String UNPUBLISHED_URI = "skill://tl-model-exploration/SKILL.md";

	/** The context path of the application in the servlet container. */
	private static final String CONTEXT_PATH = "/tl-ai-demo";

	/** The header that carries the credential. */
	private static final String AUTHORIZATION_HEADER = "Authorization";

	/** The scheme of a bearer credential in {@link #AUTHORIZATION_HEADER}. */
	private static final String BEARER_PREFIX = "Bearer ";

	/** The JSON-RPC version field of a message. */
	private static final String JSONRPC_FIELD = "jsonrpc";

	/** The id field of a JSON-RPC request. */
	private static final String ID_FIELD = "id";

	/** The method field of a JSON-RPC request. */
	private static final String METHOD_FIELD = "method";

	/** The parameters field of a JSON-RPC request. */
	private static final String PARAMS_FIELD = "params";

	/** The metadata field of request parameters. */
	private static final String META_FIELD = "_meta";

	/** The result field of a JSON-RPC response. */
	private static final String RESULT_FIELD = "result";

	/** The error field of a JSON-RPC response. */
	private static final String ERROR_FIELD = "error";

	/** The code field of a JSON-RPC error. */
	private static final String CODE_FIELD = "code";

	/** The JSON-RPC error of an unknown skill. */
	private static final int INVALID_PARAMS = -32602;

	/** The prefix of a data line of an event stream. */
	private static final String SSE_DATA = "data:";

	/** The tools {@link #QUERYING_SKILL} uses, with the names the demo publishes them under. */
	private static final Map<String, String> DEMO_TOOL_NAMES = Map.of(
		"model-query.query", "query",
		"model-browser.outlineModel", "outline_model",
		"model-search.searchModel", "search_model",
		"script-doc.getTLScriptFunctionDocumentation", "get_tlscript_function_documentation",
		"script-doc.listTLScriptFunctions", "list_tlscript_functions");

	/** The permissions of a token for every tool group a persona's roles grant. */
	private static final List<String> AGENT_ENDPOINTS = List.of(
		AgentEndpointPermissions.permissionName(ToolGroups.MODEL_READ),
		AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ),
		AgentEndpointPermissions.permissionName(ToolGroups.SCRIPT));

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
	 * {@code server/discover} announces the Skills extension; the instructions point to the skill and
	 * are followed by the list of the offered skills, the same on both transports.
	 */
	public void testDiscover() {
		String token = token(ANNA);
		McpSchema.DiscoverResult discovered = withClient(token, McpSyncClient::discover);

		assertTrue(discovered.capabilities().extensions().containsKey(McpSkillsFeature.EXTENSION_ID));
		String instructions = discovered.instructions();
		int hint = instructions.indexOf("- " + QUERYING_URI + ": ");
		assertTrue(instructions, hint > 0);
		assertTrue("The configured instructions point to the skill: " + instructions,
			instructions.substring(0, hint).contains(QUERYING_NAME));
		assertFalse(instructions, instructions.contains(UNPUBLISHED_URI));

		try (io.modelcontextprotocol.client.McpSyncClient client = sessionClient(token)) {
			assertEquals(instructions, client.initialize().instructions());
		}
	}

	/**
	 * {@code skills/list} lists the published engine skill, and no other, with its front matter and a
	 * manifest that matches the file served.
	 */
	public void testSkillsList() throws Exception {
		String token = token(ANNA);
		Map<String, Object> result = result(request(token, McpSkillsFeature.METHOD_LIST, Map.of()));

		List<Map<String, Object>> skills = asList(result.get(McpSkillsFeature.SKILLS));
		assertEquals(skills.toString(), 1, skills.size());
		Map<String, Object> entry = skills.get(0);
		assertEquals(QUERYING_URI, entry.get(McpSkillsFeature.URI));
		Map<String, Object> frontmatter = asMap(entry.get(McpSkillsFeature.FRONTMATTER));
		assertEquals(QUERYING_NAME, frontmatter.get(McpSkill.FRONTMATTER_NAME));
		assertEquals(querying().description().strip(), frontmatter.get(McpSkill.FRONTMATTER_DESCRIPTION));

		Map<String, Object> file = asList(entry.get(McpSkillsFeature.RESOURCES)).get(0);
		byte[] bytes = readStateless(token, QUERYING_URI).getBytes(StandardCharsets.UTF_8);
		assertEquals(bytes.length, ((Number) file.get(McpSkillsFeature.SIZE)).intValue());
		assertEquals("sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),
			file.get(McpSkillsFeature.DIGEST));
	}

	/** {@code skills/get} answers the published skill, and one the demo does not publish as unknown. */
	public void testSkillsGet() throws Exception {
		String token = token(ANNA);
		Map<String, Object> skill = asMap(result(request(token, McpSkillsFeature.METHOD_GET,
			Map.of(McpSkillsFeature.URI, QUERYING_URI))).get(McpSkillsFeature.SKILL));
		assertEquals(QUERYING_URI, skill.get(McpSkillsFeature.URI));

		Map<String, Object> error = asMap(request(token, McpSkillsFeature.METHOD_GET,
			Map.of(McpSkillsFeature.URI, UNPUBLISHED_URI)).get(ERROR_FIELD));
		assertNotNull(error);
		assertEquals(INVALID_PARAMS, ((Number) error.get(CODE_FIELD)).intValue());
	}

	/**
	 * The file of the skill is the same on both transports: the skill's content, and its tools under
	 * the names the demo publishes them by.
	 */
	public void testTheSkillFileOnBothTransports() {
		String token = token(ANNA);
		String text = readStateless(token, QUERYING_URI);

		assertTrue(text, text.startsWith("---\nname: " + QUERYING_NAME + "\n"));
		assertTrue(text, text.contains(querying().content().strip().lines().findFirst().get()));
		assertTrue(text, text.contains(McpSkillExposure.TOOLS_HEADING));
		for (Map.Entry<String, String> tool : DEMO_TOOL_NAMES.entrySet()) {
			assertTrue(text, text.contains("(`" + tool.getKey() + "`): call `" + tool.getValue() + "`"));
		}

		try (io.modelcontextprotocol.client.McpSyncClient client = sessionClient(token)) {
			client.initialize();
			List<String> listed = new ArrayList<>();
			for (io.modelcontextprotocol.spec.McpSchema.Resource resource : client.listResources().resources()) {
				listed.add(resource.uri());
			}
			assertTrue(listed.toString(), listed.contains(QUERYING_URI));
			assertFalse(listed.toString(), listed.contains(UNPUBLISHED_URI));

			io.modelcontextprotocol.spec.McpSchema.TextResourceContents session =
				(io.modelcontextprotocol.spec.McpSchema.TextResourceContents) client
					.readResource(new io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest(QUERYING_URI))
					.contents().get(0);
			assertEquals(text, session.text());
		}
	}

	/** Without a valid token, no skill is served. */
	public void testWithoutATokenNoSkillIsServed() throws Exception {
		HttpResponse<String> refused = send(null, McpSkillsFeature.METHOD_LIST, Map.of());
		assertEquals(refused.body(), 401, refused.statusCode());
	}

	/**
	 * A skill name the application does not know is refused by the lookup the service starts with,
	 * {@link McpSkillExposure#resolve(List, List)} over the skills of the application.
	 */
	public void testAnUnknownSkillIsRefused() {
		ExposedSkill unknown = TypedConfiguration.newConfigItem(ExposedSkill.class);
		unknown.setSkill("TL_noSuchSkill");
		try {
			McpSkillExposure.resolve(List.of(unknown), List.of());
			fail("An unknown skill must be refused.");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("TL_noSuchSkill"));
		}
	}

	private static SkillDefinition querying() {
		return AgentDefinitionQuery.getInstance().findSkillByName(QUERYING_SKILL, ModelSecurity.UNCHECKED);
	}

	private String endpoint() {
		return _base + CONTEXT_PATH + MCPServerService.MCP_ENDPOINT;
	}

	/** A personal access token of the given persona for every tool group its roles grant. */
	private static String token(String login) {
		return AccessTokens.create(account(login), "Skills client of " + login, null, AGENT_ENDPOINTS, null).plain();
	}

	private <T> T withClient(String token, Function<McpSyncClient, T> call) {
		HttpClientMcpTransport.Builder transport = HttpClientMcpTransport.builder(endpoint());
		transport.requestCustomizer(McpHttpRequestCustomizer
			.fromSync((request, headers, context) -> headers.set(AUTHORIZATION_HEADER, BEARER_PREFIX + token)));
		return call.apply(McpClient.sync(transport.build()).build());
	}

	private io.modelcontextprotocol.client.McpSyncClient sessionClient(String token) {
		return io.modelcontextprotocol.client.McpClient
			.sync(HttpClientStreamableHttpTransport.builder(_base)
				.endpoint(CONTEXT_PATH + MCPServerService.MCP_ENDPOINT)
				.httpRequestCustomizer((builder, method, uri, body, context) -> builder
					.header(AUTHORIZATION_HEADER, BEARER_PREFIX + token))
				.build())
			.build();
	}

	private String readStateless(String token, String uri) {
		return ((McpSchema.TextResourceContents) withClient(token, client -> client.resource(uri).read())
			.contents().get(0)).text();
	}

	/**
	 * Sends a request of the stateless revision as JSON-RPC, for a method the SDK client does not
	 * know.
	 */
	private Map<String, Object> request(String token, String method, Map<String, Object> params) throws Exception {
		HttpResponse<String> response = send(token, method, params);
		String body = response.body().strip();
		if (!body.startsWith("{")) {
			String message = null;
			for (String line : body.split("\r?\n")) {
				if (line.startsWith(SSE_DATA)) {
					message = line.substring(SSE_DATA.length()).strip();
				}
			}
			body = message;
		}
		assertNotNull(response.body(), body);
		return McpJsonDefaults.getMapper().readValue(body, new TypeRef<Map<String, Object>>() {
			// Type capture.
		});
	}

	private HttpResponse<String> send(String token, String method, Map<String, Object> params) throws Exception {
		Map<String, Object> withMeta = new LinkedHashMap<>(params);
		withMeta.put(META_FIELD, Map.of(
			McpSchema.MetaKeys.PROTOCOL_VERSION, McpSchema.LATEST_PROTOCOL_VERSION,
			McpSchema.MetaKeys.CLIENT_CAPABILITIES, Map.of()));
		String body = McpJsonDefaults.getMapper().writeValueAsString(Map.of(
			JSONRPC_FIELD, io.modelcontextprotocol.spec.McpSchema.JSONRPC_VERSION,
			ID_FIELD, Integer.valueOf(1),
			METHOD_FIELD, method,
			PARAMS_FIELD, withMeta));
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(endpoint()))
			.header(McpHttp.Headers.CONTENT_TYPE, McpHttp.MediaTypes.APPLICATION_JSON)
			.header(McpHttp.Headers.ACCEPT,
				McpHttp.MediaTypes.APPLICATION_JSON + ", " + McpHttp.MediaTypes.TEXT_EVENT_STREAM)
			.header(McpHttp.Headers.MCP_METHOD, method)
			.header(McpHttp.Headers.MCP_PROTOCOL_VERSION, McpSchema.LATEST_PROTOCOL_VERSION)
			.POST(HttpRequest.BodyPublishers.ofString(body));
		if (token != null) {
			request.header(AUTHORIZATION_HEADER, BEARER_PREFIX + token);
		}
		return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	private static Map<String, Object> result(Map<String, Object> response) {
		assertNull(String.valueOf(response.get(ERROR_FIELD)), response.get(ERROR_FIELD));
		return asMap(response.get(RESULT_FIELD));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asMap(Object value) {
		return (Map<String, Object>) value;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> asList(Object value) {
		return (List<Map<String, Object>>) value;
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(SecDemoMcpSkillsTest.class, AccessTokenPermissions.Module.INSTANCE,
			OAuthAuthorizationServer.Module.INSTANCE);
	}
}
