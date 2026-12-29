/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.chatcompletions;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;

/**
 * Configuration of how the reasoning of a model is switched off in the Chat Completions API.
 */
@Abstract
public interface ReasoningOffConfig extends ConfigurationItem {

	/** Configuration property name for {@link #getReasoningOffParameters()}. */
	String REASONING_OFF_PARAMETERS = "reasoning-off-parameters";

	/**
	 * The fields added to a request to switch the reasoning of a model off, as JSON object, e.g.
	 * <code>{"chat_template_kwargs": {"enable_thinking": false}}</code>.
	 *
	 * <p>
	 * Only used for providers of the Chat Completions API, which has no common field for this, and
	 * only for a model whose reasoning can be switched on and off. The entry of a model takes
	 * precedence over the one of its provider, and says that the reasoning of the model can be
	 * switched off. Without either, the fields documented by the vendor are used if they are known,
	 * and otherwise the least reasoning the model offers.
	 * </p>
	 *
	 * <p>
	 * Fields the application writes itself, such as the messages or the output limit, are not
	 * allowed.
	 * </p>
	 */
	@Label("Parameters switching the reasoning off")
	@Name(REASONING_OFF_PARAMETERS)
	@Nullable
	@Format(ReasoningOffParametersFormat.class)
	ReasoningOffParameters getReasoningOffParameters();
}
