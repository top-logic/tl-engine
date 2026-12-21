/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import com.top_logic.ai.core.message.ToolReferenceContent;
import com.top_logic.basic.config.ExternallyNamed;

/**
 * How the tools of an agent's skills get into the requests to a model.
 *
 * <p>
 * Claude binds its thinking to everything that precedes it in the request, the tools included, so
 * that a tool added during a conversation costs all thinking before it. The ways differ in what
 * loading a skill changes in the request.
 * </p>
 *
 * @see LLMProviderConfig#getToolLoading(String)
 */
public enum ToolLoading implements ExternallyNamed {

	/**
	 * Every request contains the tools of all skills, marked as deferred: the model sees a tool only
	 * after the skill was loaded.
	 *
	 * <p>
	 * Loading a skill leaves the tools of the request as they are. For the Anthropic API with a model
	 * that supports deferred tools.
	 * </p>
	 *
	 * @see ToolReferenceContent
	 */
	DEFERRED("deferred"),

	/**
	 * Every request contains the tools of all skills, and the model sees them from the start.
	 *
	 * <p>
	 * Loading a skill leaves the tools of the request as they are, but each request pays for the tools
	 * of all skills.
	 * </p>
	 */
	UPFRONT("upfront"),

	/**
	 * Loading a skill appends its tools to the tools of the request.
	 *
	 * <p>
	 * The model sees the tools of loaded skills only, and every API accepts it. At most
	 * {@link com.top_logic.ai.core.tools.DynamicToolCatalog#DEFAULT_MAX_SKILL_OVERLAYS} skills keep
	 * their tools.
	 * </p>
	 */
	APPEND("append"),

	;

	private final String _externalName;

	ToolLoading(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}
}
