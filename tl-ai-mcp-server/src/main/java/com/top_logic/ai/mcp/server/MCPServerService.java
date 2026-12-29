/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;


import com.top_logic.ai.mcp.server.authentication.McpAuthenticationFilter;
import com.top_logic.ai.mcp.server.authentication.McpSessionPrincipals;
import com.top_logic.ai.mcp.server.completions.ModuleNameCompletion;
import com.top_logic.ai.mcp.server.discovery.McpServerCard;
import com.top_logic.ai.mcp.server.discovery.ServerCard;
import com.top_logic.ai.mcp.server.dynamic.ConfigurableResourceTemplate;
import com.top_logic.ai.mcp.server.dynamic.DynamicResource;
import com.top_logic.ai.mcp.server.publication.McpPublication;
import com.top_logic.ai.mcp.server.publication.McpSkill;
import com.top_logic.ai.mcp.server.publication.McpSkillSource;
import com.top_logic.ai.mcp.server.resources.ConfigSchemaResource;
import com.top_logic.ai.mcp.server.resources.EnumerationClassifiersResource;
import com.top_logic.ai.mcp.server.resources.InstanceResource;
import com.top_logic.ai.mcp.server.resources.ModuleTypesResource;
import com.top_logic.ai.mcp.server.resources.TypeInstancesResource;
import com.top_logic.ai.mcp.server.resources.TypePartsResource;
import com.top_logic.ai.mcp.server.resources.TypeUsagesResource;
import com.top_logic.ai.mcp.server.skills.ExposedSkill;
import com.top_logic.ai.mcp.server.skills.McpSkillExposure;
import com.top_logic.ai.mcp.server.tools.ExposedTool;
import com.top_logic.ai.mcp.server.tools.McpExposure;
import com.top_logic.ai.mcp.server.tools.McpToolAdapter;
import com.top_logic.ai.mcp.server.upload.FileUploadServlet;
import com.top_logic.ai.mcp.server.upload.FileUploadTool;
import com.top_logic.ai.mcp.server.upload.FileUploads;
import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.constraint.annotation.Bound;
import com.top_logic.basic.config.constraint.annotation.Comparision;
import com.top_logic.basic.config.constraint.annotation.ComparisonDependency;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.config.order.DisplayInherited;
import com.top_logic.basic.config.order.DisplayInherited.DisplayStrategy;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.form.values.edit.annotation.DisplayMinimized;
import com.top_logic.layout.form.values.edit.annotation.MultiLine;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.EndpointAuthentication;
import com.top_logic.service.openapi.server.authentication.accesstoken.AccessTokenAuthentication;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;
import com.top_logic.service.openapi.server.authentication.conf.EndpointSecret;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentication;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentications;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.access.AgentEndpointAuthentication;
import com.top_logic.ai.core.mcp.ReactorRuntime;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.util.Resources;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpRequestManager;
import io.modelcontextprotocol.modern.server.transport.HttpServletMcpTransport;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.server.transport.ServerHttpHeaderValidator;

/**
 * TopLogic service that provides an MCP (Model Context Protocol) server for exposing
 * application-specific APIs to AI models via HTTP transport.
 *
 * <p>
 * This service initializes an MCP server during application startup using the MCP protocol
 * over HTTP and ensures proper cleanup during shutdown. The server can be configured through
 * the TopLogic application configuration.
 * </p>
 *
 * <p>
 * The service exposes HTTP endpoints (registered in web-fragment.xml under /mcp/*) that
 * implement the MCP protocol for bidirectional communication between AI clients and the
 * TopLogic application. Two MCP servers share the endpoint, both built from the same
 * {@link McpPublication}: a session-based one for the revisions up to 2025-11-25, which a client
 * opens with {@code initialize}, and a stateless one for the revision
 * {@value McpSchema#LATEST_PROTOCOL_VERSION}, which a client starts with {@code server/discover}.
 * {@link MCPTransportServlet} dispatches a request by the header
 * {@link MCPTransportServlet#isStatelessRequest(jakarta.servlet.http.HttpServletRequest) only the
 * stateless revision sends}. {@link McpAuthenticationFilter MCP authentication filter} guards that
 * path: it authenticates every request and opens the {@code TLContext} of the account it
 * resolved, which the protocol handlers then run in.
 * </p>
 *
 * <p>
 * <b>This service is switched off in the configuration this module ships</b>, and an application
 * that switches it on has to say who may reach it: {@code /mcp/*} serves no request it cannot
 * attribute to an account, and it accepts only the {@link Config#getAuthentications()
 * authentications} the application configures. Configure none and every request is refused. See
 * the developer article {@code ai/security/mcp-endpoint}. While the service is off,
 * {@code MCPTransportServlet} answers the whole {@code /mcp/*} path with 503.
 * </p>
 *
 * <p>
 * The service uses {@link ServletContextService} to obtain the application's context path
 * at startup, ensuring that endpoint URLs sent to clients include the correct context path
 * regardless of the deployment configuration.
 * </p>
 *
 * @author Bernhard Haumacher
 */
@ServiceDependencies({
	ServletContextService.Module.class,
	ToolRegistryService.Module.class,
	AiToolAccessService.Module.class,
	TopLogicAgentDefinitions.Module.class,
	PersistencyLayer.Module.class,
	SecretStoreService.Module.class,
	SchedulerService.Module.class,
	MimeTypesModule.Module.class,
	// The server is closed before the threads of the MCP library end.
	ReactorRuntime.Module.class,
})
@ServiceCategory.Of(AICategory.class)
public class MCPServerService extends ConfiguredManagedClass<MCPServerService.Config<?>> {

	/**
	 * Path of the MCP endpoint below the context path; the servlet mapping of
	 * {@link MCPTransportServlet} in the module's {@code web-fragment.xml} must match it.
	 */
	public static final String MCP_ENDPOINT = "/mcp";

	/**
	 * The protocol revisions the stateless server of the endpoint serves.
	 *
	 * @see #getStatelessTransport()
	 */
	public static final List<String> STATELESS_PROTOCOL_VERSIONS = List.of(McpSchema.LATEST_PROTOCOL_VERSION);

	/**
	 * Configuration interface for {@link MCPServerService}.
	 */
	@DisplayOrder({
		Config.SERVER_NAME,
		Config.SERVER_VERSION,
		Config.CARD_NAME,
		Config.DESCRIPTION,
		Config.KEEP_ALIVE_INTERVAL,
		ServerAuthentications.AUTHENTICATIONS,
		Config.SECRETS,
		Config.ALLOWED_ORIGINS,
		Config.ALLOWED_HOSTS,
		Config.INSTRUCTIONS,
		Config.EXPOSED_TOOLS,
		Config.EXPOSED_SKILLS,
		Config.UPLOAD_ADDRESS_VALIDITY,
		Config.UPLOAD_FILE_VALIDITY,
		Config.DYNAMIC_RESOURCES,
	})
	@DisplayInherited(DisplayStrategy.PREPEND)
	public interface Config<I extends MCPServerService>
			extends ConfiguredManagedClass.Config<I>, ServerAuthentications {

		/**
		 * Configuration property name for server name.
		 *
		 * @see #getServerName()
		 */
		String SERVER_NAME = "server-name";

		/**
		 * Configuration property name for server version.
		 *
		 * @see #getServerVersion()
		 */
		String SERVER_VERSION = "server-version";

		/**
		 * Configuration property name for the name of the server in its server card.
		 *
		 * @see #getCardName()
		 */
		String CARD_NAME = "card-name";

		/**
		 * Configuration property name for the description of the server in its server card.
		 *
		 * @see #getDescription()
		 */
		String DESCRIPTION = "description";

		/**
		 * Configuration property name for keep-alive interval in seconds.
		 *
		 * @see #getKeepAliveInterval()
		 */
		String KEEP_ALIVE_INTERVAL = "keep-alive-interval";

		/**
		 * Configuration property name for how long a session that does not answer stays.
		 *
		 * @see #getSessionIdleTimeout()
		 */
		String SESSION_IDLE_TIMEOUT = "session-idle-timeout";

		/**
		 * Configuration property name for dynamic resources.
		 *
		 * @see #getDynamicResources()
		 */
		String DYNAMIC_RESOURCES = "dynamic-resources";

		/**
		 * Configuration property name for the secrets callers authenticate with.
		 *
		 * @see #getSecrets()
		 */
		String SECRETS = "secrets";

		/**
		 * Configuration property name for the tools the server publishes.
		 *
		 * @see #getExposedTools()
		 */
		String EXPOSED_TOOLS = "exposed-tools";

		/**
		 * Configuration property name for the skills the server publishes.
		 *
		 * @see #getExposedSkills()
		 */
		String EXPOSED_SKILLS = "exposed-skills";

		/**
		 * Configuration property name for the instructions sent to a client.
		 *
		 * @see #getInstructions()
		 */
		String INSTRUCTIONS = "instructions";

		/**
		 * Configuration property name for the origins a browser-based client may call from.
		 *
		 * @see #getAllowedOrigins()
		 */
		String ALLOWED_ORIGINS = "allowed-origins";

		/**
		 * Configuration property name for the host names the endpoint answers to.
		 *
		 * @see #getAllowedHosts()
		 */
		String ALLOWED_HOSTS = "allowed-hosts";

		/**
		 * Configuration property name for how long a client may start an upload.
		 *
		 * @see #getUploadAddressValidity()
		 */
		String UPLOAD_ADDRESS_VALIDITY = "upload-address-validity";

		/**
		 * Configuration property name for how long the tools take an uploaded file.
		 *
		 * @see #getUploadFileValidity()
		 */
		String UPLOAD_FILE_VALIDITY = "upload-file-validity";

		/**
		 * The name of the MCP server.
		 */
		@Name(SERVER_NAME)
		@StringDefault("TopLogic MCP Server")
		String getServerName();

		/**
		 * The version of the MCP server.
		 */
		@Name(SERVER_VERSION)
		@StringDefault("1.0.0")
		String getServerVersion();

		/**
		 * The name of the server in its server card, in reverse-DNS form such as
		 * {@code com.example/orders}.
		 *
		 * <p>
		 * A namespace of letters, digits, dots and hyphens, a slash, and a name that may also contain
		 * underscores. Other characters are replaced by a hyphen. Empty derives the name from the
		 * URL of the application: its host name reversed, a slash and the last segment of its context
		 * path ({@code mcp} for the root context), e.g. {@code de.haumacher.apps/ehome} for
		 * {@code https://apps.haumacher.de/ehome}.
		 * </p>
		 *
		 * @see McpServerCard
		 */
		@Name(CARD_NAME)
		@Nullable
		String getCardName();

		/**
		 * What the server offers, as its server card tells a client before it connects; at most 100
		 * characters.
		 *
		 * <p>
		 * Empty derives a description from the {@link #getServerName() server name}.
		 * </p>
		 *
		 * @see McpServerCard
		 */
		@Name(DESCRIPTION)
		@Nullable
		String getDescription();

		/**
		 * Keep-alive interval in seconds: how often every MCP session is pinged.
		 *
		 * <p>
		 * The ping keeps a client's event stream open through proxies, and finds the sessions that
		 * no client answers for any more, see {@link #getSessionIdleTimeout()}. {@code 0} switches
		 * both off.
		 * </p>
		 *
		 * <p>Default: 30 seconds</p>
		 */
		@Name(KEEP_ALIVE_INTERVAL)
		@LongDefault(30)
		long getKeepAliveInterval();

		/**
		 * How long, in seconds, a session that does not answer a ping stays after the last request
		 * that named it.
		 *
		 * <p>
		 * A client that sends its requests by {@code POST} and never opens the event stream cannot
		 * answer a ping, and most such clients never delete their session. Such a session is removed
		 * once it has not answered and no request named it for this long; its client is answered
		 * {@code 404} next and starts a new session.
		 * </p>
		 *
		 * <p>Default: 1800 seconds (30 minutes)</p>
		 */
		@Name(SESSION_IDLE_TIMEOUT)
		@LongDefault(1800)
		long getSessionIdleTimeout();

		/**
		 * List of configurable dynamic resources.
		 *
		 * <p>
		 * Each resource is configured using the polymorphic configuration pattern, allowing
		 * different implementations to provide MCP resources in different ways:
		 * </p>
		 * <ul>
		 * <li>{@link ConfigurableResourceTemplate} - Uses TL-Script expressions to compute content</li>
		 * <li>Future implementations can add other resource types (static, database-driven, etc.)</li>
		 * </ul>
		 */
		@Name(DYNAMIC_RESOURCES)
		List<PolymorphicConfiguration<? extends DynamicResource>> getDynamicResources();

		/**
		 * How a caller of the MCP endpoint proves who it is.
		 *
		 * <p>
		 * Configure at least one, or the endpoint refuses every request: it serves nothing it cannot
		 * attribute to an account. A personal access token is one a person created for their own
		 * account, an API key maps a key to a named account, and a bearer token is validated against
		 * the authorization server the deployment runs. A caller may present any one of the
		 * configured schemes.
		 * </p>
		 *
		 * <p>
		 * HTTP basic is not accepted: the service does not start with it, because it would put the
		 * password of a person into a client configuration.
		 * </p>
		 */
		@Override
		@DisplayMinimized
		Map<String, ServerAuthentication.Config<?>> getAuthentications();

		/**
		 * The secrets the configured authentications check a caller against.
		 *
		 * <p>
		 * Each secret names the domain of the authentication it belongs to. A secret must name the
		 * account the request then acts as: this endpoint never processes a request in system
		 * context, so a secret without an account is refused at request time.
		 * </p>
		 */
		@Name(SECRETS)
		@DisplayMinimized
		List<EndpointSecret> getSecrets();

		/**
		 * The tools of the application an MCP client sees and may call.
		 *
		 * <p>
		 * Nothing is published that is not listed here, so an empty list publishes no tool. An entry
		 * names a single tool - and may give it the name, title and description an external model
		 * reads - or a whole tool group. A tool that is not listed is unknown to an MCP client. A
		 * listed tool is still authorized per call against the caller's roles and the tool groups its
		 * credential grants, and a caller sees in {@code tools/list} only the listed tools it may
		 * call.
		 * </p>
		 */
		@Name(EXPOSED_TOOLS)
		@EntryTag("exposed-tool")
		List<ExposedTool> getExposedTools();

		/**
		 * The skills of the application an MCP client may read: instructions for working with the
		 * published tools.
		 *
		 * <p>
		 * Nothing is published that is not listed here. A listed skill is served as the file
		 * {@code skill://<name>/SKILL.md}, listed by the Skills extension of the MCP protocol and named
		 * in the instructions of the server. A skill is read anew for every request, so a change to it
		 * reaches the clients without a restart. A skill that uses a tool not listed in the published
		 * tools is not offered, because a client must not get instructions for a tool it does not have.
		 * Naming a skill the application does not have stops the start of the service.
		 * </p>
		 */
		@Name(EXPOSED_SKILLS)
		@EntryTag("exposed-skill")
		List<ExposedSkill> getExposedSkills();

		/**
		 * What an MCP client is told about this server when it connects.
		 *
		 * <p>
		 * Sent in the answer to {@code initialize} and to {@code server/discover}; clients put it in
		 * front of their model. Say what
		 * the application is, which published tool to use for what, and how its identifiers look.
		 * Empty sends no instructions. If skills are published, a list of them is appended, naming the
		 * file of each and asking to read it before using its tools.
		 * </p>
		 */
		@Name(INSTRUCTIONS)
		@Nullable
		@MultiLine
		String getInstructions();

		/**
		 * The origins a browser may call this endpoint from, for example
		 * {@code https://app.example.com} or {@code http://localhost:*}.
		 *
		 * <p>
		 * A request that carries an {@code Origin} header not in this list is refused with 403, which
		 * is what stops a web page from reaching the endpoint through DNS rebinding. A request without
		 * an {@code Origin} header - every command-line and desktop client - is not affected. Empty
		 * refuses every request that carries an {@code Origin}. {@code :*} matches any port.
		 * </p>
		 */
		@Name(ALLOWED_ORIGINS)
		@Format(CommaSeparatedStrings.class)
		List<String> getAllowedOrigins();

		/**
		 * The host names this endpoint answers to, for example {@code mcp.example.com} or
		 * {@code localhost:*}.
		 *
		 * <p>
		 * When set, a request whose {@code Host} header is not in this list is refused with 421.
		 * Empty checks no {@code Host}. {@code :*} matches any port.
		 * </p>
		 */
		@Name(ALLOWED_HOSTS)
		@Format(CommaSeparatedStrings.class)
		List<String> getAllowedHosts();

		/**
		 * How long after its issue a client may start sending a file to an upload address.
		 *
		 * <p>
		 * The tool {@value FileUploadTool#PREPARE_UPLOAD} issues such an address, which takes one file
		 * without any other credential.
		 * </p>
		 */
		@Name(UPLOAD_ADDRESS_VALIDITY)
		@Format(MillisFormat.class)
		@LongDefault(15 * 60 * 1000)
		@Bound(comparison = Comparision.GREATER, value = 0)
		long getUploadAddressValidity();

		/**
		 * How long the tools accept an uploaded file, counted from the issue of its upload address.
		 *
		 * <p>
		 * In this time the file can be passed to several tool calls. Afterwards it is deleted. An
		 * upload that takes longer than this is refused. The time must not be shorter than the one an
		 * upload address is valid for.
		 * </p>
		 */
		@Name(UPLOAD_FILE_VALIDITY)
		@Format(MillisFormat.class)
		@LongDefault(60 * 60 * 1000)
		@ComparisonDependency(comparison = Comparision.GREATER_OR_EQUAL, other = @Ref(UPLOAD_ADDRESS_VALIDITY))
		long getUploadFileValidity();
	}

	private static volatile MCPServerService _instance;

	private McpSyncServer _mcpServer;

	private HttpServletStreamableServerTransportProvider _transportProvider;

	private io.modelcontextprotocol.modern.server.McpServer _statelessServer;

	private HttpServletMcpTransport _statelessTransport;

	private Authenticator _authenticator;

	private List<EndpointCredential> _credentials = List.of();

	private List<String> _publishedTools = List.of();

	private List<String> _publishedSkills = List.of();

	private final McpSessionPrincipals _sessionPrincipals = new McpSessionPrincipals();

	private McpSessionKeeper _sessionKeeper;

	private final FileUploads _fileUploads;

	/**
	 * Creates a new {@link MCPServerService} from configuration.
	 *
	 * @param context
	 *        The instantiation context for error reporting.
	 * @param config
	 *        The service configuration.
	 */
	public MCPServerService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_fileUploads = new FileUploads(config.getUploadAddressValidity(), config.getUploadFileValidity());
	}

	/**
	 * Returns the singleton instance of the MCP server service.
	 *
	 * @return The service instance, or {@code null} if not yet started.
	 */
	public static MCPServerService getInstance() {
		return _instance;
	}

	/**
	 * Returns the HTTP transport provider of the session-based protocol revisions, for delegating
	 * servlet requests.
	 *
	 * @return The transport provider, or {@code null} if the service is not started.
	 */
	public HttpServletStreamableServerTransportProvider getTransportProvider() {
		return _transportProvider;
	}

	/**
	 * Returns the HTTP transport of the stateless protocol revisions
	 * ({@link #STATELESS_PROTOCOL_VERSIONS}), for delegating servlet requests.
	 *
	 * @return The transport, or {@code null} if the service is not started.
	 */
	public HttpServletMcpTransport getStatelessTransport() {
		return _statelessTransport;
	}

	/**
	 * How a request to {@code /mcp/*} is authenticated.
	 *
	 * <p>
	 * Built once at start-up from {@link Config#getAuthentications()} and
	 * {@link Config#getSecrets()}. Refuses everything when the application configured no
	 * authentication - see {@link EndpointAuthentication}.
	 * </p>
	 *
	 * @return The authenticator, never <code>null</code> while the service is started.
	 */
	public Authenticator getAuthenticator() {
		return _authenticator;
	}

	/**
	 * How a client presents the credentials the configured {@link Config#getAuthentications()
	 * authentications} accept.
	 *
	 * @see EndpointAuthentication#credentials(Map)
	 */
	public List<EndpointCredential> getCredentials() {
		return _credentials;
	}

	/**
	 * Whether the configured {@link Config#getAuthentications() authentications} accept a personal
	 * access token.
	 */
	public boolean acceptsAccessTokens() {
		return AccessTokenAuthentication.isAccepted(getConfig().getAuthentications().values());
	}

	/**
	 * The {@link McpServerCard server card} of this server, in the language of
	 * {@link Resources#getLogInstance()}, the language of the messages of the authentications.
	 *
	 * @param context
	 *        The URLs of the application, as the requesting client reaches it.
	 */
	public ServerCard getServerCard(DiscoveryContext context) {
		return McpServerCard.create(getConfig(), _credentials, context, Resources.getLogInstance());
	}

	/**
	 * Which account opened which MCP session.
	 *
	 * @see McpSessionPrincipals
	 */
	public McpSessionPrincipals getSessionPrincipals() {
		return _sessionPrincipals;
	}

	/**
	 * The addresses the clients of the endpoint upload files to.
	 *
	 * @see FileUploadServlet
	 */
	public FileUploads getFileUploads() {
		return _fileUploads;
	}

	/**
	 * Notes that a request named the given MCP session, or opened it.
	 *
	 * @param sessionId
	 *        The {@code mcp-session-id} of the request or of its answer; <code>null</code> is ignored.
	 *
	 * @see McpSessionKeeper
	 */
	void noteSessionRequest(String sessionId) {
		McpSessionKeeper keeper = _sessionKeeper;
		if (keeper != null) {
			keeper.noteRequest(sessionId);
		}
	}

	@Override
	protected void startUp() {
		super.startUp();

		try {
			// Register singleton instance
			_instance = this;

			Config<?> config = getConfig();

			_authenticator =
				AgentEndpointAuthentication.build(MCP_ENDPOINT + "/*", config.getAuthentications(), config.getSecrets());
			_credentials = EndpointAuthentication.credentials(config.getAuthentications());

			// Create HTTP transport provider
			// Note: A statically registered servlet (MCPTransportServlet) delegates requests
			// to this transport provider, so no dynamic servlet registration is needed.
			_transportProvider = createTransport(config);

			// Initialize the transport provider
			jakarta.servlet.ServletContext servletContext = ServletContextService.getInstance().getServletContext();
			try {
				_transportProvider.init(new ServletConfigAdapter(servletContext));
			} catch (ServletException ex) {
				throw new RuntimeException("Failed to initialize MCP transport provider: " + ex.getMessage(), ex);
			}

			// Publish what the application configured, for the servers of all protocol revisions.
			McpPublication publication = new McpPublication();
			configurePublication(publication);

			if (config.getKeepAliveInterval() > 0) {
				_sessionKeeper = McpSessionKeeper.attach(_transportProvider,
					Duration.ofSeconds(config.getSessionIdleTimeout()), _sessionPrincipals, System::currentTimeMillis);
				if (_sessionKeeper != null) {
					_sessionKeeper.start(Duration.ofSeconds(config.getKeepAliveInterval()));
				}
			}

			var builder = createServer(_transportProvider, config);
			McpSessionServerAdapter.install(publication, builder);
			_mcpServer = builder.build();

			_statelessServer =
				McpStatelessServerAdapter.install(publication, createStatelessServer(config)).build();
			_statelessTransport = createStatelessTransport(_statelessServer, config);
			try {
				_statelessTransport.init(new ServletConfigAdapter(servletContext));
			} catch (ServletException ex) {
				throw new RuntimeException("Failed to initialize MCP transport: " + ex.getMessage(), ex);
			}

			reportEndpointExposure();

		} catch (RuntimeException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new RuntimeException("Failed to start MCP server: " + ex.getMessage(), ex);
		}
	}

	/**
	 * The HTTP transport of the session-based protocol revisions for the given configuration.
	 *
	 * <p>
	 * It refuses a request from a foreign {@link Config#getAllowedOrigins() origin} or to a foreign
	 * {@link Config#getAllowedHosts() host} before it reads the request, see
	 * {@link #securityValidator(Config)}.
	 * </p>
	 */
	static HttpServletStreamableServerTransportProvider createTransport(Config<?> config) {
		return HttpServletStreamableServerTransportProvider.builder()
			.jsonMapper(McpJsonDefaults.getMapper())
			.mcpEndpoint(MCP_ENDPOINT)
			// Neither keep-alive nor session sweep of the SDK's: its sweep removes a session from the
			// transport without telling anybody, so McpSessionPrincipals would keep its owner
			// forever. McpSessionKeeper pings, removes idle sessions and releases their owners.
			.sessionSweepInterval(null)
			.httpHeaderValidator(securityValidator(config))
			.build();
	}

	/**
	 * The HTTP transport of the stateless protocol revisions ({@link #STATELESS_PROTOCOL_VERSIONS})
	 * for the given server and configuration.
	 *
	 * <p>
	 * It refuses a request from a foreign {@link Config#getAllowedOrigins() origin} or to a foreign
	 * {@link Config#getAllowedHosts() host} before it reads the request, as the session-based
	 * transport does, and hands every request the caller the authentication filter bound, see
	 * {@link McpStatelessServerAdapter#transportContext(jakarta.servlet.http.HttpServletRequest)}.
	 * </p>
	 */
	static HttpServletMcpTransport createStatelessTransport(McpRequestManager server, Config<?> config) {
		return HttpServletMcpTransport.builder(server)
			.jsonMapper(McpJsonDefaults.getMapper())
			.endpoint(MCP_ENDPOINT)
			.contextExtractor(McpStatelessServerAdapter::transportContext)
			.httpHeaderValidator(securityValidator(config))
			.build();
	}

	/**
	 * The check of the browser origin and the host name of a request, as configured.
	 *
	 * <p>
	 * Every transport of the endpoint uses it, so a protocol revision is no way around it.
	 * </p>
	 *
	 * @see Config#getAllowedOrigins()
	 * @see Config#getAllowedHosts()
	 */
	static ServerHttpHeaderValidator securityValidator(Config<?> config) {
		return DefaultServerTransportSecurityValidator.builder()
			.allowedOrigins(config.getAllowedOrigins())
			.allowedHosts(config.getAllowedHosts())
			.build();
	}

	/**
	 * The MCP server of the session-based protocol revisions on the given transport, with the server
	 * information of the given configuration and nothing published yet.
	 *
	 * <p>
	 * The instructions are part of what is published, see {@link McpPublication#getInstructions()}.
	 * </p>
	 */
	static McpServer.SyncSpecification<?> createServer(
			HttpServletStreamableServerTransportProvider transport, Config<?> config) {
		// immediateExecution(true) keeps every protocol handler on the servlet request thread
		// instead of offloading it to Schedulers.boundedElastic(). That is what lets
		// McpAuthenticationFilter establish the caller's TLContext for the whole request: the
		// transport blocks the request thread while the handler runs, so the handler sees the
		// context the filter opened. Without it the handlers would run on a pooled thread with
		// no interaction and no account, and every read would have to be refused.
		return McpServer.sync(transport)
			.immediateExecution(true)
			.serverInfo(config.getServerName(), config.getServerVersion());
	}

	/**
	 * The MCP server of the stateless protocol revisions ({@link #STATELESS_PROTOCOL_VERSIONS}),
	 * with the server information of the given configuration and nothing published yet.
	 *
	 * <p>
	 * The instructions are part of what is published, see {@link McpPublication#getInstructions()}.
	 * </p>
	 */
	static io.modelcontextprotocol.modern.server.McpServer.Builder createStatelessServer(Config<?> config) {
		return io.modelcontextprotocol.modern.server.McpServer.builder()
			.jsonMapper(McpJsonDefaults.getMapper())
			.supportedVersions(STATELESS_PROTOCOL_VERSIONS)
			.serverInfo(McpSchema.Implementation.builder(config.getServerName(), config.getServerVersion()).build());
	}

	/**
	 * The configured {@link Config#getInstructions() instructions}, <code>null</code> for none.
	 */
	static String instructions(Config<?> config) {
		String instructions = StringServices.nonEmpty(config.getInstructions());
		return instructions == null ? null : instructions.strip();
	}

	/**
	 * States in the boot log what enabling this endpoint published.
	 *
	 * <p>
	 * A statement at every boot rather than a line in a document, because it is a property of the
	 * running deployment: what {@code /mcp/*} serves, and to whom, follows from the authentications
	 * this application configured, and reaching this method means an administrator switched the
	 * module on - it is {@code false} in this module's own configuration.
	 * </p>
	 */
	private void reportEndpointExposure() {
		int schemes = getConfig().getAuthentications().size();
		if (schemes == 0) {
			Logger.warn("MCP server started on " + MCP_ENDPOINT + "/* with NO authentication"
				+ " configured, so it refuses every request with 503. The endpoint serves nothing it"
				+ " cannot attribute to an account. Configure <authentications> and <secrets> on"
				+ " MCPServerService to make it usable - see the developer article ai/security/mcp-endpoint.",
				MCPServerService.class);
			return;
		}

		Logger.info("MCP server started on " + MCP_ENDPOINT + "/* for the protocol revisions "
			+ _transportProvider.protocolVersions() + " (sessions opened by initialize) and "
			+ STATELESS_PROTOCOL_VERSIONS + " (stateless, server/discover) with "
			+ getConfig().getAuthentications().keySet() + " as accepted authentication(s), publishing "
			+ (_publishedTools.isEmpty() ? "no tool" : "the tools " + _publishedTools)
			+ (_publishedSkills.isEmpty() ? "" : ", the skills " + _publishedSkills)
			+ " and accepting the browser origins " + getConfig().getAllowedOrigins() + ". Every"
			+ " request is authenticated and acts as the account it authenticated: resource reads are"
			+ " filtered by that account's model access rights, and tool calls are authorized against"
			+ " its roles, bounded by the tool groups its credential grants because an MCP caller has no"
			+ " human to answer an approval prompt. tools/list shows a caller only the published tools it may"
			+ " call. See the developer article ai/security/mcp-endpoint.",
			MCPServerService.class);
	}

	/**
	 * Describes what the MCP endpoint publishes: its instructions, tools, skills, resources and
	 * completions.
	 *
	 * <p>
	 * Override or extend this method to publish custom MCP capabilities for your application. The
	 * {@link McpPublication} is independent of the protocol revision, so what is added here is
	 * served to every client.
	 * </p>
	 *
	 * <p>
	 * Default implementation publishes resources for TopLogic model exploration:
	 * </p>
	 * <ul>
	 * <li>{@link InstanceResource} - Retrieves detailed information about a specific instance by its TID</li>
	 * <li>{@link TypeInstancesResource} - Retrieves all instances of a specific type</li>
	 * <li>{@link ModuleTypesResource} - Lists types within a specific module (dynamic resource template)</li>
	 * <li>{@link TypePartsResource} - Lists parts within a specific type (dynamic resource template)</li>
	 * <li>{@link EnumerationClassifiersResource} - Lists classifiers within an enumeration (dynamic resource template)</li>
	 * <li>{@link TypeUsagesResource} - Finds usages of a specific type (dynamic resource template)</li>
	 * <li>{@link ConfigSchemaResource} - JSON schemas of configuration interfaces</li>
	 * <li>{@link ModuleNameCompletion} - Provides completions for module name parameters</li>
	 * </ul>
	 *
	 * <p>
	 * The tools are the ones {@link Config#getExposedTools()} publishes from the
	 * {@link ToolRegistryService} and the {@link #endpointTools() tools of the endpoint itself}, adapted
	 * by the {@link McpToolAdapter}. The skills are the ones
	 * {@link Config#getExposedSkills()} publishes, see {@link McpSkillExposure}; the instructions are
	 * the {@link Config#getInstructions() configured} ones.
	 * </p>
	 *
	 * <p>
	 * Additionally publishes the {@link Config#getDynamicResources() dynamic resources} of the
	 * service configuration.
	 * </p>
	 *
	 * @param publication
	 *        The description of the endpoint to extend.
	 */
	protected void configurePublication(McpPublication publication) {
		publication.setInstructions(instructions(getConfig()));

		publication.addResourceTemplate(InstanceResource.definition());
		publication.addResourceTemplate(TypeInstancesResource.definition());
		publication.addResourceTemplate(ModuleTypesResource.definition());
		publication.addResourceTemplate(TypePartsResource.definition());
		publication.addResourceTemplate(EnumerationClassifiersResource.definition());
		publication.addResourceTemplate(TypeUsagesResource.definition());
		publication.addResourceTemplate(ConfigSchemaResource.definition());

		publication.addCompletion(ModuleNameCompletion.definition());

		InstantiationContext context = new com.top_logic.basic.config.DefaultInstantiationContext(getClass());
		for (PolymorphicConfiguration<? extends DynamicResource> resourceConfig : getConfig().getDynamicResources()) {
			DynamicResource resource = context.getInstance(resourceConfig);
			publication.addResourceTemplate(resource.createDefinition());
		}

		List<McpExposure.Published> tools = McpExposure.resolve(getConfig().getExposedTools(), endpointTools());
		_publishedTools = publishTools(publication, tools);
		_publishedSkills = publishSkills(publication, getConfig().getExposedSkills(), tools);
	}

	/**
	 * The tools that exist for the clients of this endpoint only: the agents of the application can
	 * neither see nor call them.
	 *
	 * <p>
	 * Like every other tool, they are published only if {@link Config#getExposedTools()} names them.
	 * </p>
	 */
	private List<Tool> endpointTools() {
		return AnnotatedTools.from(new FileUploadTool());
	}

	/**
	 * Publishes the given skills of the application, for the given published tools.
	 *
	 * @return The names the skills are announced under.
	 * @throws IllegalArgumentException
	 *         If the configuration of the skills is inconsistent, see
	 *         {@link McpSkillExposure#resolve(List, List, McpSkillExposure.SkillLookup)}.
	 */
	static List<String> publishSkills(McpPublication publication, List<? extends ExposedSkill> entries,
			List<McpExposure.Published> tools) {
		if (entries.isEmpty()) {
			return List.of();
		}
		McpSkillSource skills = McpSkillExposure.resolve(entries, tools);
		publication.setSkills(skills);
		List<String> published = new ArrayList<>();
		for (McpSkill skill : skills.announced()) {
			published.add(skill.name());
		}
		return published;
	}

	/**
	 * Publishes the given tools, and only those.
	 *
	 * <p>
	 * A tool that is not published here is an unknown tool to every MCP client. Of the published
	 * ones, {@code tools/list} shows a caller only those it may call, see
	 * {@link McpToolAdapter#define(McpExposure.Published)}.
	 * </p>
	 *
	 * @return The names the tools are published under.
	 */
	static List<String> publishTools(McpPublication publication, List<McpExposure.Published> publishedTools) {
		List<String> published = new ArrayList<>();
		for (McpExposure.Published tool : publishedTools) {
			publication.addTool(McpToolAdapter.define(tool));
			published.add(tool.name());
		}
		return published;
	}

	@Override
	protected void shutDown() {
		try {
			// Unregister singleton instance
			_instance = null;
			_authenticator = null;
			_credentials = List.of();

			// The transport is destroyed below, so every MCP session it held is gone; keeping their
			// owners would leave a restarted service deciding about sessions that no longer exist.
			_sessionPrincipals.clear();
			if (_sessionKeeper != null) {
				_sessionKeeper.stop();
				_sessionKeeper = null;
			}

			// Clean up MCP server resources
			if (_mcpServer != null) {
				try {
					_mcpServer.close();
				} catch (Exception ex) {
					// Log but don't fail shutdown
					System.err.println("Error closing MCP server: " + ex.getMessage());
				}
				_mcpServer = null;
			}

			// Clean up transport provider
			if (_transportProvider != null) {
				try {
					_transportProvider.destroy();
				} catch (Exception ex) {
					// Log but don't fail shutdown
					System.err.println("Error destroying MCP transport provider: " + ex.getMessage());
				}
				_transportProvider = null;
			}

			if (_statelessTransport != null) {
				try {
					_statelessTransport.destroy();
				} catch (Exception ex) {
					// Log but don't fail shutdown
					System.err.println("Error destroying MCP transport: " + ex.getMessage());
				}
				_statelessTransport = null;
			}
			_statelessServer = null;
		} finally {
			super.shutDown();
		}
	}

	/**
	 * Simple ServletConfig adapter for initializing the MCP transport servlet.
	 */
	private static class ServletConfigAdapter implements ServletConfig {

		private ServletContext _servletContext;

		/**
		 * Creates a {@link ServletConfigAdapter}.
		 */
		public ServletConfigAdapter(ServletContext servletContext) {
			_servletContext = servletContext;
		}

		@Override
		public String getServletName() {
			return "MCPServerTransport";
		}

		@Override
		public jakarta.servlet.ServletContext getServletContext() {
			return _servletContext;
		}

		@Override
		public String getInitParameter(String name) {
			return null;
		}

		@Override
		public java.util.Enumeration<String> getInitParameterNames() {
			return java.util.Collections.emptyEnumeration();
		}
	}

	/**
	 * Module for {@link MCPServerService}.
	 */
	public static final class Module extends TypedRuntimeModule<MCPServerService> {

		/**
		 * Singleton {@link MCPServerService.Module} instance.
		 */
		public static final MCPServerService.Module INSTANCE = new MCPServerService.Module();

		private Module() {
			// Singleton constructor
		}

		@Override
		public Class<MCPServerService> getImplementation() {
			return MCPServerService.class;
		}
	}
}
