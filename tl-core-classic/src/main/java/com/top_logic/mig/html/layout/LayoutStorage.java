/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.mig.html.layout;

import static com.top_logic.knowledge.search.ExpressionFactory.*;
import static com.top_logic.mig.html.layout.PersistentLayoutWrapper.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.col.factory.CollectionFactory;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.misc.NamedRegexp;
import com.top_logic.basic.io.FileSystemCache;
import com.top_logic.basic.io.PathUpdate;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.UICategory;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.shared.collection.CollectionUtilShared;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.tooling.ModuleLayoutConstants;
import com.top_logic.basic.util.Computation;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.util.StopWatch;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.gui.Theme;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.gui.layout.LayoutConfig;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.CompiledQuery;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.RevisionQueryArguments;
import com.top_logic.knowledge.service.KBBasedManagedClass;
import com.top_logic.knowledge.service.db2.SimpleQuery;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.editor.DatabaseLayoutCache;
import com.top_logic.layout.editor.DynamicComponentService;
import com.top_logic.layout.editor.LayoutTemplateUtils;
import com.top_logic.layout.editor.commands.ExportLayoutCommandHandler;
import com.top_logic.layout.processor.LayoutModelConstants;
import com.top_logic.layout.processor.LayoutResolver;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Storage of {@link LayoutComponent.Config}s.
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@ServiceDependencies({
	// When the theme is restarted, all layouts must be parsed again.
	ThemeFactory.Module.class,
	CommandGroupRegistry.Module.class,
	DynamicComponentService.Module.class,
	FileSystemCache.Module.class,
	// Literal texts in the arguments of a layout template are written in all supported languages.
	ResourcesModule.Module.class,
})
@Label("Layout storage")
@ServiceCategory.Of(UICategory.class)
public class LayoutStorage extends KBBasedManagedClass<LayoutStorage.Config> {

	/**
	 * Configuration options for {@link LayoutStorage}.
	 */
	public interface Config extends KBBasedManagedClass.Config<LayoutStorage> {

		/** Configuration name of the value of {@link #getExcludePatterns()}. */
		String EXCLUDE_PATTERNS = "excludePatterns";

		/**
		 * If a layout name matches one of these patterns, it is <b>not</b> loaded.
		 * 
		 * @see LayoutStorage#readLayouts()
		 */
		@Name(EXCLUDE_PATTERNS)
		@com.top_logic.basic.config.annotation.Key(NamedRegexp.NAME_ATTRIBUTE)
		List<NamedRegexp> getExcludePatterns();

	}

	/**
	 * Constant that is returned when this storage does not contain a valid
	 * {@link LayoutComponent.Config} for the given layout name.
	 */
	public static LayoutComponent.Config NO_VALID_CONFIGURATION = null;

	/**
	 * Used in the template name column in the database table where all inapp layouts are stored to
	 * indicate that this layout has been deleted and should be removed by the next layout export on
	 * the filesystem too.
	 */
	public static final String DELETED_LAYOUT_TEMPLATE = "LAYOUT_DELETED";

	private static final String DELETED_LAYOUT =
		LayoutTemplateUtils.getSerializedTemplateArguments(TypedConfiguration.newConfigItem(ConfigurationItem.class));

	private final CompiledQuery<PersistentTemplateLayoutWrapper> _personalTemplateLayouts;

	private final CompiledQuery<PersistentTemplateLayoutWrapper> _globalLayouts;

	private final CompiledQuery<PersistentTemplateLayoutWrapper> _allPersonalTemplateLayouts;

	private final LayoutCache _dbCache = new DatabaseLayoutCache(kb());

	private LayoutCache _filesystemCache;

	private Map<String, List<BinaryData>> _overlays = Collections.emptyMap();

	/**
	 * The pending file system updates, <code>null</code> when this service is not started.
	 * 
	 * <p>
	 * Drained while holding {@link #_updateLock}, see {@link #updateFilesystemCache()}.
	 * </p>
	 */
	private volatile Iterator<PathUpdate> _updates;

	/**
	 * Monitor guarding the draining of {@link #_updates}.
	 * 
	 * <p>
	 * Separate from the monitor of this service, which guards the loading state ({@link #_loading},
	 * {@link #_run}) and is held by {@link #shutDown()} while waiting for the loading
	 * thread. While holding this lock, the monitor of this service may be acquired, but not vice
	 * versa.
	 * </p>
	 */
	private final Object _updateLock = new Object();

	/**
	 * Whether the layouts are being loaded for one of the themes.
	 * <p>
	 * Is <code>false</code> between the themes: When loading for one theme is finished but loading
	 * for the next one has not yet started.
	 * </p>
	 */
	private volatile boolean _loading = false;

	/**
	 * The {@link LoadRun} of the current start of this service, <code>null</code> when this service
	 * is not started.
	 * 
	 * <p>
	 * Written while holding the monitor of this service. Read without it by a loading run to check
	 * whether it is still the current one.
	 * </p>
	 */
	private volatile LoadRun _run;

	/**
	 * The {@link LoadingHook} in effect, {@link LoadingHook#NONE} outside of tests.
	 */
	private static volatile LoadingHook _loadingHook = LoadingHook.NONE;

	/**
	 * Marks one start of a {@link LayoutStorage}.
	 * 
	 * <p>
	 * Loading the layouts of the non-default themes runs in the background and belongs to the start
	 * that scheduled it. It continues only while its {@link LoadRun} is the {@link LayoutStorage#_run current}
	 * one: a stop of the service discards the run, a later start creates a new one.
	 * </p>
	 */
	private static final class LoadRun {

		/**
		 * Whether loading the layouts has ended for all themes. Guarded by the monitor of the
		 * {@link LayoutStorage}.
		 */
		boolean _finished;

	}

	/**
	 * Points at which a test observes and controls loading the layouts of all themes.
	 * 
	 * <p>
	 * The synchronous loading without {@link SchedulerService} cannot be reached through the states
	 * of the services, since the knowledge base this service depends on itself depends on the
	 * {@link SchedulerService}. A test selects it through {@link #loadInBackground()}.
	 * </p>
	 * 
	 * @see LayoutStorage#setLoadingHook(LoadingHook)
	 */
	interface LoadingHook {

		/**
		 * The {@link LoadingHook} that changes nothing.
		 */
		LoadingHook NONE = new LoadingHook() {
			// Default behavior.
		};

		/**
		 * Whether the layouts of the non-default themes are loaded in the background, if the
		 * {@link SchedulerService} is active.
		 */
		default boolean loadInBackground() {
			return true;
		}

		/**
		 * Called by a background run before it loads the layouts of a theme and before it reports
		 * that everything is loaded.
		 * 
		 * <p>
		 * May block to halt the run, or throw an exception to let it fail.
		 * </p>
		 */
		default void beforeStep() {
			// Nothing to do.
		}

		/**
		 * Called by a background run before it loads the layout with the given name. A stop of the
		 * service waits until this layout is loaded.
		 * 
		 * <p>
		 * May block to halt the run.
		 * </p>
		 * 
		 * @param layoutName
		 *        The name of the layout that is loaded next.
		 */
		default void beforeLayout(String layoutName) {
			// Nothing to do.
		}

		/**
		 * Called when a background run has ended, whatever its outcome.
		 */
		default void afterRun() {
			// Nothing to do.
		}
	}

	/**
	 * Creates a {@link LayoutStorage} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public LayoutStorage(InstantiationContext context, Config config) {
		super(context, config);
		_personalTemplateLayouts = createPersonalTemplateLayoutQuery();
		_globalLayouts = createGlobalTemplateLayoutQuery();
		_allPersonalTemplateLayouts = createAllPersonalTemplateLayoutsQuery();
	}

	private CompiledQuery<PersistentTemplateLayoutWrapper> createAllPersonalTemplateLayoutsQuery() {
		return createPersonalLayoutsQuery();
	}

	private CompiledQuery<PersistentTemplateLayoutWrapper> createGlobalTemplateLayoutQuery() {
		String layoutKeyParam = "layoutKey";
		Expression personCheck =
			isNull(reference(PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS, PERSON_ATTR));
		SimpleQuery<PersistentTemplateLayoutWrapper> query =
			createTemplateLayoutSearchQuery(personCheck, layoutKeyParam);
		query.setQueryParameters(CollectionFactory.list(paramDecl(MOPrimitive.STRING, layoutKeyParam)));
		return kb().compileSimpleQuery(query);
	}

	private CompiledQuery<PersistentTemplateLayoutWrapper> createPersonalTemplateLayoutQuery() {
		String layoutKeyParam = "layoutKey";
		String personParam = "person";
		Expression personCheck =
			eqBinary(reference(PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS, PERSON_ATTR),
				param(personParam));
		SimpleQuery<PersistentTemplateLayoutWrapper> query = createTemplateLayoutSearchQuery(personCheck, layoutKeyParam);

		query.setQueryParameters(CollectionFactory.list(paramDecl(Person.OBJECT_NAME, personParam),
			paramDecl(MOPrimitive.STRING, layoutKeyParam)));
		return kb().compileSimpleQuery(query);
	}

	private CompiledQuery<PersistentTemplateLayoutWrapper> createPersonalLayoutsQuery() {
		String personParam = "person";
		Expression personCheck =
			eqBinary(reference(PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS, PERSON_ATTR),
				param(personParam));

		MetaObject type =
			kb().getMORepository().getMetaObject(PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS);
		SimpleQuery<PersistentTemplateLayoutWrapper> query =
			SimpleQuery.queryResolved(PersistentTemplateLayoutWrapper.class, type, personCheck);

		query.setQueryParameters(CollectionFactory.list(paramDecl(Person.OBJECT_NAME, personParam)));
		return kb().compileSimpleQuery(query);
	}

	private SimpleQuery<PersistentTemplateLayoutWrapper> createTemplateLayoutSearchQuery(Expression personCheck,
			String layoutKeyParam) {
		MetaObject type =
			kb().getMORepository().getMetaObject(PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS);
		Expression layoutCheck =
			eqBinary(attribute(PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS, LAYOUT_KEY_ATTR),
				param(layoutKeyParam));
		Expression search = and(personCheck, layoutCheck);
		return SimpleQuery.queryResolved(PersistentTemplateLayoutWrapper.class, type, search);
	}

	private MetaObject templateLayoutType() {
		return kb().getMORepository().getMetaObject(PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS);
	}

	/**
	 * Installs the {@link LoadingHook} for all loading of layouts started afterwards.
	 * 
	 * @param hook
	 *        The new hook, {@link LoadingHook#NONE} to remove a hook.
	 */
	static void setLoadingHook(LoadingHook hook) {
		_loadingHook = Objects.requireNonNull(hook);
	}

	@Override
	protected void startUp() {
		super.startUp();

		beginRun();
		_updates = FileSystemCache.getCache().getUpdates();
		initFilesystemCache();
	}

	private synchronized void beginRun() {
		_run = new LoadRun();
	}

	@Override
	protected synchronized void shutDown() {
		/* Discard the run: A background run stops at the next layout and waiting callers fail. */
		_run = null;
		notifyAll();

		while (_loading) {
			try {
				Logger.info("Waiting for loading thread to terminate.", LayoutStorage.class);
				wait(1000);
			} catch (InterruptedException ex) {
				// Ignore.
			}
		}

		_updates = null;

		super.shutDown();
	}

	private void initFilesystemCache() {
		_filesystemCache = new DefaultLayoutCache();
		_overlays = readLayouts();
		fetchAvailableLayouts();
	}

	private void fetchAvailableLayouts() {
		LoadRun run = _run;
		LoadingHook hook = _loadingHook;

		/* A copy, because the load for the non-default themes is scheduled and must not observe the
		 * overlays being replaced by a later re-initialization. */
		Collection<String> layoutNames = new ArrayList<>(_overlays.keySet());
		ThemeFactory themeFactory = ThemeFactory.getInstance();
		List<Theme> choosableThemes =
			CollectionUtil.topsort(theme -> theme.getParentThemes(), themeFactory.getChoosableThemes(), false);

		SchedulerService.Module schedulerService = SchedulerService.Module.INSTANCE;
		if (schedulerService.isActive() && hook.loadInBackground()) {
			loadLayoutsForDefaultTheme(layoutNames, choosableThemes);

			schedulerService.getImplementationInstance()
				.execute(() -> runLoadingForNonDefaultThemes(run, hook, layoutNames, choosableThemes));
		} else {
			loadLayoutsForAllThemes(layoutNames, choosableThemes);
			finishRun(run);
		}
	}

	/**
	 * Loads the layouts of the non-default themes in the background and ends the given run in any
	 * case.
	 */
	private void runLoadingForNonDefaultThemes(LoadRun run, LoadingHook hook, Collection<String> layoutNames,
			Iterable<Theme> choosableThemes) {
		try {
			ThreadContext.inSystemContext(LayoutStorage.class,
				() -> loadLayoutsForNonDefaultThemes(run, hook, layoutNames, choosableThemes));
		} catch (RuntimeException | Error ex) {
			Logger.error("Loading layouts for non default themes failed.", ex, LayoutStorage.class);
		} finally {
			finishRun(run);
			hook.afterRun();
		}
	}

	private void loadLayoutsForNonDefaultThemes(LoadRun run, LoadingHook hook, Collection<String> layoutNames,
			Iterable<Theme> choosableThemes) {
		Protocol log = newLog();
		log.info("Loading layouts for non default themes.");
		StopWatch timer = StopWatch.createStartedWatch();
		for (Theme theme : choosableThemes) {
			hook.beforeStep();
			if (!lock(run)) {
				log.info("Skip loading of remaining themes, as the start of this service is over.");
				return;
			}
			try {
				fetchAvailableLayouts(log, layoutNames, theme, run, hook);
			} finally {
				unlock();
			}
		}
		hook.beforeStep();
		if (!isCurrent(run)) {
			log.info("Skip reporting the loaded layouts, as the start of this service is over.");
			return;
		}
		log.info("Loading layouts for non default themes needed " + timer + ".");
	}

	private boolean isCurrent(LoadRun run) {
		return run != null && run == _run;
	}

	private synchronized boolean lock(LoadRun run) {
		if (!isCurrent(run)) {
			return false;
		}
		_loading = true;
		return true;
	}

	private synchronized void unlock() {
		_loading = false;
		notifyAll();
	}

	/**
	 * Marks the given run as finished and wakes up waiting callers, if it is the current one.
	 */
	private synchronized void finishRun(LoadRun run) {
		if (!isCurrent(run)) {
			return;
		}
		run._finished = true;
		notifyAll();
	}

	/**
	 * Waits until loading the layouts has ended for every theme.
	 * 
	 * <p>
	 * Loading also counts as ended, when it failed. Such a failure is logged.
	 * </p>
	 * 
	 * @throws IllegalStateException
	 *         If this service is not started or is stopped while waiting.
	 */
	public synchronized void awaitEverythingLoaded() throws InterruptedException {
		LoadRun run = _run;
		while (true) {
			if (!isCurrent(run)) {
				throw new IllegalStateException("Layouts are not loaded, as the layout storage is not started.");
			}
			if (run._finished) {
				return;
			}
			wait();
		}
	}

	private void loadLayoutsForDefaultTheme(Collection<String> layoutNames, List<Theme> choosableThemes) {
		Theme defaultTheme = ThemeFactory.getInstance().getDefaultTheme();
		Protocol log = newLog();
		StopWatch timer = StopWatch.createStartedWatch();
		loadLayoutsThemeRecursivly(log, layoutNames, defaultTheme, choosableThemes);
		log.info("Loading layouts for default theme " + defaultTheme.getName() + " and parents needed " + timer + ".");
	}

	private void loadLayoutsThemeRecursivly(Protocol log, Collection<String> layoutNames, Theme currentTheme,
			List<Theme> choosableThemes) {
		for (Theme parentTheme : CollectionUtilShared.nonNull(currentTheme.getParentThemes())) {
			loadLayoutsThemeRecursivly(log, layoutNames, parentTheme, choosableThemes);
		}
		if (!choosableThemes.remove(currentTheme)) {
			// was already processed or is not choosable.
			return;
		}
		fetchAvailableLayouts(log, layoutNames, currentTheme, null, LoadingHook.NONE);
	}

	private void loadLayoutsForAllThemes(Collection<String> layoutNames, Collection<Theme> themes) {
		Protocol log = newLog();
		StopWatch timer = StopWatch.createStartedWatch();
		themes.forEach(theme -> fetchAvailableLayouts(log, layoutNames, theme, null, LoadingHook.NONE));
		log.info("Loading layouts for all themes needed " + timer + ".");
	}

	static LogProtocol newLog() {
		return new LogProtocol(LayoutStorage.class);
	}

	/**
	 * Reads all layout files from file system.
	 * 
	 * @return A map of layout key to (an potentially empty) list of overlay resources to apply to
	 *         the layout referenced by the key.
	 */
	public static Map<String, List<BinaryData>> readLayouts() {
		return readLayouts(newLog());
	}

	/**
	 * Reads all layout files from file system.
	 * 
	 * @param log
	 *        The {@link Protocol} to report layouts to whose overlays cannot be read. Such a layout
	 *        is read without its overlays.
	 * @return A map of layout key to (an potentially empty) list of overlay resources to apply to
	 *         the layout referenced by the key.
	 */
	public static Map<String, List<BinaryData>> readLayouts(Protocol log) {
		return new LayoutAnalyzer(log).readAll();
	}

	private static class LayoutAnalyzer {
		private final Protocol _log;

		FileManager _fileManager = FileManager.getInstance();

		Set<String> _mainLayouts =
			CollectionUtil.toSet(ApplicationConfig.getInstance().getConfig(LayoutConfig.class).getLayouts());

		List<NamedRegexp> _excludePatterns = getExcludePatterns();

		Set<String> _layoutKeys = new HashSet<>();

		Map<String, List<BinaryData>> _overlaysByLayoutKey = new HashMap<>();

		LayoutAnalyzer(Protocol log) {
			_log = log;
		}

		public Map<String, List<BinaryData>> readAll() {
			Set<String> layoutDirs = _fileManager.getResourcePaths(ModuleLayoutConstants.LAYOUT_RESOURCE_PREFIX);

			for (String layoutDir : layoutDirs) {
				// Do not read theme specific layouts.
				if (layoutDir.endsWith(Theme.LAYOUT_PREFIX + '/')) {
					continue;
				}

				readRecursive(layoutDir);
			}

			for (String layoutName : _layoutKeys) {
				if (!_overlaysByLayoutKey.containsKey(layoutName)) {
					_overlaysByLayoutKey.put(layoutName, Collections.emptyList());
				}
			}

			return _overlaysByLayoutKey;
		}

		private void readRecursive(String layoutDir) {
			if (_fileManager.isDirectory(layoutDir)) {
				for (String resource : _fileManager.getResourcePaths(layoutDir)) {
					readRecursive(resource);
				}
			} else {
				readLayout(layoutDir);
			}
		}

		private void readLayout(String layoutResource) {
			String layoutKey = LayoutUtils.getLayoutKey(layoutResource);
			if (excludeLayout(layoutKey)) {
				return;
			}

			if (layoutKey.endsWith(LayoutModelConstants.LAYOUT_XML_FILE_SUFFIX) || _mainLayouts.contains(layoutKey)) {
				_layoutKeys.add(layoutKey);
			}

			if (layoutKey.endsWith(LayoutModelConstants.LAYOUT_XML_OVERLAY_FILE_SUFFIX)) {
				String baseLayoutKey = getBaseLayoutKey(layoutKey);
				try {
					List<BinaryData> layoutOverlays = _fileManager.getDataOverlays(layoutResource);

					// Overlays are in FileManager order i.e. from more specific to less specific.
					// Inverse order is required.
					Collections.reverse(layoutOverlays);

					_overlaysByLayoutKey.put(baseLayoutKey, layoutOverlays);
				} catch (IOException exception) {
					_log.error("Failed to load overlays for layout '" + baseLayoutKey + "'.", exception);
				}
			}
		}

		private boolean excludeLayout(String layoutKey) {
			if (_excludePatterns.isEmpty()) {
				return false;
			}
			for (NamedRegexp excludePattern : _excludePatterns) {
				if (excludePattern.getPattern().matcher(layoutKey).matches()) {
					return true;
				}
			}
			return false;
		}

		private static String getBaseLayoutKey(String overlayKey) {
			return StringServices.changeSuffix(overlayKey,
				LayoutModelConstants.LAYOUT_XML_OVERLAY_FILE_SUFFIX,
				LayoutModelConstants.LAYOUT_XML_FILE_SUFFIX);
		}

		private List<NamedRegexp> getExcludePatterns() {
			Config conf;
			if (LayoutStorage.Module.INSTANCE.isActive()) {
				conf = LayoutStorage.getInstance().getConfig();
			} else {
				try {
					conf = (Config) ApplicationConfig.getInstance().getServiceConfiguration(LayoutStorage.class);
				} catch (ConfigurationException ex) {
					throw new ConfigurationError(ex);
				}
			}
			return conf.getExcludePatterns();
		}

		/**
		 * Map with all read layout names as keys and (a potentially empty) list of corresponding
		 * overrides as value.
		 */
		public Map<String, List<BinaryData>> getLayoutOverlays() {
			return _overlaysByLayoutKey;
		}
	}

	/**
	 * Loads the given layouts for the given theme.
	 * 
	 * @param run
	 *        The background run this load belongs to. Loading stops, when it is no longer the
	 *        current one. <code>null</code>, when loading is not done in the background.
	 * @param hook
	 *        The {@link LoadingHook} observing the loading.
	 */
	private void fetchAvailableLayouts(Protocol log, Collection<String> layoutNames, Theme theme,
			LoadRun run, LoadingHook hook) {
		BufferingProtocol bufferProtocol = new BufferingProtocol();
		LayoutResolver resolver = LayoutResolver.newRuntimeResolver(bufferProtocol, theme);
		ThemeFactory.getInstance().withTheme(theme, new Computation<Void>() {

			@Override
			public Void run() {
				BufferingProtocol bufferProtocolTmp = bufferProtocol;

				for (String layoutName : layoutNames) {
					if (run != null && !isCurrent(run)) {
						return null;
					}
					hook.beforeLayout(layoutName);
					try {
						installLayout(resolver, layoutName);
						bufferProtocolTmp.checkErrors();
					} catch (Exception ex) {
						if (existsLayoutFile(layoutName)) {
							log.error(
								"Unable to fetch layout '" + layoutName + "' for theme '" + theme.getName() + "'.", ex);
						} else {
							/* The layout has no file (any more): It was deleted while this load was
							 * running, which happens when a view is deleted in design mode. The
							 * incremental update drops such a layout in the same way. */
							log.info("Skipping the layout '" + layoutName + "' for theme '" + theme.getName()
								+ "', no file exists for it.");
						}
						/* Set new protocol that next layout is loaded without the problems from
						 * current layout. */
						bufferProtocolTmp = new BufferingProtocol();
						resolver.setProtocol(bufferProtocolTmp);
					}
				}
				return null;
			}
		});

	}

	final LayoutComponent.Config installLayout(LayoutResolver resolver, String layoutName) {
		Protocol log = resolver.getProtocol();
		InstantiationContext context = new DefaultInstantiationContext(log);
		CreateComponentParameter parameters = CreateComponentParameter.newParameter(layoutName);
		parameters.setLayoutResolver(resolver);
		return installLayout(context, parameters);
	}

	private void putToFilesystemCache(Theme theme, String layoutKey, TLLayout layout) {
		_filesystemCache.putLayout(theme, null, layoutKey, layout);
	}

	/**
	 * Installs a layout read from the filesystem by updating the corresponding cache.
	 * 
	 * @see DefaultLayoutCache
	 */
	public LayoutComponent.Config installLayout(InstantiationContext context, CreateComponentParameter parameters) {
		updateFilesystemCache();
		{
			List<BinaryData> overlays = _overlays.getOrDefault(parameters.getLayoutName(), Collections.emptyList());

			try {
				TLLayout layout = createLayout(context, parameters, overlays);

				if (!context.hasErrors()) {
					putToFilesystemCache(parameters.getLayoutResolver().getTheme(), parameters.getLayoutName(), layout);
				}

				return layout.get();
			} catch (ConfigurationException | IOException exception) {
				log(exception, parameters);

				return null;
			}
		}
	}

	private void log(Exception exception, CreateComponentParameter parameters) {
		LayoutResolver resolver = parameters.getLayoutResolver();

		StringBuilder error = new StringBuilder();
		error.append("Unable to install configuration for layout '");
		error.append(parameters.getLayoutName());
		error.append("' and theme '");
		error.append(resolver.getTheme());
		error.append("'.");
		resolver.getProtocol().error(error.toString(), exception);
	}

	/**
	 * Creates a component layout.
	 * 
	 * @param context
	 *        The context for configuration instantiations.
	 * @param parameters
	 *        Parameter object to get necessary informations from.
	 * @param overlays
	 *        Overlay layout files for {@link CreateComponentParameter#getLayoutName()}.
	 */
	public static TLLayout createLayout(InstantiationContext context, CreateComponentParameter parameters,
			List<BinaryData> overlays) throws ConfigurationException, IOException {
		ComponentConfigurationBuilder builder = new ComponentConfigurationBuilder();

		builder.setContext(context);
		// check layoutresolver has always a theme!
		builder.setLayoutResolver(parameters.getLayoutResolver());
		builder.setLayoutName(parameters.getLayoutName());
		builder.setLayoutScope(parameters.getLayoutNameScope());
		builder.setTemplateArguments(parameters.getTemplateArguments());
		builder.setOverlays(overlays);

		return builder.build();
	}

	/**
	 * Removes the {@link TLLayout} for the given identifier from the cache holding all layouts read
	 * from the filesystem.
	 * 
	 * @param theme
	 *        {@link Theme} containing the layout.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @see DefaultLayoutCache
	 */
	public void removeLayout(Theme theme, String layoutKey) {
		updateFilesystemCache();
		dropCache(theme, layoutKey);
	}

	/**
	 * Returns the component configuration of the looked up {@link TLLayout} for the given layout
	 * identifier. If the layout does not exist, try to create it.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @return null if the layout does not exist and could not be created.
	 * 
	 * @see #getOrCreateLayoutConfig(Theme, Person, String)
	 */
	public LayoutComponent.Config getOrCreateLayoutConfig(String layoutKey) throws ConfigurationException {
		return getOrCreateLayoutConfig(ThemeFactory.getTheme(), TLContext.getContext().getPerson(), layoutKey);
	}

	/**
	 * Returns the component configuration of the looked up {@link TLLayout} for the given layout
	 * identifier. If the layout does not exist, try to create it.
	 * 
	 * @param theme
	 *        {@link Theme} containing the layout.
	 * 
	 * @param person
	 *        Owner of the layouts. <code>null</code> is used for global layouts.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @return null if the layout does not exist and could not be created.
	 */
	public LayoutComponent.Config getOrCreateLayoutConfig(Theme theme, Person person, String layoutKey)
			throws ConfigurationException {
		TLLayout layout = getOrCreateLayout(theme, person, layoutKey);

		if (layout == null) {
			return null;
		}

		return layout.get();
	}

	/**
	 * Lookup the {@link TLLayout} for the given layout identifier. If it does not exist, try to
	 * create it.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @return null if the layout could not be created.
	 */
	public TLLayout getOrCreateLayout(String layoutKey) {
		return getOrCreateLayout(ThemeFactory.getTheme(), TLContext.getContext().getPerson(), layoutKey);
	}

	/**
	 * Lookup the {@link TLLayout} for the given layout identifier. If it does not exist, try to
	 * create it.
	 * 
	 * @param theme
	 *        {@link Theme} containing the layout.
	 * 
	 * @param person
	 *        Owner of the layouts. <code>null</code> is used for global layouts.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @return null if the layout could not be created.
	 */
	public TLLayout getOrCreateLayout(Theme theme, Person person, String layoutKey) {
		updateFilesystemCache();
		{
			TLLayout layout = getLayout(theme, person, layoutKey);

			if (layout != null) {
				return layout;
			}

			return createLayout(theme, layoutKey);
		}
	}

	/**
	 * Lookup the {@link TLLayout} for the given layout identifier.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @return null if the layout does not exist.
	 * 
	 * @see #getLayout(Theme, Person, String)
	 */
	public TLLayout getLayout(String layoutKey) {
		return getLayout(ThemeFactory.getTheme(), TLContext.getContext().getPerson(), layoutKey);
	}

	/**
	 * Lookup the {@link TLLayout} for the given layout identifier.
	 * 
	 * @param theme
	 *        {@link Theme} containing the layout.
	 * 
	 * @param person
	 *        Owner of the layouts. <code>null</code> is used for global layouts.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @return null if the layout does not exist.
	 */
	public TLLayout getLayout(Theme theme, Person person, String layoutKey) {
		TLLayout storageLayout = getLayoutFromDatabase(theme, person, layoutKey);
		if (storageLayout != null) {
			return storageLayout;
		}

		return getLayoutFromFilesystem(theme, layoutKey);
	}

	/**
	 * Applies the pending file system updates to the file system layout cache.
	 * 
	 * <p>
	 * Called from every thread that accesses the file system layouts, including the thread loading
	 * the layouts for the non-default themes. The iterator of pending updates is shared by all these
	 * threads and its {@link Iterator#hasNext()} and {@link Iterator#next()} calls are not atomic as
	 * a pair. Therefore, the updates are drained while holding {@link #_updateLock}: A concurrent
	 * caller waits until the updates fetched so far are applied. The lock is reentrant, because
	 * applying an update installs layouts, which calls this method again.
	 * </p>
	 */
	private void updateFilesystemCache() {
		synchronized (_updateLock) {
			Iterator<PathUpdate> updates = _updates;
			if (updates == null) {
				// Not started.
				return;
			}
			FileSystemCache.getCache().fetchUpdates();
			while (updates.hasNext()) {
				processFilesystemUpdate(updates.next());
			}
		}
	}

	private void processFilesystemUpdate(PathUpdate update) {
		LayoutUpdate layoutUpdate = new LayoutUpdate(update);

		if (layoutUpdate.hasChanges()) {
			if (layoutUpdate.canIncrementalUpdate()) {
				updateFilesystemCache(layoutUpdate);
			} else {
				initFilesystemCache();
			}
		}
	}

	private void updateFilesystemCache(LayoutUpdate update) {
		FileManager fileManager = FileManager.getInstance();
		List<Theme> choosableThemes = getSortedChoosableThemes();

		Collection<String> invalidLayoutKeys = update.getInvalidLayoutKeys();

		for (Iterator<String> it = invalidLayoutKeys.iterator(); it.hasNext();) {
			String invalidLayoutKey = it.next();
			for (Theme theme : choosableThemes) {
				dropCache(theme, invalidLayoutKey);
			}

			String layoutResource = layoutResource(invalidLayoutKey);
			if (fileManager.getDataOrNull(layoutResource) != null) {
				String overlayResource = overlayKey(layoutResource);
				try {
					List<BinaryData> overlayData = fileManager.getDataOverlays(overlayResource);
					Collections.reverse(overlayData);
					_overlays.put(invalidLayoutKey, overlayData);
				} catch (IOException ex) {
					Logger.error("Cannot access: " + overlayResource, LayoutStorage.class);
				}
			} else {
				it.remove();
			}
		}

		if (invalidLayoutKeys.isEmpty()) {
			return;
		}
		loadLayoutsForAllThemes(invalidLayoutKeys, choosableThemes);
	}

	/**
	 * Whether a file for the layout with the given key (still) exists.
	 */
	private static boolean existsLayoutFile(String layoutKey) {
		return FileManager.getInstance().getDataOrNull(layoutResource(layoutKey)) != null;
	}

	private static String layoutResource(String layoutKey) {
		return ModuleLayoutConstants.LAYOUT_RESOURCE_PREFIX + layoutKey;
	}

	private static String overlayKey(String layoutKey) {
		return StringServices.changeSuffix(layoutKey,
			LayoutModelConstants.LAYOUT_XML_FILE_SUFFIX,
			LayoutModelConstants.LAYOUT_XML_OVERLAY_FILE_SUFFIX);
	}

	private void dropCache(Theme theme, String layoutKey) {
		_filesystemCache.removeLayout(theme, null, layoutKey);
		_overlays.remove(layoutKey);
	}

	private List<Theme> getSortedChoosableThemes() {
		Collection<Theme> choosableThemes = ThemeFactory.getInstance().getChoosableThemes();

		return CollectionUtil.topsort(theme -> theme.getParentThemes(), choosableThemes, false);
	}

	private TLLayout createLayout(Theme theme, String layoutKey) {
		InstantiationContext context = new DefaultInstantiationContext(LayoutStorage.class);
		TLLayout layout = createLayoutInternal(context, theme, layoutKey);

		if (!context.hasErrors()) {
			putToFilesystemCache(theme, layoutKey, layout);

			return layout;
		} else {
			return null;
		}
	}

	private TLLayout createLayoutInternal(InstantiationContext context, Theme theme, String layoutKey) {
		LayoutResolver resolver = LayoutResolver.newRuntimeResolver(new LogProtocol(LayoutStorage.class), theme);

		ComponentConfigurationBuilder builder = new ComponentConfigurationBuilder();

		builder.setContext(context);
		builder.setLayoutResolver(resolver);
		builder.setOverlays(_overlays.getOrDefault(layoutKey, Collections.emptyList()));
		builder.setLayoutName(layoutKey);
		builder.setLayoutScope(layoutKey);

		try {
			return builder.build();
		} catch (ConfigurationException exception) {
			context.error("Unable to create configuration defined in " + layoutKey, exception);
		} catch (IOException exception) {
			context.error("Problem reading " + layoutKey, exception);
		}

		return null;
	}

	/**
	 * Retrieves the customized component configuration from the database.
	 * 
	 * <p>
	 * The layout retrieved is either the version stored for the current user or the version
	 * published to all users, if no user-local version exists.
	 * </p>
	 * 
	 * @param person
	 *        Owner of the layouts. Use {@link #getGlobalLayoutFromDatabase(Theme, String)} to the
	 *        the version published to all users.
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @see #getLayout(Theme, Person, String)
	 */
	public TLLayout getLayoutFromDatabase(Theme theme, Person person, String layoutKey) {
		TLLayout databaseLayout = getUserLayoutFromDatabase(theme, person, layoutKey);

		if (databaseLayout != null) {
			return databaseLayout;
		}

		return getGlobalLayoutFromDatabase(theme, layoutKey);
	}

	/**
	 * Retrieves the customized component configuration that is published to all users from the
	 * database.
	 * 
	 * @see #getLayoutsFromDatabase(Theme, Person)
	 */
	public TLLayout getGlobalLayoutFromDatabase(Theme theme, String layoutKey) {
		return _dbCache.getLayout(theme, null, layoutKey);
	}

	/**
	 * Retrieves the customized component configuration stored locally for the current user.
	 * 
	 * @see #getLayoutsFromDatabase(Theme, Person)
	 */
	public TLLayout getUserLayoutFromDatabase(Theme theme, Person person, String layoutKey) {
		return _dbCache.getLayout(theme, person, layoutKey);
	}

	private Map<String, TLLayout> getGlobalLayoutsFromDatabase(Theme theme) {
		return CollectionUtil.nonNull(_dbCache.getLayouts(theme, null));
	}

	private Map<String, TLLayout> getUserLayoutsDatabase(Theme theme, Person person) {
		return CollectionUtil.nonNull(_dbCache.getLayouts(theme, person));
	}

	/**
	 * Returning all layouts personalized by the given user.
	 * 
	 * @param theme
	 *        {@link Theme} containing the layouts.
	 * 
	 * @param person
	 *        Owner of the layouts.
	 */
	public Map<String, TLLayout> getLayoutsFromDatabase(Theme theme, Person person) {
		Map<String, TLLayout> result = new HashMap<>();

		result.putAll(getGlobalLayoutsFromDatabase(theme));
		result.putAll(getUserLayoutsDatabase(theme, person));

		return result;
	}

	/**
	 * Retrieves the application base layout that is not in-app customized.
	 * 
	 * @see #getLayout(Theme, Person, String)
	 */
	public TLLayout getLayoutFromFilesystem(Theme theme, String layoutName) {
		updateFilesystemCache();
		return _filesystemCache.getLayout(theme, null, layoutName);
	}

	/**
	 * Returning all layouts for the given theme i.e. mapping of each {@link TLLayout} by his layout
	 * identifier.
	 * 
	 * @param theme
	 *        {@link Theme} containing the layouts.
	 */
	public Map<String, TLLayout> getLayouts(Theme theme) {
		Person person = TLContext.getContext().getPerson();

		HashMap<String, TLLayout> layoutsByKey = new HashMap<>();

		layoutsByKey.putAll(getLayoutsFromFilesystem(theme, person));
		layoutsByKey.putAll(getLayoutsFromDatabase(theme, person));

		return layoutsByKey;
	}

	private Map<String, TLLayout> getLayoutsFromFilesystem(Theme theme, Person person) {
		updateFilesystemCache();
		return _filesystemCache.getLayouts(theme, person);
	}

	/**
	 * Release the personal {@link TLLayout}s i.e. change the owning {@link Person} to null
	 * (global).
	 * 
	 * @param person
	 *        Owner of the layouts.
	 */
	public void releaseLayouts(Person person) {
		internalReleaseLayouts(person);
	}

	private void internalReleaseLayouts(Person person) {
		Collection<PersistentTemplateLayoutWrapper> existingPersonalLayouts = searchAllTemplateLayouts(person);
		if (existingPersonalLayouts.isEmpty()) {
			return;
		}

		for (PersistentTemplateLayoutWrapper personalLayout : existingPersonalLayouts) {
			PersistentTemplateLayoutWrapper globalLayout =
					searchTemplateLayout(null, personalLayout.getLayoutKey());
			if (globalLayout != null) {
				globalLayout.setArguments(personalLayout.getArguments());
				globalLayout.setTemplate(personalLayout.getTemplate());
				personalLayout.tDelete();
			} else {
				personalLayout.setPerson(null);
			}
		}
	}

	/**
	 * Search all layout templates for the given person with the given layout key.
	 * 
	 * @param person
	 *        Person owning the layout.
	 * @param layoutName
	 *        The name of the layout.
	 * 
	 * @return Wrapper for a template layout stored in the database.
	 */
	private PersistentTemplateLayoutWrapper searchTemplateLayout(Person person, String layoutName) {
		CompiledQuery<PersistentTemplateLayoutWrapper> query;
		/* This must currently done with two queries because "null" is not allowed as parameter
		 * argument. */
		RevisionQueryArguments queryArgs;
		if (person != null) {
			query = _personalTemplateLayouts;
			queryArgs = revisionArgs().setArguments(person.tHandle(), layoutName);
		} else {
			query = _globalLayouts;
			queryArgs = revisionArgs().setArguments(layoutName);
		}
		try (CloseableIterator<PersistentTemplateLayoutWrapper> searchResult = query.searchStream(queryArgs)) {
			if (searchResult.hasNext()) {
				return searchResult.next();
			} else {
				return null;
			}
		}
	}

	private Collection<PersistentTemplateLayoutWrapper> searchAllTemplateLayouts(Person person) {
		CompiledQuery<PersistentTemplateLayoutWrapper> query;
		/* This must currently done with two queries because "null" is not allowed as parameter
		 * argument. */
		RevisionQueryArguments queryArgs;
		if (person != null) {
			query = _allPersonalTemplateLayouts;
			queryArgs = revisionArgs().setArguments(person.tHandle());
		} else {
			throw new TopLogicException(ResKey.NONE);
		}
		try (CloseableIterator<PersistentTemplateLayoutWrapper> searchResult = query.searchStream(queryArgs)) {
			ArrayList<PersistentTemplateLayoutWrapper> result = new ArrayList<>();
			while (searchResult.hasNext()) {
				result.add(searchResult.next());
			}
			return result;
		}
	}

	/**
	 * Marks the component by the given layout key in the database as deleted.
	 * 
	 * <p>
	 * As deleted marked layouts are deleted from the filesystem too when the user exports the
	 * layouts.
	 * </p>
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @see ExportLayoutCommandHandler
	 */
	public void markLayoutAsDeleted(String layoutKey) {
		PersistentTemplateLayoutWrapper layout = createTemplateLayoutWrapper(TLContext.getContext().getPerson(), layoutKey);

		layout.setTemplate(DELETED_LAYOUT_TEMPLATE);
		layout.setArguments(DELETED_LAYOUT);
	}

	/**
	 * Delete all layouts from the database for the given person.
	 * 
	 * @param person
	 *        Owner of the layouts. <code>null</code> is used for global layouts.
	 * 
	 * @return Number of reset layouts.
	 */
	public static int deleteLayoutsFromDatabase(Person person) {
		return deleteLayoutsFromDatabaseInternal(person, null);
	}

	/**
	 * Delete all layouts from the database for the given person.
	 * 
	 * @param person
	 *        Owner of the layouts. <code>null</code> is used for global (released) layouts.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @return Whether there was a personal layout which was reset.
	 */
	public static boolean deleteLayoutFromDatabase(Person person, String layoutKey) {
		Objects.requireNonNull(layoutKey, "layoutKey must not be null");
		int numberDeletedLayouts = deleteLayoutsFromDatabaseInternal(person, layoutKey);
		switch (numberDeletedLayouts) {
			case 0:
				return false;
			case 1:
				return true;
			default:
				Logger.error("Multiple layouts for person '" + person + "' and key '" + layoutKey + "'.",
					LayoutStorage.class);
				return true;
		}
	}

	private static int deleteLayoutsFromDatabaseInternal(Person person, String layoutKey) {
		try {
			return getInstance()._resetPersistentLayout(person, layoutKey);
		} catch (Throwable ex) {
			String msg;
			if (person == null) {
				if (layoutKey == null) {
					msg = "Unable to reset all global layouts.";
				} else {
					msg = "Unable to reset global layout with key '" + layoutKey + "'.";
				}
			} else {
				if (layoutKey == null) {
					msg = "Unable to reset all layouts for '" + person + "'.";
				} else {
					msg = "Unable to reset layoutwith key '" + layoutKey + "' for '" + person + "'.";
				}
			}
			Logger.error(msg, LayoutStorage.class);
			throw ex;
		}
	}

	private int _resetPersistentLayout(Person person, String layoutKey) {
		Expression reference =
			reference(PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS, PERSON_ATTR);
		Expression search;
		if (person == null) {
			search = isNull(reference);
		} else {
			search = eqBinaryLiteral(reference, person.tId());
		}
		if (layoutKey != null) {
			Expression layoutAttr =
				attribute(PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS, LAYOUT_KEY_ATTR);
			search = and(search, eqBinaryLiteral(layoutAttr, layoutKey));
		}
		List<KnowledgeObject> persistentLayouts =
			kb().compileSimpleQuery(SimpleQuery.queryUnresolved(templateLayoutType(), search)).search();
		int numberLayouts = persistentLayouts.size();
		kb().deleteAll(persistentLayouts);
		return numberLayouts;
	}

	/**
	 * Updates the database layout.
	 * 
	 * @param person
	 *        Owner of the layout. <code>null</code> is used for global layouts.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @param arguments
	 *        Values for the properties of the general template.
	 */
	public void updateLayout(Person person, String layoutKey, ConfigurationItem arguments) {
		PersistentTemplateLayoutWrapper layout = searchTemplateLayout(person, layoutKey);

		if (layout != null) {
			layout.setArguments(LayoutTemplateUtils.getSerializedTemplateArguments(arguments));
		} else {
			Logger.error("Database layout " + layoutKey + " for person " + person + " not found.", LayoutStorage.class);
		}
	}

	/**
	 * Stores the layout into the database.
	 * 
	 * @param person
	 *        Owner of the layout. <code>null</code> is used for global layouts.
	 * 
	 * @param layoutKey
	 *        Layout identifier.
	 * 
	 * @param template
	 *        Name of the instantiated template.
	 * 
	 * @param arguments
	 *        Values for the properties of the general template.
	 */
	public static void storeLayout(Person person, String layoutKey, String template, ConfigurationItem arguments) {
		try {
			getInstance().internalStorePersistentTemplateLayout(person, layoutKey, template, arguments);
		} catch (Throwable ex) {
			Logger.error("Unable to update dynamic layout " + layoutKey + " for person " + person, ex,
				LayoutStorage.class);
			throw ex;
		}
	}

	/**
	 * Stores the given layout template into the database for the given person with the given layout
	 * key.
	 * 
	 * @param person
	 *        Person owning the layout.
	 * @param layoutName
	 *        The name of the layout to store.
	 * @param template
	 *        Template name to instantiate.
	 * @param arguments
	 *        Arguments used for instantiation of the given template.
	 */
	protected void internalStorePersistentTemplateLayout(Person person, String layoutName,
			String template, ConfigurationItem arguments) {
		PersistentTemplateLayoutWrapper layout = searchTemplateLayout(person, layoutName);

		if (layout == null) {
			layout = createTemplateLayoutWrapper(person, layoutName);
		}

		layout.setTemplate(template);
		layout.setArguments(LayoutTemplateUtils.getSerializedTemplateArguments(arguments));
	}

	private PersistentTemplateLayoutWrapper createTemplateLayoutWrapper(Person person, String layoutName) {
		PersistentTemplateLayoutWrapper layout = createTemplateLayoutWrapper();

		layout.setLayoutKey(layoutName);
		layout.setPerson(person);

		return layout;
	}

	private PersistentTemplateLayoutWrapper createTemplateLayoutWrapper() {
		String typeName = PersistentTemplateLayoutWrapper.KO_NAME_TEMPLATE_LAYOUTS;

		return kb().createKnowledgeItem(typeName, KnowledgeItem.class).getWrapper();
	}

	/**
	 * Singleton instance of {@link LayoutStorage}.
	 */
	public static LayoutStorage getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Singleton reference for the {@link LayoutStorage}.
	 */
	public static final class Module extends TypedRuntimeModule<LayoutStorage> {

		/**
		 * Singleton {@link LayoutStorage.Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<LayoutStorage> getImplementation() {
			return LayoutStorage.class;
		}

	}

}

