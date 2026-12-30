/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.time.Duration;

/**
 * A condition that {@link CancelScope#cancel(String) cancels} a {@link CancelScope} from outside of
 * the work, e.g. when a time limit has passed or when an enclosing work is cancelled.
 *
 * <p>
 * A trigger watches something the work itself does not report: the time, another scope, the state
 * of the system. It is started for a scope by {@link BoundCancelScope#open(CancelScope,
 * java.util.function.Function, java.util.List)} and stopped when that scope is closed. Limits the
 * work checks at its own check points, e.g. {@link CancelScope#getMaxElements()} or
 * {@link CancelScope#getMaxDepth()}, are properties of the scope instead.
 * </p>
 *
 * @see BoundCancelScope
 */
@FunctionalInterface
public interface CancelTrigger {

	/**
	 * Starts watching the condition for the given scope.
	 *
	 * <p>
	 * When the condition is met, the trigger calls {@link CancelScope#cancel(String)} on the scope,
	 * on whatever thread it watches on. A condition that is met already may cancel the scope at once.
	 * </p>
	 *
	 * @param scope
	 *        The scope to cancel.
	 * @return The handle that stops watching. After it is closed, the trigger no longer cancels the
	 *         scope.
	 */
	CancelScope.Registration start(CancelScope scope);

	/**
	 * A trigger that cancels the scope when the given one is cancelled.
	 *
	 * @param parent
	 *        The enclosing scope.
	 * @param reason
	 *        The reason the scope is cancelled with.
	 */
	static CancelTrigger parent(CancelScope parent, String reason) {
		return scope -> parent.onCancel(() -> scope.cancel(reason));
	}

	/**
	 * A trigger that cancels the scope when the given time has passed since it was started.
	 *
	 * @see TimeLimitTrigger
	 */
	static CancelTrigger timeLimit(Duration limit) {
		return new TimeLimitTrigger(limit);
	}

	/**
	 * A trigger that cancels the scope with the given reason when the given time has passed since it
	 * was started.
	 *
	 * @see TimeLimitTrigger
	 */
	static CancelTrigger timeLimit(Duration limit, String reason) {
		return new TimeLimitTrigger(limit, reason);
	}

}
