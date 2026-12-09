/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

/**
 * Algorithm converting a script value to a value usable in a Java implementation.
 *
 * <p>
 * An implementation is stateless and has either a public constructor without arguments or a
 * public static <code>INSTANCE</code> field.
 * </p>
 *
 * @see ScriptConversion
 */
@FunctionalInterface
public interface ValueConverter {

	/**
	 * Converts a value computed by TL-Script to a reasonable value to use in a Java implementation.
	 *
	 * @param scriptValue
	 *        The value computed by the script, may be <code>null</code>.
	 * @return The value to use in Java.
	 */
	Object fromScript(Object scriptValue);

}
