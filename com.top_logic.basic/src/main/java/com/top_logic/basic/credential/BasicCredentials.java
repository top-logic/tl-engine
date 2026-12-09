/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.ResKey;

/**
 * Sends a user name and a password with each request (HTTP Basic authentication).
 *
 * <p>
 * Choose this option if the server expects a user name and a password. The password is not entered
 * here: enter it as a secret and give the name of the secret.
 * </p>
 *
 * @implNote
 * {@link CredentialProvider} sending a user name and password with HTTP basic authentication (RFC
 * 7617).
 *
 * <p>
 * The request gets the header <code>Authorization: Basic &lt;base64(user:password)&gt;</code>,
 * encoded in UTF-8. The password is read from its {@link SecretSource} for each request.
 * </p>
 *
 * <pre>
 * &lt;credentials class="com.top_logic.basic.credential.BasicCredentials" user="service-user"&gt;
 *   &lt;password class="com.top_logic.basic.credential.FileSecretSource" path="/run/secrets/service-password"/&gt;
 * &lt;/credentials&gt;
 * </pre>
 *
 * <p>
 * Without {@link Config#getUser() user}, the password secret holds user name and password together
 * in the form <code>&lt;user&gt;:&lt;password&gt;</code> of RFC 7617, separated at the first
 * <code>:</code>:
 * </p>
 *
 * <pre>
 * &lt;credentials class="com.top_logic.basic.credential.BasicCredentials"&gt;
 *   &lt;password name="my_service_account"/&gt;
 * &lt;/credentials&gt;
 * </pre>
 *
 * <p>
 * The password may also be an access token of a token provider that acts as {@link SecretSource},
 * e.g. for a server accepting a short-lived token as basic authentication password. The provider
 * caches and renews the token and drops it after the server rejected it:
 * </p>
 *
 * <pre>
 * &lt;credentials class="com.top_logic.basic.credential.BasicCredentials" user="x-access-token"&gt;
 *   &lt;password class="com.top_logic.credential.oauth.ClientCredentialsProvider"
 *       token-url="https://auth.example.com/oauth/token" client-id="my-app"&gt;
 *     &lt;client-authentication class="com.top_logic.credential.oauth.ClientSecretAuthentication"&gt;
 *       &lt;secret name="my_app_client_secret"/&gt;
 *     &lt;/client-authentication&gt;
 *   &lt;/password&gt;
 * &lt;/credentials&gt;
 * </pre>
 *
 * @see #userPasswordSecret(String, String)
 */
public class BasicCredentials extends AbstractConfiguredInstance<BasicCredentials.Config>
		implements CredentialProvider {

	/**
	 * Configuration options for {@link BasicCredentials}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<BasicCredentials> {

		/**
		 * Tag name of this configuration in a list of {@link CredentialProvider}s.
		 */
		String TAG_NAME = "basic-credentials";

		/**
		 * @see #getUser()
		 */
		String USER = "user";

		/**
		 * @see #getPassword()
		 */
		String PASSWORD = "password";

		/**
		 * The user name.
		 *
		 * <p>
		 * If empty, the {@link #getPassword() password} secret holds user name and password in the
		 * form <code>&lt;user&gt;:&lt;password&gt;</code>, separated at the first <code>:</code>.
		 * </p>
		 */
		@Name(USER)
		String getUser();

		/**
		 * @see #getUser()
		 */
		void setUser(String value);

		/**
		 * The password of the user, or user name and password together, if no {@link #getUser()
		 * user} is given.
		 */
		@Name(PASSWORD)
		@Mandatory
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getPassword();

		/**
		 * @see #getPassword()
		 */
		void setPassword(PolymorphicConfiguration<? extends SecretSource> value);

	}

	/**
	 * Separator of user name and password in the credentials of HTTP basic authentication.
	 */
	public static final char SEPARATOR = ':';

	private final SecretSource _password;

	/**
	 * Creates a {@link BasicCredentials} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public BasicCredentials(InstantiationContext context, Config config) {
		super(context, config);
		_password = context.getInstance(config.getPassword());
	}

	@Override
	public void authenticate(RequestAuthentication request) {
		String user = getConfig().getUser();
		String secret = _password.getSecret();
		String userPass;
		if (StringServices.isEmpty(user)) {
			if (secret.indexOf(SEPARATOR) < 0) {
				throw new I18NRuntimeException(I18NConstants.ERROR_USER_PASSWORD_SECRET_WITHOUT_SEPARATOR);
			}
			userPass = secret;
		} else {
			userPass = user + SEPARATOR + secret;
		}
		request.setHeader(AUTHORIZATION, encode(userPass));
	}

	/**
	 * Drops a cached password, e.g. an access token, of the {@link SecretSource}.
	 *
	 * @see SecretSource#invalidate()
	 */
	@Override
	public void invalidate() {
		_password.invalidate();
	}

	/**
	 * Whether the password is available now.
	 *
	 * @see SecretSource#isAvailable()
	 */
	@Override
	public boolean isAvailable() {
		return _password.isAvailable();
	}

	/**
	 * Where the password is taken from.
	 *
	 * @see SecretSource#reference()
	 */
	@Override
	public ResKey reference() {
		return _password.reference();
	}

	/**
	 * The value of an {@link #AUTHORIZATION} header for HTTP basic authentication.
	 *
	 * @param user
	 *        The user name.
	 * @param password
	 *        The password.
	 * @return The header value with the scheme {@link CredentialProvider#BASIC}.
	 */
	public static String basicAuthorization(String user, String password) {
		return encode(user + SEPARATOR + password);
	}

	/**
	 * The content of a password secret holding user name and password together, for a
	 * {@link BasicCredentials} without {@link Config#getUser() user}.
	 *
	 * @param user
	 *        The user name, must not contain {@link #SEPARATOR}.
	 * @param password
	 *        The password, may contain {@link #SEPARATOR}.
	 * @return The secret in the form <code>&lt;user&gt;:&lt;password&gt;</code>.
	 * @throws IllegalArgumentException
	 *         If the user name contains {@link #SEPARATOR}, which would split the secret at the
	 *         wrong place.
	 */
	public static String userPasswordSecret(String user, String password) {
		if (user.indexOf(SEPARATOR) >= 0) {
			throw new IllegalArgumentException(
				"A user name of HTTP basic authentication must not contain '" + SEPARATOR + "'.");
		}
		return user + SEPARATOR + password;
	}

	private static String encode(String userPass) {
		return BASIC + " " + Base64.getEncoder().encodeToString(userPass.getBytes(StandardCharsets.UTF_8));
	}

}
