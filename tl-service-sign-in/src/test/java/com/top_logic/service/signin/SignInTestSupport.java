/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

import javax.crypto.KeyGenerator;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * What the tests of the sign-ins at services share: the key of the sign-ins and the checks that no
 * secret leaks.
 */
public final class SignInTestSupport {

	/**
	 * Name of the secret holding the key of the sign-ins in the test configuration, delivered as
	 * system property by the environment store.
	 */
	public static final String KEY_SECRET = "test_service_sign_in_key";

	private SignInTestSupport() {
		// Static helpers only.
	}

	/** A new random AES key of 256 bits, Base64 encoded, as {@link #KEY_SECRET} expects it. */
	public static String newKey() throws NoSuchAlgorithmException {
		KeyGenerator generator = KeyGenerator.getInstance("AES");
		generator.init(256);
		return new String(Base64.getEncoder().encode(generator.generateKey().getEncoded()), StandardCharsets.US_ASCII);
	}

	/** Checks that no message and no logged error of the given log holds one of the given secrets. */
	public static void assertNoSecretLogged(CollectingLogListener log, String... secrets) {
		for (LogEntry entry : log.getLogEntries()) {
			assertNoSecret("log", entry.getMessage(), secrets);
			if (entry.getException().hasValue()) {
				assertNoSecret("logged error", stackTrace(entry.getException().get()), secrets);
			}
		}
	}

	/** Checks that the given text, found at the given place, does not hold one of the given secrets. */
	public static void assertNoSecret(String where, String text, String... secrets) {
		for (String secret : secrets) {
			if (text.contains(secret)) {
				throw new AssertionError("Secret in " + where + ": " + text);
			}
		}
	}

	/** The given error and its causes, one per line. */
	public static String stackTrace(Throwable ex) {
		StringBuilder result = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			result.append(cause).append('\n');
		}
		return result.toString();
	}

	/**
	 * What came of the return from an OAuth sign-in, for the tests of the modules that contribute a
	 * service.
	 *
	 * @param outcome
	 *        The outcome.
	 * @param message
	 *        What the page of the return tells the person.
	 */
	public record Completion(OAuthOutcome outcome, ResKey message) {
		// Result only.
	}

	/** Returns from the page of a service, as the browser of the given person does. */
	public static Completion completeOAuthSignIn(Person person, String state, String code, String issuer,
			String error) {
		OAuthCompletion result =
			ServiceSignInService.getInstance().completeOAuthSignIn(person, state, code, issuer, error);
		return new Completion(result.outcome(), result.message());
	}

	/**
	 * The stored credentials of a sign-in.
	 *
	 * @param access
	 *        The access token.
	 * @param refresh
	 *        The refresh token.
	 * @param issuer
	 *        The authorization server of the client the tokens were issued to.
	 * @param clientId
	 *        The client the tokens were issued to.
	 */
	public record Stored(String access, String refresh, String issuer, String clientId) {
		// Result only.
	}

	/** The stored credentials of the given person at the given service, <code>null</code> for none. */
	public static Stored stored(Person person, PersonalService service) {
		SignInCredentials credentials =
			ServiceSignInService.getInstance().credentials(person, SignInTarget.of(service, null));
		if (credentials == null) {
			return null;
		}
		OAuthClientIdentity client = credentials.client();
		return new Stored(credentials.accessToken(), credentials.refreshToken(),
			client == null ? null : client.issuer(), client == null ? null : client.clientId());
	}

	/** Stores a sign-in with the given token at the service with the given name and address, unchecked. */
	public static void storeToken(Person person, String service, String address, String token) {
		ServiceSignInService.getInstance().signIn(person, new SignInTarget(service, address, null), SignInMethod.TOKEN,
			SignInCredentials.token(token));
	}

}
