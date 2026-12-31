/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.io.IOException;
import java.net.URI;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * A service outside of the application at which each person signs in with an account of their own,
 * e.g. an MCP server or a mail provider.
 *
 * <p>
 * The administrator sets up the service, a person chooses it and signs in. The application then
 * uses the service on behalf of this person only. A module contributes its services with
 * {@link ServiceSignInService#register(PersonalService)} and removes them with
 * {@link ServiceSignInService#unregister(PersonalService)}.
 * </p>
 *
 * <p>
 * The service keeps no credentials: the {@link ServiceSignInService} stores them encrypted, bound to
 * the person, the {@link #name() name} and the {@link #address() address} of the service and the
 * account there.
 * </p>
 */
public interface PersonalService {

	/**
	 * The name of the service in the configuration, unique among all services of the application.
	 */
	String name();

	/**
	 * How a person signs in at the service, as configured.
	 */
	SignIn<?> signIn();

	/**
	 * The sign-in the service takes: the configured one, or the one the service expects when the
	 * configuration leaves that to the service.
	 *
	 * @throws com.top_logic.basic.exception.I18NRuntimeException
	 *         If the service must be asked and cannot be reached.
	 * @see SignIn#effective(PersonalService)
	 */
	default SignIn<?> effectiveSignIn() {
		return signIn().effective(this);
	}

	/**
	 * What a person calls the service: the {@link SignIn.Config#getLabel() label} of its sign-in, else
	 * its {@link #name() name}.
	 */
	default ResKey label() {
		ResKey label = signIn().getConfig().getLabel();
		return label == null ? ResKey.text(name()) : label;
	}

	/**
	 * What kind of service this is, e.g. "MCP server", for the list of connected applications.
	 */
	ResKey kind();

	/**
	 * The address the credentials are bound to. After a change of the address, the stored credentials
	 * do not decrypt any more: they never go to the other address, and the person signs in again.
	 */
	String address();

	/**
	 * The service as a resource for which an authorization server issues a token (RFC 8707), without
	 * query and fragment.
	 *
	 * @return <code>null</code> to request tokens without naming a resource. Most authorization
	 *         servers do not know the parameter, and some refuse it.
	 */
	default URI resource() {
		return null;
	}

	/**
	 * Asks the service which sign-in it expects, for an {@link OAuthSignIn} without a configured
	 * authorization server or scope.
	 *
	 * @throws IOException
	 *         If the service cannot be reached.
	 */
	default ServiceAuthorization discoverAuthorization() throws IOException {
		return ServiceAuthorization.UNKNOWN;
	}

	/**
	 * Whether a person may sign in with several accounts at the service. Then the person names the
	 * account when signing in.
	 */
	default boolean multipleAccounts() {
		return false;
	}

	/**
	 * Whether a person may use an account at the service other than the one the person signs in with,
	 * e.g. the mailbox of a team. The person can then name it when signing in. Whether the person may
	 * use it, the service decides in the {@link #check(Person, String, SignInCredentials) check}.
	 *
	 * @return <code>false</code> for each service without {@link #multipleAccounts() several
	 *         accounts}.
	 */
	default boolean sharedAccounts() {
		return false;
	}

	/**
	 * Tests credentials before they are stored: only {@link SignInCheck#ACCEPTED accepted} ones are.
	 *
	 * <p>
	 * The person waits for the answer, so the test must end on its own after some seconds. The
	 * credentials go into no log line and no exception.
	 * </p>
	 *
	 * @param person
	 *        The person who signs in.
	 * @param account
	 *        The account to use at the service, <code>null</code> for a service without
	 *        {@link #multipleAccounts() several accounts}. The account the person signs in with is
	 *        {@link SignInCredentials#user()}.
	 */
	SignInCheck check(Person person, String account, SignInCredentials credentials);

	/**
	 * Closes what is open for the given person and account at the service, e.g. a connection, because
	 * the sign-in was removed or replaced.
	 *
	 * @param account
	 *        See {@link #check(Person, String, SignInCredentials)}.
	 */
	void disconnect(Person person, String account);

	/**
	 * Waits for a result of the authorization server on the thread that uses the service. A module
	 * whose work can be stopped ends the wait then.
	 *
	 * @throws CancellationException
	 *         If the work of the calling thread was stopped.
	 */
	default <T> T await(Future<T> result, long timeout, TimeUnit unit)
			throws InterruptedException, ExecutionException, TimeoutException {
		return result.get(timeout, unit);
	}

}
