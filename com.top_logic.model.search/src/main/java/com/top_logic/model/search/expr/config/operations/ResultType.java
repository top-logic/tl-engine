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

/**
 * Annotation of a static Java method published as TL-Script function, whose Java return type does not
 * tell the model type of the result.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface ResultType {

	/** Value of {@link #ofArgument()} for a result whose type does not depend on an argument. */
	int NO_ARGUMENT = -1;

	/**
	 * The qualified name of the model type of the result, or of its elements, if the result is a
	 * collection.
	 */
	String value() default "";

	/**
	 * The index of the argument that has the type of the result, instead of naming the type with
	 * {@link #value()}.
	 */
	int ofArgument() default NO_ARGUMENT;

}
