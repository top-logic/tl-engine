/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface as array element type.
 */
public interface ArrayEntry {

	/**
	 * Operation of ArrayEntry.
	 *
	 * @param input
	 *        The input of ArrayEntry.
	 * @return The result of ArrayEntry.
	 */
	Object runArrayEntry(Object input);

}
