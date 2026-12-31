/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.List;

import com.top_logic.ai.core.citation.ReadingListBinding;
import com.top_logic.ai.core.tools.registry.ToolDescriptions;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;

/**
 * Immutable definition of a skill from config or KB.
 *
 * @param name        skill name (unique)
 * @param description human-readable description
 * @param content     prompt text
 * @param tools       qualified tool names this skill provides (may be empty)
 * @param source      where this definition came from
 * @param condition   the condition under which the skill is offered, <code>null</code> for always
 */
public record SkillDefinition(
		String name,
		String description,
		String content,
		List<String> tools,
		AgentSource source,
		SkillCondition condition) {

	/** What is told about a skill whose condition gives no reason. */
	static final String CONDITION_NOT_MET = "The condition under which this application offers it is not met.";

	/** What is told about a skill whose condition cannot be evaluated. */
	static final String CONDITION_FAILED = "This application could not find out whether it can be offered. The log"
		+ " of the application names the skill.";

	/** */
	public SkillDefinition {
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("Skill name must not be blank.");
		}
		tools = tools != null ? List.copyOf(tools) : List.of();
	}

	/**
	 * Creates the {@link SkillDefinition} of a skill that is always offered.
	 */
	public SkillDefinition(String name, String description, String content, List<String> tools, AgentSource source) {
		this(name, description, content, tools, source, null);
	}

	/**
	 * Why this skill is not offered to the current account by its {@link #condition()}.
	 *
	 * <p>
	 * Evaluates the condition at every call. A condition that cannot be evaluated keeps the skill from
	 * being offered and is logged.
	 * </p>
	 *
	 * @return The reason in English, as complete sentences to hand to a model, or <code>null</code> if
	 *         the skill is offered.
	 */
	public String withheldReason() {
		if (condition == null) {
			return null;
		}
		Object result;
		// What a condition reads is no source of an answer.
		try (ReadingListBinding.Binding none = ReadingListBinding.bind(null)) {
			result = condition.offered();
		} catch (RuntimeException ex) {
			// Only the class of the exception goes into the warning, its message can quote data.
			Logger.warn("The skill '" + name + "' is not offered, because its condition could not be evaluated ("
				+ ex.getClass().getName() + ").", SkillDefinition.class);
			Logger.debug("The condition of the skill '" + name + "' could not be evaluated.", ex,
				SkillDefinition.class);
			return CONDITION_FAILED;
		}
		if (Boolean.TRUE.equals(result)) {
			return null;
		}
		String reason = result instanceof ResKey key ? ToolDescriptions.englishPlainText(key)
			: result instanceof String text ? text : "";
		return reason.isBlank() ? CONDITION_NOT_MET : reason.strip();
	}
}
