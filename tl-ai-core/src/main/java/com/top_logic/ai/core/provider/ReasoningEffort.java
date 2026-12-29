/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.util.error.TopLogicException;

/**
 * How much a model is wished to reason before it answers, on a scale that is the same for every
 * model.
 *
 * <p>
 * The constants are in increasing order. A model that does not offer the wished effort gets the
 * nearest one it offers.
 * </p>
 *
 * @see ReasoningSetting#resolve(ReasoningEffort,
 *      com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions)
 */
public enum ReasoningEffort implements ExternallyNamed {

	/** As little reasoning as the model allows, none at all if it can do without. */
	NONE("none", 0.0),

	/** The least reasoning that is not none. */
	MINIMAL("minimal", 0.1),

	/** Little reasoning. */
	LOW("low", 0.25),

	/** Moderate reasoning. */
	MEDIUM("medium", 0.5),

	/** Much reasoning. */
	HIGH("high", 0.75),

	/** Very much reasoning. */
	@Label("Very high")
	XHIGH("xhigh", 0.9),

	/** As much reasoning as the model allows. */
	MAX("max", 1.0);

	private final String _externalName;

	private final double _outputShare;

	ReasoningEffort(String externalName, double outputShare) {
		_externalName = externalName;
		_outputShare = outputShare;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

	/**
	 * The share of the output limit of a request that a model taking a token budget may spend on
	 * reasoning with this effort, between 0 and 1.
	 */
	public double outputShare() {
		return _outputShare;
	}

	/**
	 * The effort of the given name, ignoring case and surrounding white space.
	 *
	 * @param name
	 *        The {@link #getExternalName() external name}. <code>null</code> or blank means that
	 *        nothing is wished.
	 * @return The effort, <code>null</code> if nothing is wished.
	 * @throws TopLogicException
	 *         If the scale has no effort of that name.
	 */
	public static ReasoningEffort parse(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		ReasoningEffort result = lookup(name);
		if (result == null) {
			throw new TopLogicException(I18NConstants.ERROR_INVALID_REASONING_EFFORT__VALUE_ALLOWED.fill(name.trim(),
				Arrays.stream(values()).map(ReasoningEffort::getExternalName).collect(Collectors.joining(", "))));
		}
		return result;
	}

	/**
	 * The effort of the given name, ignoring case and surrounding white space, or <code>null</code>
	 * if the scale has none of that name.
	 *
	 * @param name
	 *        The {@link #getExternalName() external name}, may be <code>null</code>.
	 */
	public static ReasoningEffort lookup(String name) {
		if (name == null) {
			return null;
		}
		String normalized = name.trim().toLowerCase(Locale.ROOT);
		for (ReasoningEffort effort : values()) {
			if (effort._externalName.equals(normalized)) {
				return effort;
			}
		}
		return null;
	}
}
