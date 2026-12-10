/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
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
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.ReadOnly;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.HttpClientRegistry;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.func.Function1;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentService;
import com.top_logic.ai.core.agent.AgentTuning;
import com.top_logic.ai.core.provider.catalog.CatalogModel;
import com.top_logic.ai.core.provider.catalog.CatalogStatus;
import com.top_logic.ai.core.provider.catalog.ModelCatalog;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelsDevFetcher;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.ai.core.provider.health.FailoverConfig;
import com.top_logic.ai.core.provider.health.ModelAvailability;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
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
 * <li><b>Failover</b> - the fallback models: where a run goes when the model it was configured
 * with cannot answer.</li>
 * <li><b>Model Catalog</b> - where the metadata describing each model's capabilities (tool
 * calling, reasoning, temperature support) and limits (context window, max output tokens) comes
 * from: the catalog bundled with the application and, if that is switched on, the current
 * <a href="https://models.dev">models.dev</a> catalog loaded in the background, with the own
 * model data for local or unlisted models.</li>
 * </ol>
 *
 * <p>
 * The metadata resolved from these sources is state of the running service, not part of its
 * configuration.
 * </p>
 *
 * <p>
 * Which agent runs on which of these models is configured on {@link AgentService}. This
 * service was called {@code LLMService} before; a configuration that still names that service stops
 * the application from starting, with a message that says where each of its sections now belongs -
 * see {@link LLMService}.
 * </p>
 *
 * @see LLMProviderConfig
 * @see AgentFactory
 * @see #catalog()
 */
@ServiceDependencies(SecretStoreService.Module.class)
@Label("LLM providers")
@ServiceCategory.Of(AICategory.class)
public class LLMProviderService extends ConfiguredManagedClass<LLMProviderService.Config<?>> {

	/**
	 * Provides the model references of the running {@link LLMProviderService} instance.
	 *
	 * <p>
	 * This does not require a {@link com.top_logic.basic.config.annotation.Container @Container}
	 * chain to resolve the provider map. This makes it suitable for contexts where the container
	 * reference is not yet set, such as during creation of a new {@link AgentService.AgentOverride} entry in a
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
		 * The configured LLM providers, keyed by provider name.
		 *
		 * <p>
		 * Each entry carries provider-specific properties.
		 * </p>
		 */
		@Name(PROVIDERS)
		@EntryTag("provider")
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		Map<String, LLMProviderConfig.Config> getProviders();

		/**
		 * Where the data of the models comes from: their limits, their capabilities and their
		 * prices.
		 *
		 * <p>
		 * The data comes from the public model catalog models.dev: a copy of it, the bundled
		 * catalog, is delivered with the application. A run uses the limits and the capabilities of
		 * its model, and a money budget uses the prices.
		 * </p>
		 *
		 * <p>
		 * The data in use for each model is shown under Administration &gt; AI models. Enter the
		 * data of a model the catalog does not know there, e.g. of a model of a local server.
		 * </p>
		 *
		 * @implNote A configuration without this section uses the catalog with its default
		 *           settings.
		 *
		 * @see #MODEL_CATALOG
		 */
		@Name(MODEL_CATALOG)
		@ItemDefault
		ModelCatalogConfig getModelCatalog();

		/**
		 * The fallback models: the models a run continues on when the model it was configured with
		 * cannot answer.
		 *
		 * <p>
		 * Without fallback models, such a run fails with the error of the model. Add this section
		 * and one entry for each model that needs fallback models. The group "Advanced" holds the
		 * times that say how long a model that failed is not used.
		 * </p>
		 *
		 * @see #FAILOVER
		 */
		@Name(FAILOVER)
		FailoverConfig getFailover();

	}

	/**
	 * Configuration for the model metadata catalog.
	 *
	 * <p>
	 * Says where the metadata about each model's capabilities (tool calling, reasoning,
	 * temperature support) and limits (context window, max output tokens) comes from, for all
	 * models configured in the provider section. The service starts with the copy of the
	 * <a href="https://models.dev">models.dev</a> catalog bundled with the application and, if
	 * {@link #getFetchRemoteCatalog() that is switched on}, loads the current catalog in the
	 * background after its start. Models not found in the catalog (e.g. locally hosted models)
	 * can be defined manually in the {@link #getModelOverrides() own model data}. The resolved
	 * metadata is not part of this configuration.
	 * </p>
	 *
	 * @see LLMProviderService#catalog()
	 */
	@DisplayOrder({
		ModelCatalogConfig.FETCH_REMOTE_CATALOG,
		ModelCatalogConfig.CATALOG_URL,
		ModelCatalogConfig.MODEL_OVERRIDES,
	})
	public interface ModelCatalogConfig extends ConfigurationItem {

		/** Default catalog URL. */
		String DEFAULT_CATALOG_URL = "https://models.dev/api.json";

		/** @see #getCatalogUrl() */
		String CATALOG_URL = "catalog-url";

		/** @see #getFetchRemoteCatalog() */
		String FETCH_REMOTE_CATALOG = "fetch-remote-catalog";

		/** @see #getModelOverrides() */
		String MODEL_OVERRIDES = "model-overrides";

		/**
		 * The address the current model catalog is loaded from, if "Load current catalog" is
		 * switched on.
		 *
		 * <p>
		 * The address is displayed only and cannot be changed in this form.
		 * </p>
		 *
		 * @see #CATALOG_URL
		 */
		@Name(CATALOG_URL)
		@Label("Catalog URL")
		@StringDefault(DEFAULT_CATALOG_URL)
		@ReadOnly
		@Advanced
		String getCatalogUrl();

		/**
		 * Whether the service loads the current model catalog from the catalog URL after its start.
		 *
		 * <p>
		 * Switched off, the application sends no request and uses the bundled catalog, which is
		 * delivered with it. That catalog is as old as the release of the application. Switch the
		 * setting on if you use models that are newer than the release, or if the prices of your
		 * models changed.
		 * </p>
		 *
		 * <p>
		 * The request goes to the catalog URL, so the network of the installation must allow it.
		 * The service does not wait for the answer: it starts with the bundled catalog and uses the
		 * current one as soon as it has arrived. If loading fails, the bundled catalog stays in
		 * use.
		 * </p>
		 *
		 * @see #FETCH_REMOTE_CATALOG
		 */
		@Name(FETCH_REMOTE_CATALOG)
		@Label("Load current catalog")
		@BooleanDefault(false)
		@Advanced
		boolean getFetchRemoteCatalog();

		/**
		 * The data you enter yourself for models: limits, capabilities and prices.
		 *
		 * <p>
		 * Enter own data for a model the catalog does not know, e.g. a model of a local server or
		 * of a gateway. Without data, such a model is used with default values: a context window of
		 * 128,000 tokens, a maximum output of 16,384 tokens, with tool calls and temperature,
		 * without reasoning, and without a price.
		 * </p>
		 *
		 * <p>
		 * The data sets the limits of a run on the model, and the prices are needed for money
		 * budgets: a run on a model without a price costs nothing there. The limits and the
		 * capabilities of an entry replace those of the catalog for the same model. The prices of
		 * the catalog stay, unless the entry names an input or an output price. Remove the entry to
		 * use the data of the catalog again.
		 * </p>
		 *
		 * <p>
		 * The easier place to enter the data is Administration &gt; AI models: there you select a
		 * model and change its data, starting from the values in use.
		 * </p>
		 *
		 * @see #MODEL_OVERRIDES
		 */
		@Name(MODEL_OVERRIDES)
		@Label("Own model data")
		@Advanced
		@EntryTag("model")
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		Map<String, ModelCatalogEntry.OverrideConfig> getModelOverrides();
	}

	/**
	 * The time the remote catalog may take to load, from name resolution to the last byte.
	 *
	 * <p>
	 * Nobody waits for it, so it only bounds how long a stalled server holds a connection. The
	 * catalog is about 6 MB, which a link of 1 Mbit/s still transfers within this time.
	 * </p>
	 */
	private static final Duration CATALOG_DEADLINE = Duration.ofSeconds(60);

	private static volatile LLMProviderService _instance;

	private final InstantiationContext _context;

	/**
	 * Index mapping each model name to the names of the providers exposing it, in configuration
	 * order.
	 *
	 * <p>
	 * A model exposed by two provider entries has both of them here - neither is dropped. Which of
	 * them serves a reference is decided by the provider the {@link ModelRef} names, never by
	 * iteration order; an abbreviated reference to such a model is {@link #refusal(ModelRef)
	 * refused}.
	 * </p>
	 */
	private Map<String, List<String>> _modelProviders;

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
	 * The resolved model metadata together with the state of the catalog it was taken from, or
	 * <code>null</code> while the service is not running.
	 *
	 * <p>
	 * Replaced as a whole, under the lock of this service, so that readers never see models and a
	 * status that do not belong together.
	 * </p>
	 */
	private volatile ModelCatalog _catalog;

	/**
	 * The catalog entries of the configured models by model name, without the
	 * {@link #_modelOverrides own model data}. Guarded by the lock of this service.
	 */
	private Map<String, ResolvedModel> _catalogEntries = Map.of();

	/**
	 * The own model data in use by model name: that of the configuration at the start, then what
	 * {@link #useModelOverrides(Map)} was given. Guarded by the lock of this service.
	 */
	private Map<String, ModelCatalogEntry.OverrideConfig> _modelOverrides = Map.of();

	/**
	 * The answer of the catalog URL that the entries in use were read from, compressed, or
	 * <code>null</code> while the bundled catalog is in use. Kept for {@link #wholeCatalog()}; the
	 * parsed catalog as a whole would take ten times the memory. Guarded by the lock of this
	 * service.
	 */
	private byte[] _remoteCatalog;

	/**
	 * The thread loading the remote catalog, or <code>null</code> when none is loading for this
	 * start. A loader that is no longer this thread installs nothing.
	 */
	private Thread _catalogLoader;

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
		Map<String, List<String>> modelProviders = new LinkedHashMap<>();

		for (Map.Entry<String, LLMProviderConfig.Config> entry : getConfig().getProviders().entrySet()) {
			String providerName = entry.getKey();
			LLMProviderConfig providerConfig = _context.getInstance(entry.getValue());
			providerConfigs.put(providerName, providerConfig);

			for (String model : providerConfig.getConfiguredModels()) {
				List<String> exposedBy = modelProviders.computeIfAbsent(model, name -> new ArrayList<>());
				if (!exposedBy.contains(providerName)) {
					exposedBy.add(providerName);
				}
			}
		}

		// Not Map.copyOf(): the order of the providers decides which one serves the default model.
		_providerConfigs = Collections.unmodifiableMap(providerConfigs);
		Map<String, List<String>> index = new LinkedHashMap<>();
		for (Map.Entry<String, List<String>> entry : modelProviders.entrySet()) {
			index.put(entry.getKey(), List.copyOf(entry.getValue()));
		}
		_modelProviders = Map.copyOf(index);

		refuseUnroutableReferences();

		// Built here rather than in the constructor so that a restart of this service - the blunt
		// way to clear every mark - also picks up changed lifetimes.
		_health = new ModelAvailability(getConfig().getFailover(), Clock.systemUTC());

		// --- Catalog phase ---
		ModelCatalogConfig catalogConfig = getConfig().getModelCatalog();
		Map<String, Set<String>> catalogRequested = catalogProviderModels();
		synchronized (this) {
			_modelOverrides = catalogConfig == null ? Map.of() : Map.copyOf(catalogConfig.getModelOverrides());
			_remoteCatalog = null;
		}

		Map<String, ModelInfo> bundled;
		if (catalogConfig == null || catalogRequested.isEmpty()) {
			bundled = Map.of();
		} else {
			bundled = ModelsDevFetcher.loadSnapshot(catalogRequested);
		}
		boolean fetchRemote =
			catalogConfig != null && !catalogRequested.isEmpty() && catalogConfig.getFetchRemoteCatalog();
		Map<String, ResolvedModel> bundledEntries = withOrigin(bundled, ResolvedModel.Origin.BUNDLED);
		installCatalog(bundledEntries,
			fetchRemote ? CatalogStatus.State.LOADING : CatalogStatus.State.DISABLED);

		int overrideCount = catalogConfig == null ? 0 : catalogConfig.getModelOverrides().size();
		Logger.info("LLMProviderService started with " +
			getConfig().getProviders().size() + " provider(s), " +
			bundled.size() + " model(s) from the bundled catalog" +
			(overrideCount > 0 ? ", " + overrideCount + " model override(s)" : "") + ".",
			LLMProviderService.class);

		if (fetchRemote) {
			String url = catalogConfig.getCatalogUrl();
			Thread loader =
				new Thread(() -> loadRemoteCatalog(url, catalogRequested, bundledEntries), "Model catalog");
			loader.setDaemon(true);
			synchronized (this) {
				_catalogLoader = loader;
			}
			loader.start();
		}
	}

	/**
	 * Loads the remote catalog and installs it over the bundled one, on the
	 * {@link #_catalogLoader} thread.
	 */
	private void loadRemoteCatalog(String url, Map<String, Set<String>> requested,
			Map<String, ResolvedModel> bundled) {
		Map<String, ModelInfo> remote;
		ByteArrayOutputStream answer = new ByteArrayOutputStream();
		try (GZIPOutputStream compressed = new GZIPOutputStream(answer)) {
			remote = ModelsDevFetcher.fetch(url, requested, CATALOG_DEADLINE, compressed);
		} catch (InterruptedException ex) {
			// The service stopped.
			return;
		} catch (IOException ex) {
			Logger.warn("Could not load the model catalog from " + url + " (" + ex.getMessage()
				+ "); the bundled catalog stays in use.", LLMProviderService.class);
			synchronized (this) {
				if (_catalogLoader != Thread.currentThread()) {
					// Stopped or restarted meanwhile.
					return;
				}
				_catalogLoader = null;
				_catalog = _catalog.withState(CatalogStatus.State.FAILED, ExceptionUtil.reason(ex));
			}
			return;
		}

		// A model the remote catalog does not list keeps what the bundled one knows about it.
		Map<String, ResolvedModel> combined = new LinkedHashMap<>(bundled);
		combined.putAll(withOrigin(remote, ResolvedModel.Origin.REMOTE));
		synchronized (this) {
			if (_catalogLoader != Thread.currentThread()) {
				// Stopped or restarted meanwhile.
				return;
			}
			_catalogLoader = null;
			_remoteCatalog = answer.toByteArray();
			installCatalog(combined, CatalogStatus.State.LOADED);
		}
		Logger.info("Loaded " + remote.size() + " model(s) from the model catalog at " + url + ".",
			LLMProviderService.class);
	}

	/**
	 * Makes the given catalog the one {@link #catalog()} and {@link #getModel(String)} answer from,
	 * with the own model data applied over it.
	 *
	 * @param catalog
	 *        The catalog entries by model name, each with its origin.
	 * @param state
	 *        Where loading the remote catalog stands after this installation.
	 */
	private synchronized void installCatalog(Map<String, ResolvedModel> catalog, CatalogStatus.State state) {
		ModelCatalogConfig catalogConfig = getConfig().getModelCatalog();
		String url = catalogConfig == null ? null : catalogConfig.getCatalogUrl();
		_catalogEntries = catalog;
		_catalog = new ModelCatalog(withOwnData(catalog, _modelOverrides),
			new CatalogStatus(state, url, Clock.systemUTC().instant(), null));
	}

	/**
	 * The given catalog entries with the given own model data, which takes precedence.
	 */
	private static Map<String, ResolvedModel> withOwnData(Map<String, ResolvedModel> catalog,
			Map<String, ModelCatalogEntry.OverrideConfig> overrides) {
		Map<String, ResolvedModel> merged = new LinkedHashMap<>(catalog);
		for (Map.Entry<String, ModelCatalogEntry.OverrideConfig> entry : overrides.entrySet()) {
			ResolvedModel listed = catalog.get(entry.getKey());
			ModelInfo info =
				ModelCatalogEntry.overrideToModelInfo(entry.getValue(), listed == null ? null : listed.info());
			merged.put(entry.getKey(), new ResolvedModel(info, ResolvedModel.Origin.OVERRIDE));
		}
		return merged;
	}

	/**
	 * Makes the given own model data the data in use, without a restart of this service.
	 *
	 * <p>
	 * The data replaces the own model data this service was started with: a model without an entry
	 * uses the data of the catalog again. The caller stores the same data in the configuration of
	 * this service, so that the next start uses it too.
	 * </p>
	 *
	 * <p>
	 * No run is interrupted: the catalog is an immutable snapshot that is replaced as a whole, as
	 * when the remote catalog arrives, and the data of a model is looked up where it is needed. An
	 * agent that is already built keeps the limits it was built with, a run started afterwards uses
	 * the new data.
	 * </p>
	 *
	 * @param overrides
	 *        The own model data by model name. Copied, later changes of the entries have no
	 *        effect.
	 *
	 * @see ModelCatalogConfig#getModelOverrides()
	 */
	public synchronized void useModelOverrides(Map<String, ? extends ModelCatalogEntry.OverrideConfig> overrides) {
		ModelCatalog catalog = _catalog;
		if (catalog == null) {
			// Not running: the next start reads the configuration.
			return;
		}
		Map<String, ModelCatalogEntry.OverrideConfig> copy = new LinkedHashMap<>();
		for (Map.Entry<String, ? extends ModelCatalogEntry.OverrideConfig> entry : overrides.entrySet()) {
			copy.put(entry.getKey(), TypedConfiguration.copy(entry.getValue()));
		}
		_modelOverrides = copy;
		_catalog = new ModelCatalog(withOwnData(_catalogEntries, copy), catalog.status());
	}

	/**
	 * Every model of the catalog in use, whether a provider is configured with it or not: the
	 * models of the remote catalog once it is loaded, those of the bundled catalog otherwise.
	 *
	 * <p>
	 * The entries say what the catalog lists, without the own model data. They are read from the
	 * catalog with each call, this service holds only the entries of the configured models.
	 * </p>
	 *
	 * @return The models of all providers of the catalog, in its order. Empty if the catalog cannot
	 *         be read, which is logged.
	 *
	 * @see #catalogProviderModels()
	 */
	public List<CatalogModel> wholeCatalog() {
		byte[] remote;
		synchronized (this) {
			remote = _remoteCatalog;
		}
		if (remote == null) {
			return ModelsDevFetcher.loadWholeSnapshot();
		}
		try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(remote))) {
			return ModelsDevFetcher.readAll(in, ResolvedModel.Origin.REMOTE);
		} catch (IOException | RuntimeException ex) {
			Logger.error("Failed to read the loaded model catalog: " + ex.getMessage(), ex,
				LLMProviderService.class);
			return List.of();
		}
	}

	/**
	 * The given catalog metadata, each entry marked with the given origin.
	 */
	private static Map<String, ResolvedModel> withOrigin(Map<String, ModelInfo> catalog,
			ResolvedModel.Origin origin) {
		Map<String, ResolvedModel> result = new LinkedHashMap<>();
		for (Map.Entry<String, ModelInfo> entry : catalog.entrySet()) {
			result.put(entry.getKey(), new ResolvedModel(entry.getValue(), origin));
		}
		return result;
	}

	@Override
	protected void shutDown() {
		try {
			Thread loader;
			synchronized (this) {
				loader = _catalogLoader;
				_catalogLoader = null;
			}
			if (loader != null) {
				loader.interrupt();
			}
			_instance = null;
			_modelProviders = null;
			_providerConfigs = null;
			synchronized (this) {
				_catalog = null;
				_catalogEntries = Map.of();
				_modelOverrides = Map.of();
				_remoteCatalog = null;
			}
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
	 * by {@link AgentService} at its own start, through {@link #routingRefusal}.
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
		return ConfiguredModels.of(providers).modelNames();
	}

	/**
	 * The names of all configured providers, in configuration order.
	 */
	public List<String> getConfiguredProviderNames() {
		return List.copyOf(getConfig().getProviders().keySet());
	}

	/**
	 * The references to the configured models: one {@code provider/model} reference for each
	 * provider and model it exposes.
	 *
	 * <p>
	 * A reference that names only the model of one provider {@link #resolve(ModelRef) resolves},
	 * too, but is not listed.
	 * </p>
	 *
	 * @return The references, the providers and their models in configuration order.
	 */
	public List<ModelRef> getModelReferences() {
		return configuredModels().references();
	}

	/**
	 * The models each configured provider of this service exposes, providers and models in
	 * configuration order.
	 */
	public ConfiguredModels configuredModels() {
		Map<String, List<String>> result = new LinkedHashMap<>();
		for (String provider : getConfiguredProviderNames()) {
			result.put(provider, getModelsOf(provider));
		}
		return new ConfiguredModels(result);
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
		if (_modelProviders == null) {
			return List.of();
		}
		return _modelProviders.getOrDefault(modelName, List.of());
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
	 * @param providerName
	 *        The name of a configured provider.
	 * @return The model names; empty if no provider of this name is configured.
	 */
	public List<String> getModelsOf(String providerName) {
		LLMProviderConfig providerConfig = _providerConfigs == null ? null : _providerConfigs.get(providerName);
		if (providerConfig == null) {
			return List.of();
		}
		return List.copyOf(new LinkedHashSet<>(providerConfig.getConfiguredModels()));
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
	 * Makes this service the owner of the HTTP client of a provider it hands out.
	 *
	 * <p>
	 * A provider is created per run with a client of its own, which ends by itself after the run
	 * released the provider. The clients of the providers that are still in use when this service
	 * shuts down end with the service, and the requests running on them fail. A provider that is not
	 * an {@link AbstractStreamingProvider} manages what it holds by itself.
	 * </p>
	 *
	 * @return The given provider.
	 */
	private LLMProvider owned(LLMProvider provider) {
		if (provider instanceof AbstractStreamingProvider streaming) {
			streaming.ownedBy(_httpClients);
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
			List<String> models = providerConfig.getConfiguredModels();
			if (models == null || models.isEmpty() || !providerConfig.isAvailable()) {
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
				List<String> models = providerConfig.getConfiguredModels();
				if (models == null || models.isEmpty()) {
					// Its secret would activate nothing.
					continue;
				}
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
	 * Returns metadata for the given model, or {@code null} if unknown.
	 *
	 * @see #getCatalogEntry(String)
	 */
	public ModelInfo getModel(String modelId) {
		ResolvedModel entry = getCatalogEntry(modelId);
		return entry == null ? null : entry.info();
	}

	/**
	 * The metadata of the given model together with its origin, or {@code null} if the catalog
	 * has none for it.
	 *
	 * @param modelId
	 *        The model name.
	 *
	 * @see #catalog()
	 */
	public ResolvedModel getCatalogEntry(String modelId) {
		ModelCatalog catalog = _catalog;
		return catalog == null ? null : catalog.get(modelId);
	}

	/**
	 * The model catalog of this service: the metadata of every model it knows, each with its
	 * origin, and the state of the catalog.
	 *
	 * <p>
	 * An immutable snapshot, replaced as a whole when the remote catalog arrives or fails and when
	 * the {@link #useModelOverrides(Map) own model data changes}. A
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
	 * The state of the model catalog of this service.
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
	private String agreedValue(String modelName, Function<LLMProviderConfig, String> property) {
		if (_providerConfigs == null) {
			return null;
		}
		String result = null;
		boolean first = true;
		for (String providerName : getProvidersOf(modelName)) {
			String value = property.apply(_providerConfigs.get(providerName));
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
	 * How long, in seconds, a run on its last model waits in total for a model that is rate limited.
	 *
	 * @see FailoverConfig#getRateLimitWaitSeconds()
	 */
	public int rateLimitWaitSeconds() {
		FailoverConfig failover = getConfig().getFailover();
		return failover == null ? AgentTuning.DEFAULT_RATE_LIMIT_WAIT_SECONDS : failover.getRateLimitWaitSeconds();
	}

	/**
	 * The models the providers are configured with, by the ID under which the catalog lists the
	 * models of the provider. A provider without such an ID contributes nothing.
	 *
	 * @see LLMProviderConfig#getCatalogProviderId()
	 */
	public Map<String, Set<String>> catalogProviderModels() {
		Map<String, Set<String>> result = new LinkedHashMap<>();
		for (LLMProviderConfig providerConfig : _providerConfigs.values()) {
			String catalogId = providerConfig.getCatalogProviderId();
			if (catalogId == null || catalogId.isBlank()) {
				continue;
			}
			// Every provider contributes its own allowlist: a model two providers expose is
			// requested once per catalog ID, and neither provider's models go unrequested.
			result.computeIfAbsent(catalogId, id -> new LinkedHashSet<>())
				.addAll(providerConfig.getConfiguredModels());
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
