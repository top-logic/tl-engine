/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Annotation to add a {@link ValueConverter} to a method parameter or a method.
 * 
 * <p>
 * On a parameter of a method providing a TL-Script function, the converter converts the script
 * argument to the parameter value. On a method of an interface that is implemented by a TL-Script
 * (see {@link ScriptImplementationProvider}), the converter converts the script result to the
 * method's return value. The annotated converter takes precedence over the default conversion to
 * the type of the parameter or to the return type of the method and receives every script value,
 * including <code>null</code>.
 * </p>
 *
 * <p>
 * On a method without parameters that a script implementation implements by a configured value,
 * the converter converts the configured value to the method's return value.
 * </p>
 *
 * <p>
 * The conversion in the other direction, from an argument of a Java call to the value a script
 * implementing the method receives, is annotated to the parameter with
 * {@link ScriptArgumentConversion}.
 * </p>
 *
 * @see MethodProperty#getValueType(java.lang.reflect.Type)
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.METHOD, ElementType.PARAMETER })
public @interface ScriptConversion {

	/**
	 * The {@link ValueConverter} implementation class.
	 */
	Class<? extends ValueConverter> value();

}
