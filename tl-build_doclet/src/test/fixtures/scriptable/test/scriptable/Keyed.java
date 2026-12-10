/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface as element type of a list with key property.
 */
public interface Keyed {

	/**
	 * Operation of Keyed.
	 *
	 * @param input
	 *        The input of Keyed.
	 * @return The result of Keyed.
	 */
	Object runKeyed(Object input);

}
