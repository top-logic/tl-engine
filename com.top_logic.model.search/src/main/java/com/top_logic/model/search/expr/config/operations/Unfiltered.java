/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.basic.thread.DryRun;
import com.top_logic.model.search.expr.SearchExpression;

/**
 * Annotation of a static Java method published as TL-Script function, whose result is handed to the
 * script as it is.
 *
 * <p>
 * Without this annotation, objects that the current user must not discover are removed from the result
 * of a call in a script that is evaluated with the rights of the user. Only annotate a method that
 * </p>
 * <ul>
 * <li>delivers nothing but what the script has passed to it, e.g. the first element of a list,</li>
 * <li>delivers values that are no business objects, but whose Java type does not tell this, or</li>
 * <li>checks the access itself, using a {@link UsesSecurity} parameter.</li>
 * </ul>
 *
 * <p>
 * An annotated method without {@link UsesSecurity} parameter does not depend on the rights the script is
 * evaluated with. Therefore, a {@link DryRun} always records the arguments of a call it does not execute.
 * </p>
 *
 * @see SearchExpression#discoverable(Object, boolean)
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Unfiltered {

	// Marker annotation.

}
