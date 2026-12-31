/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * How each person signs in at a {@link PersonalService}.
 *
 * <p>
 * Such a service has no account for all persons. Each request carries the sign-in of the person it is
 * made for, which the {@link ServiceSignInService} keeps.
 * </p>
 *
 * @see TokenSignIn
 * @see PasswordSignIn
 * @see OAuthSignIn
 */
@Label("Sign-in")
public abstract class SignIn<C extends SignIn.Config<?>> extends AbstractConfiguredInstance<C> {

	/**
	 * Configuration options for {@link SignIn}.
	 */
	public interface Config<I extends SignIn<?>> extends PolymorphicConfiguration<I> {

		/** Configuration property name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Configuration property name for {@link #getDescription()}. */
		String DESCRIPTION = "description";

		/** Configuration property name for {@link #getHint()}. */
		String HINT = "hint";

		/**
		 * The name of the service in front of a person, e.g. when the person is asked to sign in, and
		 * in the list of connected applications.
		 *
		 * <p>
		 * Without it, the person sees the name of the service in the configuration.
		 * </p>
		 */
		@Name(LABEL)
		@Nullable
		ResKey getLabel();

		/**
		 * What the service offers, in one sentence for an agent that uses it for a person.
		 *
		 * <p>
		 * With it, the agent knows the service even before the person signed in. Without it, the agent
		 * knows only the name of the service.
		 * </p>
		 */
		@Name(DESCRIPTION)
		@Nullable
		String getDescription();

		/**
		 * A note for the person who signs in, e.g. which account to use, or the page of the service
		 * on which the person creates a token.
		 *
		 * <p>
		 * Shown when the person is asked to sign in.
		 * </p>
		 */
		@Name(HINT)
		@Nullable
		ResKey getHint();

	}

	/**
	 * Creates a {@link SignIn} from configuration.
	 */
	protected SignIn(InstantiationContext context, C config) {
		super(context, config);
	}

	/**
	 * How the sign-ins made this way are stored.
	 *
	 * @return <code>null</code> for a service that turned out to take no sign-in, see
	 *         {@link #effective(PersonalService)}.
	 */
	public abstract SignInMethod getMethod();

	/**
	 * Whether the configuration has all that a sign-in needs. A service whose sign-in is not set up
	 * is left out: a shipped configuration can declare a service that an application switches on
	 * with a variable.
	 */
	public boolean isSetUp() {
		return true;
	}

	/**
	 * Whether a person must sign in before the service is used on behalf of the person.
	 */
	public boolean required() {
		return getMethod() != null;
	}

	/**
	 * The sign-in that the given service takes.
	 *
	 * <p>
	 * This sign-in itself, unless it finds out from the service which sign-in it expects.
	 * </p>
	 *
	 * @throws com.top_logic.basic.exception.I18NRuntimeException
	 *         If the service cannot be asked.
	 */
	public SignIn<?> effective(PersonalService service) {
		return this;
	}

	/**
	 * The {@link Config#getHint() note} for the person who signs in, <code>null</code> for none.
	 */
	public ResKey hint() {
		return getConfig().getHint();
	}

	/**
	 * The credentials of the requests of the given person to the given service.
	 *
	 * <p>
	 * They read the sign-in of the person for each request, so a new or removed sign-in counts from
	 * the next request on. They may run on a thread of a protocol library, which has no context of
	 * the application.
	 * </p>
	 *
	 * @param account
	 *        The account at the service, <code>null</code> for a service without
	 *        {@link PersonalService#multipleAccounts() several accounts}.
	 * @return Credentials that throw a {@link SignInRequiredException} when the person has no usable
	 *         sign-in at the service.
	 */
	public CredentialProvider credentials(Person person, PersonalService service, String account) {
		return tokenCredentials(person, service, account);
	}

	/**
	 * The credentials with which the application signs in for the given person now, for a service that
	 * does not speak HTTP. For HTTP requests, see
	 * {@link #credentials(Person, PersonalService, String)}.
	 *
	 * @param account
	 *        The account at the service, <code>null</code> for a service without
	 *        {@link PersonalService#multipleAccounts() several accounts}.
	 * @param rejected
	 *        The {@link SignInCredentials#secret() secret} the service has just rejected,
	 *        <code>null</code> for none.
	 * @return Credentials with another secret than the rejected one.
	 * @throws SignInRequiredException
	 *         If the person has no usable sign-in at the service: none is stored, or there is nothing
	 *         that replaces the rejected secret.
	 */
	public SignInCredentials usable(Person person, PersonalService service, String account, String rejected) {
		SignInCredentials stored =
			ServiceSignInService.getInstance().requireCredentials(person, SignInTarget.of(service, account));
		if (stored.secret().equals(rejected)) {
			throw new SignInRequiredException(service.name(), account, true);
		}
		return stored;
	}

	/**
	 * Credentials that send the stored token of the person as bearer token.
	 */
	protected static CredentialProvider tokenCredentials(Person person, PersonalService service, String account) {
		SignInTarget target = SignInTarget.of(service, account);
		return request -> request.setHeader(CredentialProvider.AUTHORIZATION,
			CredentialProvider.BEARER + " "
				+ ServiceSignInService.getInstance().requireCredentials(person, target).secret());
	}

}
