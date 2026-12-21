/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import com.top_logic.basic.CalledFromJSP;
import com.top_logic.basic.i18n.CustomKey;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResKey COMMIT_FAILED;

	@CustomKey("tl.login.message")
	public static ResKey TL_LOGIN_MESSAGE;

	@CustomKey("logout.messages.errorauthenticate")
	public static ResKey1 ERROR_AUTHENTICATE;

	@CustomKey("logout.messages.errorauthenticatemaintenancemode")
	public static ResKey1 ERROR_AUTHENTICATE_MAINTENANCE_MODE;

	@CustomKey("logout.messages.errorauthenticatemaintenancemodesoon")
	public static ResKey1 ERROR_AUTHENTICATE_MAINTENANCE_MODE_SOON;

	@CustomKey("logout.messages.invalidated")
	public static ResKey SESSION_INVALID;

	@CustomKey("logout.messages.logout")
	public static ResKey SESSION_NOT_FOUND;

	/**
	 * @en Password change required
	 */
	public static ResKey PWD_CHANGE_TITLE;

	/**
	 * @en Passwords do not match.
	 */
	public static ResKey PWD_CHANGE_MSG_PASSWORDS_DONT_MATCH;

	/**
	 * @en Wrong old password.
	 */
	public static ResKey PWD_CHANGE_MSG_OLD_PASSWORD_WRONG;

	/**
	 * @en Welcome {0}!
	 */
	public static ResKey1 PWD_CHANGE_WELCOME__USER;

	/**
	 * @en Your password has expired.
	 */
	public static ResKey PWD_CHANGE_PASSWORD_EXPIRED;

	/**
	 * @en You need to change it.
	 */
	public static ResKey PWD_CHANGE_NEED_UPDATE;

	/**
	 * @en Password policy:
	 */
	public static ResKey PWD_CHANGE_POLICY;

	/**
	 * @en At least {0} characters in length
	 */
	public static ResKey1 PWD_CHANGE_MIN_LENGTH__LENGTH;

	/**
	 * @en Should contain at least {0} of the following:
	 */
	public static ResKey1 PWD_CHANGE_MIN_CRITERIA__CNT;

	/**
	 * @en upper case characters (A-B)
	 */
	public static ResKey PWD_CHANGE_CRITERIA_UPPER;

	/**
	 * @en lower case characters (a-b)
	 */
	public static ResKey PWD_CHANGE_CRITERIA_LOWER;

	/**
	 * @en numbers (0-9)
	 */
	public static ResKey PWD_CHANGE_CRITERIA_NUMBER;

	/**
	 * @en special characters (!"#$%&'()*+,-./:;<=>?@[\]^_`{|}~)
	 */
	public static ResKey PWD_CHANGE_CRITERIA_SPECIAL;

	/**
	 * @en The password will expire after {0} days and has to be changed then.
	 */
	public static ResKey1 PWD_CHANGE_EXPIRY__DAYS;

	/**
	 * @en You may not reuse previously used passwords until after {0} change cycles.
	 */
	public static ResKey1 PWD_CHANGE_CYCLE__CNT;

	/**
	 * @en Current password
	 */
	public static ResKey PWD_CHANGE_CURRENT;

	/**
	 * @en New password
	 */
	public static ResKey PWD_CHANGE_NEW;

	/**
	 * @en Confirm password
	 */
	public static ResKey PWD_CHANGE_CONFIRM;

	/**
	 * @en Save and login
	 */
	public static ResKey PWD_CHANGE_SUBMIT;

	@CustomKey("com.top_logic.base.accesscontrol.BasicAuthenticationServlet.noAuthorizationSent.redirectText")
	public static ResKey ERROR_BASIC_AUTHENTICATION_FAILED;

	@CustomKey("logout.messages.timeout")
	public static ResKey ERROR_SESSION_TIMED_OUT;

	/**
	 * @en The application {0} is buzzy. Please wait a moment and then try reloading the page.
	 */
	@CalledFromJSP
	public static ResKey1 APP_BUZZY__NAME;

	/**
	 * @en Close
	 */
	@CalledFromJSP
	public static ResKey APP_BUZZY_CLOSE;

	/**
	 * @en Reload
	 */
	@CalledFromJSP
	public static ResKey APP_BUZZY_RELOAD;

	/**
	 * @en User changed password: {0}
	 */
	public static ResKey1 CHANGED_PASSWORD__USER;

	/**
	 * @en Unable to set cookies
	 * @tooltip It is not possible to set cookies. Please check the browser settings.
	 */
	@CalledFromJSP
	public static ResKey ERROR_SET_COOKIES;

	/**
	 * @en Identity confirmation
	 */
	public static ResKey IDENTITY_VERIFICATION_TITLE;

	/**
	 * @en Your identity is confirmed. You can close this window.
	 */
	public static ResKey IDENTITY_VERIFIED;

	/**
	 * @en You signed in as a different user; the identity was not confirmed.
	 */
	public static ResKey ERROR_IDENTITY_MISMATCH;

	/**
	 * @en This confirmation is no longer valid.
	 */
	public static ResKey ERROR_IDENTITY_VERIFICATION_UNKNOWN;

	/**
	 * @en The sign-in took too long; the confirmation has expired. Please start again.
	 */
	public static ResKey ERROR_IDENTITY_VERIFICATION_EXPIRED;

	/**
	 * @en The sign-in was not completed; your identity was not confirmed. You can close this window and try again in the application.
	 */
	public static ResKey ERROR_IDENTITY_NOT_CONFIRMED;

	/**
	 * @en Not registered
	 */
	@CalledFromJSP
	public static ResKey UNKNOWN_ACCOUNT_TITLE;

	/**
	 * @en Your login as ''{0}'' was successful, but you are not registered for this application.
	 *     Please contact your administrator.
	 */
	@CalledFromJSP
	public static ResKey1 UNKNOWN_ACCOUNT_MESSAGE__LOGIN_NAME;

	/**
	 * @en Your login was successful, but you are not registered for this application. Please
	 *     contact your administrator.
	 */
	@CalledFromJSP
	public static ResKey UNKNOWN_ACCOUNT_MESSAGE;

	/**
	 * @en To the login
	 */
	@CalledFromJSP
	public static ResKey UNKNOWN_ACCOUNT_LOGIN;

	/**
	 * @en The login with the external identity provider failed. Please try again or contact your
	 *     administrator.
	 */
	public static ResKey ERROR_EXTERNAL_LOGIN_FAILED;

	/**
	 * @en The login with the external identity provider was not completed. Please log in to continue.
	 */
	public static ResKey ERROR_EXTERNAL_LOGIN_NOT_COMPLETED;

	/**
	 * @en Your account is locked. Please contact your administrator.
	 */
	public static ResKey ERROR_ACCOUNT_LOCKED;

	static {
		initConstants(I18NConstants.class);
	}
}
