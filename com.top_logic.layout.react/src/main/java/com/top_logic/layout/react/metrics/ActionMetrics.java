/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.metrics;

import com.top_logic.layout.react.control.ReactCommandTarget;
import com.top_logic.layout.react.control.ScriptingControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.util.metrics.OperationMetrics;
import com.top_logic.util.metrics.OperationResult;

/**
 * Metrics of the actions users perform at controls, e.g. clicking a button or sorting a table.
 *
 * <p>
 * An action is identified by the class of the control and its name.
 * </p>
 */
public class ActionMetrics {

	/** Metric with the number and the duration of the actions, split by their {@link OperationResult}. */
	public static final String ACTIONS = "tl.actions";

	/** Tag with the class of the control without its package. */
	public static final String CONTROL_TAG = "control";

	/** Tag with the name of the action. */
	public static final String ACTION_TAG = "action";

	/** Value of the {@link #ACTION_TAG} for the upload of files. */
	private static final String UPLOAD = "upload";

	/** More than all actions of all controls. */
	private static final int LIMIT = 5000;

	private static final OperationMetrics METRICS = new OperationMetrics(
		ACTIONS, "Computing time of the actions performed at controls.", null, null, LIMIT, CONTROL_TAG, ACTION_TAG);

	/**
	 * Counts an action sent by a browser.
	 *
	 * <p>
	 * The name is chosen by the sender. An action the control does not know is not counted. Otherwise, a sender
	 * could create any number of metrics.
	 * </p>
	 *
	 * @param nanos
	 *        The duration of the action.
	 * @param failure
	 *        What the control has thrown, <code>null</code> for a successful action.
	 */
	public static void record(ReactCommandTarget control, String action, long nanos, Throwable failure) {
		if (control instanceof ScriptingControl known && known.commandNames().contains(action)) {
			count(control, action, nanos, failure);
		}
	}

	/**
	 * Counts the processing of uploaded files.
	 *
	 * @see #record(ReactCommandTarget, String, long, Throwable)
	 */
	public static void recordUpload(ReactCommandTarget control, long nanos, Throwable failure) {
		count(control, UPLOAD, nanos, failure);
	}

	private static void count(ReactCommandTarget control, String action, long nanos, Throwable failure) {
		String controlClass = control.getClass().getName();
		String controlName = controlClass.substring(controlClass.lastIndexOf('.') + 1);
		METRICS.operation(controlName, action).record(nanos, resultOf(failure));
	}

	/**
	 * The result of an operation that ended with the given exception.
	 *
	 * <p>
	 * Besides a refusal by the application, a {@link ChannelVetoException} is no error either: the user is asked about
	 * unsaved changes.
	 * </p>
	 *
	 * @param failure
	 *        <code>null</code> for an operation without an exception.
	 */
	public static OperationResult resultOf(Throwable failure) {
		return failure instanceof ChannelVetoException ? OperationResult.REJECTED : OperationResult.of(failure);
	}

}
