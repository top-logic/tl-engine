/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface of a single valued property with a format of its own.
 */
public interface Formatted {

	/**
	 * Operation of Formatted.
	 *
	 * @param input
	 *        The input of Formatted.
	 * @return The result of Formatted.
	 */
	Object runFormatted(Object input);

}
