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
 * Annotation of a method whose script is always evaluated without access checks.
 *
 * <p>
 * The contract of the annotated method requires its implementation to see all objects regardless
 * of the access rights of the current user, e.g. because a result filtered for the current user
 * would change the meaning of the result. A script implementing the annotated method (see
 * {@link ScriptImplementationProvider}) is therefore evaluated on behalf of the system: nothing is
 * checked and its result is not filtered, whatever the configuration of the script implementation
 * says. For all other methods, evaluating a script without access checks stays the decision of the
 * author of the configuration.
 * </p>
 *
 * <p>
 * The annotation also applies to the declarations overriding the method in sub interfaces.
 * </p>
 *
 * @see MethodProperty#isWithoutSecurity()
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface ScriptWithoutSecurity {

	// Pure marker annotation.

}
