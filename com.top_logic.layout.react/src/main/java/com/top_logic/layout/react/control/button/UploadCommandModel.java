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
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * A {@link CommandModel} that processes files the user picks in the file chooser of the browser.
 *
 * <p>
 * The button of the command is a {@link ReactUploadButtonControl}: clicking it opens the file chooser;
 * on selection the files are uploaded and handed to {@link #upload(ReactContext, List)}, which
 * runs the configured behavior once per file.
 * </p>
 *
 * <p>
 * Every other trigger - an entry of a menu, a tile, an item of a sidebar - executes the command like
 * any other: {@link #perform(ReactContext) performing} it {@link FileRequest asks the user for the
 * files}, which are handed to {@link #upload(ReactContext, List, Runnable)}. A trigger passes the
 * {@link FileChooserDisplay#of(CommandModel) description of the file chooser} to its client component,
 * so that it opens as part of the user's gesture.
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
	 * Whether the command also takes files dropped from outside the browser on the surface carrying
	 * the command: the panel, window or list around its button, otherwise the button itself.
	 *
	 * <p>
	 * Dropped files are handed to {@link #upload(ReactContext, List, Runnable)}, like those picked by
	 * the button.
	 * </p>
	 *
	 * @see com.top_logic.layout.react.control.dnd.FileDropSurface
	 */
	default boolean isDrop() {
		return false;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Asks the user for the files and {@link #upload(ReactContext, List, Runnable) uploads} those
	 * picked, if the command is still executable then.
	 * </p>
	 */
	@Override
	default void perform(ReactContext context) {
		FileRequest.open(context, FileChooserDisplay.of(this),
			(files, onSettled) -> upload(context, files, onSettled));
	}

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
		upload(context, files, () -> {
			// Nothing to follow.
		});
	}

	/**
	 * Processes the uploaded files as {@link #upload(ReactContext, List)}, and runs the given
	 * follow-up once the last file is settled.
	 *
	 * @param onSettled
	 *        Runs once each file is processed, abandoned by the user, or reported as failed. Not run
	 *        if the upload is refused with an exception.
	 */
	default void upload(ReactContext context, List<BinaryData> files, Runnable onSettled) {
		ExecutableState state = getExecutableState();
		if (!state.isExecutable()) {
			throw CommandErrors.notExecutable(state);
		}
		uploadFiles(context, files, onSettled);
	}

	/**
	 * Processes the uploaded files as {@link #uploadFiles(ReactContext, List)}, and runs the given
	 * follow-up once the last file is settled.
	 *
	 * <p>
	 * By default, the follow-up runs right after {@link #uploadFiles(ReactContext, List)}. A command
	 * that asks the user while processing a file runs it later.
	 * </p>
	 *
	 * @param onSettled
	 *        See {@link #upload(ReactContext, List, Runnable)}.
	 */
	default void uploadFiles(ReactContext context, List<BinaryData> files, Runnable onSettled) {
		uploadFiles(context, files);
		onSettled.run();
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
