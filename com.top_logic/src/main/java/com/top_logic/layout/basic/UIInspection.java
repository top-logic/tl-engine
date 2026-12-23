/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import com.top_logic.basic.Logger;

/**
 * The switch that allows to inspect the elements of the user interface.
 * 
 * <p>
 * The inspection is enabled either by the {@link DebuggingConfig#getInspectEnabled() configuration},
 * or by a development tool that requires it, see {@link #addCondition(BooleanSupplier)}.
 * </p>
 */
public class UIInspection {

	/** Whether the inspection is enabled, if its configuration cannot be accessed. */
	private static final boolean DEFAULT_ENABLED_STATE = false;

	private static final List<BooleanSupplier> CONDITIONS = new CopyOnWriteArrayList<>();

	/**
	 * Whether the elements of the user interface can be inspected.
	 * 
	 * <p>
	 * A problem reading the configuration is logged and disables the inspection.
	 * </p>
	 */
	public static boolean isEnabled() {
		if (isConfigured()) {
			return true;
		}
		for (BooleanSupplier condition : CONDITIONS) {
			if (condition.getAsBoolean()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Adds a condition that enables the inspection in addition to the configuration.
	 * 
	 * @param condition
	 *        Is evaluated for each {@link #isEnabled() request}, the result may depend on the current
	 *        user.
	 * 
	 * @see #removeCondition(BooleanSupplier)
	 */
	public static void addCondition(BooleanSupplier condition) {
		CONDITIONS.add(condition);
	}

	/**
	 * Removes a condition added by {@link #addCondition(BooleanSupplier)}.
	 */
	public static void removeCondition(BooleanSupplier condition) {
		CONDITIONS.remove(condition);
	}

	private static boolean isConfigured() {
		try {
			return DebuggingConfig.configuredInstance().getInspectEnabled();
		} catch (Throwable exception) {
			// 'Throwable', to make sure a mistake in these settings don't crash the application.
			// (The features configured here are not used in productive systems at all.)
			String errorMessage = "Unable to get the configuration for the UI inspection. Section '"
				+ DebuggingConfig.class.getName() + "'; Entry: '" + DebuggingConfig.INSPECT_ENABLED + "'";
			Logger.error(errorMessage, exception, UIInspection.class);
			return DEFAULT_ENABLED_STATE;
		}
	}

}
