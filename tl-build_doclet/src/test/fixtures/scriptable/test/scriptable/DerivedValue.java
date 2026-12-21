/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface of a derived property.
 */
public interface DerivedValue {

	/**
	 * Operation of DerivedValue.
	 *
	 * @param input
	 *        The input of DerivedValue.
	 * @return The result of DerivedValue.
	 */
	Object runDerivedValue(Object input);

}
