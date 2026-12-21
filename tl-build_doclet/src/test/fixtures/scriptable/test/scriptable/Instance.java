/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface of an instance-valued property.
 */
public interface Instance {

	/**
	 * Operation of Instance.
	 *
	 * @param input
	 *        The input of Instance.
	 * @return The result of Instance.
	 */
	Object runInstance(Object input);

}
