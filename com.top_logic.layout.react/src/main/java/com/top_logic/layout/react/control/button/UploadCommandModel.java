/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.button;

import java.util.List;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * A {@link CommandModel} for a button that triggers a client-side file picker and processes the
 * selected file(s) directly, instead of dispatching a server command on click.
 *
 * <p>
 * Rendered by a {@link ReactUploadButtonControl}: clicking the button opens the native file chooser;
 * on selection the files are uploaded and handed to {@link #upload(ReactContext, List)}, which
 * runs the configured behavior once per file.
 * </p>
 */
public interface UploadCommandModel extends CommandModel {

	/**
	 * The file types the command accepts (e.g. {@code "image/*,.pdf"}), or {@code null}/{@code "*"}
	 * for no restriction.
	 *
	 * <p>
	 * The file chooser offers files of these types. Since the user can select others there
	 * nevertheless, {@link #uploadFiles(ReactContext, List)} refuses a file of another type, see
	 * {@link UploadSupport#checkAccepted(String, BinaryData)}.
	 * </p>
	 */
	String getAccept();

	/**
	 * Whether several files can be uploaded at once.
	 *
	 * <p>
	 * If not, the file chooser allows selecting a single file only, and
	 * {@link #uploadFiles(ReactContext, List)} refuses several files as a whole.
	 * </p>
	 */
	boolean isMultiple();

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The command needs the files the user picks: the button is a
	 * {@link ReactUploadButtonControl}, which opens the file chooser on click and hands the selected
	 * files to {@link #upload(ReactContext, List)}.
	 * </p>
	 */
	@Override
	default ReactButtonControl createButton(ReactContext context) {
		return new ReactUploadButtonControl(context, this);
	}

	/**
	 * Processes the uploaded files, if the command is executable.
	 *
	 * <p>
	 * The upload counterpart of {@link #executeCommand(ReactContext)}: the command's
	 * {@link #getExecutableState() state} decides, and a command that is not executable processes
	 * nothing and throws the {@link CommandErrors#notExecutable(ExecutableState) refusal} carrying
	 * that state.
	 * </p>
	 *
	 * @param context
	 *        The view context the upload button was created in.
	 * @param files
	 *        The uploaded files (never empty).
	 * @throws TopLogicException
	 *         If the command is not executable or processing the files fails in a way the user can
	 *         act on.
	 */
	default void upload(ReactContext context, List<BinaryData> files) {
		ExecutableState state = getExecutableState();
		if (!state.isExecutable()) {
			throw CommandErrors.notExecutable(state);
		}
		uploadFiles(context, files);
	}

	/**
	 * Processes the uploaded files, in client-selection order.
	 *
	 * <p>
	 * Called by {@link #upload(ReactContext, List)} after the command has been found executable; an
	 * upload button hands its files to {@link #upload(ReactContext, List)}, never to this method.
	 * </p>
	 *
	 * <p>
	 * The implementation enforces {@link #getAccept()} and {@link #isMultiple()}, so that they hold
	 * for the files of every trigger.
	 * </p>
	 *
	 * @param context
	 *        The view context the upload button was created in (provides channels and the dialog
	 *        manager for any confirmation step).
	 * @param files
	 *        The uploaded files (never empty).
	 * @throws TopLogicException
	 *         If processing the files fails in a way the user can act on.
	 */
	void uploadFiles(ReactContext context, List<BinaryData> files);
}
