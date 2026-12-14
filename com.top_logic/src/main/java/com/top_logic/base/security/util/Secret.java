/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.security.util;

import java.util.Objects;

import com.top_logic.basic.ConcealedValue;
import com.top_logic.basic.config.annotation.Inspectable;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLType;
import com.top_logic.model.access.StorageMapping;

/**
 * A value the application compares but never displays, e.g. the hash of an access token.
 *
 * <p>
 * The text form of a {@link Secret} is {@link ConcealedValue#CONCEALED_TEXT}, whatever it holds.
 * Only Java code reads the stored string through {@link #getValue()}. Unlike a {@link Password},
 * the value is stored as it is: a hash needs no decryption.
 * </p>
 *
 * <p>
 * Two {@link Secret}s are equal if they hold the same string, so that a change of a value is
 * detected.
 * </p>
 */
public final class Secret implements ConcealedValue {

	@Inspectable(false)
	private final String _value;

	/**
	 * Creates a {@link Secret}.
	 *
	 * @param value
	 *        The string to hold, must not be <code>null</code>.
	 */
	public Secret(String value) {
		_value = Objects.requireNonNull(value, "The value of a secret must not be null.");
	}

	/**
	 * The {@link Secret} holding the given string, or <code>null</code> for no string.
	 */
	public static Secret of(String value) {
		return value == null ? null : new Secret(value);
	}

	/**
	 * The string held by the given {@link Secret}, or <code>null</code> for no secret.
	 */
	public static String valueOf(Secret secret) {
		return secret == null ? null : secret.getValue();
	}

	/**
	 * Whether the values of the given type are {@link Secret}s.
	 *
	 * @param type
	 *        The type in question, may be <code>null</code>.
	 */
	public static boolean isSecretType(TLType type) {
		if (!(type instanceof TLPrimitive primitive)) {
			return false;
		}
		StorageMapping<?> storageMapping = primitive.getStorageMapping();
		return storageMapping != null && Secret.class.isAssignableFrom(storageMapping.getApplicationType());
	}

	/**
	 * The stored string.
	 */
	public String getValue() {
		return _value;
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof Secret other && _value.equals(other._value);
	}

	@Override
	public int hashCode() {
		return _value.hashCode();
	}

	@Override
	public String toString() {
		return CONCEALED_TEXT;
	}

}
