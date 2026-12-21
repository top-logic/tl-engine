/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.security.layout;

import com.top_logic.basic.util.ResKey;

/**
 * The names of the states a {@link PolicyDraft} offers for the baseline and the background limit.
 */
public class PolicyChoiceLabels {

	private PolicyChoiceLabels() {
		// Static utility.
	}

	/**
	 * The name of one of the three baseline states.
	 *
	 * @param choice
	 *        The state to name. Never <code>null</code>.
	 */
	public static ResKey baselineChoice(PolicyDraft.BaselineChoice choice) {
		switch (choice) {
			case DEFAULT:
				return I18NConstants.BASELINE_DEFAULT;
			case NOTHING:
				return I18NConstants.BASELINE_NOTHING;
			default:
				return I18NConstants.BASELINE_CUSTOM;
		}
	}

	/**
	 * The name of one of the three states of the background limit.
	 *
	 * @param choice
	 *        The state to name. Never <code>null</code>.
	 */
	public static ResKey backgroundChoice(PolicyDraft.BackgroundChoice choice) {
		switch (choice) {
			case UNDECLARED:
				return I18NConstants.BACKGROUND_UNDECLARED;
			case ALL:
				return I18NConstants.BACKGROUND_ALL;
			default:
				return I18NConstants.BACKGROUND_CUSTOM;
		}
	}

}
