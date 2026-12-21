/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface as element type of an instance-valued list with a format of its own.
 */
public interface FormattedInstance {

	/**
	 * Operation of FormattedInstance.
	 *
	 * @param input
	 *        The input of FormattedInstance.
	 * @return The result of FormattedInstance.
	 */
	Object runFormattedInstance(Object input);

}
