/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.upload.UploadSupport;

/**
 * Runs an action chain for each of several uploaded files, one file after the other.
 *
 * <p>
 * The next file starts only after the chain of the current one has settled - run past its last
 * action, aborted, or failed. This serializes the questions a chain asks the user, and makes each
 * file independent: aborting the chain of one file skips only that file.
 * </p>
 *
 * <p>
 * A file that is refused or whose chain fails - also after an answer of the user has continued it -
 * is reported in the window's snackbar with its name and all reasons given, see
 * {@link CommandErrors}; the remaining files are processed regardless.
 * </p>
 */
public final class UploadSequence {

	/**
	 * How a file is processed.
	 *
	 * @param actions
	 *        The action chain to run.
	 * @param arguments
	 *        The arguments the actions run with, the file among them.
	 * @param tone
	 *        The tone of the chain, {@code null} if it follows what the actions do.
	 */
	public record Processing(List<ViewAction> actions, ActionArguments arguments, ButtonTone tone) {
		// Pure data.
	}

	private final ReactContext _context;

	private final List<BinaryData> _files;

	private final Function<BinaryData, Processing> _processing;

	private final Runnable _onSettled;

	/** Index of the next file to process. */
	private int _next;

	/**
	 * The requests to go on with the next file that are not served yet. A chain that settles within
	 * the call starting it only adds a request, which the running {@link #advance()} serves, so the
	 * stack does not grow with the number of files.
	 */
	private final AtomicInteger _requests = new AtomicInteger();

	private UploadSequence(ReactContext context, List<BinaryData> files, Function<BinaryData, Processing> processing,
			Runnable onSettled) {
		_context = context;
		_files = files;
		_processing = processing;
		_onSettled = onSettled;
	}

	/**
	 * Processes the given files in their order.
	 *
	 * @param context
	 *        The context the actions run in, and where failures are reported.
	 * @param files
	 *        The uploaded files.
	 * @param processing
	 *        Decides how a file is processed, asked when the turn of the file comes. Refuses the file
	 *        by throwing a {@link com.top_logic.util.error.TopLogicException} with the reason.
	 * @param onSettled
	 *        Runs once, after the last file has settled.
	 */
	public static void run(ReactContext context, List<BinaryData> files, Function<BinaryData, Processing> processing,
			Runnable onSettled) {
		new UploadSequence(context, List.copyOf(files), processing, onSettled).advance();
	}

	private void advance() {
		if (_requests.getAndIncrement() > 0) {
			return;
		}
		do {
			if (_next < _files.size()) {
				process(_files.get(_next++));
			} else {
				_onSettled.run();
			}
		} while (_requests.decrementAndGet() > 0);
	}

	private void process(BinaryData file) {
		Processing processing;
		try {
			processing = _processing.apply(file);
		} catch (RuntimeException ex) {
			CommandRun.noteFailure(ex);
			report(file, ex);
			advance();
			return;
		}

		// An action may fail after it has continued the chain to its end.
		AtomicBoolean settled = new AtomicBoolean();
		Runnable next = () -> {
			if (settled.compareAndSet(false, true)) {
				advance();
			}
		};
		ViewActionChain.run(_context, processing.actions(), processing.arguments(), processing.tone(),
			result -> next.run(), null, failure -> {
				report(file, failure);
				next.run();
			});
	}

	private void report(BinaryData file, RuntimeException failure) {
		UploadSupport.reportFailure(_context.getErrorSink(), file, failure);
	}

}
