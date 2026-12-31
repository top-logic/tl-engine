/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.util.List;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;

/**
 * Service for opening and managing a stack of modal dialogs.
 *
 * <p>
 * Dialogs are stacked: opening a new dialog while one is already open places the new dialog on top.
 * Closing a dialog cascades to close all dialogs above it. A dialog that its opener marked as not
 * {@link DialogHandle#isClosable() closable} is not closed, and neither is any dialog below it.
 * </p>
 *
 * @see ReactDialogManagerControl
 */
public interface DialogManager {

	/**
	 * Opens a new dialog with the given child content.
	 *
	 * @param closeOnBackdrop
	 *        Whether clicking the backdrop dismisses the dialog.
	 * @param child
	 *        The content control to display inside the dialog overlay.
	 * @param handler
	 *        Called when the dialog is closed with a result.
	 * @return A handle that can be used to close this specific dialog.
	 */
	DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child, DialogResultHandler<Void> handler);

	/**
	 * Opens a new dialog with the given child content, whose unsaved changes are reported to the
	 * given channel.
	 *
	 * <p>
	 * The unsaved changes of all open dialogs are reported by {@link #dirtyHandlers()}, so that
	 * leaving the page the dialogs are opened on can ask about them.
	 * </p>
	 *
	 * @param closeOnBackdrop
	 *        Whether clicking the backdrop dismisses the dialog.
	 * @param child
	 *        The content control to display inside the dialog overlay.
	 * @param dirtyChannel
	 *        The channel the content of the dialog reports its unsaved changes to, {@code null} for
	 *        a dialog holding no input.
	 * @param handler
	 *        Called when the dialog is closed with a result.
	 * @return A handle that can be used to close this specific dialog.
	 */
	default DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child, DirtyChannel dirtyChannel,
			DialogResultHandler<Void> handler) {
		return openDialog(closeOnBackdrop, child, handler);
	}

	/**
	 * Opens a dialog asking the user whether an action is to be performed after all, in place of the
	 * former question the user has not answered yet.
	 *
	 * <p>
	 * One gesture of the user may consist of several actions - a double click selects before it opens
	 * -, and actions may arrive before the question about an earlier one is displayed. The user is
	 * asked about the last one only: the former question is closed with
	 * {@link DialogResult#cancelled()}. A question covered by another dialog stays, as answering it
	 * is still possible once that dialog is closed.
	 * </p>
	 *
	 * @param child
	 *        The question to display inside the dialog overlay. A click on the backdrop does not
	 *        answer it.
	 * @param handler
	 *        Called when the dialog is closed with a result.
	 * @return A handle that can be used to close this specific dialog.
	 */
	default DialogHandle openQuestion(ReactControl child, DialogResultHandler<Void> handler) {
		return openDialog(false, child, handler);
	}

	/**
	 * The handlers of the unsaved changes in all open dialogs.
	 *
	 * @return The dirty handlers reported to the {@link DirtyChannel}s the open dialogs were
	 *         {@link #openDialog(boolean, ReactControl, DirtyChannel, DialogResultHandler) opened
	 *         with}, bottom-most dialog first, each handler once.
	 */
	List<StateHandler> dirtyHandlers();

	/**
	 * Dismisses the topmost dialog the way its user does: with the close button of its window, with
	 * Escape, or with a click on its backdrop.
	 *
	 * <p>
	 * The dialog is closed with {@link DialogResult#cancelled()}. While the {@link DirtyChannel} the
	 * dialog was {@link #openDialog(boolean, ReactControl, DirtyChannel, DialogResultHandler) opened
	 * with} holds unsaved changes, a {@link ChannelVetoException} naming them is thrown instead: it
	 * leaves the dialog open and asks the user whether to save or discard the changes, closing the
	 * dialog only after the user decided to. Nothing happens while the dialog is not
	 * {@link DialogHandle#isClosable() closable}.
	 * </p>
	 *
	 * @implSpec Closes the topmost dialog with {@link DialogResult#cancelled()}, matching the
	 *           default of {@link #openDialog(boolean, ReactControl, DirtyChannel, DialogResultHandler)},
	 *           which keeps no channel to check.
	 *
	 * @throws ChannelVetoException
	 *         If the dialog holds unsaved changes.
	 */
	default void dismissTopDialog() {
		closeTopDialog(DialogResult.cancelled());
	}

	/**
	 * Closes the topmost dialog with the given result.
	 *
	 * <p>
	 * Closing nothing while that dialog is not {@link DialogHandle#isClosable() closable}.
	 * </p>
	 *
	 * @param result
	 *        The result to pass to the dialog's handler.
	 */
	void closeTopDialog(DialogResult<Void> result);

	/**
	 * Brings the given dialog to the front by closing every dialog stacked on top of it.
	 *
	 * <p>
	 * The dialogs above are closed with {@link DialogResult#cancelled()}, the given dialog stays
	 * open. Closing nothing when the dialog is already the topmost one, or when it is no longer
	 * open. Closing stops at the first dialog that is not {@link DialogHandle#isClosable()
	 * closable}, so the given dialog is displayed only if nothing above it must stay open.
	 * </p>
	 *
	 * @param dialog
	 *        Handle of the dialog to display.
	 */
	void closeDialogsAbove(DialogHandle dialog);

	/**
	 * The open dialogs, bottom-most first.
	 *
	 * @implSpec Answers with no dialogs, for a manager that does not stack them.
	 *
	 * @see CoveringDialogs
	 */
	default List<? extends DialogHandle> openDialogs() {
		return List.of();
	}

	/**
	 * Closes all open dialogs, top-down.
	 *
	 * <p>
	 * Closing stops at the first dialog that is not {@link DialogHandle#isClosable() closable}: that
	 * dialog and every dialog below it stay open.
	 * </p>
	 *
	 * @param result
	 *        The result passed to the handler of every closed dialog.
	 */
	void closeAllDialogs(DialogResult<Void> result);

}
