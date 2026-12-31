/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.dirty;

import java.util.Collections;
import java.util.List;

/**
 * Thrown when a tab switch or channel value change is blocked because dependent forms have unsaved
 * changes.
 *
 * <p>
 * Carries the list of all dirty {@link StateHandler}s and a {@link Runnable} continuation that
 * retries the blocked action. The caller (typically
 * {@link com.top_logic.layout.react.control.ReactCommandInvoker}) catches this exception and opens
 * a confirmation dialog. After the user saves or discards, the continuation is executed to retry the
 * original action.
 * </p>
 */
public class ChannelVetoException extends RuntimeException {

	private final List<StateHandler> _dirtyHandlers;

	private final Runnable _continuation;

	private Runnable _rollback;

	private static final Runnable NOOP = () -> { };

	/**
	 * Creates a new {@link ChannelVetoException}.
	 *
	 * @param dirtyHandlers
	 *        The dirty state handlers that caused the veto. Must not be empty.
	 * @param continuation
	 *        A {@link Runnable} that retries the blocked action after dirty state is resolved.
	 */
	public ChannelVetoException(List<StateHandler> dirtyHandlers, Runnable continuation) {
		super("Channel change vetoed by " + dirtyHandlers.size() + " dirty handler(s).");
		_dirtyHandlers = Collections.unmodifiableList(dirtyHandlers);
		_continuation = continuation;
	}

	/**
	 * The dirty state handlers that blocked the channel change.
	 */
	public List<StateHandler> getDirtyHandlers() {
		return _dirtyHandlers;
	}

	/**
	 * Retries the blocked action.
	 *
	 * <p>
	 * Must only be called after all dirty handlers have been saved or discarded. The retry may ask about
	 * other unsaved changes with another {@link ChannelVetoException}.
	 * </p>
	 */
	public Runnable getContinuation() {
		return _continuation;
	}

	/**
	 * The same veto, retried by the given continuation.
	 *
	 * <p>
	 * For a caller that forwards a veto raised inside an action of its own and has to retry that
	 * action as a whole rather than only the write that was vetoed - a write applied as a navigation
	 * of the display, for instance, whose retry has to be one again. The result carries the dirty
	 * handlers and the rollback of this veto, and this veto as its cause.
	 * </p>
	 *
	 * @param continuation
	 *        Retries the blocked action, typically by wrapping this veto's
	 *        {@link #getContinuation() continuation}.
	 * @return A veto with the given continuation and everything else of this one.
	 */
	public ChannelVetoException withContinuation(Runnable continuation) {
		ChannelVetoException result = new ChannelVetoException(_dirtyHandlers, continuation);
		result.initCause(this);
		if (_rollback != null) {
			result.addRollback(_rollback);
		}
		return result;
	}

	/**
	 * The same veto, whose retry is followed by the given action.
	 *
	 * <p>
	 * For a caller that has something to do after the blocked action, e.g. to report a value that has
	 * been written. The action runs once the retry has succeeded, also if the retry asks the user
	 * again, and not at all if it fails.
	 * </p>
	 *
	 * @param followUp
	 *        What to do after the retry.
	 */
	public ChannelVetoException followedBy(Runnable followUp) {
		return withContinuation(() -> {
			try {
				_continuation.run();
			} catch (ChannelVetoException ex) {
				throw ex.followedBy(followUp);
			}
			followUp.run();
		});
	}

	/**
	 * Optional rollback action that reverts optimistic UI changes made before the veto was thrown.
	 *
	 * <p>
	 * Called when the user cancels the confirmation dialog. For example, a table that has already
	 * updated its visual selection before the channel veto was raised uses this to restore the
	 * previous selection.
	 * </p>
	 *
	 * @return The rollback action, or {@code null} if no rollback is needed.
	 */
	public Runnable getRollback() {
		return _rollback;
	}

	/**
	 * Adds a rollback action. Multiple rollbacks are chained and executed in the order they were
	 * added.
	 *
	 * @param rollback
	 *        An action to revert optimistic UI changes on cancel.
	 */
	public void addRollback(Runnable rollback) {
		if (_rollback == null) {
			_rollback = rollback;
		} else {
			Runnable previous = _rollback;
			_rollback = () -> {
				previous.run();
				rollback.run();
			};
		}
	}
}
