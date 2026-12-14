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
 * Annotation of a method whose result is an intermediate value of a computation whose final result
 * the caller secures.
 *
 * <p>
 * The annotated method is called as a step of a larger operation, e.g. from within the evaluation
 * of another script, and its result is not handed to the user: the operation navigates through it,
 * sends it to another system or only counts it. A script implementing the annotated method (see
 * {@link ScriptImplementationProvider}) is evaluated on behalf of the current user like every other
 * script, so the access checks within the script stay active, but its result is not filtered for
 * objects the current user must not discover. Securing the value the operation finally delivers is
 * the job of the caller.
 * </p>
 *
 * <p>
 * A script that is evaluated without access checks (see {@link ScriptWithoutSecurity}) is not
 * affected: nothing is checked and its result is not filtered.
 * </p>
 *
 * <p>
 * The annotation also applies to the declarations overriding the method in sub interfaces.
 * </p>
 *
 * @see MethodProperty#isIntermediateResult()
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface ScriptIntermediateResult {

	// Pure marker annotation.

}
