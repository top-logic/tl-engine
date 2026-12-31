/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.basic.util.ResKey;

/**
 * The condition under which a skill is offered.
 *
 * <p>
 * A skill of the configuration states it as {@code <offered-if>}, as a TL-Script without arguments
 * or as a class implementing this interface. It says whether the application can do at present what
 * the skill is for, for example because a system it needs is set up. Which tools of the skill the
 * account may use is decided separately.
 * </p>
 *
 * <p>
 * The condition is evaluated with the rights of the account the run acts for, several times in a
 * run: when the skills of the agent are listed and again when the skill is loaded.
 * </p>
 *
 * @see TopLogicAgentDefinitions.SkillConfig#getOfferedIf()
 * @see SkillDefinition#withheldReason()
 */
public interface SkillCondition {

	/**
	 * Whether the skill is offered.
	 *
	 * @return {@code true}, if the skill is offered. Otherwise the reason why it is not, as a
	 *         {@link ResKey} or a string. Any other value, also <code>null</code> and {@code false},
	 *         keeps the skill from being offered without a reason of its own.
	 */
	Object offered();

}
