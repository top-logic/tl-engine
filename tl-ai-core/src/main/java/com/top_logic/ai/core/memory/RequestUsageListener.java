/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.memory;

import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.ModelRef;

/**
 * Is told what the requests consumed that a {@link CompactionStrategy} sends to a model.
 *
 * <p>
 * A conversation is compacted for the run that needs the room. The strategy does not know that run,
 * so whoever asks for the compaction accounts for its requests, and may refuse them.
 * </p>
 */
@FunctionalInterface
public interface RequestUsageListener {

	/** Ignores the usage, for a compaction nobody is accountable for. */
	RequestUsageListener NONE = (provider, model, usage) -> {
		// Nobody to tell.
	};

	/**
	 * Whether a request to the given model may be sent. A strategy that is refused shortens the
	 * conversation without a model.
	 *
	 * @param provider
	 *        The catalog provider ID of the provider that serves the model, or <code>null</code> when it is not known.
	 * @param model
	 *        The model that would be asked, with the name of its configured provider if that is known.
	 */
	default boolean mayRequest(String provider, ModelRef model) {
		return true;
	}

	/**
	 * Called once for each request the model has started to answer, as soon as the request has ended:
	 * whether or not the answer is of any use, and also if it was cut off, e.g. because the run was
	 * cancelled.
	 *
	 * @param provider
	 *        The catalog provider ID of the provider that served the model, or <code>null</code> when it is not known.
	 * @param model
	 *        The model that answered, with the name of its configured provider if that is known.
	 * @param usage
	 *        The tokens the provider reported, estimated as far as it did not count an answer that was cut
	 *        off.
	 */
	void requestAnswered(String provider, ModelRef model, TokenUsage usage);

}
