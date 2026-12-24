/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.component.configuration;

import com.top_logic.basic.Logger;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.Command;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Check of a {@link LoginDeadline} in a dialog that is about to continue a login.
 */
public class LoginDialogDeadline {

	/**
	 * Checks the given deadline in a dialog that is about to continue the login.
	 *
	 * <p>
	 * After the deadline, the dialog is closed and the login refused with the
	 * {@link LoginDeadline#getExpiredMessage() expired message}, so that the user starts anew.
	 * </p>
	 *
	 * @param deadline
	 *        The time by which the login must be completed.
	 * @param context
	 *        The context of the command continuing the login.
	 * @param discard
	 *        The command closing the dialog.
	 * @param account
	 *        The account logging in.
	 * @return {@link HandlerResult#DEFAULT_RESULT} before the deadline, otherwise the error
	 *         refusing the login; a {@link Command#andThen(Command) chain} continues only on the
	 *         former.
	 */
	public static HandlerResult check(LoginDeadline deadline, DisplayContext context, Command discard,
			Person account) {
		if (!deadline.isExpired()) {
			return HandlerResult.DEFAULT_RESULT;
		}
		Logger.info("Step of '" + account.getName() + "' refused: its time has run out.", LoginDeadline.class);
		discard.executeCommand(context);
		return HandlerResult.error(deadline.getExpiredMessage());
	}

}
