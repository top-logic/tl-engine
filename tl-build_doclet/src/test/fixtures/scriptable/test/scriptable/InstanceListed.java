/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

/**
 * Interface as element type of an instance-valued list.
 */
public interface InstanceListed {

	/**
	 * Operation of InstanceListed.
	 *
	 * @param input
	 *        The input of InstanceListed.
	 * @return The result of InstanceListed.
	 */
	Object runInstanceListed(Object input);

}
