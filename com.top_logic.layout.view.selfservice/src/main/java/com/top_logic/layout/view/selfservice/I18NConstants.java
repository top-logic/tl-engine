/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for the React view self-service flows (forgotten password,
 * acceptance of an invitation, registration).
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Forgot password?
	 */
	public static ResKey FORGOT_PASSWORD_COMMAND;

	/**
	 * @en If an account with that name exists, a verification code has been sent to its email
	 *     address.
	 */
	public static ResKey RESET_CODE_SENT;

	/**
	 * @en Please enter your user name.
	 */
	public static ResKey RESET_MISSING_USERNAME;

	/**
	 * @en The entered passwords do not match.
	 */
	public static ResKey PASSWORD_MISMATCH;

	/**
	 * @en Choose a new password for your account.
	 */
	public static ResKey RESET_PASSWORD_REASON;

	/**
	 * @en Your password has been changed. You can now log in with the new password.
	 */
	public static ResKey RESET_PASSWORD_SUCCESS;

	/**
	 * @en A verification code has been sent to the e-mail address of the invitation.
	 */
	public static ResKey INVITATION_CODE_SENT;

	/**
	 * @en Please enter your surname.
	 */
	public static ResKey SURNAME_EMPTY;

	/**
	 * @en Please enter your e-mail address.
	 */
	public static ResKey EMAIL_EMPTY;

	/**
	 * @en A verification code has been sent to the e-mail address of your account. Entering it
	 *     removes the authenticator app from your account.
	 */
	public static ResKey SECOND_FACTOR_RESET_CODE_SENT;

	/**
	 * @en Your authenticator app has been removed from your account. Please log in again.
	 */
	public static ResKey SECOND_FACTOR_RESET_SUCCESS;

	/**
	 * @en The authenticator app cannot be reset now. Please log in again.
	 */
	public static ResKey SECOND_FACTOR_RESET_NOT_POSSIBLE;

	static {
		initConstants(I18NConstants.class);
	}
}
