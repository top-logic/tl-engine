/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.anthropic;

import com.top_logic.ai.core.provider.ToolLoading;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.NullDefault;

/**
 * Configuration of a provider that speaks the Anthropic Messages API, which can defer tools.
 */
@Abstract
public interface ToolLoadingConfig extends ConfigurationItem {

	/** Configuration property name for {@link #getToolLoading()}. */
	String TOOL_LOADING = "tool-loading";

	/**
	 * How the tools of skills get into the requests.
	 *
	 * <p>
	 * If not set, the model decides: tools are deferred for Claude since version 4.5, and appended for
	 * every other model. A server or gateway that does not support deferred tools needs the value
	 * {@code append}.
	 * </p>
	 */
	@Name(TOOL_LOADING)
	@Nullable
	@NullDefault
	ToolLoading getToolLoading();

	/**
	 * The {@link #getToolLoading() configured} way for the given model, or the one that fits the model
	 * if none is configured.
	 */
	static ToolLoading toolLoading(ToolLoadingConfig config, String model) {
		ToolLoading configured = config.getToolLoading();
		if (configured != null) {
			return configured;
		}
		return AnthropicRequestBuilder.supportsDeferredTools(model) ? ToolLoading.DEFERRED : ToolLoading.APPEND;
	}
}
