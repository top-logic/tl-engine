/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.credential.BasicCredentials;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.error.TopLogicException;

/**
 * A kind of issue tracker: it creates the {@link TrackerProvider} of a connection to a server of
 * its kind.
 *
 * <p>
 * A module connecting a kind of issue tracker registers its type under its {@link #getName() name}
 * in the {@link TrackerService.Config#getProviderTypes() provider types} of the
 * {@link TrackerService}.
 * </p>
 */
public interface TrackerProviderType {

	/**
	 * Configuration of a {@link TrackerProviderType}.
	 */
	interface Config<I extends TrackerProviderType> extends PolymorphicConfiguration<I>, NamedConfigMandatory {
		// The name is the name of the type.
	}

	/**
	 * The name a connection names the type by.
	 */
	String getName();

	/**
	 * The name of the type for a user.
	 *
	 * <p>
	 * By default the {@link #getName() name}.
	 * </p>
	 */
	default ResKey getLabel() {
		return ResKey.text(getName());
	}

	/**
	 * The URL of a connection that names none: the URL of the one public service of the type.
	 *
	 * <p>
	 * By default {@code null}: the servers of the type have no common URL, a connection names its
	 * server.
	 * </p>
	 */
	default String defaultUrl() {
		return null;
	}

	/**
	 * Whether a connection of this type needs credentials.
	 *
	 * <p>
	 * By default <code>true</code>. A tracker inside the application itself, for example, needs none; its
	 * {@link #createProvider(TrackerConnectionSettings) provider} reads no secret.
	 * </p>
	 */
	default boolean usesCredentials() {
		return true;
	}

	/**
	 * Whether the credentials of a connection of this type are a user name and an access token or
	 * password, rather than an access token alone.
	 *
	 * @see #credentials(String, PolymorphicConfiguration)
	 */
	default boolean usesUser() {
		return false;
	}

	/**
	 * The content of a secret holding the credentials a user enters, as
	 * {@link #credentials(String, PolymorphicConfiguration)} without user name reads it.
	 *
	 * <p>
	 * By default user name and token together for a type that {@link #usesUser() uses a user name},
	 * see {@link BasicCredentials#userPasswordSecret(String, String)}, and the token alone for
	 * another one, which ignores the user name.
	 * </p>
	 *
	 * @param user
	 *        The user name, {@code null} for none.
	 * @param token
	 *        The access token or password, not empty.
	 * @return The value to store in the secret.
	 * @throws TopLogicException
	 *         If the user name is missing or invalid for this type.
	 */
	default String credentialSecret(String user, String token) {
		if (!usesUser()) {
			return token;
		}
		String name = user == null ? "" : user.strip();
		if (name.isEmpty()) {
			throw new TopLogicException(I18NConstants.ERROR_MISSING_USER);
		}
		checkUser(name);
		return BasicCredentials.userPasswordSecret(name, token);
	}

	/**
	 * The credentials of a connection, the way a server of this type expects them.
	 *
	 * <p>
	 * By default HTTP basic authentication for a type that {@link #usesUser() uses a user name}, and
	 * the secret as bearer token for another one. The secret is read for each request, so that a
	 * replaced one takes effect at once.
	 * </p>
	 *
	 * @param user
	 *        The user name. Empty if the type uses none, or if the secret holds user name and token
	 *        together (see {@link #credentialSecret(String, String)}).
	 * @param secret
	 *        The access token or password.
	 * @throws TopLogicException
	 *         If the user name is invalid for this type.
	 */
	default CredentialProvider credentials(String user, PolymorphicConfiguration<? extends SecretSource> secret) {
		if (!usesUser()) {
			return TypedConfigUtil.createInstance(
				HeaderCredentials.config(CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER, secret));
		}
		BasicCredentials.Config config = TypedConfiguration.newConfigItem(BasicCredentials.Config.class);
		if (!StringServices.isEmpty(user)) {
			String name = user.strip();
			checkUser(name);
			config.setUser(name);
		}
		config.setPassword(secret);
		return TypedConfigUtil.createInstance(config);
	}

	private static void checkUser(String name) {
		if (name.indexOf(BasicCredentials.SEPARATOR) >= 0) {
			throw new TopLogicException(I18NConstants.ERROR_INVALID_USER);
		}
	}

	/**
	 * Creates the provider of a connection to a server of this type.
	 *
	 * <p>
	 * Creating the provider neither contacts the server nor reads a secret.
	 * </p>
	 *
	 * @param settings
	 *        The server and the credentials of the connection.
	 * @return The provider.
	 * @throws TopLogicException
	 *         If the settings are invalid for this type.
	 */
	TrackerProvider createProvider(TrackerConnectionSettings settings);

}
