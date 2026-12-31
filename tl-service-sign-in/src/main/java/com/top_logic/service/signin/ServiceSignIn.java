/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.util.Date;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.connection.Connection;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The sign-in of a person at a {@link PersonalService}, an object of the type {@value #SIGN_IN_TYPE}
 * in the module {@value #MODULE}.
 *
 * <p>
 * The sign-in is a kind of {@link Connection}, so the person finds it among their connected
 * applications. It holds who signed in at which service, with which account, how and when, but not
 * the credentials: the {@link ServiceSignInService} keeps them encrypted in a table outside the
 * model, and no attribute of this type leads to them. Deleting the person deletes the sign-in and
 * its credentials.
 * </p>
 */
@Label("Service sign-in")
public interface ServiceSignIn extends Connection {

	/** Name of the module that defines the type. */
	String MODULE = "tl.service.signin";

	/** Name of the type in the {@link #MODULE}. */
	String SIGN_IN_TYPE = "ServiceSignIn";

	/** Name of the table storing the sign-ins. */
	String TABLE = "ServiceSignIn";

	/** @see #getPerson() */
	String PERSON_ATTR = "person";

	/** @see #getService() */
	String SERVICE_ATTR = "service";

	/**
	 * @see #getAccount()
	 * @see #NO_ACCOUNT
	 */
	String ACCOUNT_ATTR = "account";

	/** @see #getMethod() */
	String METHOD_ATTR = "method";

	/** @see #getCreatedAt() */
	String CREATED_AT_ATTR = "createdAt";

	/**
	 * The value of the {@link #ACCOUNT_ATTR} for a service at which a person has one sign-in only. The
	 * attribute always has a value, so that the unique index of the table allows only one such sign-in
	 * on every database.
	 */
	String NO_ACCOUNT = "-";

	/** The longest account, the size of its database column. */
	int MAX_ACCOUNT_LENGTH = 255;

	/**
	 * The person who signed in. The service sees the person's own account there.
	 */
	default Person getPerson() {
		return (Person) tValueByName(PERSON_ATTR);
	}

	/**
	 * The {@link PersonalService#name() name} of the service.
	 */
	default String getService() {
		return (String) tValueByName(SERVICE_ATTR);
	}

	/**
	 * The account of the person at the service, <code>null</code> for a service at which a person has
	 * one sign-in only.
	 *
	 * @see PersonalService#multipleAccounts()
	 */
	default String getAccount() {
		String account = (String) tValueByName(ACCOUNT_ATTR);
		return NO_ACCOUNT.equals(account) ? null : account;
	}

	/**
	 * How the person signed in.
	 */
	default SignInMethod getMethod() {
		return (SignInMethod) tValueByName(METHOD_ATTR);
	}

	/**
	 * When the person signed in.
	 */
	default Date getCreatedAt() {
		return (Date) tValueByName(CREATED_AT_ATTR);
	}

	/**
	 * Removes the sign-in and its credentials from the application, and closes what is open for the
	 * person at the service, so that no further request goes out with the credentials.
	 *
	 * <p>
	 * The credentials stay valid at the service: the person revokes them there, as
	 * {@link #revokeConsequence()} says.
	 * </p>
	 */
	@Override
	default void revoke() {
		ServiceSignInService.getInstance().remove(this);
	}

	/**
	 * This application no longer acts as the person at the service, but the access stays valid there.
	 */
	@Override
	default ResKey revokeConsequence() {
		return I18NConstants.REVOKE_KEEPS_ACCESS__SERVICE.fill(getConnectionName());
	}

}
