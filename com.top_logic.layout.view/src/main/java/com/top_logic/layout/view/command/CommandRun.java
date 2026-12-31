/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.function.Supplier;

import com.top_logic.layout.react.metrics.ActionMetrics;
import com.top_logic.util.metrics.OperationMetrics.Operation;
import com.top_logic.util.metrics.OperationResult;

/**
 * Measures a single run of a command for the {@link CommandMetrics}.
 *
 * <p>
 * A command can consist of several parts, because an action {@link ViewActionChain.HoldObserver holds} its
 * chain until the user has answered a question or a job is done. Only the time of the parts counts. The run is
 * counted once, after the last part, with the worst {@link OperationResult} of all parts. A command whose chain
 * is never continued, e.g. because the user has closed the window, is not counted.
 * </p>
 *
 * <p>
 * A command run by another command is measured on its own, and its time also counts for the other one.
 * </p>
 */
final class CommandRun {

	private static final ThreadLocal<CommandRun> CURRENT = new ThreadLocal<>();

	private final Operation _operation;

	/** Number of parts currently running. */
	private int _parts;

	/** Number of chains that have not come to an end. */
	private int _chains;

	private long _nanos;

	private OperationResult _result = OperationResult.SUCCESS;

	/** Whether nothing is counted (any more). */
	private boolean _closed;

	private CommandRun(Operation operation) {
		_operation = operation;
	}

	/**
	 * Runs a command and measures it.
	 *
	 * @param operation
	 *        The metrics of the command.
	 */
	static void measure(Supplier<Operation> operation, Runnable command) {
		new CommandRun(operation.get()).part(command);
	}

	/**
	 * The run the current thread is computing for, <code>null</code> outside a command.
	 */
	static CommandRun current() {
		return CURRENT.get();
	}

	/**
	 * Notes a failure that is handled without ending the command, e.g. one of several uploaded files cannot be
	 * processed.
	 */
	static void noteFailure(Throwable failure) {
		CommandRun current = current();
		if (current != null) {
			current.failed(failure);
		}
	}

	/**
	 * Computes a part of the command.
	 */
	void part(Runnable part) {
		CommandRun outer = current();
		if (outer == this) {
			part.run();
			return;
		}

		synchronized (this) {
			_parts++;
		}
		Runnable stop = _operation.start();
		long start = System.nanoTime();
		CURRENT.set(this);
		try {
			part.run();
		} catch (RuntimeException | Error ex) {
			failed(ex);
			throw ex;
		} finally {
			if (outer == null) {
				CURRENT.remove();
			} else {
				CURRENT.set(outer);
			}
			long nanos = System.nanoTime() - start;
			stop.run();
			partDone(nanos);
		}
	}

	private synchronized void partDone(long nanos) {
		_nanos += nanos;
		_parts--;
		if (_parts == 0 && _chains == 0 && !_closed) {
			_closed = true;
			_operation.record(_nanos, _result);
		}
	}

	/**
	 * Notes that the command consists of a further chain of actions, which can be held.
	 *
	 * @see #chainEnded()
	 */
	synchronized void chainStarted() {
		_chains++;
	}

	/**
	 * Notes the end of a chain, called by a {@link #part(Runnable) part} of the command.
	 */
	synchronized void chainEnded() {
		_chains--;
	}

	synchronized void failed(Throwable failure) {
		_result = _result.and(ActionMetrics.resultOf(failure));
	}

	/**
	 * Does not count this run, because its work is measured as a run of its own.
	 */
	synchronized void dismiss() {
		_closed = true;
	}

}
