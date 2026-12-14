/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface redeclaring a method of Object besides its only abstract method.
 */
public interface WithObjectMethod {

	/**
	 * Operation of WithObjectMethod.
	 *
	 * @param input
	 *        The input of WithObjectMethod.
	 * @return The result of WithObjectMethod.
	 */
	Object runWithObjectMethod(Object input);

	/**
	 * Operation of WithObjectMethod with two arguments.
	 *
	 * @param input
	 *        The input of WithObjectMethod.
	 * @param other
	 *        The other input of WithObjectMethod.
	 * @return The result of WithObjectMethod.
	 */
	default Object runWithObjectMethod(Object input, Object other) {
		return runWithObjectMethod(input);
	}

	@Override
	boolean equals(Object obj);

}
