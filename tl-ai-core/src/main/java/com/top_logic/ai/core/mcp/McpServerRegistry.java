/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonWriter;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.values.edit.annotation.Inline;
import com.top_logic.service.signin.OAuthSignIn;
import com.top_logic.service.signin.PersonalService;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.SignIn;
import com.top_logic.service.signin.SignInRequiredException;
import com.top_logic.util.error.TopLogicException;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * Service managing connections to external MCP servers.
 *
 * <p>
 * Configured via XML with named MCP server entries. A server for all persons is connected at
 * startup, and its tools are discovered via the MCP tools/list call. A server in the context of
 * the person, an HTTP server with a sign-in, is not connected at startup: each person who needs it
 * gets a connection of their own, which carries the sign-in of this person only. Agents reference
 * servers by name via their {@code mcpServers} attribute; {@link com.top_logic.ai.core.agent.AgentFactory}
 * pulls the server's tools into the agent's {@link com.top_logic.ai.core.tools.ToolCatalog}.
 * </p>
 *
 * @see McpTool
 * @see McpClientConnection
 * @see HttpMcpTransport.Config#getSignIn()
 */
@ServiceDependencies({
	SecretStoreService.Module.class,
	ServiceSignInService.Module.class,
	// The connections are closed before the threads of the MCP library end.
	ReactorRuntime.Module.class,
})
@ServiceCategory.Of(AICategory.class)
public class McpServerRegistry extends ConfiguredManagedClass<McpServerRegistry.Config<?>> {

	/**
	 * Configuration for {@link McpServerRegistry}.
	 */
	public interface Config<I extends McpServerRegistry> extends ConfiguredManagedClass.Config<I> {

		/** Configuration property name for {@link #getMcpServers()}. */
		String MCP_SERVERS = "servers";

		/** Configuration property name for {@link #getMaxUserConnections()}. */
		String MAX_USER_CONNECTIONS = "max-user-connections";

		/** Configuration property name for {@link #getUserConnectionIdleSeconds()}. */
		String USER_CONNECTION_IDLE_SECONDS = "user-connection-idle-seconds";

		/**
		 * Map of named MCP server configurations.
		 *
		 * @see McpServerConfig
		 */
		@Name(MCP_SERVERS)
		@Key(McpServerConfig.NAME_ATTRIBUTE)
		@EntryTag("server")
		Map<String, McpServerConfig> getMcpServers();

		/**
		 * The highest number of open connections to MCP servers in the context of the person, over
		 * all persons and servers.
		 *
		 * <p>
		 * Each person has a connection of their own to such a server. When all connections are
		 * open, the one that was not used for the longest time closes for a new one. When all of
		 * them are in use right now, the new one is refused.
		 * </p>
		 */
		@Name(MAX_USER_CONNECTIONS)
		@Hidden
		@IntDefault(100)
		@Constraint(Positive.class)
		int getMaxUserConnections();

		/**
		 * The time in seconds after which a connection of a person to an MCP server in the
		 * context of the person closes when nobody used it.
		 */
		@Name(USER_CONNECTION_IDLE_SECONDS)
		@Hidden
		@IntDefault(300)
		@Constraint(Positive.class)
		int getUserConnectionIdleSeconds();
	}

	/**
	 * Configuration for a single MCP server.
	 */
	public interface McpServerConfig extends NamedConfigMandatory {

		/** Configuration property name for {@link #getTransport()}. */
		String TRANSPORT = "transport";

		/** Configuration property name for {@link #getToolTimeoutSeconds()}. */
		String TOOL_TIMEOUT_SECONDS = "tool-timeout-seconds";

		/**
		 * Transport configuration (stdio or HTTP).
		 *
		 * <p>
		 * The service editor shows the fields of the transport directly in the entry of the server.
		 * </p>
		 *
		 * @see StdioMcpTransport
		 * @see HttpMcpTransport
		 */
		@Name(TRANSPORT)
		@ImplementationClassDefault(HttpMcpTransport.class)
		@ItemDefault(HttpMcpTransport.class)
		@NonNullable
		@Inline
		PolymorphicConfiguration<? extends McpTransportConfig> getTransport();

		/**
		 * Timeout in seconds for individual tool calls.
		 */
		@Name(TOOL_TIMEOUT_SECONDS)
		@Hidden
		@IntDefault(60)
		int getToolTimeoutSeconds();
	}

	private final InstantiationContext _context;

	/** The connections of the servers for all persons, connected at startup. */
	private final Map<String, McpClientConnection> _connections = new HashMap<>();

	/** The servers in the context of the person, by name. */
	private final Map<String, McpUserContextServer> _userContextServers = new LinkedHashMap<>();

	/** The names of the servers whose sign-in is not set up, see {@link #isSetUp(String)}. */
	private final Set<String> _notSetUp = new HashSet<>();

	private final McpUserConnectionPool _userConnections;

	/** Creates a {@link McpServerRegistry}. */
	public McpServerRegistry(InstantiationContext context, Config<?> config) {
		super(context, config);
		_context = context;
		_userConnections =
			new McpUserConnectionPool(config.getMaxUserConnections(), config.getUserConnectionIdleSeconds());

		// Such a server does not connect at startup, so creating its transport is all that happens
		// at startup: a configuration error stops the start.
		for (McpServerConfig serverConfig : config.getMcpServers().values()) {
			if (serverConfig.getTransport() instanceof HttpMcpTransport.Config http
				&& HttpMcpTransport.isUserContext(http)) {
				HttpMcpTransport transport = (HttpMcpTransport) context.getInstance(serverConfig.getTransport());
				if (transport != null && !transport.signIn().isSetUp()) {
					Logger.info("MCP server '" + serverConfig.getName() + "' is left out, because its sign-in has no "
						+ OAuthSignIn.Config.CLIENT_ID + ".", McpServerRegistry.class);
					_notSetUp.add(serverConfig.getName());
				} else if (transport != null) {
					_userContextServers.put(serverConfig.getName(),
						new McpUserContextServer(serverConfig.getName(), transport, serverConfig.getToolTimeoutSeconds(),
							_userConnections));
				}
			}
		}
	}

	@Override
	protected void startUp() {
		super.startUp();

		registerServices();
		for (Map.Entry<String, McpServerConfig> entry : getConfig().getMcpServers().entrySet()) {
			String serverName = entry.getKey();
			if (_userContextServers.containsKey(serverName) || !isSetUp(serverName)) {
				continue;
			}
			McpServerConfig serverConfig = entry.getValue();

			try {
				McpTransportConfig transportConfig = _context.getInstance(serverConfig.getTransport());
				McpClientConnection connection =
					new McpClientConnection(serverName, transportConfig, serverConfig.getToolTimeoutSeconds());
				connection.connect();
				_connections.put(serverName, connection);
			} catch (Exception e) {
				Logger.error("Failed to connect to MCP server '" + serverName + "': "
					+ e.getMessage(), e, McpServerRegistry.class);
			}
		}

		if (!_userContextServers.isEmpty()) {
			_userConnections.start();
		}
	}

	/**
	 * Offers the servers in the context of the person as services at which a person signs in.
	 */
	private void registerServices() {
		if (_userContextServers.isEmpty()) {
			return;
		}
		ServiceSignInService signIns = ServiceSignInService.getInstance();
		List<McpUserContextServer> registered = new ArrayList<>();
		try {
			for (McpUserContextServer server : _userContextServers.values()) {
				signIns.register(server);
				registered.add(server);
			}
		} catch (RuntimeException | Error ex) {
			// The start fails, so nothing removes the services later.
			registered.forEach(signIns::unregister);
			throw ex;
		}
	}

	@Override
	protected void shutDown() {
		for (McpUserContextServer server : _userContextServers.values()) {
			ServiceSignInService.getInstance().unregister(server);
		}
		_userConnections.stop();
		for (Map.Entry<String, McpClientConnection> entry : _connections.entrySet()) {
			try {
				entry.getValue().close();
			} catch (Exception e) {
				Logger.warn("Error closing MCP server '" + entry.getKey() + "': "
					+ e.getMessage(), McpServerRegistry.class);
			}
		}
		_connections.clear();

		super.shutDown();
	}

	/**
	 * Returns the names of all MCP servers an agent can use: the servers for all persons that
	 * connected successfully, and all servers in the context of the person, which connect for each
	 * person when needed.
	 */
	public Set<String> getServerNames() {
		Set<String> result = new LinkedHashSet<>(_connections.keySet());
		result.addAll(_userContextServers.keySet());
		return Collections.unmodifiableSet(result);
	}

	/**
	 * Returns the names of all MCP servers declared in configuration, whether connected or not, also
	 * those that are not {@link #isSetUp(String) set up}.
	 */
	public Set<String> getConfiguredServerNames() {
		return Collections.unmodifiableSet(getConfig().getMcpServers().keySet());
	}

	/**
	 * Whether the configuration of the named server is complete.
	 *
	 * <p>
	 * A server whose sign-in has a {@link OAuthSignIn.Config#getClientAuthentication() client
	 * authentication} but no {@link OAuthSignIn.Config#getClientId() client ID} is left out: no agent
	 * gets its tools. So a shipped configuration can declare a server that an application switches on
	 * with the variable of its client ID.
	 * </p>
	 */
	public boolean isSetUp(String serverName) {
		return !_notSetUp.contains(serverName);
	}

	/**
	 * Whether the named server currently has an open connection for all persons. A server in the
	 * context of the person has none, see {@link #isUserContext(String)}.
	 */
	public boolean isConnected(String serverName) {
		McpClientConnection connection = _connections.get(serverName);
		return connection != null && connection.isConnected();
	}

	/**
	 * Whether the named server runs in the context of the person: each request carries the
	 * sign-in of the person the agent works for.
	 *
	 * @see HttpMcpTransport.Config#getSignIn()
	 */
	public boolean isUserContext(String serverName) {
		return _userContextServers.containsKey(serverName);
	}

	/**
	 * How a person signs in at the named server.
	 *
	 * @return The sign-in, <code>null</code> for a server that does not run in the context of the
	 *         person.
	 */
	public SignIn<?> getSignIn(String serverName) {
		McpUserContextServer server = _userContextServers.get(serverName);
		return server == null ? null : server.signIn();
	}

	/**
	 * The named server as a service at which a person signs in.
	 *
	 * @return <code>null</code> for a server that does not run in the context of the person.
	 */
	public PersonalService getService(String serverName) {
		return _userContextServers.get(serverName);
	}

	/**
	 * What a person calls the named server: the {@link SignIn.Config#getLabel() label} of its
	 * sign-in, else its name.
	 */
	public ResKey getLabel(String serverName) {
		McpUserContextServer server = _userContextServers.get(serverName);
		return server == null ? ResKey.text(serverName) : server.label();
	}

	/**
	 * Whether the given person may use the named server in the context of the person: the server
	 * takes no sign-in, or the person has a usable one there (stored, and it can be decrypted).
	 * Whether the server accepts it shows only on the next call.
	 *
	 * @return <code>false</code> also for a server that does not run in the context of the person:
	 *         such a server has no sign-ins.
	 * @throws I18NRuntimeException
	 *         If the key of the sign-ins is not available: then it cannot be said.
	 */
	public boolean isSignedIn(Person person, String serverName) {
		McpUserContextServer server = _userContextServers.get(serverName);
		if (person == null || server == null) {
			return false;
		}
		return ServiceSignInService.getInstance().isSignedIn(person, server);
	}

	/**
	 * Whether the named server in the context of the person lists no tools without a sign-in: an
	 * agent of a person without a sign-in knows the server only by the
	 * {@link SignIn.Config#getDescription() description} of its sign-in.
	 *
	 * @return <code>false</code> also for a server that does not run in the context of the person,
	 *         and when the server gave no answer in time.
	 * @throws CancellationException
	 *         If the run was stopped while it waited for the answer of the server.
	 */
	public boolean isPlaceholder(String serverName) {
		McpUserContextServer server = _userContextServers.get(serverName);
		if (server == null) {
			return false;
		}
		List<McpSchema.Tool> anonymousTools = server.anonymousTools();
		return anonymousTools != null && anonymousTools.isEmpty();
	}

	/**
	 * Returns the tools that the given server offers the given person, wrapped as {@link McpTool}
	 * instances.
	 *
	 * <p>
	 * For a server in the context of the person: a person with a sign-in gets the tools of their
	 * own connection. A person without a sign-in, or whose connection fails to open, gets the tools
	 * the server lists without a sign-in.
	 * </p>
	 *
	 * @param person
	 *        The person the tools are for, e.g. the account of the run. Not used for a server for
	 *        all persons. <code>null</code> for the tools a server in the context of the person
	 *        lists without a sign-in.
	 * @param serverName
	 *        The server name as configured.
	 * @return List of tools, empty if a server in the context of the person lists none without a
	 *         sign-in (see {@link #isPlaceholder(String)}), or <code>null</code> if the server is
	 *         not found or not connected, or gave no answer in time.
	 * @throws CancellationException
	 *         If the run was stopped while it waited for the answer of the server.
	 */
	public List<Tool> getTools(Person person, String serverName) {
		McpUserContextServer userContextServer = _userContextServers.get(serverName);
		List<McpSchema.Tool> mcpTools;
		if (userContextServer != null) {
			mcpTools = userContextTools(person, userContextServer);
		} else {
			McpClientConnection connection = _connections.get(serverName);
			mcpTools = connection == null || !connection.isConnected() ? null : connection.tools();
		}
		if (mcpTools == null) {
			return null;
		}

		List<Tool> tools = new ArrayList<>(mcpTools.size());
		for (McpSchema.Tool mcpTool : mcpTools) {
			tools.add(createTool(serverName, mcpTool, this));
		}
		return tools;
	}

	/**
	 * Whether an agent gets the {@link McpSignInTool placeholder} of the named server instead of
	 * its tools.
	 *
	 * <p>
	 * For a server in the context of the person that gave no answer, and for one that lists no tools
	 * without a sign-in to a person who has none.
	 * </p>
	 *
	 * @param tools
	 *        What {@link #getTools(Person, String)} answered for the server.
	 * @throws CancellationException
	 *         If the run was stopped while it waited for the answer of the server.
	 */
	public boolean needsPlaceholder(String serverName, List<Tool> tools) {
		if (tools == null) {
			return isUserContext(serverName);
		}
		return tools.isEmpty() && isPlaceholder(serverName);
	}

	private List<McpSchema.Tool> userContextTools(Person person, McpUserContextServer server) {
		if (isUsableSignIn(person, server)) {
			try {
				return _userConnections.use(person, server, McpClientConnection::tools);
			} catch (TopLogicException ex) {
				// No sign-in, the server rejected it, or all connections are in use: the person
				// gets what the server lists without one.
				Logger.info("No tools of MCP server '" + server.name() + "' for '" + person.getName()
					+ "' from the own connection: " + ex.getMessage(), McpServerRegistry.class);
			} catch (RuntimeException ex) {
				Logger.warn("Failed to connect to MCP server '" + server.name() + "' for '" + person.getName()
					+ "': " + ex.getMessage(), ex, McpServerRegistry.class);
			}
		}
		return server.anonymousTools();
	}

	/**
	 * Whether the tools of the own connection of the given person are listed.
	 *
	 * <p>
	 * Without the key of the sign-ins, the person gets what the server lists without one: a list
	 * of tools is no reason to fail the build of an agent. A call of such a tool fails and names
	 * the missing key.
	 * </p>
	 */
	private boolean isUsableSignIn(Person person, McpUserContextServer server) {
		try {
			return isSignedIn(person, server.name());
		} catch (ServiceSignInService.KeyUnavailableException ex) {
			// The message names the secret, never its value.
			Logger.error("Cannot read the sign-ins at MCP server '" + server.name() + "': " + ex.getMessage(),
				McpServerRegistry.class);
			return false;
		}
	}

	/**
	 * Wraps one MCP tool definition as an {@link McpTool}.
	 *
	 * <p>
	 * Nothing the server says about the tool beyond its name, description and input schema is read.
	 * The {@code annotations} of the definition - {@code readOnlyHint} and friends - are a server's
	 * claims about itself, and every tool reached over MCP is {@link ToolMode#EXTERNAL} whatever they
	 * say; see {@link McpTool#mode()}.
	 * </p>
	 *
	 * @param serverName
	 *        The server name as configured.
	 * @param mcpTool
	 *        The tool definition as the server declared it in its {@code tools/list} response.
	 * @param registry
	 *        The registry the tool delegates its calls to, or <code>null</code> for testing.
	 */
	static McpTool createTool(String serverName, McpSchema.Tool mcpTool, McpServerRegistry registry) {
		String inputSchemaJson = serializeInputSchema(mcpTool.inputSchema());
		String description = mcpTool.description() != null ? mcpTool.description() : "";

		return new McpTool(serverName, mcpTool.name(), description, inputSchemaJson, registry);
	}

	/**
	 * Calls a tool on the given MCP server without a chat: the server can ask nobody.
	 *
	 * @param toolName
	 *        The original MCP tool name.
	 * @param arguments
	 *        Tool arguments.
	 * @return The call result.
	 * @throws IllegalStateException
	 *         If the server asks a person nevertheless.
	 *
	 * @see #callTool(Person, String, McpToolCall)
	 */
	public McpSchema.CallToolResult callTool(Person person, String serverName, String toolName,
			Map<String, Object> arguments) {
		if (callTool(person, serverName, McpToolCall.unattended(toolName, arguments)) instanceof McpToolOutcome.Completed done) {
			return done.result();
		}
		throw new IllegalStateException("MCP server '" + serverName + "' wants to ask a person during the call of '"
			+ toolName + "'.");
	}

	/**
	 * Calls a tool on the given MCP server.
	 *
	 * <p>
	 * A call to a server in the context of the person goes out only with the sign-in of the given
	 * person, through the connection of this person.
	 * </p>
	 *
	 * @param person
	 *        The person the call is made for, the account of the run. Not used for a server for all
	 *        persons.
	 * @param serverName
	 *        The server name.
	 * @param call
	 *        The call. One that goes on with an earlier one goes through the connection of the
	 *        same person.
	 * @return The call result, or what the server asks before it goes on.
	 * @throws IllegalArgumentException
	 *         if the server is not found or not connected
	 * @throws SignInRequiredException
	 *         if the server runs in the context of the person, and the person has no usable sign-in
	 *         there or the server rejected it; in the first case, nothing was sent
	 * @throws McpPermissionDeniedException
	 *         if the server runs in the context of the person and refused the call because the
	 *         account of the person lacks the permission for it (HTTP 403)
	 * @throws TopLogicException
	 *         if all connections to servers in the context of the person are in use
	 * @throws java.util.concurrent.CancellationException
	 *         if the run is stopped while the call waits for the server, or if another party
	 *         interrupts the thread; in the second case, the interrupt flag stays set
	 */
	McpToolOutcome callTool(Person person, String serverName, McpToolCall call) {
		McpUserContextServer userContextServer = _userContextServers.get(serverName);
		if (userContextServer != null) {
			if (!isSignedIn(person, serverName)) {
				throw new SignInRequiredException(serverName, null, false);
			}
			return _userConnections.use(person, userContextServer, connection -> connection.callTool(call));
		}
		McpClientConnection connection = _connections.get(serverName);
		if (connection == null || !connection.isConnected()) {
			throw new IllegalArgumentException(
				"MCP server '" + serverName + "' is not connected. Available: " + getServerNames());
		}
		return connection.callTool(call);
	}

	/**
	 * Name of the JSON schema keyword for the type of the described value.
	 */
	private static final String SCHEMA_TYPE = "type";

	/**
	 * Name of the JSON schema keyword for the properties of an object.
	 */
	private static final String SCHEMA_PROPERTIES = "properties";

	/**
	 * The JSON schema type of a tool's arguments, when the server names none.
	 */
	private static final String SCHEMA_TYPE_OBJECT = "object";

	/**
	 * Serializes the input schema of an MCP tool definition to a JSON string.
	 *
	 * <p>
	 * Every keyword the server sent is kept. The schema always names a type and properties, because
	 * an LLM provider refuses a tool whose argument schema lacks them: a missing type is
	 * {@value #SCHEMA_TYPE_OBJECT}, missing properties are an empty object.
	 * </p>
	 *
	 * @param schema
	 *        The {@link McpSchema.Tool#inputSchema() input schema} as JSON object, <code>null</code>
	 *        for none.
	 */
	static String serializeInputSchema(Map<String, Object> schema) {
		try {
			StringW buffer = new StringW();
			try (JsonWriter json = new JsonWriter(buffer)) {
				json.beginObject();

				Object type = schema == null ? null : schema.get(SCHEMA_TYPE);
				json.name(SCHEMA_TYPE);
				writeJsonValue(json, type != null ? type : SCHEMA_TYPE_OBJECT);

				Object properties = schema == null ? null : schema.get(SCHEMA_PROPERTIES);
				json.name(SCHEMA_PROPERTIES);
				writeJsonValue(json, properties != null ? properties : Map.of());

				if (schema != null) {
					for (Map.Entry<String, Object> entry : schema.entrySet()) {
						String keyword = entry.getKey();
						if (SCHEMA_TYPE.equals(keyword) || SCHEMA_PROPERTIES.equals(keyword)) {
							continue;
						}
						json.name(keyword);
						writeJsonValue(json, entry.getValue());
					}
				}

				json.endObject();
			}
			return buffer.toString();
		} catch (IOException ex) {
			throw new IllegalStateException("Failed to serialize MCP input schema", ex);
		}
	}

	private static void writeJsonValue(JsonWriter json, Object value) throws IOException {
		if (value == null) {
			json.nullValue();
		} else if (value instanceof String s) {
			json.value(s);
		} else if (value instanceof Number n) {
			json.value(n);
		} else if (value instanceof Boolean b) {
			json.value(b.booleanValue());
		} else if (value instanceof Map<?, ?> map) {
			json.beginObject();
			for (Map.Entry<?, ?> entry : map.entrySet()) {
				json.name(entry.getKey().toString());
				writeJsonValue(json, entry.getValue());
			}
			json.endObject();
		} else if (value instanceof List<?> list) {
			json.beginArray();
			for (Object element : list) {
				writeJsonValue(json, element);
			}
			json.endArray();
		} else {
			json.value(value.toString());
		}
	}

	/**
	 * Returns the singleton instance.
	 */
	public static McpServerRegistry getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Module for {@link McpServerRegistry}.
	 */
	public static final class Module extends TypedRuntimeModule<McpServerRegistry> {

		/** Singleton. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<McpServerRegistry> getImplementation() {
			return McpServerRegistry.class;
		}
	}
}
