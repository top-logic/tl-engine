/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.skills;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Immutable runtime representation of a skill available to an agent.
 *
 * @param id          skill identifier
 * @param description human-readable description
 * @param content     full prompt text
 * @param tools       qualified tool names delivered by this skill (may be empty)
 * @param condition   whether the skill is offered at present, <code>null</code> for always
 */
public record Skill(String id, String description, String content, List<String> tools, BooleanSupplier condition) {

	/** */
	public Skill {
		tools = tools != null ? List.copyOf(tools) : List.of();
	}

	/**
	 * Creates a {@link Skill} that is always offered.
	 */
	public Skill(String id, String description, String content, List<String> tools) {
		this(id, description, content, tools, null);
	}

	/**
	 * Whether the skill can be loaded now.
	 */
	public boolean offered() {
		return condition == null || condition.getAsBoolean();
	}
}
