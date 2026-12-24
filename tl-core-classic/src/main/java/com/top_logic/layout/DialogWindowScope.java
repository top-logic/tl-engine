/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import java.util.List;

import com.top_logic.layout.structure.DialogModel;
import com.top_logic.layout.structure.DialogWindowControl;
import com.top_logic.layout.structure.PopupDialogControl;
import com.top_logic.layout.structure.PopupDialogModel;
import com.top_logic.mig.html.layout.DialogSupport;
import com.top_logic.mig.html.layout.LayoutComponent;

/**
 * {@link WindowScope} that displays {@link DialogWindowControl dialogs} and
 * {@link PopupDialogControl popups}.
 */
public interface DialogWindowScope extends WindowScope {

	/**
	 * The given window as {@link DialogWindowScope}.
	 * 
	 * <p>
	 * Every window displaying a {@link LayoutComponent} is a {@link DialogWindowScope}.
	 * </p>
	 * 
	 * @param window
	 *        The window to display a dialog in, may be <code>null</code>.
	 */
	static DialogWindowScope of(WindowScope window) {
		return (DialogWindowScope) window;
	}

	/**
	 * Unmodifiable {@link List} of {@link DialogWindowControl}s which are
	 * currently logically open.
	 * 
	 * <p>
	 * Dialogs in the returned list are either currently visible at the GUI and
	 * not being closed in this command, or being
	 * {@link #openDialog(DialogWindowControl) opened} within the current
	 * command. Dialogs that were visible at the GUI before the current command,
	 * and programmatically closed are no longer in the list. The top-most open
	 * dialog is the last element of the returned list. At position 0 there is
	 * the first opened dialog.
	 * </p>
	 */
	public List<DialogWindowControl> getDialogs();

	/**
	 * Unmodifiable {@link List} of {@link PopupDialogControl}s which are
	 * currently logically open.
	 * 
	 * <p>
	 * Dialogs in the returned list are either currently visible at the GUI and
	 * not being closed in this command, or being
	 * {@link #openPopupDialog(PopupDialogControl) opened} within the current
	 * command. Dialogs that were visible at the GUI before the current command,
	 * and programmatically closed are no longer in the list. The top-most open
	 * dialog is the last element of the returned list. At position 0 there is
	 * the first opened dialog.
	 * </p>
	 */
	public List<PopupDialogControl> getPopupDialogs();

	/**
	 * Returns the active dialog or null, if there is no dialog.
	 */
	public DialogWindowControl getActiveDialog();

	/**
	 * Returns the active popup dialog or null, if there is no dialog.
	 */
	public PopupDialogControl getActivePopupDialog();

	/**
	 * This method registers and opens a new dialog. The control for
	 * <code>aDialog</code> is <code>not</code> in the list returned by
	 * {@link #getDialogs()}.
	 * 
	 * @param aDialog
	 *        a dialog to open. must not be <code>null</code>.
	 * 
	 * @see DialogModel#getCloseAction()
	 * @see DialogModel#isClosed()
	 */
	public void openDialog(DialogWindowControl aDialog);

	/**
	 * This method registers and opens a new popup dialog. The control for
	 * <code>aPopupDialog</code> is <code>not</code> in the list returned by
	 * {@link #getDialogs()}.
	 * 
	 * @param aPopupDialog
	 *        a popup dialog to open. must not be <code>null</code>.
	 * 
	 * @see PopupDialogModel#isClosed()
	 */
	public void openPopupDialog(PopupDialogControl aPopupDialog);

	/**
	 * {@link DialogSupport} for opening {@link LayoutComponent#getDialogs() dialogs} of
	 * {@link LayoutComponent}s.
	 */
	DialogSupport getDialogSupport();

}
