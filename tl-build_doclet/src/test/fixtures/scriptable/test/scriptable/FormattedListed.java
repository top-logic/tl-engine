/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface as element type of a list with a format of its own.
 */
public interface FormattedListed {

	/**
	 * Operation of FormattedListed.
	 *
	 * @param input
	 *        The input of FormattedListed.
	 * @return The result of FormattedListed.
	 */
	Object runFormattedListed(Object input);

}
