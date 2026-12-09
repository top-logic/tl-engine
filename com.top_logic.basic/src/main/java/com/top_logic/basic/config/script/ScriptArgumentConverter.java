/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

/**
 * Algorithm converting an argument of a Java call to the value passed to a script.
 *
 * <p>
 * An implementation is stateless and has either a public constructor without arguments or a
 * public static <code>INSTANCE</code> field.
 * </p>
 *
 * @see ScriptArgumentConversion
 * @see ValueConverter The conversion in the other direction.
 */
@FunctionalInterface
public interface ScriptArgumentConverter {

	/**
	 * Converts a value given by Java code to the value a script works with.
	 *
	 * @param javaValue
	 *        The argument of the Java call, may be <code>null</code>.
	 * @return The value to pass to the script.
	 */
	Object toScript(Object javaValue);

}
