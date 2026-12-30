/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

/**
 * Teardown of several things, each of which is torn down even if another one fails.
 *
 * <p>
 * A step that fails does not end the teardown: its failure is kept, the remaining steps are done,
 * and the outermost {@link #run(Runnable)} throws the first failure, with the others as
 * {@link Throwable#addSuppressed(Throwable) suppressed} exceptions. Whoever starts the teardown
 * decides what becomes of the failure, e.g. whether it is logged.
 * </p>
 *
 * <p>
 * {@link ReactControl#detach()} and {@link ReactControl#cleanupTree()} are such steps. Within a
 * running teardown they therefore return normally, so a container that disposes its children one by
 * one in {@link ReactControl#cleanupChildren()} or {@link ReactControl#onCleanup()} reaches all of
 * them. A container that replaces its content outside a teardown runs the replacement in a teardown
 * of its own, so that a failure of the content it drops neither keeps the rest from being disposed
 * nor leaves the container showing it:
 * </p>
 *
 * <pre>
 * TeardownScope.run(() -> {
 * 	for (ReactControl old : previous) {
 * 		old.cleanupTree();
 * 	}
 * 	putState(CONTENT, current);
 * });
 * </pre>
 */
public final class TeardownScope {

	private static final ThreadLocal<TeardownScope> CURRENT = new ThreadLocal<>();

	/** The first failure, {@code null} as long as nothing has failed. */
	private Throwable _failure;

	private TeardownScope() {
		// Only created through run(Runnable).
	}

	/**
	 * Runs the given teardown: as a step of the teardown the current thread is running, or as a
	 * teardown of its own.
	 *
	 * <p>
	 * A failure of a step is not thrown at the step but at the end of the outermost teardown.
	 * </p>
	 *
	 * @param teardown
	 *        What to do. A failure of its own code ends it, one of a step nested in it does not.
	 */
	public static void run(Runnable teardown) {
		TeardownScope outer = CURRENT.get();
		if (outer != null) {
			outer.attempt(teardown);
			return;
		}

		TeardownScope scope = new TeardownScope();
		CURRENT.set(scope);
		try {
			scope.attempt(teardown);
		} finally {
			CURRENT.remove();
		}
		scope.throwFailure();
	}

	private void attempt(Runnable step) {
		try {
			step.run();
		} catch (RuntimeException | Error ex) {
			if (_failure == null) {
				_failure = ex;
			} else if (_failure != ex) {
				_failure.addSuppressed(ex);
			}
		}
	}

	private void throwFailure() {
		if (_failure instanceof RuntimeException ex) {
			throw ex;
		}
		if (_failure instanceof Error ex) {
			throw ex;
		}
	}

}
