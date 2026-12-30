/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An execution on trial: what it writes to the database is rolled back afterwards, and what it would
 * do outside the database is not done, but recorded.
 *
 * <p>
 * Whoever starts the dry run binds it to the executing thread with {@link #bind(DryRun)}, opens the
 * transaction the execution works in, and rolls that transaction back. The dry run itself knows
 * nothing about transactions: sending a mail needs none.
 * </p>
 *
 * <p>
 * Code with an effect that a rollback does not take back - sending a mail, calling another system,
 * writing a file, starting a thread - asks for the dry run and {@link #skip(String) records} the
 * operation instead of performing it:
 * </p>
 *
 * <pre>
 * DryRun dryRun = DryRun.current();
 * if (dryRun != null) {
 * 	dryRun.skip("notifyWarehouse");
 * 	return;
 * }
 * </pre>
 *
 * <p>
 * A function of TL-Script does this by itself. Java code called in a dry run, for example a handler
 * of the model, has to ask. Work that is only registered for the time after the commit needs no
 * check: a dry run does not commit.
 * </p>
 *
 * <p>
 * The binding is a {@link ThreadLocalBinding}, so a {@link BindingSnapshot} carries it onto worker
 * threads. A thread that is started otherwise does not know the dry run: ask before starting it.
 * </p>
 *
 * <p>
 * Thread-safe: the record is synchronized on the dry run.
 * </p>
 */
public final class DryRun {

	private static final ThreadLocalBinding<DryRun> CURRENT = new ThreadLocalBinding<>();

	/** Bound to {@link Boolean#TRUE}, while no arguments are recorded. */
	private static final ThreadLocalBinding<Boolean> ARGUMENTS_HIDDEN = new ThreadLocalBinding<>();

	/** Guarded by {@code this}. */
	private final List<SkippedCall> _skippedCalls = new ArrayList<>();

	/**
	 * Creates a {@link DryRun} without skipped calls.
	 */
	public DryRun() {
		super();
	}

	/**
	 * The dry run the current thread executes, or {@code null} if effects outside the database are
	 * to be performed.
	 *
	 * @see #bind(DryRun)
	 */
	public static DryRun current() {
		return CURRENT.get();
	}

	/**
	 * Binds the given dry run to the current thread.
	 *
	 * @param dryRun
	 *        The dry run to bind; {@code null} binds none.
	 * @return A handle whose {@link ThreadLocalBinding.Handle#close() close()} restores the dry run
	 *         bound before (or its absence).
	 */
	public static ThreadLocalBinding<DryRun>.Handle bind(DryRun dryRun) {
		return CURRENT.bind(dryRun);
	}

	/**
	 * Lets {@link #skip(String, List)} drop the arguments on the current thread.
	 *
	 * <p>
	 * To be bound while code runs that the system passes values to independent of the rights of the
	 * user, for example the handlers of the model with the old and the new value of a change.
	 * </p>
	 *
	 * @return A handle whose {@link ThreadLocalBinding.Handle#close() close()} ends the effect.
	 */
	public static ThreadLocalBinding<Boolean>.Handle hideArguments() {
		return ARGUMENTS_HIDDEN.bind(Boolean.TRUE);
	}

	/**
	 * Records an operation that is not performed, without its arguments.
	 *
	 * @param operation
	 *        See {@link SkippedCall#operation()}.
	 */
	public void skip(String operation) {
		add(new SkippedCall(operation, false, Collections.emptyList()));
	}

	/**
	 * Records an operation that is not performed, with its arguments.
	 *
	 * <p>
	 * The arguments are meant to be shown to the user who started the dry run. Use this method only
	 * for values that were computed with the rights of that user, otherwise {@link #skip(String)}.
	 * While the arguments are {@link #hideArguments() hidden}, they are not recorded.
	 * </p>
	 *
	 * @param operation
	 *        See {@link SkippedCall#operation()}.
	 * @param arguments
	 *        See {@link SkippedCall#arguments()}. The list is copied.
	 */
	public void skip(String operation, List<?> arguments) {
		if (ARGUMENTS_HIDDEN.get() != null) {
			skip(operation);
			return;
		}
		add(new SkippedCall(operation, true, Collections.unmodifiableList(new ArrayList<>(arguments))));
	}

	private synchronized void add(SkippedCall call) {
		_skippedCalls.add(call);
	}

	/**
	 * The operations that were not performed so far, in the order in which they were called.
	 */
	public synchronized List<SkippedCall> getSkippedCalls() {
		return List.copyOf(_skippedCalls);
	}

	/**
	 * An operation that was not performed, because its effect lies outside the database.
	 *
	 * @param operation
	 *        The name of the operation, for a TL-Script function the name used in the script.
	 * @param hasArguments
	 *        Whether the {@link #arguments()} are known. They are not for an operation called with
	 *        values that the user who started the dry run may not be allowed to see.
	 * @param arguments
	 *        The values the operation was called with, each may be {@code null}. Empty, if they are
	 *        not {@link #hasArguments() known}.
	 */
	public record SkippedCall(String operation, boolean hasArguments, List<Object> arguments) {
		// Pure data.
	}

}
