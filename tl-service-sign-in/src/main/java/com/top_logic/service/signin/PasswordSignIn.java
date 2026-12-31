/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Sign-in with the name of an account at the service and its password, e.g. the address and the
 * password of a mailbox.
 *
 * <p>
 * The person enters both once. The application signs in with them each time it connects to the
 * service.
 * </p>
 *
 * <pre>
 * &lt;sign-in class="com.top_logic.service.signin.PasswordSignIn"&gt;
 *   &lt;hint&gt;
 *     &lt;en&gt;Use the address and the password of your mailbox.&lt;/en&gt;
 *   &lt;/hint&gt;
 * &lt;/sign-in&gt;
 * </pre>
 */
@InApp
@Label("Sign-in with password")
public class PasswordSignIn extends SignIn<PasswordSignIn.Config<?>> {

	/**
	 * Configuration options for {@link PasswordSignIn}.
	 */
	@DisplayOrder({ Config.LABEL, Config.DESCRIPTION, Config.HINT })
	public interface Config<I extends PasswordSignIn> extends SignIn.Config<I> {
		// No further options.
	}

	/**
	 * Creates a {@link PasswordSignIn} from configuration.
	 */
	@CalledByReflection
	public PasswordSignIn(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public SignInMethod getMethod() {
		return SignInMethod.PASSWORD;
	}

	/**
	 * Not available: a password is no bearer token of an HTTP request. A service with this sign-in
	 * hands the {@link #usable(Person, PersonalService, String, String) credentials} to its own
	 * protocol.
	 */
	@Override
	public CredentialProvider credentials(Person person, PersonalService service, String account) {
		throw new UnsupportedOperationException(
			"Service '" + service.name() + "' signs in with a password, not with a token in an HTTP request.");
	}

}
