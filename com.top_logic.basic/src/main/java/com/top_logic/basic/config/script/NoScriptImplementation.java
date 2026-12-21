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
 * Annotation of an interface that cannot be implemented by a script, or of a configuration property
 * that accepts no script.
 *
 * <p>
 * A configuration property whose values are implementations of the annotated interface, or of a
 * sub interface of it, does not accept a script: the methods of the interface take or return values
 * a script cannot work with. Such a property is configured with a Java implementation only, and a
 * configuration editor does not offer a script for it.
 * </p>
 *
 * <p>
 * The annotation excludes scripts only. A Java implementation is an implementation class or, for a
 * functional interface, a static method (see {@link MethodReference}), which is accepted with and
 * without this annotation.
 * </p>
 *
 * <p>
 * A configuration property is annotated itself, if the interface its values implement cannot be
 * annotated, e.g. an interface of a third-party library.
 * </p>
 *
 * @see ScriptImplementations#isScriptImplementable(Class)
 * @see ScriptImplementations#acceptsScript(com.top_logic.basic.config.PropertyDescriptor)
 * @see ScriptImplementations#acceptsMethodReference(com.top_logic.basic.config.PropertyDescriptor)
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.TYPE, ElementType.METHOD })
public @interface NoScriptImplementation {

	// Pure marker annotation.

}
