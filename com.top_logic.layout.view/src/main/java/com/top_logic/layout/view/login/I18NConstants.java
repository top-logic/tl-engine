/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for the React view login UI.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Please enter user name and password.
	 */
	public static ResKey LOGIN_MISSING_CREDENTIALS;

	/**
	 * @en This function requires you to log in.
	 */
	public static ResKey ERROR_LOGIN_REQUIRED;

	/**
	 * @en Login failed. Please check your credentials.
	 */
	public static ResKey LOGIN_FAILED;

	/**
	 * @en Your password has expired. Please choose a new password.
	 */
	public static ResKey PASSWORD_CHANGE_REQUIRED;

	/**
	 * @en The entered passwords do not match.
	 */
	public static ResKey PASSWORD_MISMATCH;

	/**
	 * @en Please enter a new password.
	 */
	public static ResKey PASSWORD_EMPTY;

	/**
	 * @en Changed password of "{0}".
	 */
	public static ResKey1 CHANGED_PASSWORD__USER;

	/**
	 * @en Your password cannot be changed here. It is managed outside this application.
	 */
	public static ResKey ERROR_PASSWORD_CHANGE_NOT_ALLOWED;

	/**
	 * @en No account selected to expire the password for.
	 */
	public static ResKey EXPIRE_PASSWORD_NO_ACCOUNT;

	/**
	 * @en Cannot expire the password of this account.
	 */
	public static ResKey EXPIRE_PASSWORD_NOT_SUPPORTED;

	/**
	 * @en Marked password of "{0}" as expired.
	 */
	public static ResKey1 EXPIRE_PASSWORD_DONE__USER;

	/**
	 * @en Confirm with your password
	 */
	public static ResKey VERIFY_PASSWORD_TITLE;

	/**
	 * @en Please enter your password to confirm this change.
	 */
	public static ResKey VERIFY_PASSWORD_MESSAGE;

	/**
	 * @en Password
	 */
	public static ResKey VERIFY_PASSWORD_FIELD_LABEL;

	/**
	 * @en Please confirm your identity with one of the ways offered. A sign-in opens in a new
	 *     window, and this dialog closes by itself once you are confirmed.
	 */
	public static ResKey VERIFY_IDENTITY_MESSAGE;

	/**
	 * @en Confirm with your authenticator app
	 */
	public static ResKey VERIFY_SECOND_FACTOR_TITLE;

	/**
	 * @en Please enter the code your authenticator app currently shows to confirm this change.
	 */
	public static ResKey VERIFY_SECOND_FACTOR_MESSAGE;

	/**
	 * @en Code
	 */
	public static ResKey VERIFY_SECOND_FACTOR_FIELD_LABEL;

	/**
	 * @en The password is not correct. Please try again.
	 */
	public static ResKey ERROR_WRONG_PASSWORD;

	/**
	 * @en Confirm your identity
	 */
	public static ResKey REAUTHENTICATION_TITLE;

	/**
	 * @en Confirm your identity by signing in again. The button below opens the sign-in in a new
	 *     window, and this dialog closes by itself once you are confirmed.
	 */
	public static ResKey REAUTHENTICATION_MESSAGE;

	/**
	 * @en Sign in at the identity provider
	 */
	public static ResKey IDENTIFY_EXTERNALLY_TITLE;

	/**
	 * @en Sign in at the identity provider. The button below opens the sign-in in a new window, and
	 *     this dialog closes by itself once the sign-in is complete.
	 */
	public static ResKey IDENTIFY_EXTERNALLY_MESSAGE;

	/**
	 * @en This login cannot be used here.
	 */
	public static ResKey ERROR_LOGIN_METHOD_NOT_IDENTIFYING;

	/**
	 * @en The sign-in at the identity provider could not be taken over.
	 */
	public static ResKey ERROR_IDENTIFICATION_FAILED;

	/**
	 * @en Your password cannot be verified. The change was not applied.
	 */
	public static ResKey ERROR_PASSWORD_NOT_VERIFIABLE;

	/**
	 * @en The entered code is not valid. Please try again.
	 */
	public static ResKey MFA_INVALID_CODE;

	/**
	 * @en Unable to create the QR code for multi-factor authentication.
	 */
	public static ResKey MFA_QR_CODE_FAILED;

	/**
	 * @en Enabled multi-factor authentication for "{0}".
	 */
	public static ResKey1 MFA_ENABLED__USER;

	/**
	 * @en Changed the authenticator app of "{0}".
	 */
	public static ResKey1 MFA_CHANGED__USER;

	/**
	 * @en No account selected to configure multi-factor authentication for.
	 */
	public static ResKey MFA_NO_ACCOUNT;

	/**
	 * @en Made multi-factor authentication mandatory for "{0}".
	 */
	public static ResKey1 MFA_REQUIRED_SET__USER;

	/**
	 * @en Disabled multi-factor authentication for "{0}".
	 */
	public static ResKey1 MFA_DISABLED__USER;

	/**
	 * @en Removed the authenticator app of "{0}".
	 */
	public static ResKey1 MFA_RESET__USER;

	/**
	 * @en Removed the authenticator app from "{0}". The account confirms its logins with its other
	 *     second factor.
	 */
	public static ResKey1 MFA_TOTP_REMOVED__USER;

	/**
	 * @en Multi-factor authentication is required for "{0}" and cannot be switched off.
	 */
	public static ResKey1 ERROR_MFA_REQUIRED__USER;

	/**
	 * @en Two-factor authentication is not allowed for "{0}".
	 */
	public static ResKey1 ERROR_MFA_NOT_ALLOWED__USER;

	/**
	 * @en A second factor is required for "{0}", but none can be set up.
	 */
	public static ResKey1 ERROR_NO_SECOND_FACTOR__USER;

	static {
		initConstants(I18NConstants.class);
	}
}
