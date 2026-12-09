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

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;

/**
 * Marks an interface that is implemented in Java only.
 *
 * <p>
 * A configuration property of type {@link PolymorphicConfiguration} whose
 * {@link PropertyDescriptor#getInstanceType() instance type} is the annotated interface, or an
 * interface extending it, does not {@link ScriptImplementations#acceptsScript(PropertyDescriptor)
 * accept a script} as implementation: a script is neither read from its configuration nor offered
 * by a configuration editor. The {@link ScriptImplementationProvider} is not asked for such a
 * property.
 * </p>
 *
 * <p>
 * Use the annotation for an interface that a script cannot implement in a sensible way, e.g.
 * because its methods hand over an object that only Java code creates, or because an
 * implementation handles secrets.
 * </p>
 *
 * @see ScriptImplementations#isJavaOnly(Class)
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface NoScriptImplementation {
	// Pure marker.
}
