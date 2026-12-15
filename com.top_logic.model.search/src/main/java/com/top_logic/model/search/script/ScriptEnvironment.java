/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.basic.config.PolymorphicConfiguration;

/**
 * Marks the parameter of a method of a functional interface that holds the environment a script
 * implementing the method is evaluated in.
 *
 * <p>
 * A TL-Script implementing a method with such a parameter is not a function taking the arguments
 * of the method, but an expression that uses its values as variables it does not declare:
 * </p>
 *
 * <ol>
 * <li>the values of the environment, whose number and names depend on the configuration the script
 * is part of, as the {@link EnvironmentBinding} names them,</li>
 * <li>the arguments of the other parameters of the method, each under the name of its
 * parameter.</li>
 * </ol>
 *
 * <p>
 * A script declaring a parameter (a function <code>x -&gt; ...</code>) or using a variable that is
 * neither of them is a configuration error, see {@link ImplicitVariables}.
 * </p>
 *
 * <p>
 * A Java implementation of the method (or a static method the property refers to) receives the
 * environment as the argument of the annotated parameter and reads the values it needs from it.
 * </p>
 *
 * <p>
 * The names of the variables are taken from the configuration holding the script, so such a script
 * is the value of a {@link PolymorphicConfiguration} property (or an entry of such a list
 * property) of a configuration.
 * </p>
 *
 * @see EnvironmentBinding
 * @see EnvironmentBinding#environmentNames
 * @see EnvironmentBinding#parameterNames
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface ScriptEnvironment {

	/**
	 * How the environment is named in the configuration holding a script and read on evaluation.
	 *
	 * <p>
	 * The class has a public default constructor.
	 * </p>
	 */
	Class<? extends EnvironmentBinding> value();

}
