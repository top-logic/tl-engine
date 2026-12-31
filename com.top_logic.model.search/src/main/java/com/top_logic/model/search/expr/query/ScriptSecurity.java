/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.query;

import java.util.function.Supplier;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.EvalCancelScope;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.util.ToConstraintMessage;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.ScriptAbort;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * The evaluation of a script on behalf of the current user or of the system, and what the failure of
 * a script without security checks tells its caller.
 *
 * <p>
 * A script without security checks works with values that the user may not see. The message of its
 * failure is shown to the user, handed to the catch function of the calling script, or passed to a
 * language model. Where the evaluation without security checks ends, the message therefore loses
 * the values: The failed expression and the reason stay, the arguments of the expression, its
 * variables and the values in the reason are left out. The complete failure is written to the log.
 * </p>
 *
 * <p>
 * A failure that is a {@link CancelScope#isCancellation(Throwable) cancellation} stays one: whoever
 * has cancelled the script can tell this end from an error of the script.
 * </p>
 *
 * <p>
 * The text of the TL-Script function <code>throw()</code> is written for the user and stays as it is.
 * </p>
 */
public final class ScriptSecurity {

	private ScriptSecurity() {
		// Static utility.
	}

	/**
	 * Evaluates a script, see {@link DiscoverRight#computeForUser(boolean, Supplier)}.
	 *
	 * @param secured
	 *        Whether the script is evaluated with the rights of the current user.
	 * @param evaluation
	 *        The evaluation of the script.
	 * @return The result of the evaluation.
	 */
	public static <T> T evaluate(boolean secured, Supplier<T> evaluation) {
		// Without a user, a script in a system context has nobody to hide values from. A function
		// without security checks, however, can also be called for a visitor who is not logged in.
		boolean unsecured = !secured || (ThreadContext.isSecurityBypassed() && TLContext.currentUser() != null);
		boolean outermost = DiscoverRight.isComputedForUser();
		try {
			return DiscoverRight.computeForUser(secured, evaluation);
		} catch (ScriptAbort | ReadDenied ex) {
			throw ex;
		} catch (RuntimeException ex) {
			if (!unsecured || !outermost || isCancelled()) {
				throw ex;
			}
			RuntimeException disclosed = withoutValues(ex);
			if (disclosed != ex) {
				Logger.warn("A script without security checks failed.", ex, ScriptSecurity.class);
			}
			throw disclosed;
		}
	}

	private static boolean isCancelled() {
		CancelScope scope = EvalCancelScope.current();
		return scope != null && scope.isCancelled();
	}

	/**
	 * The given failure with the messages its caller may see.
	 */
	private static RuntimeException withoutValues(RuntimeException failure) {
		if (failure instanceof WithoutValues) {
			return failure;
		}
		// The original exception may contain values.
		Throwable root = CancelScope.isCancellation(failure) ? new AbortExecutionException() : null;
		TopLogicException result = disclosed(failure, root);
		return result == null ? new WithoutValues(I18NConstants.ERROR_REASON_IN_LOG, root) : result;
	}

	/**
	 * The chain of internationalized failures without values, <code>null</code> if there is none: the
	 * message of any other exception may contain values that cannot be told apart from its text.
	 *
	 * @param root
	 *        The cause of the last exception of the resulting chain, <code>null</code> for none.
	 */
	private static TopLogicException disclosed(Throwable failure, Throwable root) {
		if (failure == null) {
			return null;
		}
		Throwable cause = failure.getCause() == failure ? null : failure.getCause();
		if (!(failure instanceof I18NFailure i18n)) {
			return disclosed(cause, root);
		}
		ResKey message = i18n.getErrorKey();
		TopLogicException result;
		if (message.plain() == I18NConstants.ERROR_EVALUATION_FAILED__EXPR_ARGS_DEFS) {
			TopLogicException reason = disclosed(cause, root);
			result = new WithoutValues(
				I18NConstants.ERROR_EVALUATION_WITHOUT_SECURITY_FAILED__EXPR_REASON.fill(message.arguments()[0],
					reason == null ? ResKey.text(innermostType(cause)) : reason.getErrorKey()),
				reason == null ? root : reason.getCause());
		} else {
			TopLogicException reason = disclosed(cause, root);
			result = new WithoutValues(withoutValues(message), reason == null ? root : reason);
		}
		if (failure instanceof I18NRuntimeException detailed) {
			result.initSeverity(detailed.getSeverity());
			if (detailed.getDetails().hasKey()) {
				result.initDetails(withoutValues(detailed.getDetails()));
			}
		}
		return result;
	}

	private static String innermostType(Throwable failure) {
		return ExceptionUtil.getCauseChain(failure).getLast().getClass().getSimpleName();
	}

	private static ResKey withoutValues(ResKey message) {
		if (!message.hasKey()) {
			return I18NConstants.ERROR_REASON_IN_LOG;
		}
		ResKey plain = message.plain();
		if (plain == I18NConstants.ERROR_EVALUATION_FAILED_IN_DRY_RUN__EXPR_FUNCTIONS
			|| plain == I18NConstants.ERROR_EVALUATION_WITHOUT_SECURITY_FAILED__EXPR_REASON) {
			// Names functions and exceptions only.
			return message;
		}
		return ToConstraintMessage.maskUndiscoverable(message,
			value -> value == null || value instanceof SearchExpression ? value : I18NConstants.VALUE_NOT_SHOWN);
	}

	/**
	 * A failure whose messages contain no values.
	 */
	private static final class WithoutValues extends TopLogicException {

		WithoutValues(ResKey errorKey, Throwable cause) {
			super(errorKey, cause);
		}
	}

}
