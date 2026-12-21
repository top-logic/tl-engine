/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.secret;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.spec.SecretKeySpec;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.encryption.AuthenticatedEncryption;
import com.top_logic.basic.exception.I18NRuntimeException;

/**
 * The key for the {@link AuthenticatedEncryption} of secrets the application keeps in its
 * database, read from a named secret.
 *
 * <p>
 * The named secret holds the Base64 encoding of an AES key of 128, 192 or 256 bits, e.g. created
 * with <code>openssl rand -base64 32</code>. The key is a secret needed for
 * {@link SecretPhase#STARTUP}: the stores of the {@link SecretStoreService} deliver it, but never the
 * {@link DatabaseSecretStore}. It is read on every call, so that the encryption never outlives the
 * secret that holds its key.
 * </p>
 *
 * @see DatabaseSecretStore
 */
public final class EncryptionKeySecret {

	private static final String KEY_ALGORITHM = "AES";

	private static final SecureRandom RANDOM = new SecureRandom();

	private EncryptionKeySecret() {
		// Static utility.
	}

	/**
	 * The encryption with the key held by the given secret.
	 *
	 * @param keySecret
	 *        Name of the secret holding the key.
	 * @throws I18NRuntimeException
	 *         If no secret is named, the secret is not defined, or it holds no AES key. The error
	 *         names the secret, never its value.
	 */
	public static AuthenticatedEncryption encryption(String keySecret) {
		if (StringServices.isEmpty(keySecret)) {
			throw new I18NRuntimeException(I18NConstants.ERROR_ENCRYPTION_KEY_NOT_CONFIGURED);
		}
		String encodedKey = SecretStoreService.lookupSecret(keySecret, SecretPhase.STARTUP);
		if (encodedKey == null) {
			throw new I18NRuntimeException(I18NConstants.ERROR_ENCRYPTION_KEY_MISSING__KEY.fill(keySecret));
		}
		byte[] keyBytes;
		try {
			keyBytes = Base64.getDecoder().decode(encodedKey.trim());
		} catch (IllegalArgumentException ex) {
			throw invalidKey(keySecret);
		}
		try {
			switch (keyBytes.length) {
				case 16:
				case 24:
				case 32:
					return new AuthenticatedEncryption(RANDOM, new SecretKeySpec(keyBytes, KEY_ALGORITHM));
				default:
					throw invalidKey(keySecret);
			}
		} finally {
			Arrays.fill(keyBytes, (byte) 0);
		}
	}

	private static I18NRuntimeException invalidKey(String keySecret) {
		return new I18NRuntimeException(I18NConstants.ERROR_ENCRYPTION_KEY_INVALID__KEY.fill(keySecret));
	}

}
