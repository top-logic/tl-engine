/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import com.top_logic.ai.core.agent.SkillCondition;
import com.top_logic.basic.util.ResKey;

/**
 * Condition of a skill that reports to the issue tracker of the application: it is offered where the
 * {@link FeedbackService} has complete settings.
 *
 * @see FeedbackService#problem()
 */
public class FeedbackCondition implements SkillCondition {

	@Override
	public Object offered() {
		ResKey problem =
			FeedbackService.Module.INSTANCE.isActive() ? FeedbackService.getInstance().problem() : I18NConstants.NO_TRACKER;
		return problem == null ? Boolean.TRUE : problem;
	}

}
