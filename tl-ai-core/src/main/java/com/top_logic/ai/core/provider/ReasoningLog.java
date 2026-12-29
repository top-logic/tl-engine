/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.basic.Logger;

/**
 * Logs when a model does not get the reasoning that is wished.
 *
 * <p>
 * The same message is logged once, not for each request of a run.
 * </p>
 */
public final class ReasoningLog {

	/** Number of remembered messages after which the memory starts over. */
	private static final int MAX_MESSAGES = 1000;

	private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();

	private ReasoningLog() {
		// Static utility.
	}

	/**
	 * Logs a setting that is not exactly what was wished.
	 */
	static void resolved(String model, ReasoningSetting setting) {
		String wish = setting.wish().getExternalName();
		if (setting instanceof ReasoningSetting.Level level && level.effort() != level.wish()) {
			log("The model '" + model + "' has no reasoning effort '" + wish + "', using '" + level.name()
				+ "' instead.");
		} else if (setting instanceof ReasoningSetting.Unset) {
			log("The reasoning effort '" + wish + "' is not sent to the model '" + model
				+ "': the options known for the model do not express it.");
		}
	}

	/**
	 * Logs that a request does not switch the reasoning off, and what it contains instead.
	 */
	static void notSwitchedOff(String model, ReasoningSetting.Off setting, String reason) {
		String instead = setting.otherwise() instanceof ReasoningSetting.Level level
			? " Using the reasoning effort '" + level.name() + "' instead." : "";
		log("The reasoning of the model '" + model + "' is not switched off: " + reason + instead);
	}

	/**
	 * Logs that a request does not contain what a setting asks for.
	 *
	 * @param model
	 *        The model the request is for.
	 * @param setting
	 *        The setting that is left out.
	 * @param reason
	 *        Why it is left out.
	 */
	public static void ignored(String model, ReasoningSetting setting, String reason) {
		log("The reasoning effort '" + setting.wish().getExternalName() + "' is not sent to the model '" + model
			+ "': " + reason);
	}

	/**
	 * Logs the given message, if it was not logged before.
	 */
	public static void log(String message) {
		if (LOGGED.size() >= MAX_MESSAGES) {
			LOGGED.clear();
		}
		if (LOGGED.add(message)) {
			Logger.info(message, ReasoningLog.class);
		}
	}
}
