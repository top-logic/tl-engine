/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import com.top_logic.basic.config.annotation.Label;

/**
 * For which agents the rule applies that an agent opens only an address that its user wrote, that
 * a web search returned or that a page it read links to.
 *
 * @see UrlProvenance
 */
public enum UrlProvenanceScope {

	/** The rule applies to no agent: an agent may open every address of an allowed website. */
	@Label("For no agent")
	OFF,

	/**
	 * The rule applies to every agent that another agent started, for example for a research.
	 * Subagents work without anybody watching, so this is the default. The agent of the chat is
	 * not restricted.
	 */
	@Label("For subagents")
	SUBAGENTS,

	/**
	 * The rule applies to every agent, also to the agent of the chat. This agent can then not open
	 * an address that it knows itself: the user must write the address, or a search must return it.
	 */
	@Label("For all agents")
	ALL;
}
