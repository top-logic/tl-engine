/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.credential;

import junit.framework.Assert;

import com.top_logic.basic.credential.SecretSourceFormat;

/**
 * Assertions of tests checking that a secret is not revealed, e.g. by the error rejecting a secret
 * given as value in the configuration (see {@link SecretSourceFormat}).
 */
public class SecretAssertions {

	/**
	 * Action reading a configuration that is expected to fail.
	 */
	public interface Read {

		/**
		 * Reads the configuration.
		 */
		void run() throws Exception;

	}

	/**
	 * Asserts that the given read fails and that no message of the failure or of its causes
	 * contains the given secret.
	 *
	 * @param read
	 *        The action reading a configuration that holds the secret as value.
	 * @param secret
	 *        The secret that must not be reported. An empty secret cannot be revealed and is not
	 *        checked.
	 * @return The failure, e.g. to check further details.
	 */
	public static Throwable assertSecretRejected(Read read, String secret) {
		Throwable failure = null;
		try {
			read.run();
		} catch (Throwable ex) {
			failure = ex;
		}
		Assert.assertNotNull("Secret accepted as value in the configuration.", failure);
		assertNoSecret(failure, secret);
		return failure;
	}

	/**
	 * Asserts that no message of the given exception or of its causes contains the given secret.
	 */
	public static void assertNoSecret(Throwable ex, String secret) {
		if (secret.isEmpty()) {
			return;
		}
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			String message = cause.getMessage();
			Assert.assertTrue("Secret in message: " + message, message == null || !message.contains(secret));
		}
	}

	/**
	 * The messages of the given exception and of its causes, one per line.
	 */
	public static String report(Throwable ex) {
		StringBuilder result = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			result.append(cause.getMessage()).append('\n');
		}
		return result.toString();
	}

}
