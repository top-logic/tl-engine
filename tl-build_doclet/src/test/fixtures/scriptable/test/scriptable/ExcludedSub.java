/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Sub-interface of an interface that accepts no script.
 */
public interface ExcludedSub extends ExcludedBase {

	/**
	 * Operation of ExcludedSub.
	 *
	 * @return The result of ExcludedSub.
	 */
	Object runExcludedSub();

}
