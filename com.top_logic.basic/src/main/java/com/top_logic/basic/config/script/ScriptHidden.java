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
 * Annotation of a method parameter that is not passed to a script implementing the method, or of a
 * method that is not implemented by a script.
 *
 * <p>
 * A method of an interface that is implemented by a script (see
 * {@link ScriptImplementationProvider}) passes its arguments to the script in the order of its
 * parameters. A parameter carrying a value a script cannot work with (e.g. a technical context
 * object of the caller) is annotated with this annotation: the script is called with the arguments
 * of the other parameters only, in their Java order. A script implementing a method whose
 * parameters are all annotated is a plain expression without parameters.
 * </p>
 *
 * <p>
 * The annotation of a parameter also applies to the corresponding parameter of the declarations
 * overriding the method in sub interfaces. Everything that describes the script to its author (the
 * documented arguments and the script a configuration editor starts with) names the passed
 * parameters only.
 * </p>
 *
 * <p>
 * An annotated default method is no property of a script implementation: it cannot be configured,
 * a configuration editor does not show it, and its Java implementation always applies. An
 * interface with an annotated abstract method cannot be implemented by a script. The annotation of
 * a method also applies to the declarations overriding it in sub interfaces.
 * </p>
 *
 * @see MethodProperty#getScriptParameters(java.lang.reflect.Method)
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.PARAMETER, ElementType.METHOD })
public @interface ScriptHidden {

	// Pure marker annotation.

}
