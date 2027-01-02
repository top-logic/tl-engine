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
 * Annotation of a static Java method published as TL-Script function, whose properties depend on the
 * arguments of the single call.
 *
 * <p>
 * The {@link CallProperties} decide for each call. They refine the other annotations of the method: Only
 * a call of a {@link SideEffectFree} method can be free of side effects.
 * </p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface CallDependent {

	/**
	 * The class deciding about the properties of a call.
	 *
	 * <p>
	 * The class must have a public constructor without parameters.
	 * </p>
	 */
	Class<? extends CallProperties> value();

}
