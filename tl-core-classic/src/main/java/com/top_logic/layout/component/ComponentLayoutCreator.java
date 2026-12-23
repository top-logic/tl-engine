/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.component;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.core.workspace.ModuleLayoutConstants;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.Computation;
import com.top_logic.gui.JSFileCompiler;
import com.top_logic.gui.Theme;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.editor.DynamicComponentService;
import com.top_logic.layout.processor.CompileTimeApplication;
import com.top_logic.mig.html.layout.CreateComponentParameter;
import com.top_logic.mig.html.layout.LayoutStorage;
import com.top_logic.mig.html.layout.TLLayout;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;

/**
 * Part of the {@link LayoutCreator} for the components of the classic user interface: applies all
 * layout overlays, writes the expanded layouts into the
 * {@link ModuleLayoutConstants#LAYOUT_RESOURCE_PREFIX layout directory} of the given target webapp
 * directory, and creates the JavaScript files of the application.
 */
public class ComponentLayoutCreator {

	/**
	 * Creates the application layouts and JavaScript.
	 * 
	 * @param log
	 *        The {@link Protocol} to report layouts to that cannot be created.
	 * @param targetWebappDirectory
	 *        Web application directory to write the generation results to.
	 */
	@CalledByReflection
	public static void createLayouts(Protocol log, File targetWebappDirectory) throws IOException {
		CompileTimeApplication application = CompileTimeApplication.createApplicationModule(targetWebappDirectory);

		startLayoutDependantModules(log);
		log.checkErrors();

		Map<String, List<BinaryData>> overlaysByLayoutKey = LayoutStorage.readLayouts(log);

		createLayoutsForThemes(log, targetWebappDirectory, application, overlaysByLayoutKey);
	}

	private static void createLayoutsForThemes(Protocol log, File target, CompileTimeApplication application,
			Map<String, List<BinaryData>> overlaysByLayoutKey) {
		ThreadContext.inSystemContext(LayoutCreator.class, () -> {
			for (Theme theme : ThemeFactory.getInstance().getChoosableThemes()) {
				createLayoutsForTheme(log, theme, target, application, overlaysByLayoutKey);
			}
		});
	}

	/**
	 * Writes the expanded layouts of the given {@link Theme} into the
	 * {@link ModuleLayoutConstants#LAYOUT_PATH layout directory} of the given target web
	 * application directory.
	 * 
	 * <p>
	 * A layout that cannot be created is not written but reported to the given {@link Protocol},
	 * naming the layout, the theme and the cause. The remaining layouts are written anyway, so that
	 * one run reports every defective layout.
	 * </p>
	 * 
	 * @param log
	 *        The {@link Protocol} to report layouts to that cannot be created.
	 * @param theme
	 *        The {@link Theme} to create the layouts for.
	 * @param target
	 *        The web application directory to write the layouts to.
	 * @param application
	 *        The application whose layouts are created.
	 * @param overlaysByLayoutKey
	 *        The overlays of each layout to create, indexed by the layout key, see
	 *        {@link LayoutStorage#readLayouts(Protocol)}. A layout without overlays is copied unchanged.
	 */
	public static void createLayoutsForTheme(Protocol log, Theme theme, File target,
			CompileTimeApplication application, Map<String, List<BinaryData>> overlaysByLayoutKey) {
		ThemeFactory.getInstance().withTheme(theme, new Computation<Void>() {

			@Override
			public Void run() {
				for (String layout : overlaysByLayoutKey.keySet()) {
					mergeLayout(log, target, application, theme, layout, overlaysByLayoutKey);
				}

				return null;
			}
		});
	}

	private static void startLayoutDependantModules(Protocol log) {
		try {
			ModuleUtil.INSTANCE.startUp(JSFileCompiler.Module.INSTANCE);
			ModuleUtil.INSTANCE.startUp(CommandGroupRegistry.Module.INSTANCE);
			ModuleUtil.INSTANCE.startUp(DynamicComponentService.Module.INSTANCE);
		} catch (IllegalArgumentException | ModuleException exception) {
			log.error("Unable to load layout dependant modules.", exception);
		}
	}

	private static void mergeLayout(Protocol log, File targetBase, CompileTimeApplication application, Theme theme,
			String layoutKey, Map<String, List<BinaryData>> overlays) {
		try {
			Path target = targetBase.toPath().resolve(ModuleLayoutConstants.LAYOUT_PATH + "/" + layoutKey);
			Files.createDirectories(target.getParent());
			List<BinaryData> layoutOverlays = overlays.getOrDefault(layoutKey, Collections.emptyList());
			if (layoutOverlays.isEmpty()) {
				writeLayout(layoutKey, target);
			} else {
				TLLayout layout = createLayout(log, application, theme, layoutKey, layoutOverlays);

				if (layout != null) {
					try (OutputStream output = new FileOutputStream(target.toFile())) {
						layout.writeTo(output, true);
					}
				}
			}
		} catch (IOException | RuntimeException exception) {
			log.error(layoutFailure(theme, layoutKey), exception);
		}
	}

	/**
	 * Creates the given layout from its overlays.
	 * 
	 * @return The created layout, or <code>null</code>, if the layout cannot be created. In that
	 *         case, the problems have been reported to the given {@link Protocol}.
	 */
	private static TLLayout createLayout(Protocol log, CompileTimeApplication application, Theme theme,
			String layoutKey, List<BinaryData> overlays) {
		BufferingProtocol layoutLog = new BufferingProtocol();
		InstantiationContext context = new DefaultInstantiationContext(layoutLog);
		CreateComponentParameter params = CreateComponentParameter.newParameter(layoutKey);
		params.setLayoutResolver(application.createLayoutResolver(layoutLog, theme));
		TLLayout layout;
		try {
			layout = LayoutStorage.createLayout(context, params, overlays);
		} catch (Exception exception) {
			reportErrors(log, theme, layoutKey, layoutLog);

			// An abort of the layout protocol repeats the errors reported above.
			if (!(exception instanceof AbortExecutionException) || !layoutLog.hasErrors()) {
				log.error(layoutFailure(theme, layoutKey), exception);
			}
			return null;
		}
		if (layoutLog.hasErrors()) {
			reportErrors(log, theme, layoutKey, layoutLog);
			return null;
		}
		return layout;
	}

	private static void reportErrors(Protocol log, Theme theme, String layoutKey, BufferingProtocol layoutLog) {
		for (String error : layoutLog.getErrors()) {
			log.error(layoutFailure(theme, layoutKey) + ": " + error);
		}
	}

	private static String layoutFailure(Theme theme, String layoutKey) {
		return "Creating layout '" + layoutKey + "' for theme '" + theme.getThemeID() + "' failed";
	}

	private static void writeLayout(String layoutKey, Path target) throws IOException {
		BinaryData layoutData =
			FileManager.getInstance().getData(ModuleLayoutConstants.LAYOUT_RESOURCE_PREFIX + layoutKey);
		Files.copy(layoutData.getStream(), target, StandardCopyOption.REPLACE_EXISTING);
	}
}
