/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.gui.config;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.basic.config.customization.ConfiguredAnnotationCustomizations;
import com.top_logic.basic.config.customization.CustomizationContainer;

/**
 * Access to the {@link AnnotationCustomizations} of the application.
 * 
 * <p>
 * The {@link Config configuration} adds annotations to configuration types and properties, as if
 * they were written in the code of the type. All forms editing configurations resolve annotations
 * through the {@link #getInstance() application customizations}, independently of the UI technology
 * displaying the form.
 * </p>
 */
public class ApplicationCustomizations {

	/**
	 * Configuration of the {@link AnnotationCustomizations} of the application.
	 */
	public interface Config extends CustomizationContainer {
		// The customizations only.
	}

	/**
	 * The {@link Config} together with the {@link AnnotationCustomizations} built from it.
	 */
	private record ConfiguredCustomizations(Config config, AnnotationCustomizations customizations) {
		// Pure data.
	}

	private static volatile ConfiguredCustomizations _last;

	private ApplicationCustomizations() {
		// No instances.
	}

	/**
	 * The {@link AnnotationCustomizations} given in the {@link Config} of the application.
	 * 
	 * <p>
	 * The result is kept until the application configuration changes, since the customizations are
	 * requested for each property lookup of an editor.
	 * </p>
	 */
	public static AnnotationCustomizations getInstance() {
		Config config = ApplicationConfig.getInstance().getConfig(Config.class);
		ConfiguredCustomizations last = _last;
		if (last != null && last.config() == config) {
			return last.customizations();
		}
		AnnotationCustomizations result = new ConfiguredAnnotationCustomizations(config);
		_last = new ConfiguredCustomizations(config, result);
		return result;
	}

}
