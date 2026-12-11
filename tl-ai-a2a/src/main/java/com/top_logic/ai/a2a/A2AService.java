/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import com.top_logic.ai.a2a.client.RemoteAgents;
import com.top_logic.ai.a2a.protocol.ArtifactRef;
import com.top_logic.ai.a2a.protocol.Json;
import com.top_logic.ai.a2a.protocol.Sections;
import com.top_logic.ai.a2a.server.A2ARequestHandler;
import com.top_logic.ai.a2a.server.AgentRunBackend;
import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.order.DisplayInherited;
import com.top_logic.basic.config.order.DisplayInherited.DisplayStrategy;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.layout.form.values.edit.annotation.DisplayMinimized;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.annotation.PropertyGroup;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.apikey.APIKeyAuthentication;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentication;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentications;
import com.top_logic.service.openapi.server.authentication.oauth.ServerCredentials;
import com.top_logic.ai.core.agent.AgentService.AllAgentNameOptions;
import com.top_logic.ai.core.access.EndpointAuthentication;
import com.top_logic.ai.core.access.EndpointSecret;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.observe.ObserverQueue;

/**
 * Connects the agents of this application with the agents of other applications over the A2A
 * protocol: other applications call the exposed agents, and the agents of this application call
 * the remote agents. An agent can be called from outside only if it is listed under the exposed
 * agents, and only by a caller that one of the authentications accepts.
 *
 * @implNote Implements the A2A protocol v1.0: exposes the configured agents ({@code /a2a/*},
 *           {@link A2AServlet}) and lets local agents call the configured remote agents (tool
 *           factory {@code a2a}, {@code A2AClientTools}). Deny by default: an agent is reachable
 *           only if it is listed in {@link Config#getAgents()}, and only with a credential one of
 *           the {@link Config#getAuthentications() authentications} accepts - the schemes of the
 *           MCP endpoint, personal access tokens among them. A run acts as the account the
 *           credential names.
 */
@ServiceDependencies({
	AgentExecutionStore.Module.class,
	ToolRegistryService.Module.class,
	ServletContextService.Module.class,
	SecretStoreService.Module.class
})
@ServiceCategory.Of(AICategory.class)
public class A2AService extends ConfiguredManagedClass<A2AService.Config<?>> {

	/**
	 * What other applications may call: how a caller signs in, and which agents of this application
	 * it reaches.
	 */
	@PropertyGroup
	@Label("Incoming")
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	public @interface IncomingGroup {
		// Pure marker.
	}

	/**
	 * What the agents of this application may call in other applications.
	 */
	@PropertyGroup
	@Label("Outgoing")
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	public @interface OutgoingGroup {
		// Pure marker.
	}

	/**
	 * Configuration of {@link A2AService}.
	 */
	@DisplayOrder({
		Config.APP,
		Config.PUBLIC_URL,
		ServerAuthentications.AUTHENTICATIONS,
		Config.AGENTS,
		Config.REMOTE_AGENTS,
		Config.SECRETS,
		Config.MAX_BLOCKING_SECONDS,
		Config.SUBJECT_RESOLVERS,
		Config.ARTIFACT_SOURCES,
		Config.ARTIFACT_CONTRIBUTORS,
		Config.DATA_HANDLERS,
		Config.OBSERVERS,
	})
	@DisplayInherited(DisplayStrategy.PREPEND)
	public interface Config<I extends A2AService> extends ConfiguredManagedClass.Config<I>, ServerAuthentications {

		/** @see #getApp() */
		String APP = "app";

		/** @see #getPublicUrl() */
		String PUBLIC_URL = "public-url";

		/** @see #getMaxBlockingSeconds() */
		String MAX_BLOCKING_SECONDS = "max-blocking-seconds";

		/** @see #getSecrets() */
		String SECRETS = "secrets";

		/** @see #getAgents() */
		String AGENTS = "agents";

		/** @see #getRemoteAgents() */
		String REMOTE_AGENTS = "remote-agents";

		/** @see #getSubjectResolvers() */
		String SUBJECT_RESOLVERS = "subject-resolvers";

		/** @see #getArtifactSources() */
		String ARTIFACT_SOURCES = "artifact-sources";

		/** @see #getArtifactContributors() */
		String ARTIFACT_CONTRIBUTORS = "artifact-contributors";

		/** @see #getDataHandlers() */
		String DATA_HANDLERS = "data-handlers";

		/** @see #getObservers() */
		String OBSERVERS = "observers";

		/**
		 * The name by which this application names itself to other applications, for example
		 * <code>orders</code>. Empty: the name is taken from the address of the application.
		 *
		 * @implNote The name of this application in artifact references and in the metadata it sends.
		 *           Empty: the servlet context path without its slash.
		 */
		@Name(APP)
		@Label("Application name")
		@Nullable
		String getApp();

		/**
		 * The address under which other applications reach this application, for example
		 * <code>https://example.com/app</code>. Enter it if the application runs behind a proxy.
		 * Empty: the address is taken from the request of the caller.
		 *
		 * @implNote The public base URL of the application for the agent cards. Set it behind a proxy
		 *           that ends TLS, unless the servlet container applies the forwarding headers of the
		 *           proxy. Otherwise the cards name http addresses, and a caller that reads a card
		 *           over https refuses them.
		 */
		@Name(PUBLIC_URL)
		@Label("Public address")
		@Nullable
		String getPublicUrl();

		/**
		 * How many seconds a call waits for the answer of an agent at most. The value holds in both
		 * directions: for a caller that waits for an agent of this application, and for an agent of
		 * this application that waits for a remote agent.
		 *
		 * @implNote The longest time a blocking {@code SendMessage} waits for its task, and the
		 *           longest time a local {@code askAgent} waits for a remote agent.
		 */
		@Name(MAX_BLOCKING_SECONDS)
		@Advanced
		@IntDefault(1500)
		int getMaxBlockingSeconds();

		/**
		 * Without an entry, every call of an agent of this application is refused. An entry is one
		 * way by which a calling application proves who it is: a personal access token, an API key
		 * that belongs to an account, or an OAuth token.
		 *
		 * @implNote A caller may present any one of the configured schemes, e.g.
		 *           {@code <personal-access-token-authentication>}. HTTP basic is not accepted: the
		 *           service does not start with it.
		 */
		@Override
		@IncomingGroup
		Map<String, ServerAuthentication.Config<?>> getAuthentications();

		/**
		 * Needed only for the authentications of the kinds {@link APIKeyAuthentication} and
		 * {@link ServerCredentials}: the key that such an authentication checks a caller against. The
		 * other kinds need no entry here.
		 *
		 * @implNote Each secret names the domain of the {@link #getAuthentications() authentication}
		 *           it belongs to.
		 */
		@Name(SECRETS)
		@Label("Stored keys")
		@Advanced
		@DisplayMinimized
		List<EndpointSecret> getSecrets();

		/**
		 * The agents of this application that other applications may call. An agent that is not
		 * listed here cannot be called from outside. A caller that names no agent reaches the first
		 * entry.
		 *
		 * @implNote The first one also answers {@code /.well-known/agent-card.json}.
		 */
		@Name(AGENTS)
		@Label("Exposed agents")
		@IncomingGroup
		@Key(ExposedAgentConfig.PATH)
		List<ExposedAgentConfig> getAgents();

		/**
		 * The agents of other applications that the agents of this application may call. Empty: the
		 * agents of this application call no agent of another application.
		 *
		 * @implNote The local agents call them with the tools of the tool factory {@code a2a}.
		 */
		@Name(REMOTE_AGENTS)
		@OutgoingGroup
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		List<RemoteAgentConfig> getRemoteAgents();

		/**
		 * Extensions that find the object of the application that an incoming conversation is about.
		 * No such extension is included as standard: a developer adds an entry (a Java class) in the
		 * configuration. Empty: no extension is asked.
		 *
		 * @implNote Each entry is an {@link A2ASubjectResolver}; they are asked in order.
		 */
		@Name(SUBJECT_RESOLVERS)
		@Advanced
		@EntryTag("resolver")
		List<PolymorphicConfiguration<? extends A2ASubjectResolver>> getSubjectResolvers();

		/**
		 * Extensions that hand contents of this application to other applications by a reference. No
		 * such extension is included as standard: a developer adds an entry (a Java class) in the
		 * configuration. Empty: only the results of the calls can be read by a reference.
		 *
		 * @implNote Each entry is an {@link A2AArtifactSource}; they are asked in order.
		 */
		@Name(ARTIFACT_SOURCES)
		@Advanced
		@EntryTag("source")
		List<PolymorphicConfiguration<? extends A2AArtifactSource>> getArtifactSources();

		/**
		 * Extensions that add further results to the answer of a completed call. No such extension
		 * is included as standard: a developer adds an entry (a Java class) in the configuration.
		 * Empty: a caller gets only the answer of the agent.
		 *
		 * @implNote Each entry is an {@link A2AArtifactContributor}.
		 */
		@Name(ARTIFACT_CONTRIBUTORS)
		@Advanced
		@EntryTag("contributor")
		List<PolymorphicConfiguration<? extends A2AArtifactContributor>> getArtifactContributors();

		/**
		 * Extensions that process the structured data of an incoming message before the agent reads
		 * the message. No such extension is included as standard: a developer adds an entry (a Java
		 * class) in the configuration. Empty: the agent reads the data unchanged.
		 *
		 * @implNote Each entry is an {@link A2ADataHandler}; they are asked in order.
		 */
		@Name(DATA_HANDLERS)
		@Advanced
		@EntryTag("handler")
		List<PolymorphicConfiguration<? extends A2ADataHandler>> getDataHandlers();

		/**
		 * Extensions that are told of every message that this application exchanges with other
		 * applications, in both directions. No such extension is included as standard: a developer
		 * adds an entry (a Java class) in the configuration. Empty: nobody is told.
		 *
		 * @implNote Each entry is an {@link A2AObserver}. One that passes the exchanges on outside the
		 *           application must authenticate that itself.
		 */
		@Name(OBSERVERS)
		@Advanced
		@EntryTag("observer")
		List<PolymorphicConfiguration<? extends A2AObserver>> getObservers();
	}

	/**
	 * An agent of this application that other applications may call.
	 */
	@Label("Exposed agent")
	@DisplayOrder({
		ExposedAgentConfig.PATH,
		ExposedAgentConfig.AGENT,
		ExposedAgentConfig.DISPLAY_NAME,
		ExposedAgentConfig.DESCRIPTION,
		ExposedAgentConfig.ALLOW_WRITES,
		ExposedAgentConfig.MODEL,
		ExposedAgentConfig.SKILLS,
	})
	public interface ExposedAgentConfig extends ConfigurationItem {

		/** @see #getPath() */
		String PATH = "path";

		/** @see #getAgent() */
		String AGENT = "agent";

		/** @see #getDisplayName() */
		String DISPLAY_NAME = "display-name";

		/** @see #getDescription() */
		String DESCRIPTION = "description";

		/** @see #getAllowWrites() */
		String ALLOW_WRITES = "allow-writes";

		/** @see #getModel() */
		String MODEL = "model";

		/** @see #getSkills() */
		String SKILLS = "skills";

		/**
		 * The name of the agent in its address, for example <code>support</code>. Other applications
		 * reach the agent at <code>/a2a/</code> and this name, below the address of the application.
		 */
		@Name(PATH)
		@Mandatory
		String getPath();

		/**
		 * The agent of this application that answers the calls.
		 */
		@Name(AGENT)
		@Mandatory
		@Options(fun = AllAgentNameOptions.class)
		String getAgent();

		/**
		 * The name of the agent that other applications display. Empty: the {@link #getPath() path}.
		 */
		@Name(DISPLAY_NAME)
		@Nullable
		String getDisplayName();

		/**
		 * What the agent does, in one or two sentences. Other applications read the text to decide
		 * whether they call the agent. Empty: a standard text with the name of the agent.
		 */
		@Name(DESCRIPTION)
		@Nullable
		String getDescription();

		/**
		 * On: in a call from outside, the agent may use tools that change data of the application,
		 * within the rights of the caller and without the approval of a person. Off: such tools are
		 * not offered to the agent in a call from outside.
		 *
		 * @implNote An A2A run has nobody to approve a tool call, so the credential of the calling
		 *           agent bounds its tools: the tool groups of its access token, or the roles of the
		 *           account of an API key. On: a tool that changes the application is offered within
		 *           that bound and runs without an approval prompt. Off: those tools are not offered
		 *           to the run.
		 */
		@Name(ALLOW_WRITES)
		@Label("Allow changes")
		boolean getAllowWrites();

		/**
		 * The AI model that answers the calls, in the form <code>provider/model</code> or only
		 * <code>model</code>. Empty: the own model of the agent, or the default model of the
		 * application.
		 */
		@Name(MODEL)
		@Nullable
		String getModel();

		/**
		 * What the agent can do, as other applications read it before they call the agent. Empty:
		 * the agent names no skill.
		 *
		 * @implNote The skills on the agent card.
		 */
		@Name(SKILLS)
		@Label("Skills")
		@Key(SkillConfig.ID)
		List<SkillConfig> getSkills();
	}

	/**
	 * One thing that an exposed agent can do, as other applications read it.
	 *
	 * @implNote A skill on an agent card.
	 */
	@Label("Skill")
	public interface SkillConfig extends ConfigurationItem {

		/** @see #getId() */
		String ID = "id";

		/**
		 * A short name that tells the skill from the other skills of the agent, for example
		 * <code>answer</code>. No two skills of an agent have the same identifier.
		 */
		@Name(ID)
		@Label("Identifier")
		@Mandatory
		String getId();

		/**
		 * The name of the skill that other applications display. Empty: the {@link #getId()
		 * identifier}.
		 */
		@Name("name")
		@Nullable
		String getName();

		/**
		 * What the skill does and when to use it, in one or two sentences. Other applications read
		 * the text to choose the skill. Empty: the skill has no description.
		 */
		@Name("description")
		@Nullable
		String getDescription();

		/**
		 * Keywords by which a caller finds the skill, separated by commas, for example
		 * <code>questions, orders</code>. Empty: none.
		 */
		@Name("tags")
		@Format(CommaSeparatedStrings.class)
		List<String> getTags();
	}

	/**
	 * An agent of another application that the agents of this application may call.
	 */
	@Label("Remote agent")
	@DisplayOrder({
		NamedConfigMandatory.NAME_ATTRIBUTE,
		RemoteAgentConfig.CARD_URL,
		RemoteAgentConfig.CREDENTIALS,
		RemoteAgentConfig.ENDPOINT_ORIGINS,
		ClientTLSConfig.TLS,
	})
	public interface RemoteAgentConfig extends NamedConfigMandatory, ClientTLSConfig {

		/** Configuration property name for {@link #getCardUrl()}. */
		String CARD_URL = "card-url";

		/** Configuration property name for {@link #getEndpointOrigins()}. */
		String ENDPOINT_ORIGINS = "endpoint-origins";

		/** Configuration property name for {@link #getCredentials()}. */
		String CREDENTIALS = "credentials";

		/**
		 * The name by which the agents of this application call the remote agent, for example
		 * <code>support</code>.
		 */
		@Override
		String getName();

		/**
		 * The address of the agent card of the remote agent, for example
		 * <code>https://example.com/app/a2a/support/agent-card.json</code>. The card says how the
		 * agent is called. Use an address that starts with <code>https</code>.
		 *
		 * @implNote The card is read without credentials. The calls to the agent, with its
		 *           credentials and the messages, go only to the origin (scheme, host and port) of
		 *           this URL and to the {@link #getEndpointOrigins() endpoint origins}. An address of
		 *           the card at another origin ends the call, and no request is sent. An http URL to
		 *           a host that is not a loopback host gives a warning at the start.
		 */
		@Name(CARD_URL)
		@Label("Address of the agent card")
		@Mandatory
		String getCardUrl();

		/**
		 * The calls to the remote agent may also go to these addresses, in addition to the server of
		 * the {@link #getCardUrl() agent card}. Enter each address in the form
		 * <code>https://host[:port]</code>, separated by commas. Empty: the calls go only to the
		 * server of the agent card.
		 *
		 * @implNote More origins that the card may name for the calls to the remote agent, for a card
		 *           on the address of a domain and an agent on another host, as the A2A protocol
		 *           permits. The calls to these origins carry the {@link #getCredentials()
		 *           credentials} and the messages, so name only origins of the remote application. An
		 *           origin is {@code http://host} or {@code https://host[:port]}, with no path, query,
		 *           fragment or user info, e.g. {@code https://agents.example.com}.
		 */
		@Name(ENDPOINT_ORIGINS)
		@Label("Additional allowed addresses")
		@Advanced
		@Format(CommaSeparatedStrings.class)
		List<String> getEndpointOrigins();

		/**
		 * How this application signs in at the remote agent, usually with a personal access token of
		 * the remote application. Empty: the calls are sent without credentials.
		 *
		 * @implNote Typically a personal access token of the remote application, sent as bearer token
		 *           and read from an environment variable or a file:
		 *
		 *           <pre>
		 * &lt;remote-agent name="other" card-url="https://example.com/other/a2a/agent/agent-card.json"&gt;
		 *   &lt;credentials class="com.top_logic.basic.credential.HeaderCredentials" scheme="Bearer"&gt;
		 *     &lt;secret name="OTHER_A2A_TOKEN"/&gt;
		 *   &lt;/credentials&gt;
		 * &lt;/remote-agent&gt;
		 * </pre>
		 *
		 *           <p>
		 *           The agent card is always fetched without credentials, but with the
		 *           {@link #getTls() client TLS}. A call whose credentials are rejected (HTTP 401) is
		 *           repeated once with fresh credentials.
		 *           </p>
		 */
		@Name(CREDENTIALS)
		@Label("Sign-in")
		@Nullable
		PolymorphicConfiguration<? extends CredentialProvider> getCredentials();

		@Override
		@Advanced
		PolymorphicConfiguration<? extends ClientTLS> getTls();
	}

	/**
	 * URI of the agent-card extension that names this application's artifact endpoint and the
	 * {@code app} its references carry.
	 */
	public static final String ARTIFACTS_EXTENSION = "https://top-logic.com/a2a/extensions/artifacts/v1";

	/**
	 * The version on the card of an exposed agent.
	 */
	public static final String AGENT_VERSION = "1.0";

	private static volatile A2AService _instance;

	private final List<A2ASubjectResolver> _subjectResolvers;

	private final List<A2AArtifactContributor> _artifactContributors;

	private final List<A2AArtifactSource> _artifactSources;

	private final List<A2ADataHandler> _dataHandlers;

	private final List<A2AObserver> _observers;

	private ObserverQueue _observerQueue;

	private Consumer<A2AExchange> _observer;

	private final ContextBook _contexts = new ContextBook();

	private Authenticator _authenticator;

	private List<EndpointCredential> _credentials = List.of();

	private AgentRunBackend _backend;

	private A2ARequestHandler _handler;

	private final RemoteAgents _remoteAgents;

	/**
	 * Creates an {@link A2AService} from configuration.
	 */
	public A2AService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_subjectResolvers = instances(context, config.getSubjectResolvers());
		_artifactContributors = instances(context, config.getArtifactContributors());
		_artifactSources = instances(context, config.getArtifactSources());
		_dataHandlers = instances(context, config.getDataHandlers());
		_observers = instances(context, config.getObservers());
		_remoteAgents = new RemoteAgents(context, config.getRemoteAgents());
	}

	private static <T> List<T> instances(InstantiationContext context,
			List<? extends PolymorphicConfiguration<? extends T>> configs) {
		List<T> result = new ArrayList<>();
		for (PolymorphicConfiguration<? extends T> config : configs) {
			result.add(context.getInstance(config));
		}
		return result;
	}

	/**
	 * The running service, or <code>null</code>.
	 */
	public static A2AService getInstance() {
		return _instance;
	}

	@Override
	protected void startUp() {
		super.startUp();
		try {
			start();
		} catch (RuntimeException | Error ex) {
			// A service whose start failed is not shut down, so nobody else ends the clients of
			// its remote agents.
			_remoteAgents.close();
			throw ex;
		}
	}

	private void start() {
		Config<?> config = getConfig();
		_authenticator =
			EndpointAuthentication.build(A2AServlet.ENDPOINT + "/*", config.getAuthentications(), config.getSecrets());
		_credentials = EndpointAuthentication.credentials(config.getAuthentications());
		if (!_observers.isEmpty()) {
			ObserverQueue queue = new ObserverQueue("a2a-observers");
			_observerQueue = queue;
			_observer = exchange -> queue.deliver(_observers, observer -> observer.onExchange(exchange));
		}
		_backend = new AgentRunBackend(this);
		_handler = new A2ARequestHandler(_backend, path -> exposedAgent(path) != null,
			config.getMaxBlockingSeconds() * 1000L, observer());
		_instance = this;
		Logger.info("A2A service started: agents " + config.getAgents().stream().map(ExposedAgentConfig::getPath).toList()
			+ ", remote agents " + _remoteAgents.names() + ".", A2AService.class);
	}

	@Override
	protected void shutDown() {
		_instance = null;
		// Each step runs also when one before it fails.
		try {
			stopRuns();
		} finally {
			try {
				if (_observerQueue != null) {
					_observerQueue.close();
				}
			} finally {
				try {
					_remoteAgents.close();
				} finally {
					super.shutDown();
				}
			}
		}
	}

	/**
	 * Stops the runs of the exposed agents. Package-visible for testing.
	 */
	void stopRuns() {
		if (_backend != null) {
			_backend.shutDown();
		}
	}

	/** The subject resolvers, in order. */
	public List<A2ASubjectResolver> subjectResolvers() {
		return _subjectResolvers;
	}

	/** The artifact contributors, in order. */
	public List<A2AArtifactContributor> artifactContributors() {
		return _artifactContributors;
	}

	/** The data handlers, in order. */
	public List<A2ADataHandler> dataHandlers() {
		return _dataHandlers;
	}

	/**
	 * What hands an exchange to the {@link A2AObserver}s on their own thread, or <code>null</code>
	 * when none is configured.
	 */
	public Consumer<A2AExchange> observer() {
		return _observer;
	}

	/**
	 * Tells the observers that an artifact of {@code ref} was read.
	 *
	 * @param agent
	 *        The local agent that read it, or <code>null</code> when a remote client read it.
	 * @param peer
	 *        The remote side: the reading client, or the application the artifact belongs to.
	 */
	public void observeFetch(A2AExchange.Direction direction, String agent, String peer, ArtifactRef ref,
			String section, String runId) {
		if (_observer != null) {
			_observer.accept(new A2AExchange(Instant.now(), direction, A2AExchange.Kind.ARTIFACT_FETCHED, agent, peer,
				null, ref.taskId(), null, runId, Json.map("ref", ref.toString(), "section", section)));
		}
	}

	/** Context ids of local conversations and remembered subjects. */
	public ContextBook contexts() {
		return _contexts;
	}

	/** The JSON-RPC handler. */
	public A2ARequestHandler handler() {
		return _handler;
	}

	/** The remote agents. */
	public RemoteAgents remoteAgents() {
		return _remoteAgents;
	}

	/** What checks the credential of a caller. */
	public Authenticator authenticator() {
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
	 * The name of this application in references and outgoing metadata.
	 */
	public String appName() {
		String app = getConfig().getApp();
		if (app != null && !app.isBlank()) {
			return app.trim();
		}
		String path = ServletContextService.getInstance().getServletContext().getContextPath();
		return path.length() > 1 ? path.substring(1) : "app";
	}

	/**
	 * The exposed agent with the given path, or <code>null</code>.
	 */
	public ExposedAgentConfig exposedAgent(String path) {
		for (ExposedAgentConfig agent : getConfig().getAgents()) {
			if (agent.getPath().equals(path)) {
				return agent;
			}
		}
		return null;
	}

	/**
	 * The display name of an exposed agent.
	 */
	public static String displayName(ExposedAgentConfig agent) {
		String name = agent.getDisplayName();
		return name == null || name.isBlank() ? agent.getPath() : name.trim();
	}

	/**
	 * The display name of a local agent: the one it is exposed under, else its name.
	 */
	public String localDisplayName(String agentName) {
		for (ExposedAgentConfig exposed : getConfig().getAgents()) {
			if (exposed.getAgent().equals(agentName)) {
				return displayName(exposed);
			}
		}
		return agentName == null ? appName() : agentName;
	}

	/**
	 * The artifact a reference of this application names: an artifact of an A2A task, or what an
	 * {@link A2AArtifactSource} publishes. Called in the {@code TLContext} of the reading account.
	 *
	 * @param account
	 *        The login name of the reading account.
	 * @return The artifact, or <code>null</code> if the reference is unknown or names another
	 *         application.
	 */
	public A2AArtifactSource.Artifact resolveArtifact(ArtifactRef ref, String account) {
		if (!ref.app().equals(appName())) {
			return null;
		}
		if (ArtifactRef.TASK_KIND.equals(ref.kind())) {
			return _backend.taskArtifact(ref.id(), account);
		}
		return ask(_artifactSources, source -> source.resolve(ref));
	}

	/**
	 * Asks application hooks in order: the first non-<code>null</code> answer wins. A hook that throws
	 * is logged and skipped.
	 */
	public static <H, R> R ask(List<H> hooks, Function<H, R> question) {
		for (H hook : hooks) {
			try {
				R answer = question.apply(hook);
				if (answer != null) {
					return answer;
				}
			} catch (RuntimeException ex) {
				Logger.error("A2A hook " + hook.getClass().getName() + " failed: " + ex.getMessage(), ex, A2AService.class);
			}
		}
		return null;
	}

	/**
	 * The answer of {@code GET /a2a-artifacts} for an artifact and an optional section:
	 * <code>{"ref", "name", "mediaType", "version", "sections", "section", "content"}</code>, or
	 * <code>{"error", "sections"}</code>.
	 *
	 * @param artifact
	 *        The artifact, or <code>null</code> if the reference is unknown.
	 */
	public static Map<String, Object> artifactResponse(A2AArtifactSource.Artifact artifact, ArtifactRef ref,
			String section) {
		if (artifact == null) {
			return Json.map("error", "Unknown artifact: " + ref + ".");
		}
		List<String> sections = artifact.sections() != null ? artifact.sections() : Sections.list(artifact.content());
		Object content = Sections.extract(artifact.content(), section);
		if (content == null) {
			return Json.map("error", "Artifact " + ref + " has no section '" + section + "'.", "sections", sections);
		}
		return Json.map("ref", ref.toString(), "name", artifact.name(), "mediaType", artifact.mediaType(),
			"version", artifact.version(), "sections", sections,
			"section", section == null || section.isBlank() ? null : section, "content", content);
	}

	/**
	 * The agent card of an exposed agent.
	 *
	 * @param baseUrl
	 *        The application's base URL as the client reached it; the configured {@code public-url}
	 *        wins.
	 */
	public Map<String, Object> agentCard(ExposedAgentConfig agent, String baseUrl) {
		String base = getConfig().getPublicUrl();
		base = (base == null || base.isBlank() ? baseUrl : base.trim()).replaceAll("/+$", "");
		List<Object> skills = new ArrayList<>();
		for (SkillConfig skill : agent.getSkills()) {
			skills.add(Json.map("id", skill.getId(),
				"name", skill.getName() == null || skill.getName().isBlank() ? skill.getId() : skill.getName(),
				"description", skill.getDescription() == null ? "" : skill.getDescription(),
				"tags", new ArrayList<>(skill.getTags())));
		}
		String description = agent.getDescription();
		return Json.map(
			"name", displayName(agent),
			"description", description == null || description.isBlank()
				? "TopLogic agent " + displayName(agent) + "." : description,
			"supportedInterfaces", List.of(Json.map("url", base + A2AServlet.agentPath(agent.getPath()),
				"protocolBinding", "JSONRPC", "protocolVersion", "1.0")),
			"provider", Json.map("url", base, "organization", appName()),
			"version", AGENT_VERSION,
			"capabilities", Json.map("streaming", Boolean.TRUE, "pushNotifications", Boolean.FALSE,
				"extensions", List.of(Json.map("uri", ARTIFACTS_EXTENSION,
					"description", "Artifacts by reference: GET <url>?ref=tl-artifact://<app>/<kind>/<id>&section=..."
						+ " with the same credential as the JSON-RPC calls.",
					"params", Json.map("app", appName(), "url", base + "/a2a-artifacts")))),
			"securitySchemes", Json.map("bearer", Json.map("httpAuthSecurityScheme", Json.map("scheme", "Bearer"))),
			"securityRequirements", List.of(Json.map("schemes", Json.map("bearer", Json.map("list", List.of())))),
			"defaultInputModes", List.of("text/plain", "application/json"),
			"defaultOutputModes", List.of("text/plain", "application/json"),
			"skills", skills);
	}

	/**
	 * Module of {@link A2AService}.
	 */
	public static final class Module extends TypedRuntimeModule<A2AService> {

		/** The singleton. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton.
		}

		@Override
		public Class<A2AService> getImplementation() {
			return A2AService.class;
		}
	}
}
