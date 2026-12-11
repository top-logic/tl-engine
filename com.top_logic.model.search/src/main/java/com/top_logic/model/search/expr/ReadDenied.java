/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.Supplier;

import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Signal thrown by a secured read in TL-Script when the current user must not read the accessed
 * value.
 *
 * <p>
 * A denied read does not deliver the empty value, since a computation on the empty value (e.g. a
 * comparison with <code>null</code> or a negation) would reveal information about the denied
 * value. Instead, the evaluation is aborted with this signal up to a catch point that decides what
 * the denied read means there, e.g. a {@link Filter} drops the element whose decision function
 * reads a denied value, see {@link Filter#matches(SearchExpression, EvalContext, Object)}.
 * </p>
 *
 * <p>
 * The signal is a singleton without stack trace and without suppressed exceptions, so throwing it
 * is cheap.
 * </p>
 */
public final class ReadDenied extends RuntimeException implements I18NFailure {

	/**
	 * The singleton {@link ReadDenied} instance.
	 */
	public static final ReadDenied INSTANCE = new ReadDenied();

	private ReadDenied() {
		super(null, null, false, false);
	}

	@Override
	public ResKey getErrorKey() {
		return I18NConstants.ERROR_READ_DENIED;
	}

	/**
	 * Evaluates a script, with a substitute for a read the user must not read.
	 *
	 * <p>
	 * For a script that is not called through a {@link QueryExecutor}, e.g. a script implementing
	 * an interface directly. A {@link QueryExecutor} is called with
	 * {@link QueryExecutor#executeOr(Object, Object)} and its variants instead.
	 * </p>
	 *
	 * @param evaluation
	 *        The evaluation of the script.
	 * @param denied
	 *        The result where the evaluation reads a value the user must not read.
	 * @return The result of the evaluation, or the given substitute.
	 */
	public static <T> T orElse(Supplier<? extends T> evaluation, T denied) {
		try {
			return evaluation.get();
		} catch (ReadDenied ex) {
			return denied;
		}
	}

	/**
	 * Evaluates a script, with a substitute computed only for a read the user must not read.
	 *
	 * <p>
	 * Like {@link #orElse(Supplier, Object)}, for a substitute that is costly or needs a context
	 * (e.g. the {@link com.top_logic.layout.form.model.utility.MaskedValues#placeholder()}, a
	 * translation in the language of the current user).
	 * </p>
	 *
	 * @param evaluation
	 *        The evaluation of the script.
	 * @param denied
	 *        Computes the result where the evaluation reads a value the user must not read.
	 * @return The result of the evaluation, or the computed substitute.
	 */
	public static <T> T orElseGet(Supplier<? extends T> evaluation, Supplier<? extends T> denied) {
		try {
			return evaluation.get();
		} catch (ReadDenied ex) {
			return denied.get();
		}
	}

}
