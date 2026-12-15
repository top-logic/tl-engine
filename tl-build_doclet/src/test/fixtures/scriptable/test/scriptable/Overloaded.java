/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface with an overloaded abstract method.
 */
public interface Overloaded {

	/**
	 * Operation of Overloaded.
	 *
	 * @param input
	 *        The input of Overloaded.
	 * @return The result of Overloaded.
	 */
	Object runOverloaded(Object input);

	/**
	 * Operation of Overloaded with two arguments.
	 *
	 * @param input
	 *        The input of Overloaded.
	 * @param other
	 *        The other input of Overloaded.
	 * @return The result of Overloaded.
	 */
	Object runOverloaded(Object input, Object other);

}
