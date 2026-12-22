/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import com.top_logic.ai.core.provider.catalog.ModelInfo;

/**
 * The output limit of a request: how many tokens a model may answer with at most.
 *
 * <p>
 * A limit is stated explicitly (the {@code max-tokens} of an agent, the {@code maxTokens} of a
 * script call), known from the model catalog (the output limit of the model, possibly set by
 * {@code max-output} in {@code <model-overrides>}), or {@link #NONE not known at all}. The engine
 * never makes up a number for a model whose limit is not known: a request carries no limit where
 * the protocol of its provider allows that, and otherwise the room the context window leaves
 * beside the input, see {@link #room(int, int)}.
 * </p>
 */
public final class OutputLimit {

	/**
	 * The value of an output limit that is not set: neither stated explicitly nor known from the
	 * model catalog.
	 *
	 * @see ProviderRequest#maxOutputTokens()
	 * @see ModelInfo.ModelLimits#maxOutput()
	 */
	public static final int NONE = 0;

	/**
	 * The least {@link #room(int, int) room} a request is given for its answer, also when the
	 * estimated input fills the context window.
	 */
	public static final int MIN_ROOM = 1024;

	private OutputLimit() {
		// Static utility.
	}

	/**
	 * The output limit of a request to the given model.
	 *
	 * <p>
	 * The explicit limit, but at most the output limit of the model; without an explicit limit, the
	 * output limit of the model; {@link #NONE} if neither is known.
	 * </p>
	 *
	 * @param explicit
	 *        The limit stated for the request, {@link #NONE} if none is.
	 * @param model
	 *        What the catalog knows about the model, <code>null</code> if it lists it not.
	 * @return The limit, {@link #NONE} for a request without limit.
	 */
	public static int of(int explicit, ModelInfo model) {
		int known = model == null || model.limits() == null ? NONE : model.limits().maxOutput();
		if (explicit <= NONE) {
			return Math.max(known, NONE);
		}
		if (known <= NONE) {
			return explicit;
		}
		// An installation that asked for fewer tokens meant it, and a model that allows fewer cannot
		// be asked for more.
		return Math.min(explicit, known);
	}

	/**
	 * The output limit of a request to a model whose limit is not known, for a protocol that
	 * requires one.
	 *
	 * <p>
	 * The answer may become as long as fits into the context window beside the input, but gets at
	 * least {@link #MIN_ROOM}.
	 * </p>
	 *
	 * @param contextWindow
	 *        The context window of the model in tokens.
	 * @param estimatedInput
	 *        The estimated tokens of the request: system prompt, tools and messages.
	 */
	public static int room(int contextWindow, int estimatedInput) {
		return Math.max(MIN_ROOM, contextWindow - estimatedInput);
	}

	/**
	 * Whether the given value of an output limit is a limit, not {@link #NONE}.
	 */
	public static boolean isSet(int limit) {
		return limit > NONE;
	}
}
