/*
 * SPDX-FileCopyrightText: 2005 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.security.device.interfaces;

import com.top_logic.base.accesscontrol.LoginCredentials;
import com.top_logic.base.security.password.PasswordValidator;
import com.top_logic.knowledge.wrap.person.MfaRequirement;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * An authentication device is used to autheticate a person against.
 * 
 * @author    <a href="mailto:tri@top-logic.com">Thomas Richter</a>
 */
public interface AuthenticationDevice extends SecurityDevice {

	/**
	 * Checks the given credentials against this device.
	 *
	 * @param login
	 *        The credentials holding the user and password.
	 * @return true if authentication succeeded, false otherwise
	 */
	public boolean authentify(LoginCredentials login);

	/**
	 * Whether this device supports password change.
	 * 
	 * @see #setPassword(Person, char[])
	 */
	boolean allowPwdChange();

	/**
	 * Updates the password for the given account.
	 * 
	 * <p>
	 * Must only be called, if {@link #allowPwdChange()} returns <code>true</code>.
	 * </p>
	 */
	public void setPassword(Person account, char[] password);

	/**
	 * The password validation strategy for passwords.
	 * 
	 * <p>
	 * Must only be called, if {@link #allowPwdChange()} returns <code>true</code>.
	 * </p>
	 */
	public PasswordValidator getPasswordValidator();

	/**
	 * Requests a password change when the user logs in next time.
	 * 
	 * <p>
	 * Must only be called, if {@link #allowPwdChange()} returns <code>true</code>.
	 * </p>
	 */
	public void expirePassword(Person account);

	/**
	 * Whether a user should be requested to change his password.
	 *
	 * <p>
	 * Must only be called, if {@link #allowPwdChange()} returns <code>true</code>.
	 * </p>
	 */
	public boolean isPasswordChangeRequested(Person account, char[] password);

	/**
	 * Whether this device holds a password of its own for the given account.
	 *
	 * <p>
	 * Code that gives an account an initial password once uses this to keep a password the user
	 * has already set. A device that checks the password against an external directory or identity
	 * provider holds none of its own and answers <code>false</code>.
	 * </p>
	 *
	 * @param account
	 *        The account to test.
	 * @return Whether a password for the account is stored by this device.
	 */
	default boolean hasPassword(Person account) {
		return false;
	}

	/**
	 * Whether the given account can confirm its identity with a password at this device.
	 *
	 * <p>
	 * A device that stores the passwords itself must {@link #hasPassword(Person) hold one for the
	 * account}. A device that checks the password elsewhere (e.g. in an LDAP directory) and therefore
	 * does not {@link #allowPwdChange() let the password be changed} counts as a password, since this
	 * application cannot tell whether the directory knows the account.
	 * </p>
	 *
	 * @param account
	 *        The account to test.
	 * @return Whether a password entered for the account can be checked by this device.
	 */
	default boolean hasPasswordLogin(Person account) {
		return hasPassword(account) || !allowPwdChange();
	}

	/**
	 * {@link MfaRequirement} for accounts with this {@link AuthenticationDevice}.
	 */
	MfaRequirement getMFARequirement();
}
