/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface of a property annotated to accept no script.
 */
public interface PropertyExcluded {

	/**
	 * Operation of PropertyExcluded.
	 *
	 * @param input
	 *        The input of PropertyExcluded.
	 * @return The result of PropertyExcluded.
	 */
	Object runPropertyExcluded(Object input);

}
