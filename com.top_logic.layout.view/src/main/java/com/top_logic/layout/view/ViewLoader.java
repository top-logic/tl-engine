/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.ConfigurationSchemaConstants;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.io.Content;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.module.ServiceDependency;
import com.top_logic.basic.xml.XMLStreamUtil;
import com.top_logic.util.model.ModelService;

/**
 * Shared utility for loading and caching parsed {@link ViewElement} instances and their
 * configurations.
 *
 * <p>
 * View XML files are parsed via {@link TypedConfiguration} into {@link ViewElement.Config}
 * descriptors (config cache) and optionally instantiated into {@link ViewElement} trees (view
 * cache). Both caches check the source file's modification timestamp and re-parse when the file has
 * changed.
 * </p>
 */
public class ViewLoader {

	/** Base path for view XML files within the webapp. */
	public static final String VIEW_BASE_PATH = "/WEB-INF/views/";

	/** Suffix of the names of view files. */
	public static final String VIEW_SUFFIX = ".view.xml";

	/**
	 * The full path of a view file referenced from configuration.
	 *
	 * @param viewRef
	 *        Path of the view file relative to {@link #VIEW_BASE_PATH}, as written in configuration
	 *        (e.g. {@code customers/detail.view.xml}).
	 * @return The path to load the file with (e.g. {@code /WEB-INF/views/customers/detail.view.xml}).
	 */
	public static String fullPath(String viewRef) {
		return viewRef.startsWith(VIEW_BASE_PATH) ? viewRef : VIEW_BASE_PATH + stripLeadingSlash(viewRef);
	}

	/**
	 * The path a view file is referenced by from configuration.
	 *
	 * @param viewPath
	 *        Path of the view file, either full or already relative to {@link #VIEW_BASE_PATH}.
	 * @return The path relative to {@link #VIEW_BASE_PATH} (e.g. {@code customers/detail.view.xml}).
	 */
	public static String viewRef(String viewPath) {
		return viewPath.startsWith(VIEW_BASE_PATH)
			? viewPath.substring(VIEW_BASE_PATH.length())
			: stripLeadingSlash(viewPath);
	}

	private static String stripLeadingSlash(String path) {
		return path.startsWith("/") ? path.substring(1) : path;
	}

	private static final ConcurrentHashMap<String, CachedConfig> CONFIG_CACHE = new ConcurrentHashMap<>();

	/**
	 * The instantiated views by full file path.
	 *
	 * <p>
	 * An instantiated view holds the parts of the application model its scripts refer to, e.g. the
	 * type of a type literal, which are persistent objects of the {@link ModelService} running when
	 * the view was instantiated. When that service stops, e.g. because the persistency layer is
	 * restarted, the cache is cleared, so that no view keeps reading and writing the objects of a
	 * knowledge base that is no longer in use.
	 * </p>
	 */
	private static final ConcurrentHashMap<String, CachedView> CACHE = new ConcurrentHashMap<>();

	static {
		ModelService.Module.INSTANCE.addServiceDependency(new ServiceDependency<ModelService>() {
			@Override
			public void onConnect(ModelService impl) {
				// Views are instantiated on demand.
			}

			@Override
			public void onDisconnect(ModelService oldInstance) {
				CACHE.clear();
			}
		});
	}

	/**
	 * How often the cached configuration of a view file was discarded, by full file path.
	 *
	 * @see #discardCachedConfig(String)
	 */
	private static final ConcurrentHashMap<String, Long> DISCARDS = new ConcurrentHashMap<>();

	/**
	 * Retrieves a cached {@link ViewElement.Config} or loads and caches it from the view XML file.
	 *
	 * <p>
	 * This method provides access to the parsed configuration without instantiating a
	 * {@link ViewElement}. Useful for tooling (e.g. the View Designer) that needs to inspect or
	 * modify the configuration model.
	 * </p>
	 *
	 * @param viewPath
	 *        Full path to the view file (e.g. {@code /WEB-INF/views/app.view.xml}).
	 * @return The parsed {@link ViewElement.Config}.
	 * @throws ConfigurationException
	 *         if the file cannot be found or parsed.
	 */
	public static ViewElement.Config getOrLoadConfig(String viewPath) throws ConfigurationException {
		long currentModified = modificationSignature(viewPath);

		CachedConfig cached = CONFIG_CACHE.get(viewPath);
		if (cached != null && cached._lastModified == currentModified) {
			return cached._config;
		}

		ViewElement.Config config = loadConfig(viewPath);
		CONFIG_CACHE.put(viewPath, new CachedConfig(config, currentModified));
		return config;
	}

	/**
	 * Drops the cached configuration of the given view file: the next
	 * {@link #getOrLoadConfig(String)} reads the file anew.
	 *
	 * <p>
	 * The configuration {@link #getOrLoadConfig(String)} answers is shared, and a tool editing it in
	 * place (e.g. the View Designer) leaves its unsaved modifications in the cache. Discarding them
	 * drops the {@link ViewElement} instantiated from the configuration as well, and changes the
	 * {@link #modificationSignature(String) modification signature} of the file, so that every
	 * other cache deriving from the file is invalidated like after a write of it.
	 * </p>
	 *
	 * <p>
	 * A write of the file that is reported by {@link ViewContext#fireViewChanged(java.util.Set)}
	 * discards the cached configuration, too, since the time stamp of the file alone does not tell
	 * apart two versions written in short succession.
	 * </p>
	 *
	 * @param viewPath
	 *        Full path to the view file (e.g. {@code /WEB-INF/views/app.view.xml}).
	 */
	public static void discardCachedConfig(String viewPath) {
		DISCARDS.merge(viewPath, 1L, Long::sum);
		CONFIG_CACHE.remove(viewPath);
		CACHE.remove(viewPath);
	}

	/**
	 * Retrieves a cached {@link ViewElement} or loads and caches it from the view XML file.
	 *
	 * <p>
	 * Delegates to {@link #getOrLoadConfig(String)} for parsing, then instantiates the
	 * configuration into a {@link ViewElement}.
	 * </p>
	 *
	 * @param viewPath
	 *        Full path to the view file (e.g. {@code /WEB-INF/views/app.view.xml}).
	 * @return The parsed {@link ViewElement}.
	 * @throws ConfigurationException
	 *         if the file cannot be found or parsed.
	 */
	public static ViewElement getOrLoadView(String viewPath) throws ConfigurationException {
		long currentModified = modificationSignature(viewPath);

		CachedView cached = CACHE.get(viewPath);
		if (cached != null && cached._lastModified == currentModified) {
			return cached._view;
		}

		ViewElement.Config config = getOrLoadConfig(viewPath);
		ViewElement view = instantiateView(config, viewPath);
		CACHE.put(viewPath, new CachedView(view, currentModified));
		return view;
	}

	/**
	 * Parses a {@code .view.xml} file into a {@link ViewElement.Config} without instantiation.
	 *
	 * @param viewPath
	 *        Full path to the view file.
	 * @return The parsed {@link ViewElement.Config}.
	 * @throws ConfigurationException
	 *         if the file cannot be found or parsed.
	 */
	public static ViewElement.Config loadConfig(String viewPath) throws ConfigurationException {
		// All same-path copies across modules, in dependency (build) order: the first is the base
		// view, the rest are overlays that a depending module contributes (add/position/override
		// tabs, items, ...). The typed-configuration merge folds them into one view configuration.
		List<BinaryData> overlays = resolveOverlays(viewPath);

		try {
			return parseConfig(overlays);
		} catch (ConfigurationException ex) {
			// Name the view being merged, so a dangling config:reference (e.g. a base tab a
			// contributor positions against was renamed or removed) is not a cryptic failure.
			throw new ConfigurationException("Failed to merge overlays for view '" + viewPath + "'.", ex);
		}
	}

	/**
	 * Parses view sources into a {@link ViewElement.Config}, applying every constraint the view
	 * system enforces when loading a view.
	 *
	 * <p>
	 * Callers that produce view content use this to check that what they produced can be loaded,
	 * rather than restating the individual constraints.
	 * </p>
	 *
	 * <p>
	 * The parsed configuration is checked against the {@link Constraint}s its properties declare,
	 * so a rule such as "exactly one of these two attributes" fails the load with the location of
	 * the offending element.
	 * </p>
	 *
	 * @param sources
	 *        The view content to read: a single source, or a base view followed by its overlays.
	 * @return The parsed {@link ViewElement.Config}.
	 * @throws ConfigurationException
	 *         If the content cannot be parsed, e.g. because a mandatory property is unset or two
	 *         entries of a keyed list share a key.
	 */
	public static ViewElement.Config parseConfig(List<? extends Content> sources)
			throws ConfigurationException {
		Map<String, ConfigurationDescriptor> descriptors = Collections.singletonMap(
			"view", TypedConfiguration.getConfigurationDescriptor(ViewElement.Config.class));

		DefaultInstantiationContext context = new DefaultInstantiationContext(ViewLoader.class);
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		// A copy, because the reader probes the list for null entries, which an immutable list
		// rejects with an exception instead of answering.
		reader.setSources(new ArrayList<>(sources));

		ViewElement.Config config = (ViewElement.Config) reader.read();
		// The constraints declared on the configuration are the rules the form editor shows at the
		// field; checking them here reports them with the location of the offending element.
		new ConstraintChecker().check(context, config);
		context.checkErrors();
		return config;
	}

	/**
	 * Parses a {@code .view.xml} file into a {@link ViewElement}.
	 *
	 * @param viewPath
	 *        Full path to the view file.
	 * @return The parsed {@link ViewElement}.
	 * @throws ConfigurationException
	 *         if the file cannot be found or parsed.
	 */
	public static ViewElement loadView(String viewPath) throws ConfigurationException {
		ViewElement.Config config = loadConfig(viewPath);
		return instantiateView(config, viewPath);
	}

	/**
	 * Instantiates a {@link ViewElement} from the given configuration, naming the file it was read
	 * from.
	 */
	private static ViewElement instantiateView(ViewElement.Config config, String viewPath)
			throws ConfigurationException {
		ViewElement result = instantiateView(config);
		result.initViewRef(viewRef(viewPath));
		return result;
	}

	/**
	 * Instantiates a {@link ViewElement} from a configuration that no view file backs, e.g. one
	 * stored in an attribute of a model object.
	 *
	 * @param config
	 *        The view configuration.
	 * @return The instantiated view; its {@link ViewElement#getViewRef() view reference} is
	 *         {@code null}.
	 * @throws ConfigurationException
	 *         If the configuration cannot be instantiated.
	 */
	public static ViewElement instantiateView(ViewElement.Config config) throws ConfigurationException {
		ViewInstantiationContext context = new ViewInstantiationContext();
		UIElement uiElement = context.getInstance(config);
		if (context.hasErrors()) {
			throw new ConfigurationException("The view cannot be instantiated.", context.getFirstProblem());
		}

		if (!(uiElement instanceof ViewElement)) {
			throw new ConfigurationException(
				"Expected ViewElement but got: " + uiElement.getClass().getName());
		}
		ViewElement view = (ViewElement) uiElement;
		view.initElementIds(context.elementIds());
		return view;
	}

	/**
	 * {@link DefaultInstantiationContext} instantiating a view, recording the
	 * {@link UIElement.Config#getId() id} of every element it creates.
	 *
	 * @see ViewElement#getElementIds()
	 */
	private static final class ViewInstantiationContext extends DefaultInstantiationContext {

		private final Map<UIElement, String> _elementIds = new IdentityHashMap<>();

		ViewInstantiationContext() {
			super(ViewLoader.class);
		}

		@Override
		protected <T> T lookupOrCreate(InstantiationContext self, PolymorphicConfiguration<T> configuration,
				Class<?> implementationClass) throws ConfigurationException {
			T result = super.lookupOrCreate(self, configuration, implementationClass);
			if (result instanceof UIElement element && configuration instanceof UIElement.Config elementConfig) {
				String id = elementConfig.getId();
				if (id != null && !id.isEmpty()) {
					_elementIds.put(element, id);
				}
			}
			return result;
		}

		/**
		 * The ids of the elements created, by element.
		 */
		Map<UIElement, String> elementIds() {
			return Collections.unmodifiableMap(_elementIds);
		}
	}

	/**
	 * Resolves all same-path copies of the view across the stacked module fragments, in dependency
	 * order (base first), throwing if none exists.
	 */
	private static List<BinaryData> resolveOverlays(String viewPath) throws ConfigurationException {
		List<BinaryData> overlays;
		try {
			overlays = FileManager.getInstance().getDataOverlays(viewPath);
		} catch (IOException ex) {
			throw new ConfigurationException("Cannot read view file: " + viewPath, ex);
		}
		if (overlays.isEmpty()) {
			throw new ConfigurationException("View file not found: " + viewPath);
		}
		// getDataOverlays() returns highest-priority (most-derived module) first, but the
		// configuration overlay chain expects the base first and each dependent module's increment
		// applied after its dependencies (so config:position can reference base elements). Reverse
		// into dependency order.
		List<BinaryData> ordered = new ArrayList<>(overlays);
		Collections.reverse(ordered);

		// The lowest-priority copy must be a real base, not itself an overlay fragment. Otherwise
		// there is no base to extend - typically because the base view was renamed or removed while
		// contributor overlays still target its old path. Fail loudly instead of silently rendering
		// an incomplete view.
		if (isOverlayFragment(ordered.get(0))) {
			throw new ConfigurationException("No base view found for '" + viewPath
				+ "': the lowest-priority copy is itself an overlay (uses config:operation). "
				+ "Was the base view renamed or removed?");
		}
		return ordered;
	}

	/**
	 * Whether the given view source is an overlay fragment - one that merges into a base through a
	 * {@link ConfigurationSchemaConstants#LIST_OPERATION operation} attribute - rather than a
	 * self-contained base view.
	 *
	 * <p>
	 * Decided from the parsed document, so that only an actual attribute counts. A base view is
	 * free to name the attribute in a comment, which is how a view documents the overlay it expects
	 * contributors to write.
	 * </p>
	 */
	private static boolean isOverlayFragment(BinaryData source) {
		try (InputStream in = source.getStream()) {
			XMLStreamReader reader = XMLStreamUtil.getDefaultInputFactory().createXMLStreamReader(in);
			try {
				while (reader.hasNext()) {
					if (reader.next() == XMLStreamConstants.START_ELEMENT
						&& reader.getAttributeValue(ConfigurationSchemaConstants.CONFIG_NS,
							ConfigurationSchemaConstants.LIST_OPERATION) != null) {
						return true;
					}
				}
			} finally {
				reader.close();
			}
			return false;
		} catch (IOException | XMLStreamException ex) {
			// Not readable as XML: the reader reports the defect where the view is actually parsed.
			return false;
		}
	}

	/**
	 * A change signature over <em>all</em> module copies of the view path, so an edit to any overlay
	 * (not just the top one) invalidates a cached result.
	 *
	 * <p>
	 * A cache that derives from view files compares this signature to decide whether its entry is
	 * still valid.
	 * </p>
	 *
	 * @param viewPath
	 *        Full path to the view file, as {@link #fullPath(String)} produces it.
	 * @return The signature, changing whenever any copy of the file is written, and whenever its
	 *         cached configuration is {@link #discardCachedConfig(String) discarded}.
	 */
	public static long modificationSignature(String viewPath) {
		String name = viewPath.startsWith("/") ? viewPath.substring(1) : viewPath;
		long signature = 1L + DISCARDS.getOrDefault(viewPath, 0L);
		for (File root : FileManager.getInstance().getIDEPaths()) {
			File file = new File(root, name);
			if (file.exists()) {
				signature = 31 * signature + file.lastModified();
			}
		}
		return signature;
	}

	private static final class CachedConfig {

		final ViewElement.Config _config;

		final long _lastModified;

		CachedConfig(ViewElement.Config config, long lastModified) {
			_config = config;
			_lastModified = lastModified;
		}
	}

	private static final class CachedView {

		final ViewElement _view;

		final long _lastModified;

		CachedView(ViewElement view, long lastModified) {
			_view = view;
			_lastModified = lastModified;
		}
	}
}
