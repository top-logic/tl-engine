/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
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
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.constraint.annotation.Bound;
import com.top_logic.basic.config.constraint.annotation.Comparision;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.HttpClients;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.layout.form.values.edit.annotation.PropertyGroup;

/**
 * What the agents may do on the web: the search engine of the web search, the limits for reading a
 * web page, the websites that are allowed, and the copies of the pages that the agents read.
 *
 * @implNote The service holds the configuration of the web tools ({@link WebSearchTool},
 *           {@link WebFetchTool}). The {@link Config#getBrowsing() allowed websites} configured
 *           here are the answer of the application to "which websites may the agent of this user
 *           open", and they bind every way out of the application: the browser tool, the web
 *           search and the tool for reading a web page. They sit <em>above</em> {@link UrlSafety},
 *           which answers the different question of whether an address may be connected to at all
 *           and is enforced independently, unconditionally and without configuration.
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
	 * The web search of the agents: the search service it uses and the number of results.
	 */
	@PropertyGroup
	@Label("Web search")
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	public @interface WebSearchGroup {
		// Pure marker.
	}

	/**
	 * The limits of the tool for reading a web page (<code>webFetch</code>): how long an agent waits for a page,
	 * and how much text of a page it gets at once.
	 */
	@PropertyGroup
	@Label("Reading pages")
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	public @interface PageReadingGroup {
		// Pure marker.
	}

	/**
	 * The application can keep a copy of every web page that an agent read. A source reference in
	 * an answer then still shows what the page said when the agent read it.
	 */
	@PropertyGroup
	@Label("Copies of read pages")
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	public @interface PageCopiesGroup {
		// Pure marker.
	}

	/**
	 * Configuration of {@link WebToolsService}.
	 */
	@DisplayOrder({
		Config.SEARCH_ENGINE,
		Config.MAX_RESULTS,
		Config.FETCH_TIMEOUT_SECONDS,
		Config.FETCH_MAX_CHARS,
		Config.BROWSING,
		Config.ARCHIVE_PAGES,
		Config.ARCHIVE_RETENTION_DAYS,
		Config.FETCH_MAX_BYTES,
		Config.URL_PROVENANCE,
	})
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
		 * Configuration property name for the switch of the page archive.
		 *
		 * @see #isArchivePages()
		 */
		String ARCHIVE_PAGES = "archive-pages";

		/**
		 * Configuration property name for the retention time of the page archive.
		 *
		 * @see #getArchiveRetentionDays()
		 */
		String ARCHIVE_RETENTION_DAYS = "archive-retention-days";

		/**
		 * The search service that the web search of the agents uses.
		 *
		 * <p>
		 * Without a search engine, the agents cannot search the web. They can still read a web page
		 * whose address they know.
		 * </p>
		 *
		 * @see #SEARCH_ENGINE
		 */
		@Name(SEARCH_ENGINE)
		@Nullable
		@WebSearchGroup
		PolymorphicConfiguration<? extends WebSearchEngine> getSearchEngine();

		/**
		 * How many results a web search returns, if the agent asks for no other number.
		 *
		 * @see #MAX_RESULTS
		 */
		@Name(MAX_RESULTS)
		@IntDefault(5)
		@Label("Results per search")
		@WebSearchGroup
		int getMaxResults();

		/**
		 * How many seconds an agent waits for the answer of a web page. After this time, reading
		 * the page fails and the agent gets an error message.
		 *
		 * @see #FETCH_TIMEOUT_SECONDS
		 */
		@Name(FETCH_TIMEOUT_SECONDS)
		@IntDefault(30)
		@Label("Wait time for a page (seconds)")
		@PageReadingGroup
		int getFetchTimeoutSeconds();

		/**
		 * How many bytes of a page are loaded at most.
		 *
		 * <p>
		 * Of a larger HTML page or text, the part up to this size is read. A larger PDF file is not
		 * read at all, because a PDF file cannot be read without its end.
		 * </p>
		 *
		 * @see #FETCH_MAX_BYTES
		 */
		@Name(FETCH_MAX_BYTES)
		@IntDefault(WebFetchTool.DEFAULT_MAX_BYTES)
		@Label("Maximum page size (bytes)")
		@Advanced
		int getFetchMaxBytes();

		/**
		 * How many characters of the text of a page an agent gets in one answer.
		 *
		 * <p>
		 * A longer page is read in parts of this size: the agent asks for the next part.
		 * </p>
		 *
		 * @implNote Each answer tells the agent the offset at which the next part starts. This
		 *           value is the only cap on such an answer: the limit of an agent on the size of
		 *           a tool answer does not apply to it, so that the agent loop does not cut a part
		 *           in the middle.
		 *
		 * @see #FETCH_MAX_CHARS
		 */
		@Name(FETCH_MAX_CHARS)
		@IntDefault(WebFetchTool.DEFAULT_MAX_CHARS)
		@Label("Text per answer (characters)")
		@PageReadingGroup
		int getFetchMaxChars();

		/**
		 * Which websites the agents may open: with a web search, when reading a web page, and with
		 * the browser.
		 *
		 * <p>
		 * A rule set applies to the users with a role, or to all users without a named role. While
		 * no rule set is chosen, every website is allowed. An administrator is bound too. An address
		 * inside the own network is never opened. The browser opens a website only if the browser
		 * tools service allows its domain too.
		 * </p>
		 *
		 * @implNote The browser tools service is the service <code>BrowserToolsService</code> of the
		 *           optional module <code>tl-ai-browser</code>, which this module does not depend on.
		 *           Its domain lists and the rule set of the user must both permit a website.
		 *
		 * @see #BROWSING
		 */
		@Name(BROWSING)
		@ItemDefault
		@Label("Allowed websites")
		BrowsingPolicyConfig getBrowsing();

		/**
		 * With this rule, an agent opens only an address that its user wrote, that a web search
		 * returned or that a page it read links to. A manipulated web page can then not make the
		 * agent open an address that carries data of the application.
		 *
		 * <p>
		 * {@link UrlProvenanceScope#ALL} also protects the agent of the chat, but this agent can
		 * then not open an address that it knows itself. Subagents work without anybody watching,
		 * so the rule applies to them by default.
		 * </p>
		 *
		 * @implNote The default restricts the runs that another run started, such as research
		 *           workers, which read untrusted pages and have nobody watching them.
		 *
		 * @see #URL_PROVENANCE
		 */
		@Name(URL_PROVENANCE)
		@FormattedDefault("SUBAGENTS")
		@Label("Open known addresses only")
		@Advanced
		UrlProvenanceScope getUrlProvenance();

		/**
		 * Whether a copy of every web page that an agent read is kept.
		 *
		 * <p>
		 * With a copy, a source reference still shows what the page said, also after the page
		 * changed or disappeared. Without copies, a source reference leads to the current page
		 * only.
		 * </p>
		 *
		 * @see #ARCHIVE_PAGES
		 */
		@Name(ARCHIVE_PAGES)
		@BooleanDefault(true)
		@Label("Keep copies")
		@PageCopiesGroup
		boolean isArchivePages();

		/**
		 * After how many days the copy of a web page is deleted. 0 keeps every copy.
		 *
		 * <p>
		 * A source reference to a deleted copy leads to the current page. A copy that a kept
		 * research run refers to is kept as long as that run.
		 * </p>
		 *
		 * @see #ARCHIVE_RETENTION_DAYS
		 */
		@Name(ARCHIVE_RETENTION_DAYS)
		@IntDefault(DEFAULT_ARCHIVE_RETENTION_DAYS)
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 0)
		@Label("Delete copies after (days)")
		@PageCopiesGroup
		int getArchiveRetentionDays();
	}

	/**
	 * The days a copy of a web page is kept in an installation that sets none, and while this
	 * service is not running.
	 *
	 * @see Config#getArchiveRetentionDays()
	 */
	public static final int DEFAULT_ARCHIVE_RETENTION_DAYS = 90;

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
	 * Whether a copy of every web page an agent read is kept; it is while this service is not
	 * running.
	 *
	 * @see Config#isArchivePages()
	 */
	public static boolean archivesPages() {
		WebToolsService service = _instance;
		return service == null || service.getConfig().isArchivePages();
	}

	/**
	 * After how many days the copy of a web page is deleted; 0 keeps every copy.
	 *
	 * @see Config#getArchiveRetentionDays()
	 */
	public static int archiveRetentionDays() {
		WebToolsService service = _instance;
		return service == null ? DEFAULT_ARCHIVE_RETENTION_DAYS : service.getConfig().getArchiveRetentionDays();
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
