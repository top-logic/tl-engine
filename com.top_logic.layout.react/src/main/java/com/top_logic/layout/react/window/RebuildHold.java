/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.window;

import java.util.List;

import com.top_logic.layout.react.control.TeardownScope;

/**
 * Keeps a window from being built anew while it shows work that would be lost with its page: the
 * progress of a job, and the message telling how the job ended.
 *
 * <p>
 * Only a rebuild that {@link WindowEntry#requestRebuildKeepingUnsaved() keeps what the window holds}
 * waits. The window is told to reload once the last hold on it is {@link #release() released}. A
 * reload by the user meanwhile renders the page again as it is as long as the work
 * {@link #workEnded() runs}, and builds it anew afterwards.
 * </p>
 *
 * @see ReactWindowRegistry#holdRebuild(String)
 */
public final class RebuildHold {

	private final List<WindowEntry> _windows;

	private volatile boolean _running = true;

	/**
	 * Creates a {@link RebuildHold}.
	 *
	 * @param windows
	 *        The windows that wait.
	 */
	RebuildHold(List<WindowEntry> windows) {
		_windows = windows;
		for (WindowEntry window : windows) {
			window.addHold(this);
		}
	}

	/**
	 * Whether the work is still running, as opposed to only its message being shown.
	 */
	boolean isRunning() {
		return _running;
	}

	/**
	 * Reports that the work has ended, while the window still shows its message.
	 */
	public void workEnded() {
		_running = false;
	}

	/**
	 * Lets the windows be built anew. Has no effect when called again.
	 *
	 * <p>
	 * A window whose rebuild fails to start does not keep the others waiting, see {@link TeardownScope}.
	 * </p>
	 */
	public void release() {
		_running = false;
		TeardownScope.run(() -> {
			for (WindowEntry window : _windows) {
				TeardownScope.run(() -> window.removeHold(this));
			}
		});
	}

}
