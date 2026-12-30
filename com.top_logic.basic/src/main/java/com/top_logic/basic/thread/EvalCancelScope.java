/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

/**
 * The {@link CancelScope} that stops and limits the TL-Script evaluations started on the current
 * thread.
 *
 * <p>
 * An evaluation is stopped only by a scope bound here, not by the general
 * {@link CancelScope#current() scope of the thread}: whoever binds a scope here decides that the
 * script cannot handle the cancellation itself. A job, in contrast, binds only the general scope,
 * and its script may catch the cancellation with <code>try()</code> and return what it got so far.
 * </p>
 *
 * <p>
 * An evaluation context of TL-Script takes the scope bound when it is created. Its evaluation then
 * </p>
 * <ul>
 * <li>stops when the scope is cancelled, before the next expression,</li>
 * <li>stops when a collection exceeds the scope's {@link CancelScope#getMaxElements() limit}, or
 * all collections together exceed {@link CancelScope#getMaxTotalElements() theirs},</li>
 * <li>stops when expressions nest deeper than {@link CancelScope#getMaxDepth()},</li>
 * </ul>
 * <p>
 * and neither the evaluation nor <code>try()</code> of the script catches that stop.
 * </p>
 *
 * <p>
 * The binding lives in this basic module, so that the database layer sees it, too: a database
 * query that runs while a scope is bound here is cancelled with the scope, like one that runs in
 * the general scope of the thread.
 * </p>
 */
public final class EvalCancelScope {

	private static final ThreadLocalBinding<CancelScope> CURRENT = new ThreadLocalBinding<>();

	private EvalCancelScope() {
		// Static only.
	}

	/**
	 * The scope bound to the current thread, or {@code null}.
	 */
	public static CancelScope current() {
		return CURRENT.get();
	}

	/**
	 * Binds the given scope to the current thread.
	 *
	 * @param scope
	 *        The scope to bind; {@code null} binds none.
	 * @return A handle whose {@link ThreadLocalBinding.Handle#close() close()} restores the scope
	 *         bound before (or its absence).
	 */
	public static ThreadLocalBinding<CancelScope>.Handle bind(CancelScope scope) {
		return CURRENT.bind(scope);
	}

}
