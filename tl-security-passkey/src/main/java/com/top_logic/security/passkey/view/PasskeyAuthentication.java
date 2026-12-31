/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.passkey.view;

import java.util.function.BiConsumer;

import com.top_logic.base.accesscontrol.FailedLoginMetric;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.webauthn.WebAuthnCeremony;
import com.top_logic.security.passkey.PasskeyService;
import com.top_logic.security.passkey.PendingAuthentication;

/**
 * {@link PasskeyCeremony} proving the possession of a passkey: a login.
 *
 * <p>
 * {@link #offer(Person) Offered} for an account, only the passkeys of that account are accepted (the
 * passkey as second factor after the password); offered for no account, the user picks a passkey of
 * any account and the passkey is the only proof (a login with a passkey alone). The success handler
 * receives the account the passkey belongs to, as {@link PasskeyService#finishAuthentication(
 * PendingAuthentication, String)} established it. Before, the browser is told which passkeys the
 * relying party accepts for that account, see
 * {@link com.top_logic.layout.react.control.webauthn.ReactWebAuthnControl#signalAllAcceptedCredentials(String, String, java.util.Collection)}.
 * </p>
 */
public class PasskeyAuthentication extends PasskeyCeremony<PendingAuthentication, Person> {

	private final boolean _identityConfirmation;

	/**
	 * Creates a {@link PasskeyAuthentication} of a login.
	 *
	 * @param onAuthenticated
	 *        Receives the account that proved itself with its passkey.
	 */
	public PasskeyAuthentication(BiConsumer<ReactContext, Person> onAuthenticated) {
		this(onAuthenticated, false);
	}

	/**
	 * Creates a {@link PasskeyAuthentication}.
	 *
	 * @param onAuthenticated
	 *        Receives the account that proved itself with its passkey.
	 * @param identityConfirmation
	 *        Whether the ceremony confirms the identity of a session's account, see
	 *        {@link #identityConfirmation(BiConsumer)}, rather than logging in.
	 */
	protected PasskeyAuthentication(BiConsumer<ReactContext, Person> onAuthenticated, boolean identityConfirmation) {
		super(onAuthenticated);
		_identityConfirmation = identityConfirmation;
	}

	/**
	 * Creates a {@link PasskeyAuthentication} confirming that the holder of the account it is
	 * {@link #offer(Person) offered} for is at the keyboard of a session logged in to it.
	 *
	 * <p>
	 * Started with {@link PasskeyService#startIdentityConfirmation(Person)}: offered under every
	 * usage of the passkeys, with the verification of the user always required, and only a passkey
	 * of the offered account is accepted.
	 * </p>
	 *
	 * @param onConfirmed
	 *        Receives the confirmed account.
	 */
	public static PasskeyAuthentication identityConfirmation(BiConsumer<ReactContext, Person> onConfirmed) {
		return new PasskeyAuthentication(onConfirmed, true);
	}

	@Override
	protected WebAuthnCeremony kind() {
		return WebAuthnCeremony.GET;
	}

	@Override
	protected PendingAuthentication start(Person account) {
		if (_identityConfirmation) {
			return service().startIdentityConfirmation(account);
		}
		return service().startAuthentication(account);
	}

	@Override
	protected Person finish(PendingAuthentication pending, String credentialJson) {
		if (_identityConfirmation) {
			return service().finishAuthentication(pending, credentialJson);
		}
		Person account = null;
		try {
			account = service().finishAuthentication(pending, credentialJson);
			return account;
		} finally {
			if (account == null) {
				(getAccount() == null ? FailedLoginMetric.PASSKEY : FailedLoginMetric.SECOND_FACTOR).count();
			}
		}
	}

	/**
	 * Tells the browser which passkeys the relying party accepts for the account that logged in,
	 * so that the authenticator removes or hides the ones the application no longer has.
	 */
	@Override
	protected void succeeded(Person account) {
		PasskeyService service = service();
		String rpId = service.getRpId();
		if (rpId == null) {
			return;
		}
		getControl().signalAllAcceptedCredentials(rpId, service.getUserId(account), service.getCredentialIds(account));
	}

}
