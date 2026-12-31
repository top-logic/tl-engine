/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.overlay.DialogHandle;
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

	private final DialogSize _size;

	private DialogHandle _handle;

	private boolean _closed;

	private final List<Runnable> _whenClosed = new ArrayList<>();

	/**
	 * Creates a {@link DialogScope}.
	 *
	 * @param size
	 *        See {@link #size()}.
	 */
	public DialogScope(DialogSize size) {
		_size = size;
	}

	/**
	 * The size the opener of the dialog gives its window.
	 */
	public DialogSize size() {
		return _size;
	}

	/**
	 * The handle of the dialog, {@code null} while it is not opened yet, or when it could not be
	 * opened.
	 */
	public synchronized DialogHandle handle() {
		return _handle;
	}

	/**
	 * Records that the dialog has been opened.
	 *
	 * @param content
	 *        The content of the dialog, disposed when the dialog is gone.
	 */
	public void opened(ReactControl content, DialogHandle handle) {
		synchronized (this) {
			_handle = handle;
		}
		content.addCleanupAction(this::closed);
	}

	/**
	 * Runs the given action once, as soon as the dialog is no longer displayed, at once if it is not.
	 */
	public void whenClosed(Runnable action) {
		synchronized (this) {
			if (_handle != null && !_closed) {
				_whenClosed.add(action);
				return;
			}
		}
		action.run();
	}

	/**
	 * Reports that the opened dialog is gone, whichever way it was left. An action that fails does not
	 * keep the others from being run, see {@link TeardownScope}.
	 */
	private void closed() {
		List<Runnable> actions;
		synchronized (this) {
			_closed = true;
			actions = List.copyOf(_whenClosed);
			_whenClosed.clear();
		}
		TeardownScope.run(() -> actions.forEach(TeardownScope::run));
	}

	/**
	 * Whether the dialog was displayed and is closed by now, e.g. because a command of it led the
	 * user to a place in the page.
	 */
	public synchronized boolean isClosed() {
		return _closed;
	}
}
