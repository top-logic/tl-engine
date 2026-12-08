/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.util.Collection;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.constraint.annotation.Bound;
import com.top_logic.basic.config.constraint.annotation.Comparision;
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

		/**
		 * Whether a copy of every web page an agent read is kept, so that a citation of the page
		 * still shows what the page said after it changed or disappeared.
		 *
		 * <p>
		 * Without it a web citation links to the live page only.
		 * </p>
		 *
		 * @see #ARCHIVE_PAGES
		 */
		@Name(ARCHIVE_PAGES)
		@BooleanDefault(true)
		boolean isArchivePages();

		/**
		 * After how many days the copy of a web page is deleted; 0 keeps every copy.
		 *
		 * <p>
		 * A citation of a deleted copy still links to the live page. A copy a kept research run
		 * references is kept as long as the run.
		 * </p>
		 *
		 * @see #ARCHIVE_RETENTION_DAYS
		 */
		@Name(ARCHIVE_RETENTION_DAYS)
		@IntDefault(DEFAULT_ARCHIVE_RETENTION_DAYS)
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 0)
		int getArchiveRetentionDays();
	}

	/**
	 * The days a copy of a web page is kept in an installation that sets none, and while this
	 * service is not running.
	 *
	 * @see Config#getArchiveRetentionDays()
	 */
	public static final int DEFAULT_ARCHIVE_RETENTION_DAYS = 90;

	private static volatile WebToolsService _instance;

	private final InstantiationContext _context;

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
		_searchEngine = null;
		_browsingPolicies = BrowsingPolicies.unrestricted();
		super.shutDown();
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
	 * Static and null-safe on purpose: every caller is a tool or a browser session that must keep
	 * working when this service is not started, and "not started" means "nothing configured", which
	 * means unrestricted.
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
