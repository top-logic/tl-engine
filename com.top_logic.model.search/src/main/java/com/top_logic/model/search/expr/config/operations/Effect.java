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
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.SideEffect;

/**
 * Declares what a static Java method published as TL-Script function does besides computing its
 * result.
 *
 * <p>
 * A method without this annotation has {@link SideEffect#NONE no effect}, if it is annotated with
 * {@link SideEffectFree}, and otherwise counts as having an effect {@link SideEffect#OUTSIDE outside
 * the database}: it is not executed in a {@link DryRun}. Annotate a method that is not free of side
 * effects with
 * </p>
 * <ul>
 * <li>{@link SideEffect#DATABASE}, if everything it does is taken back by rolling back the current
 * transaction, also what the services it calls do,</li>
 * <li>{@link SideEffect#NONE}, if it leaves nothing behind, but its calls must not be re-ordered,
 * dropped or duplicated, as {@link SideEffectFree} allows, for example because each call has a
 * different result.</li>
 * </ul>
 *
 * @see GenericMethod#getSideEffect()
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Effect {

	/**
	 * The strongest effect of the annotated method.
	 */
	SideEffect value();

}
