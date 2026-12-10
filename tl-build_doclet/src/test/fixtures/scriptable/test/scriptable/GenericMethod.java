/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface with a generic abstract method.
 */
public interface GenericMethod {

	/**
	 * Operation of GenericMethod.
	 *
	 * @param <T>
	 *        The type of the input.
	 * @param input
	 *        The input of GenericMethod.
	 * @return The result of GenericMethod.
	 */
	<T> T runGenericMethod(T input);

}
