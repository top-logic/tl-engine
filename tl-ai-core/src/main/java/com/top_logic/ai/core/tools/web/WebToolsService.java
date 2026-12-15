/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Collection;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.credential.HttpClients;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Service holding configuration for the web tools ({@link WebSearchTool}, {@link WebFetchTool}):
 * the pluggable search engine, the fetch limits and the application's browsing governance.
 *
 * <p>
 * The {@link Config#getBrowsing() browsing policy} configured here is the application's answer to
 * "which origins may this user's agent reach", and it binds every route out of the application: the
 * browser tool, {@code webFetch} and {@code webSearch}. It sits <em>above</em> {@link UrlSafety},
 * which answers the different question of whether an address may be connected to at all and is
 * enforced independently, unconditionally and unconfigurably.
 * </p>
 *
 * <p>
 * The service owns the {@link Egress way out} of {@link WebFetchTool}: the {@link FilteringProxy}
 * every fetch connects through and the {@link HttpClient} sending through it. Both are started with
 * the first fetch and closed when the service shuts down, so that none of their threads outlives
 * the application.
 * </p>
 *
 * @see BrowsingPolicyConfig
 * @see BrowsingPolicies
 */
@ServiceDependencies(SecretStoreService.Module.class)
@ServiceCategory.Of(AICategory.class)
public class WebToolsService extends ConfiguredManagedClass<WebToolsService.Config<?>> {

	/**
	 * Configuration of {@link WebToolsService}.
	 */
	public interface Config<I extends WebToolsService> extends ConfiguredManagedClass.Config<I> {

		/**
		 * Configuration property name for the search engine.
		 *
		 * @see #getSearchEngine()
		 */
		String SEARCH_ENGINE = "search-engine";

		/**
		 * Configuration property name for the default maximum result count.
		 *
		 * @see #getMaxResults()
		 */
		String MAX_RESULTS = "max-results";

		/**
		 * Configuration property name for the fetch timeout (seconds).
		 *
		 * @see #getFetchTimeoutSeconds()
		 */
		String FETCH_TIMEOUT_SECONDS = "fetch-timeout-seconds";

		/**
		 * Configuration property name for the fetch byte cap.
		 *
		 * @see #getFetchMaxBytes()
		 */
		String FETCH_MAX_BYTES = "fetch-max-bytes";

		/**
		 * Configuration property name for the fetch character cap.
		 *
		 * @see #getFetchMaxChars()
		 */
		String FETCH_MAX_CHARS = "fetch-max-chars";

		/**
		 * Configuration property name for the browsing policy.
		 *
		 * @see #getBrowsing()
		 */
		String BROWSING = "browsing";

		/**
		 * Configuration property name for the runs the URL provenance rule applies to.
		 *
		 * @see #getUrlProvenance()
		 */
		String URL_PROVENANCE = "url-provenance";

		/**
		 * The search engine backing {@code webSearch}. If unset, web search is unavailable.
		 *
		 * @see #SEARCH_ENGINE
		 */
		@Name(SEARCH_ENGINE)
		@Nullable
		PolymorphicConfiguration<? extends WebSearchEngine> getSearchEngine();

		/**
		 * Default maximum number of results returned by {@code webSearch}.
		 *
		 * @see #MAX_RESULTS
		 */
		@Name(MAX_RESULTS)
		@IntDefault(5)
		int getMaxResults();

		/**
		 * Per-request timeout for {@code webFetch}, in seconds.
		 *
		 * @see #FETCH_TIMEOUT_SECONDS
		 */
		@Name(FETCH_TIMEOUT_SECONDS)
		@IntDefault(30)
		int getFetchTimeoutSeconds();

		/**
		 * Maximum number of bytes {@code webFetch} reads from a document before stopping.
		 *
		 * <p>
		 * Of an HTML page or a text, the part up to this size is read. A PDF that is larger is not
		 * read at all, because a PDF cannot be read without its end.
		 * </p>
		 *
		 * @see #FETCH_MAX_BYTES
		 */
		@Name(FETCH_MAX_BYTES)
		@IntDefault(WebFetchTool.DEFAULT_MAX_BYTES)
		int getFetchMaxBytes();

		/**
		 * Maximum number of characters of extracted text one {@code webFetch} answer shows.
		 *
		 * <p>
		 * A longer document is shown in parts of this size. Each answer tells the agent the offset at
		 * which the next part starts, and the agent reads on with a call that gives this offset. This
		 * value is the only cap on a {@code webFetch} answer: the agent's own limit on the size of a
		 * tool answer does not apply to it, so that the agent loop does not cut a part in the middle.
		 * </p>
		 *
		 * @see #FETCH_MAX_CHARS
		 */
		@Name(FETCH_MAX_CHARS)
		@IntDefault(WebFetchTool.DEFAULT_MAX_CHARS)
		int getFetchMaxChars();

		/**
		 * Which origins the agents of this application may browse, per security role.
		 *
		 * <p>
		 * Left empty - which is what ships - nothing changes: every origin that passes the SSRF
		 * check stays reachable. It is the ceiling for all three routes out of the application, so
		 * a domain list an agent passes to {@code webSearch} can only narrow it, never widen it.
		 * </p>
		 *
		 * @see #BROWSING
		 */
		@Name(BROWSING)
		@ItemDefault
		BrowsingPolicyConfig getBrowsing();

		/**
		 * Which agent runs may open only the web addresses they were given.
		 *
		 * <p>
		 * A run the rule applies to opens with {@code webFetch} or the browser only an address that its
		 * user or lead wrote, that a web search returned, or that a page it read links to. An address
		 * the agent wrote itself is refused. This stops an injected page from making the agent send
		 * data out in an address of the attacker's choice. The default restricts the runs that
		 * another run started, such as research workers, which read untrusted pages and have nobody
		 * watching them.
		 * </p>
		 *
		 * @see #URL_PROVENANCE
		 */
		@Name(URL_PROVENANCE)
		@FormattedDefault("SUBAGENTS")
		UrlProvenanceScope getUrlProvenance();
	}

	/**
	 * How many fetches may be connected at once through the {@link Egress#proxy() proxy}, counted in
	 * the units {@link FilteringProxy#maxConnections(int)} takes: each unit is a browser's worth of
	 * sockets, far more than the tool calls of one installation hold open at the same time.
	 */
	private static final int EGRESS_SESSIONS = 4;

	private static final Duration EGRESS_CONNECT_TIMEOUT = Duration.ofSeconds(15);

	/**
	 * The filtering proxy every fetch of {@link WebFetchTool} goes through, with the client sending
	 * through it.
	 *
	 * <p>
	 * <b>Why a proxy.</b> {@link UrlSafety#validateUrl(java.net.URI)} resolves the host and checks
	 * the addresses, but an {@link HttpClient} connected by name would resolve it a second time, and
	 * a rebinding host answers the second query with a private address (#581). The JDK client has no
	 * per-client resolver to pin the checked address with. The {@link FilteringProxy} the browser
	 * already uses resolves each connection once, checks every address and connects to exactly that
	 * one, for plain HTTP and for the {@code CONNECT} tunnel of HTTPS alike. The certificate check
	 * stays between the client and the origin, because the tunnel is blind.
	 * </p>
	 *
	 * <p>
	 * The domain policy of the service's proxy permits everything: the role's {@link BrowsingPolicy}
	 * is checked by the tool on every hop, and the browser's installation-wide lists do not govern
	 * this tool. The SSRF check is not a policy the proxy can be configured out of.
	 * </p>
	 *
	 * @param proxy
	 *        The proxy the {@link #client()} connects through.
	 * @param client
	 *        The client that sends the requests. It follows no redirect by itself.
	 */
	record Egress(FilteringProxy proxy, HttpClient client) {

		/**
		 * Creates an {@link Egress} with a client of its own that connects through the given proxy.
		 */
		static Egress through(FilteringProxy proxy) {
			HttpClient client = HttpClient.newBuilder()
				.connectTimeout(EGRESS_CONNECT_TIMEOUT)
				.followRedirects(HttpClient.Redirect.NEVER)
				.proxy(ProxySelector.of(new InetSocketAddress(InetAddress.getLoopbackAddress(), proxy.port())))
				.build();
			return new Egress(proxy, client);
		}

		/**
		 * Ends the {@link #client()} with its running requests, then the {@link #proxy()}.
		 */
		void close() {
			closeClient();
			proxy().close();
		}

		/**
		 * Ends the {@link #client()} with its running requests and waits until its threads are
		 * gone. The {@link #proxy()} stays open.
		 */
		void closeClient() {
			HttpClients.close(client());
		}
	}

	private static volatile WebToolsService _instance;

	private final InstantiationContext _context;

	private final Object _egressLock = new Object();

	/**
	 * The way out of {@link WebFetchTool}, <code>null</code> as long as nothing was fetched.
	 */
	private Egress _egress;

	/**
	 * Whether this service is started, so that {@link #egress()} may start the proxy.
	 */
	private boolean _egressAvailable;

	private WebSearchEngine _searchEngine;

	private BrowsingPolicies _browsingPolicies = BrowsingPolicies.unrestricted();

	/**
	 * Creates a {@link WebToolsService} from configuration.
	 */
	public WebToolsService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_context = context;
	}

	/**
	 * The running instance, or {@code null} if the service is not started.
	 */
	public static WebToolsService getInstance() {
		return _instance;
	}

	@Override
	protected void startUp() {
		super.startUp();
		// Resolve the policy BEFORE the instance becomes visible: a half-started service whose
		// browsing policy is still the unrestricted placeholder would answer one tool call with the
		// opposite of what an administrator wrote.
		try {
			_browsingPolicies = BrowsingPolicies.of(getConfig().getBrowsing());
		} catch (IllegalArgumentException ex) {
			// A policy name nobody declared is an administrator's mistake in a security setting, so
			// it is reported to them as one rather than logged and worked around.
			throw new ConfigurationError(ResKey.text(ex.getMessage()), ex);
		}
		synchronized (_egressLock) {
			_egressAvailable = true;
		}
		_instance = this;
		PolymorphicConfiguration<? extends WebSearchEngine> engineConfig = getConfig().getSearchEngine();
		_searchEngine = engineConfig == null ? null : _context.getInstance(engineConfig);
		if (_searchEngine == null) {
			Logger.info("No web search engine configured; webSearch will be unavailable until one is set.",
				WebToolsService.class);
		}
		Logger.info("Browsing governance: " + _browsingPolicies.describe() + ".", WebToolsService.class);
	}

	@Override
	protected void shutDown() {
		_instance = null;
		Egress egress;
		synchronized (_egressLock) {
			_egressAvailable = false;
			egress = _egress;
			_egress = null;
		}
		WebSearchEngine searchEngine = _searchEngine;
		_searchEngine = null;
		_browsingPolicies = BrowsingPolicies.unrestricted();
		// Each step runs also when one before it fails.
		try {
			if (searchEngine != null) {
				searchEngine.close();
			}
		} finally {
			try {
				if (egress != null) {
					egress.close();
				}
			} finally {
				super.shutDown();
			}
		}
	}

	/**
	 * The way out of {@link WebFetchTool}. The proxy and its client are started with the first
	 * call.
	 *
	 * @return The proxy and the client to fetch with, <code>null</code> if this service is not
	 *         started.
	 */
	Egress egress() {
		synchronized (_egressLock) {
			if (!_egressAvailable) {
				return null;
			}
			if (_egress == null) {
				_egress = Egress.through(
					FilteringProxy.start(host -> null, FilteringProxy.ssrfResolver(), EGRESS_SESSIONS));
			}
			return _egress;
		}
	}

	/**
	 * The way out of {@link WebFetchTool}, if it is started.
	 *
	 * @return <code>null</code>, as long as nothing was fetched through this service.
	 */
	Egress startedEgress() {
		synchronized (_egressLock) {
			return _egress;
		}
	}

	/**
	 * The configured browsing policies; never {@code null}.
	 */
	public BrowsingPolicies browsingPolicies() {
		return _browsingPolicies;
	}

	/**
	 * The browsing policy binding a run of the given account.
	 *
	 * <p>
	 * Static and null-safe on purpose: the callers are tools and browser sessions that also decide
	 * while this service is not started, and "not started" means "nothing configured", which means
	 * unrestricted.
	 * </p>
	 *
	 * @param account
	 *        The acting account, may be {@code null}.
	 * @return The policy; never {@code null}.
	 */
	public static BrowsingPolicy policyFor(Person account) {
		WebToolsService service = getInstance();
		return service == null ? BrowsingPolicy.unrestricted() : service.browsingPolicies().forAccount(account);
	}

	/**
	 * The browsing policy binding a run whose account holds the given roles.
	 *
	 * @param roleNames
	 *        The roles held on the security root.
	 * @return The policy; never {@code null}.
	 */
	public static BrowsingPolicy policyForRoles(Collection<String> roleNames) {
		WebToolsService service = getInstance();
		return service == null ? BrowsingPolicy.unrestricted()
			: service.browsingPolicies().forRoles(roleNames);
	}

	/**
	 * The browsing policy binding the account of the running thread.
	 *
	 * @return The policy; never {@code null}.
	 */
	public static BrowsingPolicy currentPolicy() {
		return policyFor(BrowsingPolicies.currentAccountQuietly());
	}

	/**
	 * The configured search engine, or {@code null} if web search is not configured.
	 */
	public WebSearchEngine getSearchEngine() {
		return _searchEngine;
	}

	/**
	 * Default maximum number of search results.
	 */
	public int getMaxResults() {
		return getConfig().getMaxResults();
	}

	/**
	 * Per-request fetch timeout in seconds.
	 */
	public int getFetchTimeoutSeconds() {
		return getConfig().getFetchTimeoutSeconds();
	}

	/**
	 * Maximum number of bytes read per fetch.
	 */
	public int getFetchMaxBytes() {
		return getConfig().getFetchMaxBytes();
	}

	/**
	 * Maximum number of characters of extracted text one fetch answer shows.
	 */
	public int getFetchMaxChars() {
		return getConfig().getFetchMaxChars();
	}

	/**
	 * Which agent runs may open only the web addresses they were given.
	 */
	public UrlProvenanceScope getUrlProvenance() {
		return getConfig().getUrlProvenance();
	}

	/**
	 * {@link TypedRuntimeModule} for {@link WebToolsService}.
	 */
	public static final class Module extends TypedRuntimeModule<WebToolsService> {

		/** Singleton {@link Module} instance. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<WebToolsService> getImplementation() {
			return WebToolsService.class;
		}
	}
}
