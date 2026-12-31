/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.context;

import com.top_logic.ai.core.agent.SkillCondition;
import com.top_logic.ai.core.tools.I18NConstants;

/**
 * Condition of a skill that writes into the source of the application: it is offered where the
 * application runs from its source.
 *
 * @see DevelopmentWorkspace#webapp()
 */
public class DevelopmentSourceCondition implements SkillCondition {

	@Override
	public Object offered() {
		return DevelopmentWorkspace.webapp() != null ? Boolean.TRUE : I18NConstants.SKILL_NEEDS_SOURCE;
	}

}
