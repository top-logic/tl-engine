/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface of a property that is neither a configuration nor instance-valued.
 */
public interface Plain {

	/**
	 * Operation of Plain.
	 *
	 * @param input
	 *        The input of Plain.
	 * @return The result of Plain.
	 */
	Object runPlain(Object input);

}
