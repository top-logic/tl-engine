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
import java.time.Duration;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import jakarta.servlet.DispatcherType;

import junit.framework.Test;

import test.com.top_logic.base.discovery.ApplicationHost;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.junit.Assume;

import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.AuthorizationGrant;
import com.nimbusds.oauth2.sdk.AuthorizationRequest;
import com.nimbusds.oauth2.sdk.AuthorizationResponse;
import com.nimbusds.oauth2.sdk.AuthorizationSuccessResponse;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.RefreshTokenGrant;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.TokenRequest;
import com.nimbusds.oauth2.sdk.TokenResponse;
import com.nimbusds.oauth2.sdk.as.AuthorizationServerMetadata;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.id.State;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;
import com.nimbusds.oauth2.sdk.token.RefreshToken;
import com.nimbusds.oauth2.sdk.token.Tokens;
import com.nimbusds.oauth2.sdk.util.JSONObjectUtils;
import com.nimbusds.oauth2.sdk.util.URLUtils;

import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.MCPTransportServlet;
import com.top_logic.ai.mcp.server.authentication.McpAuthenticationFilter;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.SecretTokens;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.oauth.server.HttpClientMetadataFetcher;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.oauth.server.OAuthFunctions;
import com.top_logic.oauth.server.OAuthServerServlet;
import com.top_logic.oauth.server.ProtectedResources;
import com.top_logic.oauth.server.model.OAuthGrant;
import com.top_logic.oauth.server.model.OAuthToken;
import com.top_logic.oauth.server.model.TlOauthServerFactory;
import com.top_logic.util.TLContextManager;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.spec.HttpHeaders;
import io.modelcontextprotocol.spec.ProtocolVersions;

/**
 * The sign-in of claude.ai at the MCP endpoint, played with the requests claude.ai sends, over HTTP
 * against the servlets of tl-oauth-server and tl-ai-mcp-server in an embedded servlet container.
 *
 * <p>
 * claude.ai identifies itself by the URL of its client ID metadata document
 * ({@link #CLAUDE_CLIENT_ID}). The authorization server fetches the live document with its default
 * {@link HttpClientMetadataFetcher}; without access to it the test is skipped.
 * </p>
 *
 * <p>
 * The steps: the MCP endpoint refuses a request without credential and names its protected resource
 * metadata, which names the authorization server, whose metadata names its endpoints. The
 * authorization request reaches the consent page, where an ordinary account of the security test
 * bed ({@link #BEN}) allows it, and the browser is sent back to claude.ai with the code. The code is
 * exchanged for an access and a refresh token, the access token opens an MCP session in which a
 * query sees only what the account may read. The refresh token is rotated: presenting the
 * exchanged one again is refused and revokes the authorization. claude.ai signs in once more, and
 * the person revoking that authorization refuses its access token at once.
 * </p>
 *
 * <p>
 * The metadata is requested below the context path of the application. The form at the host root
 * that RFC 8414 and RFC 9728 define for an application under a path
 * (<code>/.well-known/&lt;type&gt;/&lt;context&gt;/...</code>) is outside the application and is
 * forwarded to it by the reverse proxy in front of it, so it is not part of this test.
 * </p>
 */
public class SecDemoClaudeAiSignInTest extends SecDemoPersonaTest {

	/** The client ID of claude.ai, the URL of its client ID metadata document. */
	private static final String CLAUDE_CLIENT_ID = "https://claude.ai/oauth/mcp-oauth-client-metadata";

	/** The redirect URI of claude.ai. */
	private static final URI CLAUDE_REDIRECT_URI = URI.create("https://claude.ai/api/mcp/auth_callback");

	/** The client name in the document of claude.ai. */
	private static final String CLAUDE_CLIENT_NAME = "Claude";

	/** The host of the client ID of claude.ai. */
	private static final String CLAUDE_HOST = "claude.ai";

	/** The context path of the application in the servlet container. */
	private static final String CONTEXT_PATH = "/tl-ai-demo";

	/** The header of a refusal naming how to authenticate. */
	private static final String WWW_AUTHENTICATE_HEADER = "WWW-Authenticate";

	/** The header carrying the credential of a request. */
	private static final String AUTHORIZATION_HEADER = "Authorization";

	/** The header naming the target of a redirect. */
	private static final String LOCATION_HEADER = "Location";

	/** The scheme of an OAuth access token in the {@link #AUTHORIZATION_HEADER}. */
	private static final String BEARER_PREFIX = "Bearer ";

	/** The parameter of the {@link #WWW_AUTHENTICATE_HEADER} naming the protected resource metadata. */
	private static final String RESOURCE_METADATA_PARAMETER = "resource_metadata";

	/** The field of the protected resource metadata naming the resource. */
	private static final String RESOURCE_FIELD = "resource";

	/** The field of the protected resource metadata naming the authorization servers. */
	private static final String AUTHORIZATION_SERVERS_FIELD = "authorization_servers";

	/** The media types an MCP client accepts. */
	private static final String MCP_ACCEPT = "application/json, text/event-stream";

	/** The media type of a JSON request body. */
	private static final String JSON_MEDIA_TYPE = "application/json";

	/** The media type of a form-encoded request body. */
	private static final String FORM_MEDIA_TYPE = "application/x-www-form-urlencoded";

	/** The prefix of the payload line of a server-sent event. */
	private static final String SSE_DATA_PREFIX = "data: ";

	/** The JSON-RPC version field and value. */
	private static final String JSONRPC_FIELD = "jsonrpc";

	/** The JSON-RPC version of MCP. */
	private static final String JSONRPC_VERSION = "2.0";

	/** The JSON-RPC field of the request ID. */
	private static final String ID_FIELD = "id";

	/** The JSON-RPC field of the method. */
	private static final String METHOD_FIELD = "method";

	/** The JSON-RPC field of the parameters. */
	private static final String PARAMS_FIELD = "params";

	/** The JSON-RPC field of a result. */
	private static final String RESULT_FIELD = "result";

	/** The JSON-RPC field of an error. */
	private static final String ERROR_FIELD = "error";

	/** The MCP method opening a session. */
	private static final String INITIALIZE_METHOD = "initialize";

	/** The MCP notification completing the opening of a session. */
	private static final String INITIALIZED_NOTIFICATION = "notifications/initialized";

	/** The MCP method listing the tools. */
	private static final String TOOLS_LIST_METHOD = "tools/list";

	/** The MCP method calling a tool. */
	private static final String TOOLS_CALL_METHOD = "tools/call";

	/** The {@link #INITIALIZE_METHOD} parameter naming the protocol version. */
	private static final String PROTOCOL_VERSION_PARAMETER = "protocolVersion";

	/** The {@link #INITIALIZE_METHOD} parameter naming the capabilities of the client. */
	private static final String CAPABILITIES_PARAMETER = "capabilities";

	/** The {@link #INITIALIZE_METHOD} parameter describing the client. */
	private static final String CLIENT_INFO_PARAMETER = "clientInfo";

	/** The field of a name, in {@link #CLIENT_INFO_PARAMETER}, a tool and a tool call. */
	private static final String NAME_FIELD = "name";

	/** The field of a version in {@link #CLIENT_INFO_PARAMETER}. */
	private static final String VERSION_FIELD = "version";

	/** The {@link #TOOLS_CALL_METHOD} parameter carrying the arguments. */
	private static final String ARGUMENTS_PARAMETER = "arguments";

	/** The result field of {@link #TOOLS_LIST_METHOD}. */
	private static final String TOOLS_FIELD = "tools";

	/** The result field of {@link #TOOLS_CALL_METHOD} holding the content. */
	private static final String CONTENT_FIELD = "content";

	/** The field of a content item holding its text. */
	private static final String TEXT_FIELD = "text";

	/** The result field of {@link #TOOLS_CALL_METHOD} telling whether the tool failed. */
	private static final String IS_ERROR_FIELD = "isError";

	/** The name the demo publishes the query tool under. */
	private static final String QUERY_TOOL = "query";

	/** The argument of {@link #QUERY_TOOL} holding the expression. */
	private static final String EXPRESSION_ARGUMENT = "expression";

	/** All projects of the test bed. */
	private static final String ALL_PROJECTS = "all(`pm:Project`)";

	/** All tickets of the test bed. */
	private static final String ALL_TICKETS = "all(`pm:Ticket`)";

	private static final McpJsonMapper JSON = McpJsonDefaults.getMapper();

	private static final Duration TIMEOUT = Duration.ofSeconds(30);

	private Server _server;

	private HttpClient _http;

	/** The URL of the application as the client reaches it. */
	private String _application;

	private boolean _startedServletContext;

	private Person _previousPerson;

	private String _previousHost;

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
		// As the web fragments of tl-oauth-server and tl-ai-mcp-server register them.
		for (String path : new String[] { OAuthAuthorizationServer.METADATA_PATH,
			OAuthAuthorizationServer.OPENID_CONFIGURATION_PATH, ProtectedResources.METADATA_PATH + "/*",
			OAuthAuthorizationServer.TOKEN_PATH, OAuthAuthorizationServer.AUTHORIZATION_PATH,
			OAuthAuthorizationServer.REGISTRATION_PATH }) {
			context.addServlet(OAuthServerServlet.class, path);
		}
		String mcpMapping = MCPServerService.MCP_ENDPOINT + "/*";
		context.addFilter(McpAuthenticationFilter.class, mcpMapping, EnumSet.of(DispatcherType.REQUEST))
			.setAsyncSupported(true);
		context.addServlet(MCPTransportServlet.class, mcpMapping).setAsyncSupported(true);
		_server.setHandler(context);
		_server.start();

		String origin = "http://" + connector.getHost() + ":" + connector.getLocalPort();
		_application = origin + CONTEXT_PATH;
		// The consent page decides in the request of the person; the test decides outside of one,
		// where the issuer of the answer is the configured address of the application.
		_previousHost = ApplicationHost.set(origin);
		_http = HttpClient.newBuilder()
			.followRedirects(HttpClient.Redirect.NEVER)
			.connectTimeout(TIMEOUT)
			.build();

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
			_http = null;
			ApplicationHost.set(_previousHost);
			TLContextManager.getSubSession().setPerson(_previousPerson);
			super.tearDown();
		}
	}

	/**
	 * claude.ai signs in as {@link #BEN}, calls the MCP endpoint with his rights, refreshes its
	 * token, and is refused once Ben revokes the authorization.
	 */
	public void testClaudeAiSignsInAndCallsTheMcpEndpoint() throws Exception {
		assumeClaudeDocumentReachable();
		OAuthAuthorizationServer server = OAuthAuthorizationServer.getInstance();
		assertNotNull("The authorization server must run.", server);
		assertTrue("Client ID metadata documents must be accepted.",
			server.getConfig().getClientIdMetadataDocuments());
		assertTrue("The document must be fetched over the network: " + server.getConfig().getClientMetadataFetcher(),
			server.getConfig().getClientMetadataFetcher() instanceof HttpClientMetadataFetcher.Config<?> fetcher
				&& !fetcher.getAllowPrivateNetwork());

		URI resource = URI.create(url(MCPServerService.MCP_ENDPOINT));

		// 1. The endpoint refuses a request without credential and names its resource metadata.
		HttpResponse<String> refused = mcp(null, null, initializeRequest());
		assertEquals(refused.body(), 401, refused.statusCode());
		String challenge = refused.headers().firstValue(WWW_AUTHENTICATE_HEADER).orElse("");
		String resourceMetadataUrl = challengeParameter(challenge, RESOURCE_METADATA_PARAMETER);
		assertEquals(challenge, url(ProtectedResources.metadataPath(MCPServerService.MCP_ENDPOINT)),
			resourceMetadataUrl);
		System.out.println("[claude.ai sign-in] 1. Unauthenticated MCP request: 401, " + WWW_AUTHENTICATE_HEADER
			+ ": " + challenge);

		// 2. The protected resource metadata names the authorization server, whose metadata names
		// its endpoints.
		HttpResponse<String> prm = get(URI.create(resourceMetadataUrl));
		assertEquals(prm.body(), 200, prm.statusCode());
		Map<String, Object> resourceMetadata = JSONObjectUtils.parse(prm.body());
		assertEquals(prm.body(), resource.toString(), resourceMetadata.get(RESOURCE_FIELD));
		assertEquals(prm.body(), List.of(_application), resourceMetadata.get(AUTHORIZATION_SERVERS_FIELD));

		HttpResponse<String> asm = get(URI.create(url(OAuthAuthorizationServer.METADATA_PATH)));
		assertEquals(asm.body(), 200, asm.statusCode());
		AuthorizationServerMetadata metadata = AuthorizationServerMetadata.parse(asm.body());
		assertEquals(_application, metadata.getIssuer().getValue());
		assertEquals(URI.create(url(OAuthAuthorizationServer.AUTHORIZATION_PATH)),
			metadata.getAuthorizationEndpointURI());
		assertEquals(URI.create(url(OAuthAuthorizationServer.TOKEN_PATH)), metadata.getTokenEndpointURI());
		assertTrue(asm.body(), metadata.getCodeChallengeMethods().contains(CodeChallengeMethod.S256));
		assertEquals(asm.body(), Boolean.TRUE,
			metadata.getCustomParameter(OAuthAuthorizationServer.CLIENT_ID_METADATA_DOCUMENT_SUPPORTED));
		System.out.println("[claude.ai sign-in] 2. Resource metadata: " + prm.body());
		System.out.println("[claude.ai sign-in] 2. Authorization server metadata: issuer " + metadata.getIssuer());

		// 3. and 4. Ben allows claude.ai on the consent page; the code is exchanged for tokens.
		Person ben = account(BEN);
		Tokens tokens = signIn(metadata, resource, ben);
		String accessToken = tokens.getAccessToken().getValue();

		// 5. The MCP session acts as Ben, with his rights.
		HttpResponse<String> init = mcp(accessToken, null, initializeRequest());
		assertEquals(init.body(), 200, init.statusCode());
		String session = init.headers().firstValue(HttpHeaders.MCP_SESSION_ID).orElse(null);
		assertNotNull("The endpoint must open a session.", session);
		assertNull(init.body(), jsonRpc(init.body()).get(ERROR_FIELD));
		HttpResponse<String> initialized = mcp(accessToken, session, notification(INITIALIZED_NOTIFICATION));
		assertEquals(initialized.body(), 202, initialized.statusCode());

		Map<String, Object> toolsList = result(mcp(accessToken, session, request(2, TOOLS_LIST_METHOD, Map.of())));
		List<String> toolNames = asList(toolsList.get(TOOLS_FIELD)).stream()
			.map(tool -> (String) asMap(tool).get(NAME_FIELD))
			.toList();
		assertTrue(toolNames.toString(), toolNames.contains(QUERY_TOOL));
		System.out.println("[claude.ai sign-in] 5. tools/list as " + BEN + ": " + toolNames);

		String projects = query(accessToken, session, 3, ALL_PROJECTS);
		String tickets = query(accessToken, session, 4, ALL_TICKETS);
		System.out.println("[claude.ai sign-in] 5. query " + ALL_PROJECTS + " as " + BEN + ": " + projects);
		System.out.println("[claude.ai sign-in] 5. query " + ALL_TICKETS + " as " + BEN + ": " + tickets);
		for (String name : List.of(ALPHA, BETA)) {
			String tid = tidOf(project(name));
			assertFalse(BEN + " holds no Read grant on pm:Project and must not see '" + name + "': " + projects,
				projects.contains(tid));
		}
		List<TLObject> allTickets = tickets();
		assertFalse("Precondition: the test bed has tickets.", allTickets.isEmpty());
		for (TLObject ticket : allTickets) {
			assertTrue(BEN + " reads every ticket, so the query itself works: " + tickets,
				tickets.contains(tidOf(ticket)));
		}
		String ticketTid = tidOf(allTickets.get(0));

		// 6. The refresh token is rotated: the exchanged one is refused, and presenting it again
		// revokes the authorization.
		RefreshToken refreshToken = tokens.getRefreshToken();
		Tokens refreshed = token(metadata, new RefreshTokenGrant(refreshToken), resource);
		String refreshedAccessToken = refreshed.getAccessToken().getValue();
		assertFalse("A new access token must be issued.", accessToken.equals(refreshedAccessToken));
		assertNotNull("A new refresh token must be issued.", refreshed.getRefreshToken());
		assertFalse("The refresh token must rotate.", refreshToken.equals(refreshed.getRefreshToken()));
		assertTrue("The refreshed access token must be accepted.",
			query(refreshedAccessToken, session, 5, ALL_TICKETS).contains(ticketTid));
		TokenResponse reused = tokenResponse(metadata, new RefreshTokenGrant(refreshToken), resource);
		assertFalse("An exchanged refresh token must be refused.", reused.indicatesSuccess());
		assertEquals(OAuth2Error.INVALID_GRANT.getCode(), reused.toErrorResponse().getErrorObject().getCode());
		assertEquals("Presenting an exchanged refresh token revokes the authorization.", 401,
			mcp(refreshedAccessToken, session, request(6, TOOLS_LIST_METHOD, Map.of())).statusCode());
		System.out.println("[claude.ai sign-in] 6. Refresh: new tokens issued and accepted; the exchanged refresh"
			+ " token refused (" + reused.toErrorResponse().getErrorObject().getCode()
			+ "), which revoked the authorization.");

		// 7. claude.ai signs in again; Ben revokes the authorization, and its access token is refused
		// at once.
		String renewedAccessToken = signIn(metadata, resource, ben).getAccessToken().getValue();
		assertTrue("The access token of the new authorization must be accepted.",
			query(renewedAccessToken, session, 7, ALL_TICKETS).contains(ticketTid));
		actAs(ben);
		assertTrue(OAuthFunctions.revoke(grantOf(renewedAccessToken)));
		HttpResponse<String> afterRevoke = mcp(renewedAccessToken, session, request(8, TOOLS_LIST_METHOD, Map.of()));
		assertEquals(afterRevoke.body(), 401, afterRevoke.statusCode());
		System.out.println("[claude.ai sign-in] 7. After " + BEN + " revoked the authorization: "
			+ afterRevoke.statusCode() + ", " + WWW_AUTHENTICATE_HEADER + ": "
			+ afterRevoke.headers().firstValue(WWW_AUTHENTICATE_HEADER).orElse(""));
	}

	/**
	 * Sends the authorization request of claude.ai, lets the given person allow it on the consent
	 * page, and exchanges the code the browser brings back to claude.ai.
	 *
	 * @return The issued tokens.
	 */
	private Tokens signIn(AuthorizationServerMetadata metadata, URI resource, Person person) throws Exception {
		// 3. The authorization request reaches the consent page, where the person allows it.
		CodeVerifier verifier = new CodeVerifier();
		State state = new State();
		AuthorizationRequest authorization =
			new AuthorizationRequest.Builder(ResponseType.CODE, new ClientID(CLAUDE_CLIENT_ID))
				.endpointURI(metadata.getAuthorizationEndpointURI())
				.redirectionURI(CLAUDE_REDIRECT_URI)
				.codeChallenge(verifier, CodeChallengeMethod.S256)
				.state(state)
				.resource(resource)
				.build();
		HttpResponse<String> toConsent = get(authorization.toURI());
		assertEquals(toConsent.body(), 302, toConsent.statusCode());
		URI consentPage = URI.create(toConsent.headers().firstValue(LOCATION_HEADER).orElseThrow());
		List<String> pendingIds =
			URLUtils.parseParameters(consentPage.getRawQuery()).get(OAuthAuthorizationServer.PENDING_PARAMETER);
		assertNotNull("The browser must be sent to the consent page: " + consentPage, pendingIds);
		String pending = pendingIds.get(0);
		HistoryUtils.updateSessionRevision();

		Map<String, Object> consent = OAuthFunctions.request(pending);
		assertNotNull("The consent page must describe the request.", consent);
		assertEquals(consent.toString(), CLAUDE_CLIENT_NAME, consent.get(OAuthFunctions.CLIENT_KEY));
		assertEquals(consent.toString(), CLAUDE_HOST, consent.get(OAuthFunctions.CLIENT_HOST_KEY));
		assertEquals(consent.toString(), CLAUDE_CLIENT_ID, consent.get(OAuthFunctions.CLIENT_ID_KEY));
		assertEquals(consent.toString(), resource.toString(), consent.get(OAuthFunctions.RESOURCE_KEY));
		System.out.println("[claude.ai sign-in] 3. Consent page (client ID metadata document fetched live): "
			+ consent);

		actAs(person);
		URI callback = URI.create(OAuthFunctions.approve(pending, OAuthFunctions.preselectedScopes(pending)));
		assertEquals(callback.toString(), CLAUDE_REDIRECT_URI.getHost(), callback.getHost());
		assertEquals(callback.toString(), CLAUDE_REDIRECT_URI.getPath(), callback.getPath());
		AuthorizationResponse response = AuthorizationResponse.parse(callback);
		assertTrue(callback.toString(), response.indicatesSuccess());
		AuthorizationSuccessResponse success = response.toSuccessResponse();
		assertEquals(state, success.getState());
		System.out.println("[claude.ai sign-in] 3. Allowed as " + person.getName() + ", redirect to "
			+ callback.getScheme() + "://" + callback.getHost() + callback.getPath() + "?code=...&state=...");

		// 4. The code is exchanged for an access and a refresh token.
		Tokens tokens = token(metadata, new AuthorizationCodeGrant(success.getAuthorizationCode(),
			CLAUDE_REDIRECT_URI, verifier), resource);
		assertNotNull("A refresh token must be issued.", tokens.getRefreshToken());
		System.out.println("[claude.ai sign-in] 4. Token exchange: access and refresh token issued.");

		return tokens;
	}

	/**
	 * Skips the test when the client ID metadata document of claude.ai cannot be fetched from here.
	 */
	private void assumeClaudeDocumentReachable() {
		int status;
		try {
			status = _http.send(HttpRequest.newBuilder(URI.create(CLAUDE_CLIENT_ID)).timeout(TIMEOUT).GET().build(),
				HttpResponse.BodyHandlers.discarding()).statusCode();
		} catch (IOException ex) {
			status = -1;
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			status = -1;
		}
		Assume.assumeTrue("The client ID metadata document " + CLAUDE_CLIENT_ID + " cannot be fetched (status "
			+ status + ").", status == 200);
	}

	/** The absolute URL of a context-relative path. */
	private String url(String path) {
		return _application + path;
	}

	private HttpResponse<String> get(URI uri) throws Exception {
		return _http.send(HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build(),
			HttpResponse.BodyHandlers.ofString());
	}

	/** Sends a token request of claude.ai, a public client, and answers the issued tokens. */
	private Tokens token(AuthorizationServerMetadata metadata, AuthorizationGrant grant, URI resource)
			throws Exception {
		TokenResponse response = tokenResponse(metadata, grant, resource);
		assertTrue(String.valueOf(response.toHTTPResponse().getBody()), response.indicatesSuccess());
		return response.toSuccessResponse().getTokens();
	}

	private TokenResponse tokenResponse(AuthorizationServerMetadata metadata, AuthorizationGrant grant, URI resource)
			throws Exception {
		TokenRequest request = new TokenRequest.Builder(metadata.getTokenEndpointURI(), new ClientID(CLAUDE_CLIENT_ID),
			grant)
				.resources(resource)
				.build();
		HttpResponse<String> response = _http.send(HttpRequest.newBuilder(metadata.getTokenEndpointURI())
			.timeout(TIMEOUT)
			.header(HttpHeaders.CONTENT_TYPE, FORM_MEDIA_TYPE)
			.POST(HttpRequest.BodyPublishers.ofString(request.toHTTPRequest().getBody()))
			.build(), HttpResponse.BodyHandlers.ofString());
		HistoryUtils.updateSessionRevision();
		return TokenResponse.parse(JSONObjectUtils.parse(response.body()));
	}

	/** Calls the {@link #QUERY_TOOL} and answers the text of its result. */
	private String query(String accessToken, String session, int id, String expression) throws Exception {
		Map<String, Object> result = result(mcp(accessToken, session, request(id, TOOLS_CALL_METHOD,
			Map.of(NAME_FIELD, QUERY_TOOL, ARGUMENTS_PARAMETER, Map.of(EXPRESSION_ARGUMENT, expression)))));
		StringBuilder text = new StringBuilder();
		for (Object content : asList(result.get(CONTENT_FIELD))) {
			Object value = asMap(content).get(TEXT_FIELD);
			if (value != null) {
				text.append(value);
			}
		}
		assertFalse("The query must succeed: " + text, Boolean.TRUE.equals(result.get(IS_ERROR_FIELD)));
		return text.toString();
	}

	/** Sends an MCP message, with the given access token and session if not <code>null</code>. */
	private HttpResponse<String> mcp(String accessToken, String session, String body) throws Exception {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url(MCPServerService.MCP_ENDPOINT)))
			.timeout(TIMEOUT)
			.header(HttpHeaders.ACCEPT, MCP_ACCEPT)
			.header(HttpHeaders.CONTENT_TYPE, JSON_MEDIA_TYPE)
			.POST(HttpRequest.BodyPublishers.ofString(body));
		if (accessToken != null) {
			request.header(AUTHORIZATION_HEADER, BEARER_PREFIX + accessToken);
		}
		if (session != null) {
			request.header(HttpHeaders.MCP_SESSION_ID, session);
			request.header(HttpHeaders.PROTOCOL_VERSION, ProtocolVersions.MCP_2025_06_18);
		}
		HttpResponse<String> response = _http.send(request.build(), HttpResponse.BodyHandlers.ofString());
		HistoryUtils.updateSessionRevision();
		return response;
	}

	private static String initializeRequest() throws IOException {
		return request(1, INITIALIZE_METHOD, Map.of(
			PROTOCOL_VERSION_PARAMETER, ProtocolVersions.MCP_2025_06_18,
			CAPABILITIES_PARAMETER, Map.of(),
			CLIENT_INFO_PARAMETER, Map.of(NAME_FIELD, CLAUDE_CLIENT_NAME, VERSION_FIELD, "1.0.0")));
	}

	private static String request(int id, String method, Map<String, Object> params) throws IOException {
		return JSON.writeValueAsString(
			Map.of(JSONRPC_FIELD, JSONRPC_VERSION, ID_FIELD, id, METHOD_FIELD, method, PARAMS_FIELD, params));
	}

	private static String notification(String method) throws IOException {
		return JSON.writeValueAsString(Map.of(JSONRPC_FIELD, JSONRPC_VERSION, METHOD_FIELD, method));
	}

	/** The result of a successful JSON-RPC answer, sent as JSON or as a server-sent event. */
	private static Map<String, Object> result(HttpResponse<String> response) throws IOException {
		assertEquals(response.body(), 200, response.statusCode());
		Map<String, Object> answer = jsonRpc(response.body());
		assertNull(response.body(), answer.get(ERROR_FIELD));
		return asMap(answer.get(RESULT_FIELD));
	}

	private static Map<String, Object> jsonRpc(String body) throws IOException {
		String json = body;
		for (String line : body.split("\n")) {
			if (line.startsWith(SSE_DATA_PREFIX)) {
				json = line.substring(SSE_DATA_PREFIX.length());
				break;
			}
		}
		return JSON.readValue(json, new TypeRef<Map<String, Object>>() {
			// Type capture.
		});
	}

	/** The value of a quoted parameter of a <code>WWW-Authenticate</code> challenge. */
	private static String challengeParameter(String challenge, String name) {
		String key = name + "=\"";
		int start = challenge.indexOf(key);
		assertTrue("The challenge must name " + name + ": " + challenge, start >= 0);
		start += key.length();
		return challenge.substring(start, challenge.indexOf('"', start));
	}

	/** The ID of the given object, as the query tool reports it. */
	private static String tidOf(TLObject object) {
		return object.tId().asString();
	}

	/** The grant of the given access token. */
	private static OAuthGrant grantOf(String accessToken) {
		Iterator<KnowledgeItem> hits = PersistencyLayer.getKnowledgeBase().getObjectsByAttribute(
			TlOauthServerFactory.KO_NAME_O_AUTH_TOKEN, OAuthToken.TOKEN_HASH_ATTR, SecretTokens.hash(accessToken));
		assertTrue("The token must be stored.", hits.hasNext());
		return hits.next().<OAuthToken> getWrapper().getGrant();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asMap(Object value) {
		return (Map<String, Object>) value;
	}

	@SuppressWarnings("unchecked")
	private static List<Object> asList(Object value) {
		return (List<Object>) value;
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(SecDemoClaudeAiSignInTest.class, AccessTokenPermissions.Module.INSTANCE,
			OAuthAuthorizationServer.Module.INSTANCE);
	}
}
