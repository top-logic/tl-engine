/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.component.configuration;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.Command;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * The time by which a login in progress must be completed.
 *
 * <p>
 * After the account has authenticated itself, its login may still wait for further steps, e.g. the
 * confirmation or set-up of a second factor. Each of them holds the authenticated account. A
 * {@link LoginDeadline} limits how long they do: a step completing after the deadline must refuse
 * with {@link I18NConstants#ERROR_LOGIN_EXPIRED}, so that the user logs in anew.
 * </p>
 *
 * <p>
 * Times are milliseconds as {@link System#currentTimeMillis()} counts them.
 * </p>
 */
public final class LoginDeadline {

	/**
	 * A {@link LoginDeadline} that never expires, for a dialog that is not part of a login, e.g. the
	 * set-up of a second factor by a user logged in.
	 */
	public static final LoginDeadline NONE = new LoginDeadline(Long.MAX_VALUE);

	private final long _expiresAt;

	private LoginDeadline(long expiresAt) {
		_expiresAt = expiresAt;
	}

	/**
	 * The {@link LoginDeadline} of a login whose password has been checked now: the
	 * {@link MFAConfig#getSecondFactorTimeout() second-factor timeout} from now on.
	 */
	public static LoginDeadline secondFactor() {
		return after(System.currentTimeMillis(), secondFactorTimeout());
	}

	/**
	 * The configured {@link MFAConfig#getSecondFactorTimeout() second-factor timeout}.
	 */
	public static long secondFactorTimeout() {
		return ApplicationConfig.getInstance().getConfig(MFAConfig.class).getSecondFactorTimeout();
	}

	/**
	 * The {@link LoginDeadline} the given timeout after the given time.
	 *
	 * @param start
	 *        The time the account has authenticated itself.
	 * @param timeout
	 *        The time in milliseconds the login has from then on.
	 */
	public static LoginDeadline after(long start, long timeout) {
		long expiresAt = start + timeout;
		if (timeout > 0 && expiresAt < start) {
			// Overflow: a timeout too long to ever expire.
			return NONE;
		}
		return new LoginDeadline(expiresAt);
	}

	/**
	 * Whether the deadline has passed at the current time.
	 */
	public boolean isExpired() {
		return isExpiredAt(System.currentTimeMillis());
	}

	/**
	 * Whether the deadline has passed at the given time.
	 */
	public boolean isExpiredAt(long now) {
		return now > _expiresAt;
	}

	/**
	 * Checks this deadline in a dialog of the classic login that is about to continue the login.
	 *
	 * <p>
	 * After the deadline, the dialog is closed and the login refused with
	 * {@link I18NConstants#ERROR_LOGIN_EXPIRED}, so that the user logs in anew.
	 * </p>
	 *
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
	public HandlerResult check(DisplayContext context, Command discard, Person account) {
		if (!isExpired()) {
			return HandlerResult.DEFAULT_RESULT;
		}
		Logger.info("Login of '" + account.getName() + "' refused: its time has run out.", LoginDeadline.class);
		discard.executeCommand(context);
		return HandlerResult.error(I18NConstants.ERROR_LOGIN_EXPIRED);
	}

}
