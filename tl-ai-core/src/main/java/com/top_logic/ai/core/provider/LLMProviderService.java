/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.ReadOnly;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.NonNegative;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.HttpClientRegistry;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.func.Function1;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.AgentTuning;
import com.top_logic.ai.core.pdf.PdfPages;
import com.top_logic.ai.core.provider.catalog.CatalogModel;
import com.top_logic.ai.core.provider.catalog.CatalogProvider;
import com.top_logic.ai.core.provider.catalog.CatalogStatus;
import com.top_logic.ai.core.provider.catalog.ModelCatalog;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.provider.catalog.ModelCatalogStore;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;
import com.top_logic.ai.core.provider.catalog.ModelsDevFetcher;
import com.top_logic.ai.core.provider.catalog.ProviderOptions;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.ai.core.provider.chatcompletions.ReasoningOffParameters;
import com.top_logic.ai.core.provider.health.FailoverConfig;
import com.top_logic.ai.core.provider.health.ModelAvailability;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.util.error.TopLogicException;

/**
 * The LLM providers of this installation: which models exist and how to reach them, what is known
 * about each model, and where a run goes when its model cannot answer.
 *
 * <p>
 * The service configuration is organized into these sections:
 * </p>
 * <ol>
 * <li><b>Providers</b> - connection details for each LLM provider (API keys, base URLs, model
 * allowlists). Each provider entry defines how to reach a specific LLM API endpoint and which
 * models are enabled.</li>
 * <li><b>Failover</b> - where a run goes when the model it was configured with cannot answer.</li>
 * <li><b>Model Catalog</b> - where the metadata describing each model's capabilities (tool
 * calling, reasoning, temperature support) and limits (context window, max output tokens) comes
 * from: the copy of the <a href="https://models.dev">models.dev</a> catalog bundled with the
 * application, or the catalog an administrator {@link #updateCatalog() updated} from models.dev and
 * stored in the database, with optional manual overrides for local or unlisted models. The metadata
 * of a model is that of the provider serving it.</li>
 * </ol>
 *
 * <p>
 * The metadata resolved from these sources is state of the running service, not part of its
 * configuration.
 * </p>
 *
 * <p>
 * Which agent runs on which of these models is configured on {@link AgentRuntimeService}. This
 * service was called {@code LLMService} before; a configuration that still names that service stops
 * the application from starting, with a message that says where each of its sections now belongs -
 * see {@link LLMService}.
 * </p>
 *
 * @see LLMProviderConfig
 * @see AgentFactory
 * @see #catalog()
 * @see #getModel(ModelRef)
 */
@ServiceDependencies({ SecretStoreService.Module.class, ConnectionPoolRegistry.Module.class })
@Label("LLM providers")
@ServiceCategory.Of(AICategory.class)
public class LLMProviderService extends ConfiguredManagedClass<LLMProviderService.Config<?>> {

	/**
	 * Provides the model references of the running {@link LLMProviderService} instance.
	 *
	 * <p>
	 * This does not require a {@link com.top_logic.basic.config.annotation.Container @Container}
	 * chain to resolve the provider map. This makes it suitable for contexts where the container
	 * reference is not yet set, such as during creation of a new {@link AgentRuntimeService.AgentOverride} entry in a
	 * keyed map.
	 * </p>
	 *
	 * @see LLMProviderService#getModelReferences()
	 */
	public static class ServiceModelOptions extends Function0<List<ModelRef>> {
		@Override
		public List<ModelRef> apply() {
			if (!LLMProviderService.Module.INSTANCE.isActive()) {
				return List.of();
			}
			return LLMProviderService.getInstance().getModelReferences();
		}
	}

	/**
	 * Configuration interface for {@link LLMProviderService}.
	 */
	@DisplayOrder({
		Config.PROVIDERS,
		Config.FAILOVER,
		Config.MODEL_CATALOG,
		Config.PDF_CACHE_SIZE,
	})
	public interface Config<I extends LLMProviderService> extends ConfiguredManagedClass.Config<I> {

		/**
		 * Configuration property name for providers.
		 *
		 * @see #getProviders()
		 */
		String PROVIDERS = "providers";

		/**
		 * Configuration property name for the model catalog.
		 *
		 * @see #getModelCatalog()
		 */
		String MODEL_CATALOG = "model-catalog";

		/**
		 * Configuration property name for the failover section.
		 *
		 * @see #getFailover()
		 */
		String FAILOVER = "failover";

		/**
		 * Configuration property name for the size of the cache of converted PDFs.
		 *
		 * @see #getPdfCacheSize()
		 */
		String PDF_CACHE_SIZE = "pdf-cache-size";

		/**
		 * The configured LLM providers, keyed by provider name.
		 *
		 * <p>
		 * Each entry carries provider-specific properties. A provider is added either from the
		 * model catalog, prefilled with its address, the reference to its API key and its models, or
		 * as a provider of one of the provider classes, configured from scratch, see
		 * {@link ProviderOptions}.
		 * </p>
		 */
		@Name(PROVIDERS)
		@EntryTag("provider")
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		@Options(fun = ProviderOptions.class, mapping = ProviderOptions.Mapping.class)
		@OptionLabels(ProviderOptions.Labels.class)
		Map<String, LLMProviderConfig.Config> getProviders();

		/**
		 * Where the metadata describing each model's capabilities and limits comes from.
		 *
		 * <p>
		 * The metadata is taken from the <a href="https://models.dev">models.dev</a> catalog.
		 * Manual overrides can be added for models not listed in the catalog (e.g. local or
		 * custom-hosted models).
		 * </p>
		 *
		 * @see #MODEL_CATALOG
		 */
		@Name(MODEL_CATALOG)
		ModelCatalogConfig getModelCatalog();

		/**
		 * Where a run goes when the model it was configured with cannot answer, and how long this
		 * installation remembers that a model could not.
		 *
		 * <p>
		 * Empty by default, and an empty section changes nothing.
		 * </p>
		 *
		 * @see #FAILOVER
		 */
		@Name(FAILOVER)
		FailoverConfig getFailover();

		/**
		 * The most characters of converted PDFs this service keeps in memory.
		 *
		 * <p>
		 * A provider that {@link PdfInput#CONVERT converts} PDFs sends the pages of a PDF as text and
		 * images with every request of its conversation. The converted pages are kept, so that a PDF
		 * is converted once; the conversions used least recently are dropped when the text and the
		 * image data of all kept ones exceed this size. A dropped PDF is converted again when it is
		 * sent the next time. With 0, nothing is kept.
		 * </p>
		 *
		 * @see #PDF_CACHE_SIZE
		 */
		@Name(PDF_CACHE_SIZE)
		@Label("PDF conversion cache size")
		@IntDefault(PdfPages.DEFAULT_MAX_CACHE_CHARS)
		@Constraint(NonNegative.class)
		int getPdfCacheSize();

	}

	/**
	 * Configuration for the model metadata catalog.
	 *
	 * <p>
	 * Says where the metadata about each model's capabilities (tool calling, reasoning,
	 * temperature support) and limits (context window, max output tokens) comes from, for all
	 * models configured in the provider section. The service uses the copy of the
	 * <a href="https://models.dev">models.dev</a> catalog bundled with the application, until an
	 * administrator {@link LLMProviderService#updateCatalog() updates} it from the
	 * {@link #getCatalogUrl() catalog URL}. Models not found in the catalog
	 * (e.g. locally hosted models) can be defined manually in the
	 * {@link #getModelOverrides() model overrides}. The resolved metadata is not part of this
	 * configuration.
	 * </p>
	 *
	 * @see LLMProviderService#catalog()
	 */
	public interface ModelCatalogConfig extends ConfigurationItem {

		/** Default catalog URL. */
		String DEFAULT_CATALOG_URL = "https://models.dev/api.json";

		/** @see #getCatalogUrl() */
		String CATALOG_URL = "catalog-url";

		/** @see #getModelOverrides() */
		String MODEL_OVERRIDES = "model-overrides";

		/**
		 * The URL an {@link LLMProviderService#updateCatalog() update} downloads the model catalog
		 * from.
		 *
		 * <p>
		 * The request is made only when an administrator updates the catalog; the operation of the
		 * installation must allow it.
		 * </p>
		 *
		 * @see #CATALOG_URL
		 */
		@Name(CATALOG_URL)
		@StringDefault(DEFAULT_CATALOG_URL)
		@ReadOnly
		String getCatalogUrl();

		/**
		 * Manually defined model metadata for models not in the catalog.
		 *
		 * <p>
		 * Use this for local models or <code>OpenAI</code>-compatible endpoints whose models are not listed
		 * on models.dev. Entries here take precedence over catalog entries with the same name, at every
		 * provider serving the model; what an entry does not state is taken from the catalog.
		 * </p>
		 *
		 * <p>
		 * An entry may also give a model its prices, in US dollars per million tokens. A model
		 * without a price costs nothing in a money budget.
		 * </p>
		 *
		 * @see #MODEL_OVERRIDES
		 */
		@Name(MODEL_OVERRIDES)
		@Label("Model overrides")
		@EntryTag("model")
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		Map<String, ModelCatalogEntry.OverrideConfig> getModelOverrides();
	}

	/**
	 * The time the download of an {@link #updateCatalog() update} of the model catalog may take,
	 * from name resolution to the last byte.
	 *
	 * <p>
	 * The catalog is about 7 MB, which a link of 1 Mbit/s still transfers within this time.
	 * </p>
	 */
	private static final Duration CATALOG_DEADLINE = Duration.ofSeconds(60);

	private static volatile LLMProviderService _instance;

	private final InstantiationContext _context;

	/**
	 * Named provider configs, keyed by the provider config name, in configuration order.
	 */
	private Map<String, LLMProviderConfig> _providerConfigs;

	/**
	 * The HTTP clients of the providers this service handed out. A client that nobody uses any more
	 * is not kept.
	 */
	private final HttpClientRegistry _httpClients = HttpClientRegistry.weak();

	/**
	 * The converter of PDFs of the providers this service hands out, which keeps its conversions
	 * beyond the run of one provider.
	 */
	private final PdfPages _pdfPages;

	/**
	 * The resolved model metadata together with the status of the catalog it was taken from, or
	 * <code>null</code> while the service is not running.
	 *
	 * <p>
	 * Replaced as a whole, under the lock of this service, so that readers never see models and a
	 * status that do not belong together.
	 * </p>
	 */
	private volatile ModelCatalog _catalog;

	/**
	 * The entries of the bundled catalog for the models of the configured providers, by catalog
	 * provider ID and model name, each marked as {@link ResolvedModel.Origin#BUNDLED bundled}; empty
	 * while the service is not running.
	 */
	private volatile Map<String, Map<String, ResolvedModel>> _bundledCatalog = Map.of();

	/**
	 * The providers of the applied catalog, read when first asked for; <code>null</code> before and
	 * whenever the applied catalog changes.
	 *
	 * @see #catalogProviders()
	 */
	private volatile CatalogProviders _catalogProviders;

	/**
	 * Serializes {@link #updateCatalog()} and {@link #resetCatalog()}.
	 */
	private final Object _catalogUpdateLock = new Object();

	/**
	 * What every model is currently known to be good for.
	 *
	 * <p>
	 * A component rather than a service of its own - see {@link ModelAvailability} for why. It is
	 * replaced on every start, so a restart of this service is also the blunt way to clear every
	 * mark.
	 * </p>
	 */
	private volatile ModelAvailability _health = new ModelAvailability(null, Clock.systemUTC());

	/**
	 * Creates a new {@link LLMProviderService} from configuration.
	 *
	 * @param context
	 *        The instantiation context for error reporting.
	 * @param config
	 *        The service configuration.
	 */
	@CalledByReflection
	public LLMProviderService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_context = context;
		_pdfPages = new PdfPages(PdfPages.DEFAULT_MAX_CACHE_ENTRIES, config.getPdfCacheSize());
	}

	/**
	 * The converter of PDFs of the providers this service hands out, which keeps at most
	 * {@link Config#getPdfCacheSize()} characters of conversions.
	 */
	PdfPages pdfPages() {
		return _pdfPages;
	}

	/**
	 * Returns the singleton instance of the {@link LLMProviderService}.
	 *
	 * @return The service instance, or {@code null} if not yet started.
	 */
	public static LLMProviderService getInstance() {
		return _instance;
	}

	/**
	 * What every model of this installation is currently known to be good for.
	 *
	 * <p>
	 * Never <code>null</code>, and usable before {@link #startUp()} has read the configuration: an
	 * installation that configured no lifetimes gets the shipped ones.
	 * </p>
	 *
	 * @see ModelAvailability
	 */
	public ModelAvailability modelHealth() {
		return _health;
	}

	/**
	 * The models a run configured with the given model reference may use, in order.
	 *
	 * <p>
	 * The first entry is always the reference itself, so a model with no configured chain yields a
	 * list of one and nothing about that run changes. The rest is the {@code <failover>} section's
	 * chain for that model name, whichever provider was asked to serve it.
	 * </p>
	 *
	 * <p>
	 * Each entry is {@link #resolve(ModelRef) resolved} where it can be; one that cannot is kept as
	 * given and reported when the run tries it.
	 * </p>
	 *
	 * @param configured
	 *        The model the run was configured with; may be <code>null</code>, which yields an
	 *        empty list.
	 * @return An immutable list, the configured reference first; never <code>null</code>.
	 */
	public List<ModelRef> failoverChain(ModelRef configured) {
		if (configured == null) {
			return List.of();
		}
		ModelRef first = resolvedOrGiven(configured);
		FailoverConfig failover = getConfig().getFailover();
		FailoverConfig.Chain chain = failover == null ? null : failover.getChains().get(first.model());
		if (chain == null || chain.getFallbacks().isEmpty()) {
			return List.of(first);
		}
		List<ModelRef> result = new ArrayList<>();
		result.add(first);
		for (FailoverConfig.Target fallback : chain.getFallbacks()) {
			ModelRef target = resolvedOrGiven(fallback.getModel());
			// A chain that names the model it is the way out of, or names one twice, would spend a
			// turn re-trying what just failed. Dropped here rather than refused at start-up: the
			// duplicate may be the same model served by a second provider, which is legitimate.
			if (!result.contains(target)) {
				result.add(target);
			}
		}
		return List.copyOf(result);
	}

	/**
	 * The given reference {@link #resolve(ModelRef) resolved}, or the reference itself if it does
	 * not resolve.
	 */
	private ModelRef resolvedOrGiven(ModelRef ref) {
		ModelRef target = route(ref).target();
		return target == null ? ref : target;
	}

	@Override
	protected void startUp() {
		super.startUp();
		// Before anything else: a configuration of the old service is not read by anybody, so an
		// application that still has one would run on whatever tl-ai ships - other providers, no keys,
		// other limits - without a word. The engine knows no alias for a renamed service.
		LLMService.refuseOldConfiguration(_context);
		_instance = this;
		ModelDiscoveryHelper.clearCache();

		Map<String, LLMProviderConfig> providerConfigs = new LinkedHashMap<>();
		for (Map.Entry<String, LLMProviderConfig.Config> entry : getConfig().getProviders().entrySet()) {
			providerConfigs.put(entry.getKey(), _context.getInstance(entry.getValue()));
		}

		// Not Map.copyOf(): the order of the providers decides which one serves the default model.
		_providerConfigs = Collections.unmodifiableMap(providerConfigs);

		refuseUnroutableReferences();

		// Built here rather than in the constructor so that a restart of this service - the blunt
		// way to clear every mark - also picks up changed lifetimes.
		_health = new ModelAvailability(getConfig().getFailover(), Clock.systemUTC());

		// --- Catalog phase ---
		ModelCatalogConfig catalogConfig = getConfig().getModelCatalog();
		Map<String, Set<String>> catalogRequested = catalogRequest();

		Map<String, Map<String, ModelInfo>> bundled =
			catalogRequested.isEmpty() ? Map.of() : ModelsDevFetcher.loadSnapshot(catalogRequested);
		_bundledCatalog = withOrigin(bundled, ResolvedModel.Origin.BUNDLED);
		ModelCatalogStore.StoredCatalog stored = readStoredCatalog(catalogRequested);
		installCatalog(stored);

		int overrideCount = catalogConfig == null ? 0 : catalogConfig.getModelOverrides().size();
		Logger.info("LLMProviderService started with " +
			getConfig().getProviders().size() + " provider(s), " +
			sizeOf(bundled) + " model(s) from the bundled catalog" +
			(stored == null ? "" : ", " + sizeOf(stored.models()) + " model(s) from the catalog updated at "
				+ stored.updatedAt()) +
			(overrideCount > 0 ? ", " + overrideCount + " model override(s)" : "") + ".",
			LLMProviderService.class);
	}

	private static int sizeOf(Map<String, Map<String, ModelInfo>> models) {
		return models.values().stream().mapToInt(Map::size).sum();
	}

	/**
	 * The models to look up in the catalog, by catalog provider ID; empty when the service has no
	 * catalog configuration.
	 */
	private Map<String, Set<String>> catalogRequest() {
		if (getConfig().getModelCatalog() == null) {
			return Map.of();
		}
		return buildCatalogProviderModels();
	}

	/**
	 * The store of the updated catalog, <code>null</code> when the application has no database.
	 */
	private static ModelCatalogStore catalogStore() {
		if (!ConnectionPoolRegistry.Module.INSTANCE.isActive()) {
			return null;
		}
		return new ModelCatalogStore(ConnectionPoolRegistry.getDefaultConnectionPool());
	}

	/**
	 * The updated catalog stored in the database, <code>null</code> when none is stored or it
	 * cannot be read.
	 *
	 * <p>
	 * A stored catalog that cannot be read does not stop the start: the catalog is metadata, and
	 * the bundled copy applies instead.
	 * </p>
	 */
	private static ModelCatalogStore.StoredCatalog readStoredCatalog(Map<String, Set<String>> requested) {
		if (requested.isEmpty()) {
			return null;
		}
		ModelCatalogStore store = catalogStore();
		if (store == null) {
			return null;
		}
		try {
			return store.read(requested);
		} catch (SQLException | IOException | RuntimeException ex) {
			Logger.warn("The updated model catalog stored in the database cannot be read ("
				+ ExceptionUtil.reason(ex) + "); the bundled catalog applies.", ex, LLMProviderService.class);
			return null;
		}
	}

	/**
	 * Downloads the model catalog from the configured {@link ModelCatalogConfig#getCatalogUrl()
	 * catalog URL}, stores it in the database and installs it in this service.
	 *
	 * <p>
	 * From then on the downloaded catalog applies, also after a restart, completed by the bundled
	 * copy for the models it does not list, and with the {@link ModelCatalogConfig#getModelOverrides()
	 * model overrides} applied over it. The download is checked before anything is changed: a
	 * catalog that cannot be downloaded or read leaves the stored and the applied catalog as they
	 * are.
	 * </p>
	 *
	 * @return The status of the catalog after the update.
	 * @throws TopLogicException
	 *         If the catalog cannot be downloaded, cannot be read, or cannot be stored.
	 *
	 * @see #resetCatalog()
	 */
	public CatalogStatus updateCatalog() {
		ModelCatalogStore store = requireCatalogStore();
		ModelCatalogConfig catalogConfig = getConfig().getModelCatalog();
		String url = catalogConfig == null ? ModelCatalogConfig.DEFAULT_CATALOG_URL : catalogConfig.getCatalogUrl();
		synchronized (_catalogUpdateLock) {
			Path file;
			try {
				file = Files.createTempFile("model-catalog", ".json");
			} catch (IOException ex) {
				throw new TopLogicException(
					I18NConstants.ERROR_MODEL_CATALOG_DOWNLOAD_FAILED__URL_REASON.fill(url, ExceptionUtil.reason(ex)),
					ex);
			}
			try {
				Instant updatedAt = Clock.systemUTC().instant();
				try {
					ModelsDevFetcher.download(url, file, CATALOG_DEADLINE);
				} catch (IOException ex) {
					throw new TopLogicException(
						I18NConstants.ERROR_MODEL_CATALOG_DOWNLOAD_FAILED__URL_REASON.fill(url, ExceptionUtil.reason(ex)),
						ex);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					throw new TopLogicException(
						I18NConstants.ERROR_MODEL_CATALOG_DOWNLOAD_FAILED__URL_REASON.fill(url, ExceptionUtil.reason(ex)),
						ex);
				}
				ModelCatalogStore.StoredCatalog stored;
				try {
					stored = store.store(file, url, updatedAt, catalogRequest());
				} catch (IOException ex) {
					throw new TopLogicException(
						I18NConstants.ERROR_MODEL_CATALOG_UNREADABLE__URL_REASON.fill(url, ExceptionUtil.reason(ex)), ex);
				} catch (SQLException ex) {
					throw new TopLogicException(
						I18NConstants.ERROR_MODEL_CATALOG_NOT_STORED__REASON.fill(ExceptionUtil.reason(ex)), ex);
				}
				installCatalog(stored);
				Logger.info("Updated the model catalog from " + url + ": " + sizeOf(stored.models())
					+ " model(s) of the configured providers.", LLMProviderService.class);
			} finally {
				try {
					Files.deleteIfExists(file);
				} catch (IOException ex) {
					Logger.warn("Could not delete the downloaded model catalog " + file + ": " + ex.getMessage(),
						LLMProviderService.class);
				}
			}
		}
		return catalogStatus();
	}

	/**
	 * Removes the {@link #updateCatalog() updated} catalog from the database and installs the
	 * catalog bundled with the application in this service, with the model overrides applied over
	 * it.
	 *
	 * @return The status of the catalog after the reset.
	 * @throws TopLogicException
	 *         If the stored catalog cannot be removed.
	 */
	public CatalogStatus resetCatalog() {
		ModelCatalogStore store = requireCatalogStore();
		synchronized (_catalogUpdateLock) {
			try {
				store.clear();
			} catch (SQLException ex) {
				throw new TopLogicException(
					I18NConstants.ERROR_MODEL_CATALOG_NOT_STORED__REASON.fill(ExceptionUtil.reason(ex)), ex);
			}
			installCatalog(null);
		}
		Logger.info("Reset the model catalog to the bundled copy.", LLMProviderService.class);
		return catalogStatus();
	}

	private static ModelCatalogStore requireCatalogStore() {
		ModelCatalogStore store = catalogStore();
		if (store == null) {
			throw new TopLogicException(I18NConstants.ERROR_MODEL_CATALOG_NO_DATABASE);
		}
		return store;
	}

	/**
	 * Makes the given catalog the one {@link #catalog()} and {@link #getModel(ModelRef)} answer from,
	 * completed by the bundled catalog for the models it does not list, with the manual overrides
	 * applied over it.
	 *
	 * @param stored
	 *        The updated catalog; <code>null</code> for the bundled catalog alone.
	 */
	private synchronized void installCatalog(ModelCatalogStore.StoredCatalog stored) {
		ModelCatalogConfig catalogConfig = getConfig().getModelCatalog();
		Map<String, ModelCatalogEntry.OverrideConfig> overrides =
			catalogConfig == null ? Map.of() : catalogConfig.getModelOverrides();

		// A model the updated catalog does not list for a provider keeps what the bundled one knows.
		Map<String, Map<String, ResolvedModel>> catalog = new LinkedHashMap<>();
		addAll(catalog, _bundledCatalog);
		if (stored != null) {
			addAll(catalog, withOrigin(stored.models(), ResolvedModel.Origin.REMOTE));
		}

		// Manual overrides take precedence over the catalog, at every provider.
		Map<String, ResolvedModel> unlisted = new LinkedHashMap<>();
		for (Map.Entry<String, ModelCatalogEntry.OverrideConfig> entry : overrides.entrySet()) {
			String model = entry.getKey();
			ModelCatalogEntry.OverrideConfig override = entry.getValue();
			for (Map<String, ResolvedModel> models : catalog.values()) {
				models.computeIfPresent(model, (name, listed) -> overridden(override, listed.info()));
			}
			unlisted.put(model, overridden(override, null));
		}

		Instant now = Clock.systemUTC().instant();
		CatalogStatus status;
		if (stored == null) {
			String url = catalogConfig == null ? null : catalogConfig.getCatalogUrl();
			status = new CatalogStatus(CatalogStatus.Source.BUNDLED, null, url, now);
		} else {
			status = new CatalogStatus(CatalogStatus.Source.UPDATE, stored.updatedAt(), stored.url(), now);
		}
		_catalog = new ModelCatalog(catalog, unlisted, status);
		_catalogProviders = null;
	}

	private static ResolvedModel overridden(ModelCatalogEntry.OverrideConfig override, ModelInfo listed) {
		return new ResolvedModel(ModelCatalogEntry.overrideToModelInfo(override, listed),
			ResolvedModel.Origin.OVERRIDE);
	}

	/**
	 * Adds the given entries, by catalog provider ID and model name, replacing entries of the same
	 * provider and model.
	 */
	private static void addAll(Map<String, Map<String, ResolvedModel>> result,
			Map<String, Map<String, ResolvedModel>> added) {
		for (Map.Entry<String, Map<String, ResolvedModel>> entry : added.entrySet()) {
			result.computeIfAbsent(entry.getKey(), id -> new LinkedHashMap<>()).putAll(entry.getValue());
		}
	}

	/**
	 * The given catalog metadata, each entry marked with the given origin.
	 */
	private static Map<String, Map<String, ResolvedModel>> withOrigin(Map<String, Map<String, ModelInfo>> catalog,
			ResolvedModel.Origin origin) {
		Map<String, Map<String, ResolvedModel>> result = new LinkedHashMap<>();
		for (Map.Entry<String, Map<String, ModelInfo>> provider : catalog.entrySet()) {
			Map<String, ResolvedModel> models = new LinkedHashMap<>();
			for (Map.Entry<String, ModelInfo> entry : provider.getValue().entrySet()) {
				models.put(entry.getKey(), new ResolvedModel(entry.getValue(), origin));
			}
			result.put(provider.getKey(), models);
		}
		return result;
	}

	@Override
	protected void shutDown() {
		try {
			_instance = null;
			_providerConfigs = null;
			_catalog = null;
			_catalogProviders = null;
			_bundledCatalog = Map.of();
		} finally {
			try {
				// Ends the clients of the providers that are still in use.
				_httpClients.close();
			} finally {
				super.shutDown();
			}
		}
	}

	/**
	 * Refuses the start when a configured model reference cannot be routed to exactly one
	 * provider.
	 *
	 * <p>
	 * Reported to the {@link InstantiationContext} so that a full application boot lists every
	 * problem at once, and thrown so that this start fails whoever asked for it. The context alone
	 * is not enough: {@link TypedRuntimeModule} tests it for errors <em>before</em> this method
	 * runs, so at boot the refusal would only surface as the next service's failure, and an
	 * in-app restart of this service alone would report nothing and leave an unroutable
	 * configuration running.
	 * </p>
	 */
	private void refuseUnroutableReferences() {
		List<String> refusals = refusals(getConfig().getFailover());
		if (refusals.isEmpty()) {
			return;
		}
		for (String refusal : refusals) {
			_context.error(refusal);
		}
		throw new ConfigurationError(ResKey.text("The failover configuration cannot be routed to"
			+ " providers, so this service is not running: " + String.join(" ", refusals)));
	}

	/**
	 * Everything about the given failover configuration that must stop the service from starting:
	 * every fallback that cannot be {@link #resolve(ModelRef) resolved}.
	 *
	 * <p>
	 * An abbreviated reference to a model that two providers expose is a refusal rather than a
	 * warning because there is no answer to give - the operator listed the model twice to keep the
	 * two endpoints apart, and picking either one by configuration order would be guessing which
	 * account, key or rate limit the run was meant to use.
	 * </p>
	 *
	 * <p>
	 * The model references of the agents - the default model and the agent overrides - are checked
	 * by {@link AgentRuntimeService} at its own start, through {@link #routingRefusal}.
	 * </p>
	 *
	 * @param failover
	 *        The failover section, whose fallbacks are model references; may be <code>null</code>.
	 * @return One sentence per problem, in configuration order; empty for a routable
	 *         configuration.
	 */
	private List<String> refusals(FailoverConfig failover) {
		List<String> result = new ArrayList<>();
		// A fallback is a model reference like any other, and one that cannot be routed is worse
		// than a missing fallback: it is only ever reached on the day the primary model is already
		// down, which is the worst moment to find out.
		if (failover != null) {
			for (Map.Entry<String, FailoverConfig.Chain> entry : failover.getChains().entrySet()) {
				for (FailoverConfig.Target fallback : entry.getValue().getFallbacks()) {
					String refusal = routingRefusal("The fallback for model '" + entry.getKey() + "'",
						fallback.getModel());
					if (refusal != null) {
						result.add(refusal);
					}
				}
			}
		}
		return result;
	}

	/**
	 * Why the given model reference cannot be routed to exactly one provider of this service, or
	 * <code>null</code> when it can.
	 *
	 * @param subject
	 *        Who makes the reference, the beginning of the sentence, e.g. {@code "Agent 'X'"}.
	 * @param ref
	 *        The reference; <code>null</code> is no reference and answers <code>null</code>.
	 *
	 * @see #refusal(ModelRef)
	 */
	public String routingRefusal(String subject, ModelRef ref) {
		if (ref == null) {
			return null;
		}
		ResKey refusal = refusal(ref);
		if (refusal == null) {
			return null;
		}
		return subject + ": " + ResKeyUtil.getTranslation(refusal, ResourcesModule.getLogLocale());
	}

	/**
	 * The configured provider and the model the given reference stands for.
	 *
	 * <p>
	 * The part of the reference before its first {@link ModelRef#SEPARATOR} is a provider only if a
	 * provider of this name is configured; that provider must then expose the model. Otherwise the
	 * {@link ModelRef#toString() whole reference} is the model name, and exactly one provider must
	 * expose it.
	 * </p>
	 *
	 * @param ref
	 *        The reference to resolve.
	 * @return The reference qualified by the configured provider serving it, with the model name
	 *         that provider knows the model by.
	 * @throws TopLogicException
	 *         with the {@link #refusal(ModelRef) refusal} if the reference does not resolve to
	 *         exactly one provider.
	 */
	public ModelRef resolve(ModelRef ref) {
		Routing routing = route(ref);
		if (routing.refusal() != null) {
			throw new TopLogicException(routing.refusal());
		}
		return routing.target();
	}

	/**
	 * Why the given reference does not {@link #resolve(ModelRef) resolve} to exactly one provider.
	 *
	 * @param ref
	 *        The reference to resolve.
	 * @return The message, naming the references that would resolve; <code>null</code> if the
	 *         reference resolves.
	 */
	public ResKey refusal(ModelRef ref) {
		return route(ref).refusal();
	}

	/**
	 * The given reference {@link #resolve(ModelRef) resolved}, or <code>null</code> if it does not
	 * resolve to exactly one provider.
	 *
	 * @param ref
	 *        The reference to resolve; may be <code>null</code>.
	 */
	public ModelRef tryResolve(ModelRef ref) {
		return ref == null ? null : route(ref).target();
	}

	/**
	 * Implementation of {@link #resolve(ModelRef)} and {@link #refusal(ModelRef)}.
	 */
	private Routing route(ModelRef ref) {
		Map<String, LLMProviderConfig> providerConfigs = _providerConfigs == null ? Map.of() : _providerConfigs;
		if (ref.isQualified() && providerConfigs.containsKey(ref.provider())) {
			String provider = ref.provider();
			if (getProvidersOf(ref.model()).contains(provider)) {
				return new Routing(ref, null);
			}
			List<String> candidates = referencesTo(ref.model());
			candidates.addAll(referencesTo(ref.toString()));
			if (candidates.isEmpty()) {
				for (String model : getModelsOf(provider)) {
					candidates.add(new ModelRef(provider, model).toString());
				}
			}
			return new Routing(null, I18NConstants.ERROR_MODEL_REF_NOT_OFFERED__PROVIDER_MODEL_REFS
				.fill(provider, ref.model(), String.join(", ", candidates)));
		}

		String model = ref.toString();
		List<String> exposedBy = getProvidersOf(model);
		if (exposedBy.size() == 1) {
			return new Routing(new ModelRef(exposedBy.get(0), model), null);
		}
		if (exposedBy.isEmpty()) {
			List<String> candidates = new ArrayList<>();
			for (String provider : providerConfigs.keySet()) {
				for (String exposed : getModelsOf(provider)) {
					candidates.add(new ModelRef(provider, exposed).toString());
				}
			}
			if (candidates.isEmpty()) {
				return new Routing(null, I18NConstants.ERROR_MODEL_REF_NO_MODELS__MODEL.fill(model));
			}
			return new Routing(null,
				I18NConstants.ERROR_MODEL_REF_UNKNOWN__MODEL_REFS.fill(model, String.join(", ", candidates)));
		}
		return new Routing(null,
			I18NConstants.ERROR_MODEL_REF_AMBIGUOUS__MODEL_REFS.fill(model, String.join(", ", referencesTo(model))));
	}

	/**
	 * The qualified references to the given model, one for each provider exposing it, in
	 * configuration order.
	 */
	private List<String> referencesTo(String model) {
		List<String> result = new ArrayList<>();
		for (String provider : getProvidersOf(model)) {
			result.add(new ModelRef(provider, model).toString());
		}
		return result;
	}

	/**
	 * The result of {@link #route(ModelRef)}.
	 *
	 * @param target
	 *        The qualified reference, <code>null</code> if the reference does not resolve.
	 * @param refusal
	 *        Why the reference does not resolve, <code>null</code> if it does.
	 */
	private record Routing(ModelRef target, ResKey refusal) {
		// A pair, nothing more.
	}

	/**
	 * Returns only the explicitly configured model names from all providers.
	 *
	 * <p>
	 * Returns only models that an admin has explicitly added to a provider's {@code models}
	 * allowlist. Models that were merely discovered via provider API are excluded.
	 * </p>
	 *
	 * @return An immutable list of explicitly configured model names.
	 */
	public List<String> getConfiguredModelNames() {
		return modelNamesOf(getConfig().getProviders());
	}

	/**
	 * Collects the explicitly configured model names from the given provider map.
	 *
	 * @param providers
	 *        The provider configurations keyed by name, or {@code null}.
	 * @return An immutable list of the model names listed in each provider's
	 *         {@link LLMProviderConfig.Config#getModels() allowlist}, de-duplicated in iteration
	 *         order.
	 */
	static List<String> modelNamesOf(Map<String, LLMProviderConfig.Config> providers) {
		if (providers == null) {
			return List.of();
		}
		Set<String> result = new LinkedHashSet<>();
		for (LLMProviderConfig.Config config : providers.values()) {
			List<String> models = config.getModels();
			if (models != null) {
				result.addAll(models);
			}
		}
		return List.copyOf(result);
	}

	/**
	 * The names of the models all providers offer, each once, in configuration order.
	 *
	 * <p>
	 * Besides the {@link #getConfiguredModelNames() configured} models, the models a provider
	 * without configured models discovers, see {@link #getModelsOf(String)}.
	 * </p>
	 *
	 * @return An immutable list of model names; empty while the service is not running.
	 */
	public List<String> getModelNames() {
		if (_providerConfigs == null) {
			return List.of();
		}
		Set<String> result = new LinkedHashSet<>();
		for (String provider : _providerConfigs.keySet()) {
			result.addAll(getModelsOf(provider));
		}
		return List.copyOf(result);
	}

	/**
	 * Whether a provider offers the models it discovers, so that the models of this installation
	 * are not known from the configuration alone: a provider without
	 * {@link LLMProviderConfig#getConfiguredModels() configured models}.
	 *
	 * @see #getModelsOf(String)
	 */
	public boolean offersDiscoveredModels() {
		if (_providerConfigs == null) {
			return false;
		}
		for (LLMProviderConfig providerConfig : _providerConfigs.values()) {
			if (providerConfig.getConfiguredModels().isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The names of all configured providers, in configuration order.
	 */
	public List<String> getConfiguredProviderNames() {
		return List.copyOf(getConfig().getProviders().keySet());
	}

	/**
	 * Every reference to a configured model that {@link #resolve(ModelRef) resolves}: one
	 * {@code provider/model} reference for each provider and model it exposes, and the model name
	 * alone for a model only one provider exposes.
	 *
	 * @return The references, the providers and their models in configuration order, each
	 *         abbreviation before the qualified references.
	 */
	public List<ModelRef> getModelReferences() {
		List<ModelRef> abbreviations = new ArrayList<>();
		List<ModelRef> qualified = new ArrayList<>();
		for (String provider : getConfiguredProviderNames()) {
			for (String model : getModelsOf(provider)) {
				qualified.add(new ModelRef(provider, model));
				if (getProvidersOf(model).size() == 1) {
					abbreviations.add(new ModelRef(null, model));
				}
			}
		}
		List<ModelRef> result = new ArrayList<>(abbreviations);
		result.addAll(qualified);
		return List.copyOf(result);
	}

	/**
	 * The names of the providers exposing the given model, in configuration order.
	 *
	 * <p>
	 * More than one entry means the model must be referenced with a provider - see
	 * {@link ModelRef}.
	 * </p>
	 *
	 * @param modelName
	 *        The model to look up.
	 * @return The provider names; empty if no configured provider exposes the model.
	 */
	public List<String> getProvidersOf(String modelName) {
		if (_providerConfigs == null) {
			return List.of();
		}
		List<String> result = new ArrayList<>();
		for (String provider : _providerConfigs.keySet()) {
			if (getModelsOf(provider).contains(modelName)) {
				result.add(provider);
			}
		}
		return result;
	}

	/**
	 * Whether a run on the given model can be served now: whether one of the providers
	 * {@link #getProvidersOf(String) exposing} it is {@link LLMProviderConfig#isAvailable()
	 * available}.
	 *
	 * <p>
	 * Asked anew on each call, so a provider whose secret is provided later serves the model from
	 * then on without a restart. For what is offered to a user to choose from; what is checked
	 * against the configuration - a model named in an agent override or in an access policy - is
	 * checked against the {@link #getConfiguredModelNames() configured} models instead.
	 * </p>
	 *
	 * @param modelName
	 *        The model to look up.
	 * @return Whether a provider exposing the model has its credentials; <code>false</code> for a
	 *         model no provider exposes.
	 */
	public boolean isServable(String modelName) {
		if (_providerConfigs == null) {
			return false;
		}
		for (String providerName : getProvidersOf(modelName)) {
			LLMProviderConfig providerConfig = _providerConfigs.get(providerName);
			if (providerConfig != null && providerConfig.isAvailable()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The models the given provider exposes, in configuration order.
	 *
	 * <p>
	 * Together with {@link #getConfiguredProviderNames()} the pairs of a provider and a model it
	 * serves, whether or not the {@link #catalog() catalog} describes that model.
	 * </p>
	 *
	 * <p>
	 * A provider without {@link LLMProviderConfig#getConfiguredModels() configured models} exposes
	 * the models it {@link LLMProviderConfig#discoverModels() discovers}, in the order of the
	 * discovery, without those the model catalog lists as models of another kind than
	 * {@link CatalogModel#isChat() chat} (embedding, speech, ...) for its
	 * {@link LLMProviderConfig#getCatalogProviderId() catalog provider}. A model the catalog does not
	 * list, e.g. of a local server, is exposed. The discovery is asked only while the provider is
	 * {@link LLMProviderConfig#isAvailable() available}, and its answer is kept for a while, see
	 * {@link ModelDiscoveryHelper}; a provider that cannot be asked exposes no models.
	 * </p>
	 *
	 * @param providerName
	 *        The name of a configured provider.
	 * @return The model names; empty if no provider of this name is configured.
	 */
	public List<String> getModelsOf(String providerName) {
		LLMProviderConfig providerConfig = _providerConfigs == null ? null : _providerConfigs.get(providerName);
		if (providerConfig == null) {
			return List.of();
		}
		List<String> configured = providerConfig.getConfiguredModels();
		if (!configured.isEmpty()) {
			return List.copyOf(new LinkedHashSet<>(configured));
		}
		return discoveredChatModels(providerConfig);
	}

	/**
	 * The models the given provider discovers, without those the catalog lists as other models than
	 * chat models of its catalog provider.
	 */
	private List<String> discoveredChatModels(LLMProviderConfig providerConfig) {
		if (!providerConfig.isAvailable()) {
			return List.of();
		}
		List<String> discovered = providerConfig.discoverModels();
		CatalogProvider catalogProvider = getCatalogProvider(providerConfig.getCatalogProviderId());
		if (catalogProvider == null) {
			return List.copyOf(new LinkedHashSet<>(discovered));
		}
		return catalogProvider.chatModelsOf(discovered, true);
	}

	/**
	 * Builds an {@link LLMProvider} for the given model reference.
	 *
	 * <p>
	 * The HTTP client of an {@link AbstractStreamingProvider} belongs to this service: it ends when
	 * the service shuts down, if the provider is still in use then, and a request running on it
	 * fails. A provider of another kind manages what it holds by itself.
	 * </p>
	 *
	 * @param ref
	 *        The model to find a provider for.
	 * @return A ready-to-use provider.
	 * @throws TopLogicException
	 *         if the reference cannot be routed to exactly one configured provider, with the
	 *         {@link #refusal(ModelRef) refusal}, or if the provider serving the model is not
	 *         {@link LLMProviderConfig#isAvailable() available}.
	 */
	public LLMProvider buildProvider(ModelRef ref) {
		ModelRef target = resolve(ref);
		LLMProviderConfig providerConfig = _providerConfigs.get(target.provider());
		if (!providerConfig.isAvailable()) {
			throw new TopLogicException(unavailable(target, providerConfig));
		}
		return owned(providerConfig.createProvider());
	}

	/**
	 * Builds an {@link LLMProvider} for the given model reference, whether or not the provider is
	 * {@link LLMProviderConfig#isAvailable() available} now.
	 *
	 * <p>
	 * For a caller that asks {@link LLMProvider#isAvailable()} before each request, e.g. an agent
	 * run that can pass an inactive provider over for another model of its failover chain.
	 * </p>
	 *
	 * @param ref
	 *        The model to find a provider for.
	 * @return A provider that may not be able to authenticate its requests.
	 * @throws TopLogicException
	 *         if the reference cannot be routed to exactly one configured provider, with the
	 *         {@link #refusal(ModelRef) refusal}.
	 *
	 * @see #buildProvider(ModelRef)
	 */
	public LLMProvider routeProvider(ModelRef ref) {
		return owned(_providerConfigs.get(resolve(ref).provider()).createProvider());
	}

	/**
	 * Makes this service the owner of the HTTP client of a provider it hands out, and lets the
	 * provider convert PDFs with the converter of this service.
	 *
	 * <p>
	 * A provider is created per run with a client of its own, which ends by itself after the run
	 * released the provider. The clients of the providers that are still in use when this service
	 * shuts down end with the service, and the requests running on them fail. The converted PDFs are
	 * kept by this service, so that the following runs on a conversation find them. A provider that
	 * is not an {@link AbstractStreamingProvider} manages what it holds by itself.
	 * </p>
	 *
	 * @return The given provider.
	 */
	private LLMProvider owned(LLMProvider provider) {
		if (provider instanceof AbstractStreamingProvider streaming) {
			streaming.ownedBy(_httpClients).convertingWith(_pdfPages);
		}
		return provider;
	}

	/**
	 * Why the given model reference cannot be served now because its provider is not
	 * {@link LLMProviderConfig#isAvailable() available}.
	 *
	 * @param ref
	 *        The model reference.
	 * @return The message for the user, naming the provider and the secret it needs;
	 *         <code>null</code> if the provider is available, or if the reference does not route
	 *         to exactly one provider, which {@link #buildProvider(ModelRef)} reports.
	 */
	public ResKey unavailableReason(ModelRef ref) {
		ModelRef target = tryResolve(ref);
		if (target == null) {
			return null;
		}
		LLMProviderConfig providerConfig = _providerConfigs.get(target.provider());
		if (providerConfig.isAvailable()) {
			return null;
		}
		return unavailable(target, providerConfig);
	}

	/**
	 * The message for a run on a model whose provider is not available.
	 */
	private ResKey unavailable(ModelRef target, LLMProviderConfig providerConfig) {
		ResKey secret = providerConfig.credentialsReference();
		if (secret == null) {
			return I18NConstants.ERROR_PROVIDER_UNAVAILABLE__MODEL_PROVIDER.fill(target.model(), target.provider());
		}
		return I18NConstants.ERROR_PROVIDER_UNAVAILABLE__MODEL_PROVIDER_SECRET.fill(target.model(),
			target.provider(), secret);
	}

	/**
	 * The model a run uses that is assigned none: the first configured model of the first
	 * {@link LLMProviderConfig#isAvailable() available} provider, in configuration order.
	 *
	 * <p>
	 * Resolved each time it is asked for, so that a provider whose secret is provided later serves
	 * the next run without a restart, and a provider before it in the configuration takes over as
	 * soon as it becomes available.
	 * </p>
	 *
	 * @return The model qualified by the provider serving it; <code>null</code> if no provider
	 *         with models is available.
	 *
	 * @see #noProviderAvailable()
	 */
	public ModelRef defaultTarget() {
		if (_providerConfigs == null) {
			return null;
		}
		for (Map.Entry<String, LLMProviderConfig> entry : _providerConfigs.entrySet()) {
			LLMProviderConfig providerConfig = entry.getValue();
			if (!providerConfig.isAvailable()) {
				continue;
			}
			List<String> models = getModelsOf(entry.getKey());
			if (models.isEmpty()) {
				continue;
			}
			return new ModelRef(entry.getKey(), models.get(0));
		}
		return null;
	}

	/**
	 * The message for a run that needs a model while no {@link #defaultTarget()} exists.
	 *
	 * @return The message for the user, naming the secrets that would make a provider available.
	 */
	public ResKey noProviderAvailable() {
		Set<ResKey> secrets = new LinkedHashSet<>();
		if (_providerConfigs != null) {
			for (LLMProviderConfig providerConfig : _providerConfigs.values()) {
				// Also a provider without configured models: with its secret, it offers the models
				// it discovers.
				ResKey secret = providerConfig.credentialsReference();
				if (secret != null) {
					secrets.add(secret);
				}
			}
		}
		ResKey list = null;
		for (ResKey secret : secrets) {
			list = list == null ? secret : I18NConstants.SECRET_LIST__LIST_SECRET.fill(list, secret);
		}
		if (list == null) {
			return I18NConstants.ERROR_NO_PROVIDER_CONFIGURED;
		}
		return I18NConstants.ERROR_NO_PROVIDER_AVAILABLE__SECRETS.fill(list);
	}

	/**
	 * The started provider with the given name.
	 *
	 * @param providerName
	 *        The name of the provider in {@link Config#getProviders()}.
	 * @return The provider, {@code null} if none of that name is configured.
	 */
	public LLMProviderConfig getProvider(String providerName) {
		return _providerConfigs == null ? null : _providerConfigs.get(providerName);
	}

	/**
	 * The metadata of the given model at the provider serving it, or <code>null</code> if there is
	 * none.
	 *
	 * @see #getCatalogEntry(ModelRef)
	 */
	public ModelInfo getModel(ModelRef ref) {
		return infoOf(getCatalogEntry(ref));
	}

	/**
	 * The metadata of a model of which only the name is known, or <code>null</code> if there is none.
	 *
	 * @see #getCatalogEntry(String)
	 */
	public ModelInfo getModel(String modelId) {
		return infoOf(getCatalogEntry(modelId));
	}

	/**
	 * The reasoning efforts to offer for a model of which only the name is known.
	 *
	 * <p>
	 * If several providers expose the model, these are the efforts that every one of them offers.
	 * </p>
	 *
	 * @param modelName
	 *        The model name.
	 * @return The efforts in increasing order, empty if the reasoning of the model cannot be
	 *         controlled.
	 * @see ReasoningSetting#selectable(ReasoningOptions)
	 */
	public List<ReasoningEffort> getSelectableEfforts(String modelName) {
		List<ReasoningEffort> result = null;
		for (String providerName : getProvidersOf(modelName)) {
			ReasoningOptions options =
				ReasoningSetting.optionsOf(getModel(new ModelRef(providerName, modelName)));
			List<ReasoningEffort> offered = options == null ? List.of()
				: ReasoningSetting
					.selectable(_providerConfigs.get(providerName).expressibleReasoning(modelName, options));
			result = result == null ? offered : result.stream().filter(offered::contains).toList();
		}
		return result == null ? List.of() : result;
	}

	/**
	 * How the reasoning of the given model is switched off in the Chat Completions API according to its
	 * {@link ModelCatalogConfig#getModelOverrides() model override}.
	 *
	 * @param model
	 *        The model name.
	 * @return The fields to add to the request, <code>null</code> if there is no model override or if
	 *         it states none.
	 */
	public ReasoningOffParameters getReasoningOffParameters(String model) {
		ModelCatalogConfig catalogConfig = getConfig().getModelCatalog();
		ModelCatalogEntry.OverrideConfig override =
			catalogConfig == null ? null : catalogConfig.getModelOverrides().get(model);
		return override == null ? null : override.getReasoningOffParameters();
	}

	private static ModelInfo infoOf(ResolvedModel entry) {
		return entry == null ? null : entry.info();
	}

	/**
	 * The metadata of the given model at the provider serving it, together with its origin.
	 *
	 * <p>
	 * The same model may have other limits, prices and reasoning options at another provider. The
	 * metadata is that of the {@link LLMProviderConfig#getCatalogProviderId() catalog provider} of the
	 * provider the reference resolves to, with the {@link ModelCatalogConfig#getModelOverrides() model
	 * override} of the model applied; what other providers offer is never taken for it.
	 * </p>
	 *
	 * @param ref
	 *        The model reference to look up; may be <code>null</code>.
	 * @return The metadata; <code>null</code> if the reference does not {@link #resolve(ModelRef)
	 *         resolve} to exactly one provider, or if neither the catalog lists the model for that
	 *         provider nor a model override describes it.
	 *
	 * @see #catalog()
	 */
	public ResolvedModel getCatalogEntry(ModelRef ref) {
		ModelCatalog catalog = _catalog;
		ModelRef target = tryResolve(ref);
		if (catalog == null || target == null) {
			return null;
		}
		return catalog.get(_providerConfigs.get(target.provider()).getCatalogProviderId(), target.model());
	}

	/**
	 * The metadata of a model of which only the name is known, together with its origin.
	 *
	 * <p>
	 * When several providers serve the model, this is the metadata of the first one in configuration
	 * order for which the catalog lists the model. A caller that knows the provider uses
	 * {@link #getCatalogEntry(ModelRef)} instead.
	 * </p>
	 *
	 * @param modelId
	 *        The model name.
	 * @return The metadata, or <code>null</code> if there is none for the model.
	 *
	 * @see #catalog()
	 */
	public ResolvedModel getCatalogEntry(String modelId) {
		ModelCatalog catalog = _catalog;
		Map<String, LLMProviderConfig> providerConfigs = _providerConfigs;
		if (catalog == null || providerConfigs == null || modelId == null) {
			return null;
		}
		// The providers serving the model first. The others follow for a provider that offers the
		// models it discovers, but cannot be asked now.
		Set<String> candidates = new LinkedHashSet<>(getProvidersOf(modelId));
		candidates.addAll(providerConfigs.keySet());
		for (String provider : candidates) {
			ResolvedModel listed = catalog.getListed(providerConfigs.get(provider).getCatalogProviderId(), modelId);
			if (listed != null) {
				return listed;
			}
		}
		return catalog.overrides().get(modelId);
	}

	/**
	 * The model catalog of this service: the metadata of every model it knows, each with its
	 * origin, and which catalog applies.
	 *
	 * <p>
	 * An immutable snapshot, replaced as a whole when the catalog is {@link #updateCatalog() updated}
	 * or {@link #resetCatalog() reset}. A
	 * configured model the catalog does not list and no override describes has no entry; the
	 * configured models are {@link #getModelsOf(String) listed per provider}.
	 * </p>
	 *
	 * @return The catalog, or {@code null} while the service is not running.
	 */
	public ModelCatalog catalog() {
		return _catalog;
	}

	/**
	 * The providers of the model catalog this service applies: all providers the catalog lists,
	 * whether configured or not.
	 *
	 * <p>
	 * The providers come from the catalog {@link #updateCatalog() updated} from models.dev and
	 * stored in the database, or from the copy bundled with the application when none is stored or
	 * the stored one cannot be read. They are read when first asked for and again after an
	 * {@link #updateCatalog() update} or {@link #resetCatalog() reset}.
	 * </p>
	 *
	 * @return The providers in the order of the catalog, an immutable list.
	 *
	 * @see #getCatalogProvider(String)
	 */
	public List<CatalogProvider> catalogProviders() {
		return catalogProviderIndex().list();
	}

	/**
	 * The provider the applied catalog lists under the given ID.
	 *
	 * @param providerId
	 *        The ID of the provider in the catalog (e.g. "hetzner").
	 * @return The provider, <code>null</code> if the catalog lists none under this ID.
	 *
	 * @see #catalogProviders()
	 */
	public CatalogProvider getCatalogProvider(String providerId) {
		return providerId == null ? null : catalogProviderIndex().byId().get(providerId);
	}

	private CatalogProviders catalogProviderIndex() {
		CatalogProviders result = _catalogProviders;
		if (result == null) {
			synchronized (this) {
				result = _catalogProviders;
				if (result == null) {
					result = CatalogProviders.of(readCatalogProviders());
					_catalogProviders = result;
				}
			}
		}
		return result;
	}

	/**
	 * The providers of the stored catalog, or of the bundled one when none is stored or the stored
	 * one cannot be read.
	 */
	private static List<CatalogProvider> readCatalogProviders() {
		ModelCatalogStore store = catalogStore();
		if (store != null) {
			try {
				List<CatalogProvider> stored = store.readProviders();
				if (stored != null) {
					return stored;
				}
			} catch (SQLException | IOException | RuntimeException ex) {
				Logger.warn("The providers of the updated model catalog stored in the database cannot be read ("
					+ ExceptionUtil.reason(ex) + "); the bundled catalog applies.", ex, LLMProviderService.class);
			}
		}
		return ModelsDevFetcher.loadSnapshotProviders();
	}

	/**
	 * The providers of a catalog, in its order and by their IDs.
	 */
	private record CatalogProviders(List<CatalogProvider> list, Map<String, CatalogProvider> byId) {

		static CatalogProviders of(List<CatalogProvider> providers) {
			Map<String, CatalogProvider> byId = new LinkedHashMap<>();
			for (CatalogProvider provider : providers) {
				byId.putIfAbsent(provider.id(), provider);
			}
			return new CatalogProviders(List.copyOf(providers), Collections.unmodifiableMap(byId));
		}
	}

	/**
	 * Which model catalog this service applies.
	 *
	 * @return The status, or {@code null} while the service is not running.
	 *
	 * @see #catalog()
	 */
	public CatalogStatus catalogStatus() {
		ModelCatalog catalog = _catalog;
		return catalog == null ? null : catalog.status();
	}

	/**
	 * Returns the catalog provider ID for an unqualified model reference, or {@code null} if it
	 * cannot be determined.
	 *
	 * <p>
	 * Two provider entries for the same vendor - the case this exists for, two Anthropic accounts
	 * exposing the same model - agree on their
	 * {@link LLMProviderConfig#getCatalogProviderId() catalog provider ID}, so the ID is
	 * unambiguous even where the provider <em>instance</em> is not. Only providers that disagree
	 * make the answer {@code null}.
	 * </p>
	 *
	 * @param modelName
	 *        The model name to look up.
	 * @return The catalog provider ID (e.g. "anthropic", "openai"), or {@code null}.
	 */
	public String getProviderId(String modelName) {
		return agreedValue(modelName, LLMProviderConfig::getCatalogProviderId);
	}

	/**
	 * The value all providers exposing the given model agree on.
	 *
	 * @param modelName
	 *        The model name to look up.
	 * @param property
	 *        The value of a provider.
	 * @return The common value, {@code null} if no provider exposes the model or two of them
	 *         disagree.
	 */
	private <T> T agreedValue(String modelName, Function<LLMProviderConfig, T> property) {
		if (_providerConfigs == null) {
			return null;
		}
		T result = null;
		boolean first = true;
		for (String providerName : getProvidersOf(modelName)) {
			T value = property.apply(_providerConfigs.get(providerName));
			if (first) {
				result = value;
				first = false;
			} else if (!Objects.equals(result, value)) {
				return null;
			}
		}
		return result;
	}

	/**
	 * The {@link LLMProviderConfig#pdfInput() PDF input} of the providers exposing the given model.
	 *
	 * <p>
	 * Answered from the provider configurations, without creating a provider. Like
	 * {@link #getProviderId(String)}, the answer is unambiguous as long as all providers exposing
	 * the model agree on it.
	 * </p>
	 *
	 * @param modelName
	 *        The model name to look up.
	 * @return How a PDF reaches the model, {@code null} if no provider exposes the model or two of
	 *         them disagree.
	 */
	public PdfInput getPdfInput(String modelName) {
		return agreedValue(modelName, LLMProviderConfig::pdfInput);
	}

	/**
	 * The {@link LLMProviderConfig#pdfInput() PDF input} of the provider serving the given model.
	 *
	 * @param ref
	 *        The model reference to look up.
	 * @return How a PDF reaches the model, <code>null</code> if the reference does not resolve to
	 *         exactly one provider.
	 */
	public PdfInput getPdfInput(ModelRef ref) {
		ModelRef target = tryResolve(ref);
		return target == null ? null : _providerConfigs.get(target.provider()).pdfInput();
	}

	/**
	 * Returns the catalog provider ID of the given model reference, or {@code null} if the
	 * reference does not resolve to exactly one provider.
	 *
	 * @param ref
	 *        The model reference to look up.
	 * @return The catalog provider ID (e.g. "anthropic", "openai"), or {@code null}.
	 */
	public String getProviderId(ModelRef ref) {
		ModelRef target = tryResolve(ref);
		return target == null ? null : _providerConfigs.get(target.provider()).getCatalogProviderId();
	}

	/**
	 * The {@link LLMProviderConfig#getToolChoices(String) tool choices} the provider of the given
	 * model reference accepts.
	 *
	 * @param ref
	 *        The model reference.
	 * @return The accepted tool choices; all of them if the reference does not resolve to exactly
	 *         one provider.
	 */
	public Set<ToolChoice> getToolChoices(ModelRef ref) {
		ModelRef target = tryResolve(ref);
		return target == null ? EnumSet.allOf(ToolChoice.class)
			: _providerConfigs.get(target.provider()).getToolChoices(target.model());
	}

	/**
	 * The {@link LLMProviderConfig#getApiFamily(String) API family} of an unqualified model
	 * reference, or {@code null} if it cannot be determined.
	 *
	 * <p>
	 * Like {@link #getProviderId(String)}, the answer is unambiguous as long as all providers
	 * exposing the model agree on it.
	 * </p>
	 *
	 * @param modelName
	 *        The model name to look up.
	 * @return The API family (e.g. {@link ApiFamilies#ANTHROPIC}), or {@code null}.
	 */
	public String getApiFamily(String modelName) {
		return agreedValue(modelName, provider -> provider.getApiFamily(modelName));
	}

	/**
	 * The {@link LLMProviderConfig#getApiFamily(String) API family} of the given model reference,
	 * or {@code null} if the reference does not resolve to exactly one provider.
	 *
	 * @param ref
	 *        The model reference to look up.
	 * @return The API family (e.g. {@link ApiFamilies#ANTHROPIC}), or {@code null}.
	 */
	public String getApiFamily(ModelRef ref) {
		ModelRef target = tryResolve(ref);
		return target == null ? null : _providerConfigs.get(target.provider()).getApiFamily(target.model());
	}

	/**
	 * {@link LLMProviderConfig#getToolLoading(String) How the tools of skills are offered} to the
	 * model of an unqualified model reference.
	 *
	 * @param modelName
	 *        The model name to look up.
	 * @return The way all providers exposing the model agree on; {@link ToolLoading#APPEND}, which
	 *         every provider accepts, if there is none.
	 */
	public ToolLoading getToolLoading(String modelName) {
		ToolLoading result = agreedValue(modelName, provider -> provider.getToolLoading(modelName));
		return result == null ? ToolLoading.APPEND : result;
	}

	/**
	 * {@link LLMProviderConfig#getToolLoading(String) How the tools of skills are offered} to the
	 * model of the given model reference.
	 *
	 * @param ref
	 *        The model reference to look up.
	 * @return The way; {@link ToolLoading#APPEND}, which every provider accepts, if the reference does
	 *         not resolve to exactly one provider.
	 */
	public ToolLoading getToolLoading(ModelRef ref) {
		ModelRef target = tryResolve(ref);
		return target == null ? ToolLoading.APPEND
			: _providerConfigs.get(target.provider()).getToolLoading(target.model());
	}

	/**
	 * How long, in seconds, a run on its last model waits in total for a model that is rate limited.
	 *
	 * @see FailoverConfig#getRateLimitWaitSeconds()
	 */
	public int rateLimitWaitSeconds() {
		FailoverConfig failover = getConfig().getFailover();
		return failover == null ? AgentTuning.DEFAULT_RATE_LIMIT_WAIT_SECONDS : failover.getRateLimitWaitSeconds();
	}

	/**
	 * Derives the catalog-provider-ID to model-ID mapping from configured providers.
	 */
	private Map<String, Set<String>> buildCatalogProviderModels() {
		Map<String, Set<String>> result = new LinkedHashMap<>();
		for (LLMProviderConfig providerConfig : _providerConfigs.values()) {
			String catalogId = providerConfig.getCatalogProviderId();
			if (catalogId == null || catalogId.isBlank()) {
				continue;
			}
			// Every provider contributes its own allowlist: a model two providers expose is
			// requested once per catalog ID, and neither provider's models go unrequested. A
			// provider without allowlist may expose every chat model of its catalog provider.
			List<String> configured = providerConfig.getConfiguredModels();
			Set<String> requested = result.computeIfAbsent(catalogId, id -> new LinkedHashSet<>());
			if (configured.isEmpty()) {
				CatalogProvider catalogProvider = getCatalogProvider(catalogId);
				if (catalogProvider != null) {
					requested.addAll(catalogProvider.chatModelNames());
				}
			} else {
				requested.addAll(configured);
			}
		}
		return result;
	}

	/**
	 * Options provider that collects all model names configured across all provider entries.
	 *
	 * <p>
	 * Used by UI components to display available models for selection.
	 * </p>
	 */
	public static class AllowedModelOptions extends Function1<List<String>, Map<String, LLMProviderConfig.Config>> {
		@Override
		public List<String> apply(Map<String, LLMProviderConfig.Config> providers) {
			if (providers == null || providers.isEmpty()) {
				return List.of();
			}
			Set<String> allModels = new LinkedHashSet<>();
			for (LLMProviderConfig.Config config : providers.values()) {
				List<String> models = config.getModels();
				if (models != null) {
					allModels.addAll(models);
				}
			}
			return new ArrayList<>(allModels);
		}
	}

	/**
	 * Module for {@link LLMProviderService}.
	 */
	public static final class Module extends TypedRuntimeModule<LLMProviderService> {

		/**
		 * Singleton {@link LLMProviderService.Module} instance.
		 */
		public static final LLMProviderService.Module INSTANCE = new LLMProviderService.Module();

		private Module() {
			// Singleton constructor
		}

		@Override
		public Class<LLMProviderService> getImplementation() {
			return LLMProviderService.class;
		}
	}
}
