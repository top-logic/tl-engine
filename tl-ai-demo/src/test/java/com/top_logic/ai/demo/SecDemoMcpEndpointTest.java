/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;

import junit.framework.Test;

import test.com.top_logic.base.discovery.ApplicationHost;
import test.com.top_logic.basic.credential.FixedSecretSource;

import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.McpSessionServerAdapter;
import com.top_logic.ai.mcp.server.authentication.McpAuthenticationFilter;
import com.top_logic.ai.mcp.server.authentication.McpCallerContext;
import com.top_logic.ai.mcp.server.authentication.McpSessionPrincipals;
import com.top_logic.ai.mcp.server.publication.McpToolDefinition;
import com.top_logic.ai.mcp.server.resources.InstanceResource;
import com.top_logic.ai.mcp.server.resources.TypeInstancesResource;
import com.top_logic.ai.mcp.server.tools.ExposedTool;
import com.top_logic.ai.mcp.server.tools.McpExposure;
import com.top_logic.ai.mcp.server.tools.McpToolAdapter;
import com.top_logic.ai.mcp.server.upload.FileUploadTool;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.service.openapi.common.authentication.apikey.APIKeySecret;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.element.accesstoken.SecretTokens;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.accesstoken.AccessTokenFunctions;
import com.top_logic.model.TLObject;
import com.top_logic.oauth.server.OAuthAccessTokenAuthentication;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.oauth.server.OAuthException;
import com.top_logic.oauth.server.OAuthFunctions;
import com.top_logic.oauth.server.ProtectedResources;
import com.top_logic.oauth.server.model.OAuthGrant;
import com.top_logic.oauth.server.model.OAuthToken;
import com.top_logic.oauth.server.model.TlOauthServerFactory;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.EndpointAuthentication;
import com.top_logic.service.openapi.server.authentication.accesstoken.AccessTokenAuthenticator;
import com.top_logic.ai.core.access.AgentEndpointAuthentication;
import com.top_logic.ai.core.access.AgentEndpointPermissions;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.ToolPermissionFilter;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.CredentialScope;
import com.top_logic.ai.core.security.ModelAccessRightsSecurity;
import com.top_logic.layout.view.connection.ConnectionFunctions;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

import jakarta.servlet.http.HttpServletRequest;

import com.nimbusds.oauth2.sdk.AuthorizationCode;
import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.AuthorizationRequest;
import com.nimbusds.oauth2.sdk.AuthorizationResponse;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.TokenRequest;
import com.nimbusds.oauth2.sdk.TokenResponse;
import com.nimbusds.oauth2.sdk.auth.ClientAuthenticationMethod;
import com.nimbusds.oauth2.sdk.client.ClientInformationResponse;
import com.nimbusds.oauth2.sdk.client.ClientMetadata;
import com.nimbusds.oauth2.sdk.client.ClientRegistrationRequest;
import com.nimbusds.oauth2.sdk.client.ClientRegistrationResponse;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncListFilter;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * End-to-end test that the MCP endpoint acts as the account it authenticated, and only reaches what
 * that account may reach (issue #261).
 *
 * <p>
 * The row that closes the live exposure is
 * {@link #testAnInstanceReadIsFilteredByTheCallersRights()}: before this, every MCP resource handler
 * read the {@code KnowledgeBase} in a system context - which bypasses every access check - for a
 * caller nobody had authenticated, so any object was readable by TID. It is a <b>pair</b>, deliberately: an account that may not read the object getting nothing
 * proves nothing on its own, because a broken handler returns nothing too.
 * </p>
 *
 * <p>
 * Every call here binds its account through {@link McpCallerContext}, the way
 * {@code McpAuthenticationFilter} does for a real request, and then invokes the registered protocol
 * handler rather than the private read method - so what is under test is the wiring and not only the
 * filter. That the account is taken from that binding and never from the ambient
 * {@code TLContext} is itself asserted, in
 * {@link #testTheReadFollowsTheBoundAccountAndNotTheAmbientOne()}.
 * </p>
 *
 * <p>
 * The HTTP half - the status code and the {@code WWW-Authenticate} challenge - needs no application
 * and is asserted in tl-ai-mcp-server's {@code TestMcpAuthentication} and
 * {@code TestMcpAuthenticationFilter}. What needs a booted application is everything that involves a
 * real {@code Person}, which is what this test adds.
 * </p>
 */
public class SecDemoMcpEndpointTest extends SecDemoPersonaTest {

	/**
	 * The permissions of a token for the agent endpoints: the tool groups the roles of every persona
	 * grant.
	 */
	private static final List<String> AGENT_ENDPOINTS = List.of(
		AgentEndpointPermissions.permissionName(ToolGroups.MODEL_READ),
		AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ),
		AgentEndpointPermissions.permissionName(ToolGroups.SCRIPT));

	/**
	 * A permission of another endpoint, contributed by the test configuration
	 * <code>tl-ai-demo.test.config.xml</code>.
	 */
	private static final String OTHER_ENDPOINT_PERMISSION = "test-ui";

	/** The tool groups of a credential for reading only, the preselection of the token dialog. */
	private static final Set<String> READING = Set.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ);

	/** The session a token with {@link #OTHER_ENDPOINT_PERMISSION} is bound to. */
	private static final String SESSION_KEY = "test-session";

	/** The header the demo's API key would be sent in. */
	private static final String API_KEY_HEADER = "X-Api-Key";

	/** A key value for the test's own authentication configuration. */
	private static final String API_KEY = "test-api-key-value";

	/**
	 * A tool whose call leaves this application: {@code egress}, and {@link ToolMode#EXTERNAL} since
	 * issue #338.
	 */
	private static final String EXTERNAL_TOOL = "external-system.changeExternalSystem";

	// --- The live exposure -------------------------------------------------------------------------

	/**
	 * An instance read discloses the object to an account that may read it, and nothing to one that
	 * may not.
	 *
	 * <p>
	 * Anna partners on {@link #ALPHA} and holds no role on {@link #BETA}; both are instances of the
	 * same type. So the same URI shape gives her one answer and not the other, which is per-object
	 * filtering and the criterion the whole change exists for.
	 * </p>
	 *
	 * <p>
	 * The refusal is worded as "not found" on purpose: telling her the object exists but is hers to
	 * see would itself disclose that an object with that TID exists.
	 * </p>
	 */
	public void testAnInstanceReadIsFilteredByTheCallersRights() {
		String readable = readInstance(ANNA, tidOf(project(ALPHA)));
		assertHas("Anna partners on Alpha, so she reads it.", "\"tid\"", readable);
		assertHasNot("A readable object must not come back as an error.", "\"error\"", readable);

		String hidden = readInstance(ANNA, tidOf(project(BETA)));
		assertHas("Anna holds no role on Beta, so the read must not disclose it.",
			"\"error\"", hidden);
		assertHasNot("Not even the object's own attributes may leak.", "\"attributes\"", hidden);
	}

	/**
	 * The same read, from an account that may read neither project.
	 *
	 * <p>
	 * {@code Dora} holds {@code projectPartner} on the security root and on nothing else - the
	 * fixture's "write tools and nothing to write" persona. She reads no project at all, which is
	 * what makes the Anna pair above a statement about rights and not about the URI.
	 * </p>
	 */
	public void testAnAccountThatScopesNothingReadsNothing() {
		assertHas("Dora scopes no project.", "\"error\"", readInstance(DORA, tidOf(project(ALPHA))));
		assertHas("...and not the other one either.", "\"error\"",
			readInstance(DORA, tidOf(project(BETA))));
	}

	/**
	 * An unreadable attribute of a readable object is left out, and the object still renders.
	 *
	 * <p>
	 * Per-attribute Read, from the fixture's {@code <part name="pm:Ticket#body">} grant. The finer of
	 * the two decisions: collapsing them would either hide a readable ticket or disclose a hidden
	 * body.
	 * </p>
	 */
	public void testAnUnreadableAttributeIsLeftOutAndTheObjectRemains() {
		TLObject ticket = ticketOf(ALPHA);
		String forBen = readInstance(BEN, tidOf(ticket));

		assertHas("A ticket reader reads the ticket itself.", "\"tid\"", forBen);
		assertHasNot("...and not its body, which the fixture withholds from him.",
			"\"body\"", forBen);
	}

	/**
	 * A type listing counts and names only the instances the caller may read.
	 *
	 * <p>
	 * The count follows the filter because it is taken after it: a total over the unfiltered list
	 * would disclose that a second project exists, and a page taken from the unfiltered list would
	 * come back short with no explanation.
	 * </p>
	 */
	public void testATypeListingIsFilteredBeforeItIsCounted() {
		assertEquals("Precondition: the fixture seeds two projects.", 2, projects().size());

		assertHas("Anna partners on exactly one project.", "\"totalCount\": 1",
			listInstances(ANNA, "pm", "Project"));
		assertHas("A ticket reader holds no Read grant on pm:Project at all.", "\"totalCount\": 0",
			listInstances(BEN, "pm", "Project"));
	}

	/**
	 * The read follows the bound account, not whoever happens to own the thread's interaction.
	 *
	 * <p>
	 * This is why the handlers ask {@link McpCallerContext} rather than
	 * {@code TLContext.currentUser()}: a handler that trusted the ambient context would serve
	 * whatever context it found, a system context as well as the context of an account nobody
	 * authenticated for the request. Here the ambient account is deliberately the wrong one.
	 * </p>
	 */
	public void testTheReadFollowsTheBoundAccountAndNotTheAmbientOne() {
		// Ambient: Anna, who may read Alpha. Bound caller: Ben, who may not.
		actAs(ANNA);

		String asBen = McpCallerContext.withCaller(account(BEN),
			() -> instanceHandler().apply(null, readRequest(tidOf(project(ALPHA)))))
			.contents().get(0).toString();

		assertHas("The disclosure must follow the authenticated caller, not the thread.",
			"\"error\"", asBen);
	}

	// --- Tool execution ----------------------------------------------------------------------------

	/**
	 * A tool call over MCP executes, and is authorized against the calling account's roles.
	 *
	 * <p>
	 * The half of issue #261 that used to be closed by refusing every call: an authenticated caller
	 * now reaches the tools its account reaches. {@code Ben} holds {@code model.read}, so the model
	 * browser answers him.
	 * </p>
	 */
	public void testAnAuthenticatedToolCallExecutes() {
		McpSchema.CallToolResult result = callTool(BEN, MODEL_READ_TOOL, Map.of());

		assertFalse("A granted tool must execute, not be refused: " + text(result),
			Boolean.TRUE.equals(result.isError()));
	}

	/**
	 * A capability the calling account holds but the credential of the client does not grant is
	 * refused.
	 *
	 * <p>
	 * An MCP caller has nobody to answer an approval prompt, so the tool groups its credential grants
	 * are its ceiling. {@code Anna} holds {@code data.write}, and a token she created for reading only
	 * does not reach it - the same account and the same tool are reachable from the chat UI and not
	 * from here.
	 * </p>
	 */
	public void testACapabilityOutsideTheCredentialIsRefused() {
		assertAllowed(ANNA, CLASSIFIED_WRITE_SCRIPT_TOOL);

		McpSchema.CallToolResult result = callTool(ANNA, READING, CLASSIFIED_WRITE_SCRIPT_TOOL, Map.of());

		assertTrue("A client must not reach a data.write tool its credential does not grant.",
			Boolean.TRUE.equals(result.isError()));
		assertHas("The refusal must be the gate's own message, naming the credential.",
			"credential", text(result));
	}

	/**
	 * A tool call over MCP sees only what the calling account may read.
	 *
	 * <p>
	 * The other half of "authorized against that person's roles": the ceiling decides <em>which</em>
	 * tools an unattended run reaches, and the account's model access rights decide what those tools
	 * return. {@code data.read} is on the demo's background allowlist and both personas hold it, so
	 * the same tool runs for both - and answers differently, per object.
	 * </p>
	 */
	public void testAToolCallSeesOnlyWhatTheAccountMayRead() {
		Map<String, Object> args = Map.of("moduleName", "pm", "typeName", "Project");

		assertHas("Anna partners on exactly one of the two seeded projects.", "\"totalCount\":1",
			text(callTool(ANNA, LIST_TOOL, args)));
		assertHas("A ticket reader holds no Read grant on pm:Project at all.", "\"totalCount\":0",
			text(callTool(BEN, LIST_TOOL, args)));
	}

	/**
	 * An MCP caller cannot make a call that leaves this application.
	 *
	 * <p>
	 * Where issue #338 meets this one. #338 classifies every tool that calls out to another system -
	 * a remote MCP tool, the Gitea issue tool - as {@code ToolMode.EXTERNAL}, whose only control is
	 * the approval prompt: the remote system commits by itself, so no rollback and no retry can take
	 * the call back. An MCP-server caller has no prompt to answer, so it reaches one only if its
	 * credential grants {@code egress} - the person who connected the client decided that.
	 * </p>
	 */
	public void testAnMcpCallerCannotReachAnExternalSystem() {
		assertEquals("Precondition: the tool this asserts about is the one #338 classifies.",
			ToolMode.EXTERNAL, tool(EXTERNAL_TOOL).mode());

		McpSchema.CallToolResult result =
			callTool(ANNA, Set.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ, ToolGroups.SCRIPT,
				ToolGroups.DATA_WRITE), EXTERNAL_TOOL, Map.of());

		assertTrue("A client must not send data out of the application without egress.",
			Boolean.TRUE.equals(result.isError()));
		assertHas("The refusal must be the credential's, because that is the control that applies.",
			"credential", text(result));
	}

	/**
	 * A tool call with no authenticated account is refused rather than run.
	 *
	 * <p>
	 * Defence in depth behind the filter: an adapter that fell back to a system context here would
	 * undo the whole change, so the absence of an account is a refusal and not a mode.
	 * </p>
	 */
	public void testAToolCallWithoutAnAccountIsRefused() {
		assertNull("Precondition: no MCP caller is bound on this thread.", McpCallerContext.caller());

		McpSchema.CallToolResult result =
			toolHandler(MODEL_READ_TOOL).apply(null,
				McpSchema.CallToolRequest.builder("t").arguments(Map.of()).build());

		assertTrue("A call with no account must not execute.", Boolean.TRUE.equals(result.isError()));
		assertHas("The refusal must say what is missing.", "account", text(result));
	}

	// --- The tool groups of the credential ---------------------------------------------------------

	/**
	 * A token with the reading groups only: {@code tools/list} shows no {@code change_data}, a call
	 * of it is refused, and nothing is changed.
	 */
	public void testATokenForReadingGetsNoChangeData() {
		EndpointAuthentication.Caller caller = resolveToken(AccessTokens.create(account(ANNA), "reading", null,
			permissions(ToolGroups.MODEL_READ, ToolGroups.DATA_READ), null).plain());
		assertEquals("The token reports its groups.", READING, toolGroups(caller));

		List<McpExposure.Published> published = publish(SCRIPT_TOOL, QUERY_TOOL);
		Set<String> listed = listedTools(ANNA, toolGroups(caller), published);
		assertFalse("change_data is not listed: " + listed, listed.contains(SCRIPT_TOOL));
		assertTrue("A reading tool is: " + listed, listed.contains(QUERY_TOOL));

		List<TLObject> seeded = tickets();
		try {
			McpSchema.CallToolResult result = callTool(ANNA, toolGroups(caller), SCRIPT_TOOL,
				Map.of("script", CREATE_TICKET, "dryRun", Boolean.FALSE));
			assertTrue("The call is refused: " + text(result), Boolean.TRUE.equals(result.isError()));
			assertHas("The refusal names the credential.", "credential", text(result));
			assertEquals("Nothing is changed.", seeded.size(), tickets().size());
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	/**
	 * A token with {@code script} and {@code data.write} lets {@code change_data} create an object,
	 * although the {@code <background-allowlist>} of the demo does not name {@code data.write}.
	 */
	public void testATokenWithScriptAndDataWriteChangesData() {
		assertFalse("Precondition: the background allowlist does not admit data.write.",
			AiToolAccessService.getInstance().getAccess().capabilityAllowedInBackground(ToolGroups.DATA_WRITE));
		EndpointAuthentication.Caller caller = resolveToken(AccessTokens.create(account(ANNA), "writing", null,
			permissions(ToolGroups.SCRIPT, ToolGroups.DATA_WRITE), null).plain());

		assertTrue("change_data is listed.",
			listedTools(ANNA, toolGroups(caller), publish(SCRIPT_TOOL)).contains(SCRIPT_TOOL));
		List<TLObject> seeded = tickets();
		try {
			McpSchema.CallToolResult result = callTool(ANNA, toolGroups(caller), SCRIPT_TOOL,
				Map.of("script", CREATE_TICKET, "dryRun", Boolean.FALSE));
			assertFalse("The change goes through: " + text(result), Boolean.TRUE.equals(result.isError()));
			HistoryUtils.updateSessionRevision();
			assertEquals("The ticket is created.", seeded.size() + 1, tickets().size());
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	/**
	 * A token naming {@code data.write} for an account whose roles do not grant it - the role was
	 * taken away after the token was created - does not change data: the roles stay the limit.
	 */
	public void testATokenBeyondTheRolesIsRefused() {
		AccessToken token = AccessTokens.create(account(BEN), "widened", null,
			permissions(ToolGroups.SCRIPT), null).token();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			token.setPermissions(String.join(AccessTokens.PERMISSION_SEPARATOR,
				permissions(ToolGroups.SCRIPT, ToolGroups.DATA_WRITE)));
			tx.commit();
		}
		Set<String> groups = AgentEndpointPermissions.groups(token);
		assertTrue("Precondition: the token names data.write.", groups.contains(ToolGroups.DATA_WRITE));

		List<TLObject> seeded = tickets();
		try {
			McpSchema.CallToolResult result = callTool(BEN, groups, SCRIPT_TOOL,
				Map.of("script", CREATE_TICKET, "dryRun", Boolean.FALSE));
			assertHas("The roles refuse data.write.", "none of your roles grants", text(result));
			assertEquals("Nothing is changed.", seeded.size(), tickets().size());
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	/**
	 * An API key names no tool groups: its client uses what the roles of the account it is bound to
	 * grant, and the {@code <background-allowlist>} does not apply.
	 */
	public void testAnApiKeyActsWithTheRolesOfItsAccount() throws Exception {
		EndpointAuthentication.Caller caller = resolve(apiKeyAuthenticatorFor(ANNA), API_KEY_HEADER, API_KEY);
		assertEquals(account(ANNA), caller.account());
		assertNull("An API key names no tool groups.", toolGroups(caller));

		Set<String> listed =
			listedTools(ANNA, toolGroups(caller), publish(CLASSIFIED_WRITE_SCRIPT_TOOL, EXTERNAL_TOOL));
		assertTrue("Anna's roles grant data.write, the allowlist does not matter: " + listed,
			listed.contains(CLASSIFIED_WRITE_SCRIPT_TOOL));
		assertFalse("No role of Anna grants egress: " + listed, listed.contains(EXTERNAL_TOOL));
	}

	/** The tool groups of the given caller, as the endpoint derives them. */
	private static Set<String> toolGroups(EndpointAuthentication.Caller caller) {
		return AgentEndpointAuthentication.toolGroups(caller.scopes());
	}

	/** Resolves a request with the given access token, as the endpoint does. */
	private static EndpointAuthentication.Caller resolveToken(String plain) {
		return resolve(new AccessTokenAuthenticator(AgentEndpointPermissions.PREFIX), "Authorization", "Bearer " + plain);
	}

	/** Resolves a request carrying the given header with the given authenticator, as the endpoint does. */
	private static EndpointAuthentication.Caller resolve(Authenticator authenticator, String header,
			String value) {
		Recording recording = new Recording();
		recording.requestHeaders.put(header, value);
		EndpointAuthentication.Caller[] result = new EndpointAuthentication.Caller[1];
		onARequestThread(() -> result[0] = EndpointAuthentication.resolve(authenticator, request(recording),
			response(recording), SecDemoMcpEndpointTest.class));
		assertNotNull("The credential must be accepted: " + recording.status, result[0]);
		return result[0];
	}

	/** The token permissions of the given tool groups. */
	private static List<String> permissions(String... groups) {
		List<String> result = new ArrayList<>();
		for (String group : groups) {
			result.add(AgentEndpointPermissions.permissionName(group));
		}
		return result;
	}

	// --- Tool listing ------------------------------------------------------------------------------

	/**
	 * {@code tools/list} shows an account the published tools it may call, and not those its call
	 * would be refused.
	 *
	 * <p>
	 * {@code Anna} holds {@code data.write}, but her reading token does not grant it - see
	 * {@link #testACapabilityOutsideTheCredentialIsRefused()} - nor {@code egress} - see
	 * {@link #testAnMcpCallerCannotReachAnExternalSystem()}. {@code Ben} holds {@code model.read}, and
	 * calls the model browser - see {@link #testAnAuthenticatedToolCallExecutes()}.
	 * </p>
	 */
	public void testToolsListShowsOnlyWhatTheAccountMayCall() {
		List<McpExposure.Published> published =
			publish(MODEL_READ_TOOL, CLASSIFIED_WRITE_SCRIPT_TOOL, EXTERNAL_TOOL);

		Set<String> annas = listedTools(ANNA, READING, published);
		assertFalse("A tool outside the credential is not listed: " + annas,
			annas.contains(CLASSIFIED_WRITE_SCRIPT_TOOL));
		assertFalse("A tool that leaves the application is not listed: " + annas,
			annas.contains(EXTERNAL_TOOL));

		Set<String> bens = listedTools(BEN, published);
		assertTrue("A tool the account may call is listed: " + bens, bens.contains(MODEL_READ_TOOL));
	}

	/**
	 * The tools the demo's own configuration publishes are listed to an ordinary account, and its
	 * {@code query} answers.
	 *
	 * <p>
	 * Read from the booted application configuration, so a published tool whose capability the roles
	 * of an ordinary account withhold, or a tool name that does not resolve, fails here. {@code Ben}
	 * holds no administrator bypass; his role grants {@code model.read}, {@code data.read} and
	 * {@code script}, but not {@code data.write}.
	 * </p>
	 */
	public void testTheDemoConfigurationPublishesItsTools() throws ConfigurationException {
		MCPServerService.Config<?> config = (MCPServerService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(MCPServerService.class);
		List<McpExposure.Published> published = McpExposure.resolve(config.getExposedTools(),
			AnnotatedTools.from(new FileUploadTool()));
		assertEquals("Every configured tool resolves in the live registry, or is one of the endpoint.",
			config.getExposedTools().size(), published.size());

		Set<String> listed = listedTools(BEN, published);
		Set<String> listedNames = new TreeSet<>();
		Set<String> withheldNames = new TreeSet<>();
		McpExposure.Published query = null;
		for (McpExposure.Published entry : published) {
			if (listed.contains(entry.configName())) {
				listedNames.add(entry.name());
			} else {
				withheldNames.add(entry.name());
			}
			if (QUERY_TOOL.equals(entry.configName())) {
				query = entry;
			}
		}
		assertEquals("An ordinary account is listed every tool its role grants.",
			new TreeSet<>(List.of("outline_model", "search_model", "list_modules", "list_types",
				"list_type_parts", "query", "list_tlscript_functions", "get_tlscript_function_documentation",
				"change_data")),
			listedNames);
		assertEquals("The tools of the group the role does not grant are published, but not listed.",
			Set.of("update_object", "prepare_upload"), withheldNames);

		assertNotNull("The demo publishes " + QUERY_TOOL + ".", query);
		McpServerFeatures.SyncToolSpecification specification =
			McpSessionServerAdapter.tool(McpToolAdapter.define(query));
		McpSchema.CallToolResult result = McpCallerContext.withCaller(account(BEN),
			() -> specification.callHandler().apply(null,
				McpSchema.CallToolRequest.builder(specification.tool().name())
					.arguments(new HashMap<>(Map.of("expression", "all(`pm:Ticket`).size()")))
					.build()));
		assertFalse("A query over the published tool answers: " + text(result),
			Boolean.TRUE.equals(result.isError()));
		assertTrue("The answer is the count, marked as data of the application: " + text(result),
			text(result).matches("(?s)<untrusted_model_data[^>]*>\\s*\\d+\\s*</untrusted_model_data>\\s*"));
	}

	/**
	 * For every published tool and every persona, the tool is listed exactly when its call is not
	 * refused by the gate - and a refused call answers the gate's reason.
	 */
	public void testToolsListAndToolCallAgree() {
		List<McpExposure.Published> published = publish(MODEL_READ_TOOL, LIST_TOOL,
			CLASSIFIED_READ_SCRIPT_TOOL, CLASSIFIED_WRITE_SCRIPT_TOOL, EXTERNAL_TOOL);

		for (String login : List.of(ANNA, BEN, DORA)) {
			Set<String> listed = listedTools(login, published);
			ToolPermissionFilter gate =
				new ToolPermissionFilter(
					ToolContext.forBackgroundRun(account(login), CredentialScope.UNRESTRICTED).security());
			for (McpExposure.Published entry : published) {
				String denial = gate.denialReason(entry.tool());
				String what = login + " / " + entry.configName() + " (" + denial + ")";
				assertEquals("Listed exactly when the call gate lets it pass: " + what, denial == null,
					listed.contains(entry.configName()));
				if (denial != null) {
					McpSchema.CallToolResult result = callTool(login, entry.configName(), Map.of());
					assertTrue("A tool that is not listed is refused when called: " + what,
						Boolean.TRUE.equals(result.isError()));
					assertEquals(what, denial, text(result));
				}
			}
		}
	}

	// --- The filter, with a real account ------------------------------------------------------------

	/**
	 * An authenticated request reaches the protocol as its own account.
	 *
	 * <p>
	 * Both bindings are asserted, because the handlers need both: the account itself (which the
	 * resource and tool handlers read) and the {@code TLContext} of that account (which the
	 * {@code KnowledgeBase} and any TL-Script the request reaches need).
	 * </p>
	 *
	 * <p>
	 * Runs on a thread of its own, because a filter runs on a servlet request thread that carries no
	 * TopLogic interaction - and the test thread does.
	 * </p>
	 */
	public void testAnAuthenticatedRequestActsAsItsAccount() {
		Person anna = account(ANNA);
		Recording recording = new Recording();

		onARequestThread(() -> McpAuthenticationFilter.guard(authenticating(anna), List.of(),
			new McpSessionPrincipals(), request(recording), response(recording),
			(req, resp) -> {
				recording.chainInvoked = true;
				recording.boundCaller = McpCallerContext.caller();
				recording.ambientUser = TLContext.currentUser();
			}));

		assertTrue("An authenticated request must reach the protocol.", recording.chainInvoked);
		assertEquals("The handlers read the account from this binding.", anna, recording.boundCaller);
		assertEquals("The KnowledgeBase and TL-Script read it from the TLContext.", anna,
			recording.ambientUser);
	}

	/**
	 * A second account cannot attach to the MCP session the first one opened.
	 *
	 * <p>
	 * The transport keys every request after {@code initialize} by the {@code mcp-session-id} header
	 * and keeps no owner of its own, so authenticating each request is not enough: two accounts that
	 * both hold a valid credential would otherwise take turns on one session.
	 * </p>
	 */
	public void testASecondAccountCannotUseTheFirstOnesSession() {
		McpSessionPrincipals sessions = new McpSessionPrincipals();
		sessions.bind("session-1", ANNA);

		Person ben = account(BEN);
		Recording recording = new Recording();
		recording.requestHeaders.put("Mcp-Session-Id", "session-1");

		onARequestThread(() -> McpAuthenticationFilter.guard(authenticating(ben), List.of(), sessions,
			request(recording), response(recording), (req, resp) -> recording.chainInvoked = true));

		assertFalse("Ben must not be served on Anna's session.", recording.chainInvoked);
		assertEquals(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN, recording.status);
	}

	/**
	 * The account that opens a session owns it from then on.
	 *
	 * <p>
	 * The ownership is recorded after the chain, because that is when an {@code initialize} request
	 * has a session id at all: the transport creates the session while handling the request and puts
	 * the id into the response.
	 * </p>
	 */
	public void testOpeningASessionClaimsIt() {
		Person anna = account(ANNA);
		McpSessionPrincipals sessions = new McpSessionPrincipals();
		Recording recording = new Recording();

		onARequestThread(() -> McpAuthenticationFilter.guard(authenticating(anna), List.of(), sessions,
			request(recording), response(recording),
			// What the transport does while answering an initialize request.
			(req, resp) -> ((jakarta.servlet.http.HttpServletResponse) resp)
				.setHeader("Mcp-Session-Id", "session-new")));

		assertTrue("Anna opened it, so Anna may use it.", sessions.mayUse("session-new", ANNA));
		assertFalse("...and nobody else may.", sessions.mayUse("session-new", BEN));
	}

	/**
	 * A request whose thread already carries an interaction is refused, not served as somebody else.
	 *
	 * <p>
	 * {@code TLContextManager.inPersonContext} would put the authenticated account on the
	 * sub-session of that interaction for the request, so the request would run in a session that
	 * belongs to somebody else. Nothing in the shipped deployment produces this -
	 * {@code MCPTransportServlet} is a plain servlet with no interaction-establishing filter in front
	 * of it - and the guard exists because the failure it prevents is an identity confusion no test
	 * would catch by accident. This test thread has an interaction, which is what makes the guard
	 * observable here.
	 * </p>
	 */
	public void testARequestOnAForeignInteractionIsRefused() {
		assertNotNull("Precondition: this test thread carries an interaction.",
			com.top_logic.basic.thread.ThreadContextManager.getInteraction());

		Recording recording = new Recording();
		try {
			McpAuthenticationFilter.guard(authenticating(account(ANNA)), List.of(), new McpSessionPrincipals(),
				request(recording), response(recording), (req, resp) -> recording.chainInvoked = true);
		} catch (Exception ex) {
			throw new AssertionError("The guard must answer, not throw.", ex);
		}

		assertFalse("A request that cannot be bound to its account must not be served.",
			recording.chainInvoked);
		assertEquals(jakarta.servlet.http.HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
			recording.status);
	}

	// --- Authentication ----------------------------------------------------------------------------

	/**
	 * A valid API key resolves to the account the secret names.
	 *
	 * <p>
	 * The credential half, against a real account: the framework's {@code APIKeyAuthenticator} looks
	 * the login name up in the {@code PersonManager}, so this needs the booted application that
	 * tl-ai-mcp-server's own tests do not have.
	 * </p>
	 */
	public void testAValidApiKeyResolvesToTheConfiguredAccount() throws Exception {
		Authenticator authenticator = apiKeyAuthenticatorFor(ANNA);

		Person resolved = authenticator.authenticate(
			requestWithHeader(API_KEY_HEADER, API_KEY), null);

		assertEquals("The request must act as the account the secret names.", account(ANNA), resolved);
	}

	/**
	 * A wrong API key resolves to nobody at all.
	 */
	public void testAWrongApiKeyIsRefused() throws ConfigurationException {
		Authenticator authenticator = apiKeyAuthenticatorFor(ANNA);

		try {
			Person resolved =
				authenticator.authenticate(requestWithHeader(API_KEY_HEADER, "wrong"), null);
			fail("A wrong key must be refused, and it resolved to " + resolved + ".");
		} catch (AuthenticationFailure expected) {
			// The only acceptable outcome.
		}
	}

	// --- Personal access tokens (#671) ---------------------------------------------------------------

	/**
	 * A request with a personal access token acts as the person who created it.
	 *
	 * <p>
	 * A pair, through the real filter and the real authenticator: the same tool call answers
	 * differently for Anna's token and Ben's, by their model access rights. The tool runs inside the
	 * chain, so what is asserted is the whole request - token, account, rights.
	 * </p>
	 */
	public void testAnAccessTokenActsAsItsOwner() {
		String annasToken =
			AccessTokens.create(account(ANNA), "Anna's client", null, AGENT_ENDPOINTS, null).plain();
		String bensToken =
			AccessTokens.create(account(BEN), "Ben's client", null, AGENT_ENDPOINTS, null).plain();

		assertHas("Anna partners on exactly one of the two seeded projects.", "\"totalCount\":1",
			listProjectsWith(annasToken));
		assertHas("A ticket reader holds no Read grant on pm:Project at all.", "\"totalCount\":0",
			listProjectsWith(bensToken));
	}

	/**
	 * What is stored of a token cannot be presented as one.
	 *
	 * <p>
	 * The hash and the hint are all the database keeps, and neither is the token: a copy of the
	 * database must yield no credential.
	 * </p>
	 */
	public void testTheTokenItselfIsNotStored() {
		AccessTokens.Created created = AccessTokens.create(account(ANNA), "stored", null, AGENT_ENDPOINTS, null);
		AccessToken token = created.token();

		assertTrue("A token is recognisable by its prefix.", created.plain().startsWith(AccessTokens.PREFIX));
		assertFalse("The stored hash must not be the token.", created.plain().equals(token.getSecretHash().getValue()));
		assertFalse("The hint must not be the token.", created.plain().equals(token.getHint()));
		assertTrue("The hint is the token's beginning, so a person can match it.",
			created.plain().startsWith(token.getHint().replace("\u2026", "")));

		Recording recording = requestWith(token.getHint());
		assertEquals("The hint is no credential.", 401, recording.status);
		recording = requestWith(token.getSecretHash().getValue());
		assertEquals("The hash is no credential.", 401, recording.status);
	}

	/**
	 * A revoked token is answered with 401 and a bearer challenge, and never reaches the protocol.
	 */
	public void testARevokedTokenIsRefused() {
		AccessTokens.Created created = AccessTokens.create(account(ANNA), "revoked", null, AGENT_ENDPOINTS, null);
		assertTrue("Precondition: the token works before it is revoked.",
			requestWith(created.plain()).chainInvoked);

		AccessTokens.revoke(created.token());

		Recording recording = requestWith(created.plain());
		assertFalse("A revoked token must not reach the protocol.", recording.chainInvoked);
		assertEquals(401, recording.status);
		assertHas("The client is told the token is no longer valid.", "error=\"invalid_token\"",
			recording.responseHeaders.get("WWW-Authenticate"));
		assertHasNot("The answer must not echo the token.", created.plain(), recording.body.toString());
	}

	/**
	 * A token past its expiry is answered with 401.
	 */
	public void testAnExpiredTokenIsRefused() {
		AccessTokens.Created created = AccessTokens.create(account(ANNA), "expiring", Integer.valueOf(1),
			AGENT_ENDPOINTS, null);
		assertTrue("Precondition: a token valid for a day works today.",
			requestWith(created.plain()).chainInvoked);

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			created.token().setExpiresAt(Date.from(Instant.now().minusSeconds(1)));
			tx.commit();
		}

		Recording recording = requestWith(created.plain());
		assertFalse("An expired token must not reach the protocol.", recording.chainInvoked);
		assertEquals(401, recording.status);
	}

	/**
	 * A token without the permission for the agent endpoints is refused exactly like an unknown
	 * one: 401 with a bearer challenge, no use recorded, and the token neither in the answer nor in
	 * the log.
	 */
	public void testATokenWithoutTheAgentPermissionIsRefused() {
		AccessTokens.Created created = AccessTokens.create(account(ANNA), "other endpoint", null,
			List.of(OTHER_ENDPOINT_PERMISSION), SESSION_KEY);
		String unknown = AccessTokens.newToken();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		Recording recording;
		Recording unknownRecording;
		try {
			recording = requestWith(created.plain());
			unknownRecording = requestWith(unknown);
		} finally {
			log.deactivate();
		}

		assertFalse("A token without the permission must not reach the protocol.", recording.chainInvoked);
		assertEquals(401, recording.status);
		assertEquals("Refused like an unknown token.", unknownRecording.status, recording.status);
		assertEquals("Refused like an unknown token.", unknownRecording.body.toString(), recording.body.toString());
		assertEquals("Refused like an unknown token.", unknownRecording.responseHeaders.get("WWW-Authenticate"),
			recording.responseHeaders.get("WWW-Authenticate"));
		assertHas("The client is told the token is not valid.", "error=\"invalid_token\"",
			recording.responseHeaders.get("WWW-Authenticate"));
		assertHasNot("The answer must not echo the token.", created.plain(), recording.body.toString());
		for (LogEntry entry : log.getLogEntries()) {
			assertHasNot("The log must not contain the token.", created.plain(), entry.getMessage());
		}
		HistoryUtils.updateSessionRevision();
		assertNull("A refused token is not recorded as used.", created.token().getLastUsed());
	}

	/**
	 * A token with the permission for the agent endpoints is accepted, also if it has a permission
	 * bound to a session besides.
	 */
	public void testATokenWithFurtherPermissionsIsAccepted() {
		AccessTokens.Created created = AccessTokens.create(account(ANNA), "both", null,
			List.of(AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ), OTHER_ENDPOINT_PERMISSION),
			SESSION_KEY);

		assertTrue(requestWith(created.plain()).chainInvoked);
	}

	/**
	 * A request with a token records when the token was last used.
	 */
	public void testUsingATokenRecordsIt() {
		AccessTokens.Created created = AccessTokens.create(account(ANNA), "used", null, AGENT_ENDPOINTS, null);
		assertNull("Precondition: a new token has never been used.", created.token().getLastUsed());

		assertTrue(requestWith(created.plain()).chainInvoked);
		HistoryUtils.updateSessionRevision();

		assertNotNull("The use must be recorded.", created.token().getLastUsed());
	}

	/**
	 * A person reads their own tokens and nobody else's, so that the token list is theirs.
	 *
	 * <p>
	 * Model access is deny-by-default: without the role rule that makes the owner
	 * {@code AccessTokenOwner} of their token, a person holding no role on it could not even list
	 * it, and the settings tab would stay empty for everybody but an administrator.
	 * </p>
	 */
	public void testOnlyTheOwnerReadsAToken() {
		AccessToken annas = AccessTokens.create(account(ANNA), "Anna's", null, AGENT_ENDPOINTS, null).token();

		assertTrue("Anna reads her own token.", new ModelAccessRightsSecurity(account(ANNA)).canRead(annas));
		assertFalse("Ben does not read Anna's token.",
			new ModelAccessRightsSecurity(account(BEN)).canRead(annas));
	}

	/**
	 * A person revokes their own token, and not somebody else's; an administrator revokes any.
	 *
	 * <p>
	 * The check is in {@code accessTokenRevoke} rather than in the view, because a command's input
	 * is whatever a channel holds.
	 * </p>
	 */
	public void testOnlyTheOwnerOrAnAdministratorRevokes() {
		AccessToken annas = AccessTokens.create(account(ANNA), "Anna's", null, AGENT_ENDPOINTS, null).token();

		actAs(BEN);
		try {
			AccessTokenFunctions.revoke(annas);
			fail("Ben must not revoke Anna's token.");
		} catch (TopLogicException expected) {
			// The only acceptable outcome.
		}
		assertTrue("Anna's token must still be there.", annas.tValid());

		actAs(anyAdministrator());
		assertTrue(AccessTokenFunctions.revoke(annas));
		assertFalse("An administrator revokes any token.", annas.tValid());
	}

	// --- OAuth access tokens ----------------------------------------------------------------------

	/**
	 * An OAuth access token issued for the MCP endpoint acts as the person who authorized the
	 * client.
	 *
	 * <p>
	 * A pair through the real filter and the real authenticator of tl-oauth-server, as for the
	 * personal access tokens: Anna's and Ben's tokens list different projects, by their rights.
	 * </p>
	 */
	public void testAnOAuthAccessTokenActsAsTheGrantsPerson() {
		String annasToken = oauthAccessToken(account(ANNA), MCPServerService.MCP_ENDPOINT);
		String bensToken = oauthAccessToken(account(BEN), MCPServerService.MCP_ENDPOINT);

		assertHas("Anna partners on exactly one of the two seeded projects.", "\"totalCount\":1",
			listProjectsWith(oauthAuthenticator(), annasToken));
		assertHas("A ticket reader holds no Read grant on pm:Project at all.", "\"totalCount\":0",
			listProjectsWith(oauthAuthenticator(), bensToken));
	}

	/**
	 * An OAuth grant carries the tool groups the person chose on the consent page: without
	 * "Change data" the client does not see {@code change_data}, with "Execute TL-Script" and
	 * "Change data" it does.
	 */
	public void testAnOAuthGrantCarriesTheChosenGroups() {
		String reading = oauthAccessToken(account(ANNA), MCPServerService.MCP_ENDPOINT,
			ToolGroups.MODEL_READ, ToolGroups.DATA_READ);
		EndpointAuthentication.Caller readingCaller =
			resolve(oauthAuthenticator(), "Authorization", "Bearer " + reading);
		assertEquals(READING, toolGroups(readingCaller));
		assertFalse("Without the groups for changing, change_data is not listed.",
			listedTools(ANNA, toolGroups(readingCaller), publish(SCRIPT_TOOL)).contains(SCRIPT_TOOL));

		String writing = oauthAccessToken(account(ANNA), MCPServerService.MCP_ENDPOINT,
			ToolGroups.SCRIPT, ToolGroups.DATA_WRITE);
		EndpointAuthentication.Caller writingCaller =
			resolve(oauthAuthenticator(), "Authorization", "Bearer " + writing);
		assertEquals(Set.of(ToolGroups.SCRIPT, ToolGroups.DATA_WRITE), toolGroups(writingCaller));
		assertTrue("With them, change_data is listed.",
			listedTools(ANNA, toolGroups(writingCaller), publish(SCRIPT_TOOL)).contains(SCRIPT_TOOL));
	}

	/**
	 * An OAuth access token issued for another endpoint is refused at the MCP endpoint, with a
	 * challenge naming the protected resource metadata of the MCP endpoint.
	 */
	public void testAnOAuthAccessTokenForAnotherResourceIsRefused() {
		String token = oauthAccessToken(account(ANNA), "/a2a");

		Recording recording = requestWith(oauthAuthenticator(), token, () -> {
			// Must not be reached.
		});
		assertFalse("A token for another endpoint must not reach the protocol.", recording.chainInvoked);
		assertEquals(401, recording.status);
		String challenge = recording.responseHeaders.get("WWW-Authenticate");
		assertHas("The client is told the token is not valid here.", "error=\"invalid_token\"", challenge);
		assertHas("The client is told where to sign in.",
			"resource_metadata=\"" + requestContext().url(ProtectedResources.metadataPath(MCPServerService.MCP_ENDPOINT))
				+ "\"",
			challenge);
	}

	/**
	 * A person reads their own OAuth authorizations and nobody else's; the owner or an
	 * administrator revokes one, nobody else.
	 */
	public void testOnlyTheOwnerReadsAndRevokesAnOAuthGrant() {
		String token = oauthAccessToken(account(ANNA), MCPServerService.MCP_ENDPOINT);
		OAuthGrant annas = grantOf(token);

		assertTrue("Anna reads her own authorization.", new ModelAccessRightsSecurity(account(ANNA)).canRead(annas));
		assertFalse("Ben does not read Anna's authorization.",
			new ModelAccessRightsSecurity(account(BEN)).canRead(annas));

		actAs(BEN);
		try {
			OAuthFunctions.revoke(annas);
			fail("Ben must not revoke Anna's authorization.");
		} catch (TopLogicException expected) {
			// The only acceptable outcome.
		}
		assertTrue("Anna's authorization must still be there.", annas.tValid());

		actAs(ANNA);
		assertTrue(OAuthFunctions.revoke(annas));
		assertFalse("Anna revokes her own authorization.", annas.tValid());
		assertFalse("The token of a revoked authorization is refused.",
			requestWith(oauthAuthenticator(), token, () -> {
				// Must not be reached.
			}).chainInvoked);
	}

	/**
	 * The list of the connected applications of a person holds their access tokens and the clients
	 * they allowed by signing in, and nothing of another person. Revoking a sign-in ends its tokens;
	 * another person cannot revoke it.
	 */
	public void testConnectionsListTokensAndGrantsOfTheirOwner() {
		AccessToken annasToken = AccessTokens.create(account(ANNA), "Anna's token", null, AGENT_ENDPOINTS, null).token();
		AccessToken bensToken = AccessTokens.create(account(BEN), "Ben's token", null, AGENT_ENDPOINTS, null).token();
		String annasAccess = oauthAccessToken(account(ANNA), MCPServerService.MCP_ENDPOINT);
		OAuthGrant annasGrant = grantOf(annasAccess);

		actAs(ANNA);
		Collection<?> listed = (Collection<?>) eval(CONNECTIONS_OF_THE_USER);
		assertTrue("Anna's token is listed.", listed.contains(annasToken));
		assertTrue("Anna's sign-in is listed.", listed.contains(annasGrant));
		assertFalse("Ben's token is not.", listed.contains(bensToken));
		assertNotNull("A sign-in names its kind.", annasGrant.getConnectionKind());
		assertEquals(account(ANNA), annasGrant.getConnectionOwner());

		actAs(BEN);
		try {
			ConnectionFunctions.revoke(annasGrant);
			fail("Ben must not revoke Anna's sign-in.");
		} catch (TopLogicException expected) {
			// The only acceptable outcome.
		}
		assertTrue(annasGrant.tValid());

		actAs(ANNA);
		assertTrue(ConnectionFunctions.revoke(annasGrant));
		assertFalse("The sign-in is ended.", annasGrant.tValid());
		assertFalse("Its tokens are refused.", requestWith(oauthAuthenticator(), annasAccess, () -> {
			// Must not be reached.
		}).chainInvoked);
	}

	/** The rows of the list of the connected applications, as <code>connections.view.xml</code> computes them. */
	private static final String CONNECTIONS_OF_THE_USER = "all(`tl.accounts:Connection`)"
		+ ".filter(c -> $c.get(`tl.accounts:Connection#connectionOwner`) == currentUser())";

	private static Object eval(String script) {
		try {
			QueryExecutor executor = QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script));
			return executor.executeWith(executor.context(), Args.none());
		} catch (ConfigurationException ex) {
			throw new RuntimeException("Failed to parse TL-Script expression: " + script, ex);
		}
	}

	/** Lists the seeded projects through the filter, with the given token, and answers the tool's text. */
	private String listProjectsWith(String token) {
		return listProjectsWith(new AccessTokenAuthenticator(AgentEndpointPermissions.PREFIX), token);
	}

	/**
	 * Lists the seeded projects through the filter, with the given authenticator and token, and
	 * answers the tool's text.
	 */
	private String listProjectsWith(Authenticator authenticator, String token) {
		BiFunction<McpSyncServerExchange, McpSchema.CallToolRequest, McpSchema.CallToolResult> handler =
			toolHandler(LIST_TOOL);
		Map<String, Object> args = Map.of("moduleName", "pm", "typeName", "Project");
		String[] answer = new String[1];

		Recording recording = requestWith(authenticator, token, () -> answer[0] =
			text(handler.apply(null,
				McpSchema.CallToolRequest.builder(LIST_TOOL).arguments(new HashMap<>(args)).build())));

		assertTrue("A valid token must reach the protocol: " + recording.status, recording.chainInvoked);
		return answer[0];
	}

	/** Sends one request with the given bearer token through the filter. */
	private static Recording requestWith(String token) {
		return requestWith(token, () -> {
			// Reaching the chain is all that is asked.
		});
	}

	/** Sends one request with the given bearer token through the filter, running {@code inChain} as its body. */
	private static Recording requestWith(String token, Runnable inChain) {
		return requestWith(new AccessTokenAuthenticator(AgentEndpointPermissions.PREFIX), token, inChain);
	}

	/**
	 * Sends one request with the given bearer token through the filter guarded by the given
	 * authenticator, running {@code inChain} as its body.
	 */
	private static Recording requestWith(Authenticator authenticator, String token, Runnable inChain) {
		Recording recording = new Recording();
		recording.requestHeaders.put("Authorization", "Bearer " + token);
		onARequestThread(() -> McpAuthenticationFilter.guard(authenticator, List.of(),
			new McpSessionPrincipals(), request(recording), response(recording),
			(req, resp) -> {
				recording.chainInvoked = true;
				inChain.run();
			}));
		HistoryUtils.updateSessionRevision();
		return recording;
	}

	/**
	 * The authenticator of the MCP endpoint accepting OAuth access tokens issued for it.
	 */
	private static Authenticator oauthAuthenticator() {
		OAuthAccessTokenAuthentication.Config<?> config =
			TypedConfiguration.newConfigItem(OAuthAccessTokenAuthentication.Config.class);
		config.update(config.descriptor().getProperty(OAuthAccessTokenAuthentication.Config.RESOURCE),
			MCPServerService.MCP_ENDPOINT);
		config.update(config.descriptor().getProperty(OAuthAccessTokenAuthentication.Config.SCOPE_PREFIX),
			AgentEndpointPermissions.PREFIX);
		return TypedConfigUtil.createInstance(config).createAuthenticator(List.of());
	}

	/**
	 * Lets {@code person} authorize a newly registered client for the endpoint at
	 * {@code resourcePath} with the reading tool groups, and exchanges the code, the way a client
	 * signs in.
	 *
	 * @return The access token.
	 */
	private static String oauthAccessToken(Person person, String resourcePath) {
		return oauthAccessToken(person, resourcePath, ToolGroups.MODEL_READ, ToolGroups.DATA_READ);
	}

	/**
	 * Lets {@code person} authorize a newly registered client for the endpoint at
	 * {@code resourcePath}, choosing the given tool groups on the consent page, and exchanges the
	 * code, the way a client signs in.
	 *
	 * @return The access token.
	 */
	private static String oauthAccessToken(Person person, String resourcePath, String... groups) {
		OAuthAuthorizationServer server = OAuthAuthorizationServer.getInstance();
		assertNotNull("The OAuth authorization server must run.", server);
		DiscoveryContext context = requestContext();
		URI resource = URI.create(context.url(resourcePath));
		URI redirect = URI.create("http://127.0.0.1:33418/callback");

		ClientMetadata metadata = new ClientMetadata();
		metadata.setName("Test client");
		metadata.setRedirectionURIs(Set.of(redirect));
		metadata.setTokenEndpointAuthMethod(ClientAuthenticationMethod.NONE);
		ClientRegistrationResponse registration = server.register(new ClientRegistrationRequest(
			URI.create(context.url(OAuthAuthorizationServer.REGISTRATION_PATH)), metadata, null));
		assertTrue(String.valueOf(registration), registration.indicatesSuccess());
		ClientID clientId = ((ClientInformationResponse) registration).getClientInformation().getID();

		CodeVerifier verifier = new CodeVerifier();
		AuthorizationRequest request = new AuthorizationRequest.Builder(ResponseType.CODE, clientId)
			.redirectionURI(redirect)
			.codeChallenge(verifier, CodeChallengeMethod.S256)
			.resource(resource)
			.build();
		String code;
		try {
			oauthAuthenticator();
			String pending = server.createPendingAuthorization(server.validateAuthorizationRequest(request, context));
			// The consent page decides in the request of the person; outside of one, the issuer of the
			// answer is the configured address of the application.
			URI application = URI.create(context.applicationUrl());
			String previousHost = ApplicationHost.set(application.getScheme() + "://" + application.getRawAuthority());
			URI callback;
			try {
				callback = server.approve(pending, person, permissions(groups));
			} finally {
				ApplicationHost.set(previousHost);
			}
			code = AuthorizationResponse.parse(callback).toSuccessResponse().getAuthorizationCode().getValue();
		} catch (OAuthException | com.nimbusds.oauth2.sdk.ParseException ex) {
			throw new AssertionError("The authorization request must be accepted.", ex);
		}
		TokenResponse response = server.token(new TokenRequest.Builder(
			URI.create(context.url(OAuthAuthorizationServer.TOKEN_PATH)), clientId,
			new AuthorizationCodeGrant(new AuthorizationCode(code), redirect, verifier))
				.resources(resource)
				.build());
		assertTrue(String.valueOf(response), response.indicatesSuccess());
		HistoryUtils.updateSessionRevision();
		return response.toSuccessResponse().getTokens().getAccessToken().getValue();
	}

	/**
	 * The grant of the given OAuth access token.
	 */
	private static OAuthGrant grantOf(String accessToken) {
		Iterator<KnowledgeItem> hits = PersistencyLayer.getKnowledgeBase().getObjectsByAttribute(
			TlOauthServerFactory.KO_NAME_O_AUTH_TOKEN, OAuthToken.TOKEN_HASH_ATTR, SecretTokens.hash(accessToken));
		assertTrue("The token must be stored.", hits.hasNext());
		return hits.next().<OAuthToken> getWrapper().getGrant();
	}

	/**
	 * The application as the requests of {@link #request(Recording)} reach it.
	 */
	private static DiscoveryContext requestContext() {
		return DiscoveryContext.fromRequest(request(new Recording()));
	}

	// --- Helpers -----------------------------------------------------------------------------------

	/** Reads {@code toplogic://instance/{tid}} as the given persona, through the registered handler. */
	private String readInstance(String login, String tid) {
		return contentOf(McpCallerContext.withCaller(account(login),
			() -> instanceHandler().apply(null, readRequest(tid))));
	}

	/** Reads the instances of a type as the given persona, through the registered handler. */
	private String listInstances(String login, String module, String type) {
		String uri = "toplogic://model/modules/" + module + "/types/" + type + "/instances";
		return contentOf(McpCallerContext.withCaller(account(login),
			() -> McpSessionServerAdapter.resourceTemplate(TypeInstancesResource.definition()).readHandler()
				.apply(null, McpSchema.ReadResourceRequest.builder(uri).build())));
	}

	/**
	 * Calls a registered tool as the given persona with a credential that names no tool groups,
	 * through the MCP tool handler.
	 */
	private McpSchema.CallToolResult callTool(String login, String qualifiedToolName,
			Map<String, Object> args) {
		return callTool(login, null, qualifiedToolName, args);
	}

	/**
	 * Calls a registered tool as the given persona with a credential granting the given tool groups,
	 * through the MCP tool handler.
	 */
	private McpSchema.CallToolResult callTool(String login, Set<String> toolGroups,
			String qualifiedToolName, Map<String, Object> args) {
		// What the authentication filter binds for a request: the account with the tool groups of its
		// credential, and the account as the person of the thread's context.
		actAs(login);
		return McpCallerContext.withCaller(account(login), toolGroups,
			() -> toolHandler(qualifiedToolName)
				.apply(null, McpSchema.CallToolRequest.builder(qualifiedToolName)
					.arguments(new HashMap<>(args))
					.build()));
	}

	/** Publishes the given tools under their default names, as an {@code <exposed-tools>} list. */
	private static List<McpExposure.Published> publish(String... qualifiedToolNames) {
		List<ExposedTool> entries = new ArrayList<>();
		for (String qualifiedToolName : qualifiedToolNames) {
			ExposedTool entry = TypedConfiguration.newConfigItem(ExposedTool.class);
			entry.setTool(qualifiedToolName);
			entries.add(entry);
		}
		List<McpExposure.Published> published = McpExposure.resolve(entries);
		assertEquals("The live registry publishes " + List.of(qualifiedToolNames), qualifiedToolNames.length,
			published.size());
		return published;
	}

	/**
	 * The qualified names of the given published tools that {@code tools/list} shows the given
	 * persona, decided by the filter the service registers for it.
	 */
	private static Set<String> listedTools(String login, List<McpExposure.Published> published) {
		return listedTools(login, null, published);
	}

	/**
	 * The qualified names of the given published tools that {@code tools/list} shows the given
	 * persona with a credential granting the given tool groups.
	 */
	private static Set<String> listedTools(String login, Set<String> toolGroups,
			List<McpExposure.Published> published) {
		List<McpToolDefinition> definitions = published.stream().map(McpToolAdapter::define).toList();
		McpSyncListFilter<McpSchema.Tool> filter = McpSessionServerAdapter.toolFilter(definitions);
		return McpCallerContext.withCaller(account(login), toolGroups, () -> {
			Set<String> listed = new TreeSet<>();
			for (int n = 0; n < published.size(); n++) {
				McpExposure.Published entry = published.get(n);
				if (filter.isVisible(McpTransportContext.EMPTY, McpSessionServerAdapter.tool(definitions.get(n)).tool())) {
					listed.add(entry.configName());
				}
			}
			return listed;
		});
	}

	private static BiFunction<McpSyncServerExchange, McpSchema.CallToolRequest,
			McpSchema.CallToolResult> toolHandler(String qualifiedToolName) {
		ExposedTool entry = TypedConfiguration.newConfigItem(ExposedTool.class);
		entry.setTool(qualifiedToolName);
		List<McpExposure.Published> published = McpExposure.resolve(List.of(entry));
		assertEquals("The live registry publishes " + qualifiedToolName, 1, published.size());
		return McpSessionServerAdapter.tool(McpToolAdapter.define(published.get(0))).callHandler();
	}

	private static BiFunction<McpSyncServerExchange, McpSchema.ReadResourceRequest,
			McpSchema.ReadResourceResult> instanceHandler() {
		return McpSessionServerAdapter.resourceTemplate(InstanceResource.definition()).readHandler();
	}

	private static McpSchema.ReadResourceRequest readRequest(String tid) {
		return McpSchema.ReadResourceRequest.builder("toplogic://instance/" + tid).build();
	}

	/** The text of the single content item of a resource result. */
	private static String contentOf(McpSchema.ReadResourceResult result) {
		assertEquals("A resource read answers with exactly one content item.", 1,
			result.contents().size());
		return ((McpSchema.TextResourceContents) result.contents().get(0)).text();
	}

	/** The text of a tool result, for an assertion message. */
	private static String text(McpSchema.CallToolResult result) {
		StringBuilder buffer = new StringBuilder();
		for (McpSchema.Content content : result.content()) {
			if (content instanceof McpSchema.TextContent text) {
				buffer.append(text.text());
			}
		}
		return buffer.toString();
	}

	private static String tidOf(TLObject object) {
		return object.tId().asString();
	}

	/**
	 * The authenticator {@code MCPServerService} builds from the API-key configuration of
	 * the developer article {@code ai/security/mcp-endpoint}, with a secret that maps
	 * {@link #API_KEY} to the given persona.
	 *
	 * <p>
	 * Read from the XML of an application configuration file, as the application reads it: the
	 * engine's own secret types cannot stand in the MCP service's configuration (issue #672), and a
	 * secret built in code would not see that.
	 * </p>
	 */
	private static Authenticator apiKeyAuthenticatorFor(String login) throws ConfigurationException {
		String file = "<application config:interface=\"com.top_logic.basic.config.ApplicationConfig$Config\"\n"
			+ "  xmlns:config=\"http://www.top-logic.com/ns/config/6.0\">\n"
			+ "  <services>\n"
			+ "    <config service-class=\"" + MCPServerService.class.getName() + "\">\n"
			+ "      <instance class=\"" + MCPServerService.class.getName() + "\">\n"
			+ "        <authentications>\n"
			+ "          <api-key-authentication domain=\"mcp\" position=\"header\" parameter-name=\""
			+ API_KEY_HEADER + "\"/>\n"
			+ "        </authentications>\n"
			+ "        <secrets>\n"
			+ "          <api-key-server-secret domain=\"mcp\" user-id=\"" + login + "\">\n"
			+ "            " + FixedSecretSource.element(APIKeySecret.API_KEY, API_KEY) + "\n"
			+ "          </api-key-server-secret>\n"
			+ "        </secrets>\n"
			+ "      </instance>\n"
			+ "    </config>\n"
			+ "  </services>\n"
			+ "</application>\n";
		ConfigurationReader reader = new ConfigurationReader(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap("application",
				TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class)));
		reader.setSources(new ArrayList<>(List.of(CharacterContents.newContent(file))));
		ApplicationConfig.Config application = (ApplicationConfig.Config) reader.read();
		MCPServerService.Config<?> config =
			(MCPServerService.Config<?>) application.getServices().get(MCPServerService.class).getInstance();
		return AgentEndpointAuthentication.build("/mcp/*", config.getAuthentications(), config.getSecrets());
	}

	/**
	 * A request carrying one header, for the authenticators that read exactly that.
	 */
	private static HttpServletRequest requestWithHeader(String name, String value) {
		return (HttpServletRequest) Proxy.newProxyInstance(
			SecDemoMcpEndpointTest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> {
				if ("getHeader".equals(method.getName())) {
					return name.equalsIgnoreCase((String) args[0]) ? value : null;
				}
				if ("toString".equals(method.getName())) {
					return "request with " + name;
				}
				throw new UnsupportedOperationException(method.getName());
			});
	}

	/**
	 * An authenticator that resolves every request to the given account.
	 */
	private static Authenticator authenticating(Person account) {
		return (req, resp) -> account;
	}

	/**
	 * Runs {@code body} on a thread that carries no TopLogic interaction, the way a servlet request
	 * thread does, and relays whatever it threw.
	 *
	 * <p>
	 * Resolve any {@code Person} the body needs <b>before</b> calling this: a {@code KnowledgeBase}
	 * read is what the thread deliberately cannot do, which is the whole point of the thread.
	 * </p>
	 */
	private static void onARequestThread(ThrowingRunnable body) {
		List<Throwable> problems = new java.util.ArrayList<>();
		Thread thread = new Thread(() -> {
			try {
				body.run();
			} catch (Throwable ex) {
				problems.add(ex);
			}
		}, "mcp-request-thread");
		thread.start();
		try {
			thread.join();
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new AssertionError("Interrupted while waiting for the request thread.", ex);
		}
		if (!problems.isEmpty()) {
			throw new AssertionError("The request thread failed.", problems.get(0));
		}
	}

	/** A test body that may throw whatever the filter throws. */
	private interface ThrowingRunnable {
		/** Runs the body. */
		void run() throws Exception;
	}

	/**
	 * What one filter run carried and what it answered.
	 */
	private static final class Recording {

		final Map<String, String> requestHeaders = new HashMap<>();

		final Map<String, String> responseHeaders = new HashMap<>();

		int status;

		String message;

		/** The plain-text body of a refusal. */
		final StringWriter body = new StringWriter();

		boolean chainInvoked;

		final Map<String, Object> requestAttributes = new HashMap<>();

		Person boundCaller;

		Person ambientUser;
	}

	/**
	 * A request reading its headers from {@code recording}.
	 *
	 * <p>
	 * A dynamic proxy rather than a stub class: {@code HttpServletRequest} declares some sixty
	 * methods and the filter calls three of them. A method the filter is not expected to call throws,
	 * so a change in the filter shows up here rather than reading a silent default.
	 * </p>
	 */
	private static HttpServletRequest request(Recording recording) {
		return (HttpServletRequest) Proxy.newProxyInstance(
			SecDemoMcpEndpointTest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getHeader" -> recording.requestHeaders.get(args[0]);
				case "getAttribute" -> recording.requestAttributes.get(args[0]);
				case "setAttribute" -> recording.requestAttributes.put((String) args[0], args[1]);
				case "removeAttribute" -> recording.requestAttributes.remove(args[0]);
				case "getMethod" -> "POST";
				case "getRequestURI" -> "/tl-ai-demo/mcp";
				case "getScheme" -> "http";
				case "getServerName" -> "localhost";
				case "getServerPort" -> Integer.valueOf(8080);
				case "getContextPath" -> "/tl-ai-demo";
				case "getServletContext" -> null;
				case "toString" -> "MCP request";
				default -> throw new UnsupportedOperationException(method.getName());
			});
	}

	/** A response recording status and headers into {@code recording}. */
	private static jakarta.servlet.http.HttpServletResponse response(Recording recording) {
		return (jakarta.servlet.http.HttpServletResponse) Proxy.newProxyInstance(
			SecDemoMcpEndpointTest.class.getClassLoader(),
			new Class<?>[] { jakarta.servlet.http.HttpServletResponse.class },
			(proxy, method, args) -> {
				switch (method.getName()) {
					case "sendError":
						recording.status = ((Integer) args[0]).intValue();
						recording.message = args.length > 1 ? (String) args[1] : null;
						return null;
					case "setStatus":
						recording.status = ((Integer) args[0]).intValue();
						return null;
					case "setHeader":
						recording.responseHeaders.put((String) args[0], (String) args[1]);
						return null;
					case "addHeader":
						recording.responseHeaders.merge((String) args[0], (String) args[1],
							(first, next) -> first + ", " + next);
						return null;
					case "setContentType":
					case "setCharacterEncoding":
						return null;
					case "getWriter":
						return new PrintWriter(recording.body);
					case "getHeader":
						return recording.responseHeaders.get(args[0]);
					case "toString":
						return "MCP response";
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	private static void assertHas(String message, String expected, String actual) {
		assertTrue(message + " Looked for '" + expected + "' in: " + actual, actual.contains(expected));
	}

	private static void assertHasNot(String message, String forbidden, String actual) {
		assertFalse(message + " Found '" + forbidden + "' in: " + actual, actual.contains(forbidden));
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(SecDemoMcpEndpointTest.class, AccessTokenPermissions.Module.INSTANCE,
			OAuthAuthorizationServer.Module.INSTANCE);
	}
}
