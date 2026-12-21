/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.gui.Theme;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.editor.DynamicComponentService;
import com.top_logic.layout.processor.LayoutResolver;
import com.top_logic.mig.html.layout.ComponentConfigurationBuilder;
import com.top_logic.mig.html.layout.LayoutStorage;
import com.top_logic.mig.html.layout.TLLayout;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;

/**
 * Reads every layout of this module as the application does when it loads it, so that an error in
 * a layout - e.g. a TL-Script expression that does not parse - fails the build instead of the
 * start of the application.
 */
public class TestLayoutsReadable extends BasicTestCase {

	/** The layouts of this module, relative to the module directory. */
	private static final String LAYOUT_DIR = "src/main/webapp/WEB-INF/layouts";

	/**
	 * Each layout of the module, with its overlays, builds without an error.
	 */
	public void testLayoutsAreReadable() {
		File root = new File(LAYOUT_DIR);
		assertTrue("No layout directory: " + root.getAbsolutePath(), root.isDirectory());

		BufferingProtocol scanLog = new BufferingProtocol();
		Map<String, List<BinaryData>> layouts = LayoutStorage.readLayouts(scanLog);
		assertFalse("Reading the layouts failed: " + scanLog.getErrors(), scanLog.hasErrors());

		Theme theme = ThemeFactory.getTheme();
		List<String> checked = new ArrayList<>();
		List<String> failures = new ArrayList<>();
		for (Entry<String, List<BinaryData>> entry : layouts.entrySet()) {
			String layoutKey = entry.getKey();
			if (!new File(root, layoutKey).isFile()) {
				// A layout of another module.
				continue;
			}
			checked.add(layoutKey);

			BufferingProtocol log = new BufferingProtocol();
			InstantiationContext context = new DefaultInstantiationContext(log);
			ComponentConfigurationBuilder builder = new ComponentConfigurationBuilder();
			builder.setContext(context);
			builder.setLayoutResolver(LayoutResolver.newRuntimeResolver(log, theme));
			builder.setOverlays(entry.getValue());
			builder.setLayoutName(layoutKey);
			builder.setLayoutScope(layoutKey);
			try {
				TLLayout layout = builder.build();
				assertNotNull("No layout built for " + layoutKey, layout);
				layout.get();
			} catch (Exception ex) {
				failures.add(layoutKey + ": " + ex);
				continue;
			}
			if (log.hasErrors()) {
				failures.add(layoutKey + ": " + log.getErrors());
			}
		}
		assertFalse("No layouts of the module found in " + root.getAbsolutePath(), checked.isEmpty());
		assertTrue("Layouts that do not build:\n" + String.join("\n", failures), failures.isEmpty());
	}

	/**
	 * The suite, with the services a layout is read with.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(TestLayoutsReadable.class,
			ThemeFactory.Module.INSTANCE,
			DynamicComponentService.Module.INSTANCE,
			SafeHTML.Module.INSTANCE,
			CommandGroupRegistry.Module.INSTANCE,
			CommandHandlerFactory.Module.INSTANCE);
		return KBSetup.getSingleKBTest(test);
	}
}
