/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface of a property with a value binding.
 */
public interface Bound {

	/**
	 * Operation of Bound.
	 *
	 * @param input
	 *        The input of Bound.
	 * @return The result of Bound.
	 */
	Object runBound(Object input);

}
