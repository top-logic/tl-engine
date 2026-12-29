/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.component;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.Logger;
import com.top_logic.basic.MultiFileManager;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.core.workspace.ModuleLayoutConstants;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.ModuleUtil.ModuleContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.gui.MergeThemeConfigs;
import com.top_logic.gui.MultiThemeFactory;
import com.top_logic.gui.ThemeFactory;

/**
 * Tool called during deployment that creates the CSS files of the application, applies all overlays
 * of themes, views and layouts and writes the results into the given target webapp directory.
 * 
 * @author <a href="mailto:sfo@top-logic.com">sfo</a>
 */
public class LayoutCreator {

	/**
	 * Name of the class in the module of the classic user interface that creates the component
	 * layouts and the JavaScript files, see {@link #CREATE_COMPONENT_LAYOUTS_METHOD}.
	 */
	private static final String COMPONENT_LAYOUT_CREATOR_CLASS =
		"com.top_logic.layout.component.ComponentLayoutCreator";

	/**
	 * Name of the static method of {@link #COMPONENT_LAYOUT_CREATOR_CLASS} that creates the layouts,
	 * taking the {@link Protocol} to report failures to and the target web application directory.
	 */
	private static final String CREATE_COMPONENT_LAYOUTS_METHOD = "createLayouts";

	/** Resource with the configuration of the services used by this tool. */
	private static final String CONFIG_RESOURCE = "LayoutCreator.config.xml";

	/**
	 * Resource with the configuration of the services used by
	 * {@link #COMPONENT_LAYOUT_CREATOR_CLASS}, exists only with the classic user interface.
	 */
	private static final String COMPONENT_CONFIG_RESOURCE = "ComponentLayoutCreator.config.xml";

	/**
	 * Name of the class in the React view module that merges the same-path view overlays, see
	 * {@link #MERGE_OVERLAID_VIEWS_METHOD}.
	 */
	private static final String VIEW_OVERLAY_MERGER_CLASS = "com.top_logic.layout.view.ViewOverlayMerger";

	/**
	 * Name of the static method of {@link #VIEW_OVERLAY_MERGER_CLASS} that merges the view
	 * overlays, taking the {@link Protocol} to report failures to and the target web application
	 * directory.
	 */
	private static final String MERGE_OVERLAID_VIEWS_METHOD = "mergeOverlaidViews";

	/**
	 * Creates the application layouts, CSS and JavaScript.
	 * 
	 * @param resourcePaths
	 *        Root paths to collect all layouts from.
	 * @param targetWebappDirectory
	 *        Web application directory to write the generation results to.
	 * @throws RuntimeException
	 *         If the application configuration cannot be loaded, or if a layout or a view cannot
	 *         be created. The message names each such layout and view and its cause, so that the
	 *         application build fails instead of deploying a defective application.
	 */
	@CalledByReflection
	public static void createLayouts(List<Path> resourcePaths, File targetWebappDirectory) throws IOException {
		List<Path> allResourcePaths = new ArrayList<>();

		Path appOverlay = Files.createTempDirectory("AppWarTmp");
		Path confDirOverlay = Files.createDirectories(appOverlay.resolve(ModuleLayoutConstants.CONF_PATH));
		Path metaConfOverlay = Files.createFile(confDirOverlay.resolve(ModuleLayoutConstants.META_CONF_NAME));

		try (FileWriter out = new FileWriter(metaConfOverlay.toFile(), Charset.forName("utf-8"))) {
			for (String resource : Arrays.asList(CONFIG_RESOURCE, COMPONENT_CONFIG_RESOURCE)) {
				try (InputStream in = LayoutCreator.class.getResourceAsStream(resource)) {
					if (in == null) {
						// Application does not include the classic user interface.
						continue;
					}
					Path configOverlay = Files.createTempFile(confDirOverlay, "config", ".config.xml");
					FileUtilities.copyToFile(in, configOverlay.toFile());
					out.write(configOverlay.getFileName().toString() + "\n");
				}
			}
		}

		Logger.info("Using app overlay: " + appOverlay.toString(), LayoutCreator.class);

		allResourcePaths.add(appOverlay);
		allResourcePaths.addAll(resourcePaths);

		FileManager fileManager = MultiFileManager.createMultiFileManager(allResourcePaths);
		FileManager oldFileManager = FileManager.getInstance();
		FileManager.setInstance(fileManager);
		BufferingProtocol log = new BufferingProtocol();
		try {
			startXMLProperties(log);
			log.checkErrors();

			try (ModuleContext ctx = ModuleUtil.beginContext()) {
				startModules(log);
				log.checkErrors();

				File targetThemeDirectory = new File(targetWebappDirectory, MultiThemeFactory.THEMES_FOLDER_PATH);
				MergeThemeConfigs.writeMergedThemesTo(targetThemeDirectory);

				invokeOptional(log, COMPONENT_LAYOUT_CREATOR_CLASS, CREATE_COMPONENT_LAYOUTS_METHOD,
					targetWebappDirectory, "Failed to create component layouts.");
			}

			// Pre-merge same-path view overlays while the dependency-ordered FileManager still
			// exposes every module copy (a deployed WAR flattens them into one). Reflective, so the
			// core layer need not depend on the React view module.
			invokeOptional(log, VIEW_OVERLAY_MERGER_CLASS, MERGE_OVERLAID_VIEWS_METHOD, targetWebappDirectory,
				"Failed to merge view overlays.");

			// One check for layouts and views, so that the failure lists every defect.
			log.checkErrors();

			// Copy generated scripts and styles.
			copy(targetWebappDirectory, appOverlay, "script");
			copy(targetWebappDirectory, appOverlay, "style");
		} finally {
			FileManager.setInstance(oldFileManager);
		}
	}

	/**
	 * Invokes the given static method of a class that exists only if the application contains the
	 * module providing it.
	 *
	 * <p>
	 * The method takes the {@link Protocol} to report failures to and the target web application
	 * directory.
	 * </p>
	 */
	private static void invokeOptional(Protocol log, String className, String methodName, File targetWebappDirectory,
			String failureMessage) {
		try {
			Class<?> tool = Class.forName(className, true, Thread.currentThread().getContextClassLoader());
			tool.getMethod(methodName, Protocol.class, File.class).invoke(null, log, targetWebappDirectory);
		} catch (ClassNotFoundException ex) {
			// Application does not include the module; nothing to do.
		} catch (InvocationTargetException ex) {
			log.error(failureMessage, ex.getCause());
		} catch (ReflectiveOperationException ex) {
			log.error(failureMessage, ex);
		}
	}

	private static void copy(File targetWebappDirectory, Path appOverlay, String name) {
		FileUtilities.copyR(appOverlay.resolve(name).toFile(), new File(targetWebappDirectory, name));
	}

	private static void startModules(Protocol log) {
		try {
			ModuleUtil.INSTANCE.startUp(ThreadContextManager.Module.INSTANCE);
			ModuleUtil.INSTANCE.startUp(ThemeFactory.Module.INSTANCE);
		} catch (IllegalArgumentException | ModuleException exception) {
			log.error("Unable to load theme modules.", exception);
		}
	}

	private static void startXMLProperties(Protocol log) {
		try {
			XMLProperties.startWithMetaConf(ModuleLayoutConstants.META_CONF_RESOURCE);
		} catch (ModuleException exception) {
			log.error("Unable to load application configuration.", exception);
		}
	}
}
