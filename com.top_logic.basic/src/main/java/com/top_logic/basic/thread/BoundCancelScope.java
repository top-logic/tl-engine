/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * A {@link CancelScope} bound to the current thread together with the {@link CancelTrigger}s that
 * cancel it, for the time of a try-with-resources block.
 *
 * <p>
 * Work that is to stop after a time limit runs in such a block:
 * </p>
 *
 * <pre>
 * try (BoundCancelScope limit = BoundCancelScope.withTimeLimit(Duration.ofSeconds(120))) {
 * 	try (ResultSet rows = statement.executeQuery(connection)) {
 * 		...
 * 	}
 * } catch (AbortExecutionException ex) {
 * 	// The time limit has passed, or the enclosing work was cancelled.
 * }
 * </pre>
 *
 * <p>
 * A database query running in the block is cancelled with the scope and gets the time left as its
 * timeout (see {@code QueryCancellation} in the database layer); code that checks the scope
 * ({@link CancelScope#checkCancelled()}, {@link CancelScope#sleep(long)}, ...) stops, too.
 * </p>
 *
 * <p>
 * {@link #close()} stops the triggers and restores the binding before. A cancellation that comes
 * later does not reach the scope any more.
 * </p>
 */
public final class BoundCancelScope implements AutoCloseable {

	private final CancelScope _scope;

	private final List<CancelScope.Registration> _triggers;

	private ThreadLocalBinding<CancelScope>.Handle _binding;

	private BoundCancelScope(CancelScope scope, int triggers) {
		_scope = scope;
		_triggers = new ArrayList<>(triggers);
	}

	/**
	 * Opens a new scope, bound as {@link CancelScope#current() general scope} of the current thread,
	 * that is cancelled when the given time has passed or when the scope bound before is cancelled.
	 *
	 * @param limit
	 *        The time the work may take.
	 * @return The open scope, to be closed by the caller.
	 */
	public static BoundCancelScope withTimeLimit(Duration limit) {
		CancelScope enclosing = CancelScope.current();
		List<CancelTrigger> triggers = new ArrayList<>(2);
		if (enclosing != null) {
			triggers.add(CancelTrigger.parent(enclosing, "Aborted: the enclosing work was cancelled."));
		}
		triggers.add(CancelTrigger.timeLimit(limit));
		return open(new CancelScope(), CancelScope::bind, triggers);
	}

	/**
	 * Starts the given triggers for the given scope and binds it to the current thread.
	 *
	 * @param scope
	 *        The scope, with its limits set.
	 * @param binder
	 *        How the scope is bound: {@link CancelScope#bind(CancelScope)} as general scope of the
	 *        thread, or {@link EvalCancelScope#bind(CancelScope)} as scope of the TL-Script
	 *        evaluation only.
	 * @param triggers
	 *        The conditions that cancel the scope.
	 * @return The open scope, to be closed by the caller.
	 */
	public static BoundCancelScope open(CancelScope scope,
			Function<CancelScope, ThreadLocalBinding<CancelScope>.Handle> binder, List<CancelTrigger> triggers) {
		BoundCancelScope result = new BoundCancelScope(scope, triggers.size());
		try {
			for (CancelTrigger trigger : triggers) {
				result._triggers.add(trigger.start(scope));
			}
			result._binding = binder.apply(scope);
		} catch (RuntimeException | Error ex) {
			result.release();
			throw ex;
		}
		return result;
	}

	/**
	 * The scope bound while this one is open.
	 */
	public CancelScope scope() {
		return _scope;
	}

	@Override
	public void close() {
		release();
	}

	/**
	 * Implementation of {@link #close()}, also for the failure of
	 * {@link #open(CancelScope, Function, List)}, which returns nothing the caller could close.
	 */
	private void release() {
		for (CancelScope.Registration trigger : _triggers) {
			trigger.close();
		}
		_triggers.clear();
		if (_binding != null) {
			_binding.close();
			_binding = null;
		}
	}

}
