/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Annotation of a method parameter naming the {@link ScriptArgumentConverter} that converts the
 * argument of a Java call to the value a script implementing the method receives.
 *
 * <p>
 * This is the counterpart of {@link ScriptConversion} on the method, which converts the result of
 * the script to the return value of the Java call. The annotation has no meaning on a parameter of
 * a method providing a TL-Script function, whose arguments are script values converted to Java
 * values by a {@link ScriptConversion}.
 * </p>
 *
 * <p>
 * The annotation of a parameter also applies to the corresponding parameter of the declarations
 * overriding the method in sub interfaces, unless they annotate another converter. Each value of a
 * variable arity parameter is converted separately.
 * </p>
 *
 * @see MethodProperty#getArgumentConverter(int)
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface ScriptArgumentConversion {

	/**
	 * The {@link ScriptArgumentConverter} implementation class.
	 */
	Class<? extends ScriptArgumentConverter> value();

}
