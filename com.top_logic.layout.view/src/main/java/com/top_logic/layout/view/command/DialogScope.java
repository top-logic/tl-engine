/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.view.ViewContext;

/**
 * The dialog a region of the view is displayed in.
 *
 * <p>
 * Established by {@link OpenDialogAction} as a scope of the dialog's {@link ViewContext}, so that
 * everything built inside the dialog can address the dialog itself rather than whichever dialog
 * happens to be on top of the stack. The dialog's content is built before the dialog is opened, so
 * the {@link #handle() handle} is known only once the dialog is displayed.
 * </p>
 *
 * @see ViewContext#getScope(Class)
 */
public class DialogScope {

	private DialogHandle _handle;

	private Runnable _dismiss;

	/**
	 * The handle of the dialog, {@code null} while it is not opened yet, or when it could not be
	 * opened.
	 */
	public synchronized DialogHandle handle() {
		return _handle;
	}

	/**
	 * Records the handle of the opened dialog.
	 */
	synchronized void setHandle(DialogHandle handle) {
		_handle = handle;
	}

	/**
	 * Sets what dismissing the dialog means for its content.
	 *
	 * <p>
	 * Set by the content of the dialog that knows how it is closed - the window chrome of the
	 * dialog, for instance, which asks about unsaved input before closing. The action closes the
	 * dialog, if it is to be closed.
	 * </p>
	 *
	 * @param dismiss
	 *        The action {@link #dismiss()} runs.
	 */
	public synchronized void setDismiss(Runnable dismiss) {
		_dismiss = dismiss;
	}

	/**
	 * Dismisses the dialog the way its user does with a click on the backdrop or with Escape.
	 *
	 * <p>
	 * Runs the action its content {@link #setDismiss(Runnable) has set}. Without one, the dialog is
	 * closed with {@link DialogResult#cancelled()}.
	 * </p>
	 *
	 * @throws com.top_logic.layout.react.dirty.ChannelVetoException
	 *         If the content refuses to close because of unsaved changes.
	 */
	public void dismiss() {
		Runnable dismiss;
		DialogHandle handle;
		synchronized (this) {
			dismiss = _dismiss;
			handle = _handle;
		}
		if (dismiss != null) {
			dismiss.run();
		} else if (handle != null) {
			handle.close(DialogResult.cancelled());
		}
	}
}
