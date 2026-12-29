/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.scripting;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.servlet.http.Part;

import com.top_logic.basic.Logger;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.ReactCommandTarget;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.RecordedCommand;
import com.top_logic.layout.react.control.identity.ObjectIdTranslation;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.control.upload.UploadParts;

/**
 * Captures a sequence of user interactions on one window as replayable {@link ReactCommand} items.
 *
 * <p>
 * While {@link #isRecording() recording}, the React command servlet feeds each dispatched command
 * (as its typed item, addressed by a semantic {@link ReactCommand#getAddress() address}) into
 * {@link #record(ReactCommand)}. The captured list is the successor to a legacy
 * {@code ScriptingRecorder} trace: a script that {@link ScriptingSession#act(String, String,
 * java.util.Map) replays} through the same command path the browser uses.
 * </p>
 *
 * <p>
 * One recorder lives per window (on its {@code SSEUpdateQueue}). Commands run under the window's
 * request lock, so capture is single-threaded per window; the methods are nonetheless synchronized so
 * that the agent endpoint may start/stop/read concurrently with command dispatch.
 * </p>
 *
 * <p>
 * The recorder is observable: a {@link #addListener(Listener) registered} {@link Listener} is notified
 * after each {@link #start()}, {@link #stop()} and {@link #record(ReactCommand)}, so a view in another
 * window (a recorder side-window) can reflect the captured steps live. Listeners are notified outside
 * the recorder's monitor.
 * </p>
 */
public final class ScriptRecorder {

	/**
	 * Notified after the recorder's state changes (start, stop or a captured step).
	 */
	@FunctionalInterface
	public interface Listener {
		/**
		 * Called after a {@link ScriptRecorder} state change.
		 *
		 * @param recorder
		 *        The recorder that changed.
		 */
		void recorderChanged(ScriptRecorder recorder);
	}

	private boolean _recording;

	private final List<ReactCommand> _steps = new ArrayList<>();

	private final List<Listener> _listeners = new CopyOnWriteArrayList<>();

	/**
	 * Begins a fresh recording, discarding any previously captured steps.
	 */
	public void start() {
		synchronized (this) {
			_steps.clear();
			_recording = true;
		}
		fireChanged();
	}

	/**
	 * Stops recording. The captured {@link #steps()} remain available until the next {@link #start()}.
	 */
	public void stop() {
		synchronized (this) {
			_recording = false;
		}
		fireChanged();
	}

	/**
	 * Whether interactions are currently being captured.
	 */
	public synchronized boolean isRecording() {
		return _recording;
	}

	/**
	 * Appends a step if {@link #isRecording() recording}; a no-op otherwise.
	 *
	 * @param step
	 *        The step to capture.
	 */
	public void record(ReactCommand step) {
		record(step, false);
	}

	/**
	 * Captures a step if {@link #isRecording() recording}; a no-op otherwise.
	 *
	 * @param step
	 *        The step to capture.
	 * @param coalescing
	 *        When {@code true} and the previous step targets the same
	 *        {@link ReactCommand#getAddress() address} with the same {@link ReactCommand#getName()
	 *        command name}, the previous step is <em>superseded</em> by this one rather than a new step
	 *        appended — so an uninterrupted run of edits (e.g. per-keystroke field input) collapses to
	 *        a single step holding the latest arguments. The decision is the caller's; the recorder
	 *        merges purely by address and command equality and never inspects the target control.
	 */
	public void record(ReactCommand step, boolean coalescing) {
		boolean captured;
		synchronized (this) {
			captured = _recording;
			if (captured) {
				if (coalescing && supersedesLast(step)) {
					_steps.set(_steps.size() - 1, step);
				} else {
					_steps.add(step);
				}
			}
		}
		if (captured) {
			fireChanged();
		}
	}

	/**
	 * Whether the last captured step targets the same addressed control with the same command as the
	 * given step (so a coalescing capture should replace it). A {@code null} address never matches:
	 * unaddressable steps stay distinct.
	 */
	private boolean supersedesLast(ReactCommand step) {
		if (_steps.isEmpty()) {
			return false;
		}
		ReactCommand last = _steps.get(_steps.size() - 1);
		return last.getAddress() != null
			&& last.getAddress().equals(step.getAddress())
			&& last.getName() != null
			&& last.getName().equals(step.getName());
	}

	/**
	 * Captures a command the client dispatched to the given control, before it runs, if
	 * {@link #isRecording() recording}; a no-op otherwise.
	 *
	 * <p>
	 * A command the control does not {@link ReactControl#isRecordable(String) record} is skipped.
	 * Otherwise the control translates it into its replay-stable form
	 * ({@link ReactControl#recordCommand(String, Map)}), the ids in its
	 * {@link com.top_logic.layout.react.control.identity.DisplayedObjectId object id properties}
	 * are replaced by the keys of their objects and the references of other controls displaying
	 * them by the addresses of those controls (see
	 * {@link ObjectIdTranslation#idsToKeys(ReactCommand, ReactControl, com.top_logic.layout.react.control.identity.ControlReferences)}),
	 * and the step gets the control's semantic
	 * {@link ScriptingSession#addressOf(ReactControl) address} within the given window tree; a
	 * control that is not in the visible projection (e.g. a table cell sub-control) is recorded with
	 * a {@code null} address rather than failing the command.
	 * </p>
	 *
	 * @param root
	 *        The root control of the window the command was dispatched in.
	 * @param target
	 *        The control the command is dispatched to.
	 * @param command
	 *        The name of the command.
	 * @param arguments
	 *        The arguments of the command as the client sent them.
	 * @return The captured step, <code>null</code> if none was captured.
	 */
	public ReactCommand capture(ReactControl root, ReactControl target, String command, Map<String, Object> arguments) {
		if (!isRecording() || !target.isRecordable(command)) {
			// Incidental view adjustments (scroll, column resize) and chrome are not user intent.
			return null;
		}
		// Let the control rewrite session-bound arguments (e.g. option ids -> business keys) into a
		// replay-stable typed item before capture.
		RecordedCommand recorded = target.recordCommand(command, arguments);
		ScriptingSession session = ScriptingSession.forRoot(root);
		ObjectIdTranslation.idsToKeys(recorded.command(), target, session);
		recorded.command().setAddress(session.addressOf(target));
		record(recorded.command(), recorded.coalescing());
		return recorded.command();
	}

	/**
	 * Captures an upload the client sent to the given target, before it is handled, if
	 * {@link #isRecording() recording}.
	 *
	 * <p>
	 * The step holds the content of the files, see {@link UploadArguments}. Its address and the
	 * objects it names are recorded as for a {@link #capture(ReactControl, ReactControl, String, Map)
	 * command}. An upload serving a {@link FileRequest} is addressed as
	 * {@link ScriptingSession#FILE_REQUEST}.
	 * </p>
	 *
	 * <p>
	 * Files that never reach their handler - the user cancels the choice, the client or the server
	 * refuses the upload for its size or its content - are no step.
	 * </p>
	 *
	 * @param root
	 *        The root control of the window the files are uploaded in.
	 * @param target
	 *        The {@link UploadHandler} the files are sent to.
	 * @param parts
	 *        The parts of the upload.
	 * @return The parts to handle, in place of the given ones, which may be readable only once.
	 */
	public Collection<Part> captureUpload(ReactControl root, ReactCommandTarget target, Collection<Part> parts)
			throws IOException {
		if (!isRecording() || !(target instanceof UploadHandler handler)) {
			return parts;
		}
		ReactControl control = target instanceof ReactControl reactControl ? reactControl : null;
		if (control != null && !control.isRecordable(UploadArguments.COMMAND_NAME)) {
			return parts;
		}
		List<Part> result = UploadParts.rereadable(parts);
		UploadArguments step = UploadParts.toArguments(handler.uploadArgumentsType(), result);
		if (step.getFiles().isEmpty()) {
			return result;
		}
		handler.recordUpload(step);
		if (control != null) {
			ScriptingSession session = ScriptingSession.forRoot(root);
			ObjectIdTranslation.idsToKeys(step, control, session);
			step.setAddress(session.addressOf(control));
		} else if (target instanceof FileRequest) {
			step.setAddress(ScriptingSession.FILE_REQUEST);
		}
		record(step);
		return result;
	}

	/**
	 * Captures an {@link AssertCommand assertion} on the node at the given address if
	 * {@link #isRecording() recording}; a no-op otherwise.
	 *
	 * <p>
	 * The single place an assertion step is built, so that every recorder of one - the agent
	 * endpoint marking "the state here is the expected state", the UI inspector recording the state
	 * entries a user selected - captures the same step. An assertion never coalesces with its
	 * predecessor: two assertions on one address are two checks of that node, taken at two points of
	 * the script, not an edit superseding an earlier one.
	 * </p>
	 *
	 * @param address
	 *        The semantic address of the node to verify.
	 * @param expectedState
	 *        The state entries that must match on replay, a subset of the node's projected state.
	 */
	public void recordAssertion(String address, Map<String, Object> expectedState) {
		record(AssertCommand.create(address, expectedState));
	}

	/**
	 * A snapshot copy of the captured steps, in capture order.
	 */
	public synchronized List<ReactCommand> steps() {
		return new ArrayList<>(_steps);
	}

	/**
	 * Registers a {@link Listener} notified after each state change, until {@link
	 * #removeListener(Listener) removed}.
	 *
	 * @param listener
	 *        The listener to add.
	 */
	public void addListener(Listener listener) {
		_listeners.add(listener);
	}

	/**
	 * Unregisters a {@link #addListener(Listener) listener}.
	 *
	 * @param listener
	 *        The listener to remove.
	 */
	public void removeListener(Listener listener) {
		_listeners.remove(listener);
	}

	private void fireChanged() {
		for (Listener listener : _listeners) {
			try {
				listener.recorderChanged(this);
			} catch (RuntimeException ex) {
				Logger.error("Recorder listener failed.", ex, ScriptRecorder.class);
			}
		}
	}
}
