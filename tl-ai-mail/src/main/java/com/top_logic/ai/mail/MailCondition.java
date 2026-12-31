/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import com.top_logic.ai.core.agent.SkillCondition;

/**
 * Offers a skill only if the application has a mail provider at which persons can sign in.
 */
public class MailCondition implements SkillCondition {

	@Override
	public Object offered() {
		return MailboxService.Module.INSTANCE.isActive() && MailboxService.getInstance().hasProviders() ? Boolean.TRUE
			: I18NConstants.NO_PROVIDER;
	}

}
