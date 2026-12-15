/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;

/**
 * A {@link ReactControl} that defines the boundary for panel maximization.
 *
 * <p>
 * Wraps a single child (the normal content tree). When a descendant {@link ReactPanelControl}
 * requests maximize, the panel covers the area of this root, above the normal content. The panel
 * stays where it is in the control tree and in the page, so that its content keeps its state - a
 * selection, a scroll position, a loaded document.
 * </p>
 *
 * <p>
 * At most one panel is maximized in a root: maximizing another one restores the one maximized
 * before.
 * </p>
 *
 * <p>
 * The React component {@code TLMaximizeRoot} receives the following state:
 * </p>
 * <ul>
 * <li>{@code child} - the content child control descriptor</li>
 * <li>{@code maximized} - whether a descendant panel is currently maximized</li>
 * </ul>
 */
public class ReactMaximizeRootControl extends ReactControl {

	private static final String REACT_MODULE = "TLMaximizeRoot";

	/** State of the content child control. */
	private static final String CHILD = "child";

	/** State whether a descendant panel is currently maximized. */
	private static final String MAXIMIZED = "maximized";

	private ReactPanelControl _maximizedPanel;

	/**
	 * Creates a new {@link ReactMaximizeRootControl} whose content is {@link #setChild(ReactControl)
	 * set} later.
	 *
	 * <p>
	 * The root exists before its content, so that the elements building the content can find it
	 * and the panels among them maximize into it.
	 * </p>
	 */
	public ReactMaximizeRootControl(ReactContext context) {
		this(context, null);
	}

	/**
	 * Creates a new {@link ReactMaximizeRootControl}.
	 *
	 * @param child
	 *        The content child control, {@code null} to {@link #setChild(ReactControl) set} it
	 *        later.
	 */
	public ReactMaximizeRootControl(ReactContext context, ReactControl child) {
		super(context, null, REACT_MODULE);

		setChild(child);
		putState(MAXIMIZED, Boolean.FALSE);
	}

	/**
	 * Sets the content child control.
	 *
	 * @param child
	 *        The normal content of the root. A control that replaces a previously set one is
	 *        disposed by the caller that built it.
	 */
	public void setChild(ReactControl child) {
		putState(CHILD, child);
	}

	/**
	 * Called by a descendant {@link ReactPanelControl} to maximize it.
	 *
	 * <p>
	 * A panel maximized before is restored.
	 * </p>
	 *
	 * @param panel
	 *        The panel to maximize.
	 */
	public void maximize(ReactPanelControl panel) {
		ReactPanelControl before = _maximizedPanel;
		_maximizedPanel = panel;
		if (before != null && before != panel) {
			before.setExpansionState(ReactPanelControl.ExpansionState.NORMALIZED);
		}
		putState(MAXIMIZED, Boolean.TRUE);
	}

	/**
	 * Called to restore normal display after maximization.
	 */
	public void normalize() {
		_maximizedPanel = null;
		putState(MAXIMIZED, Boolean.FALSE);
	}

	/**
	 * The currently maximized panel, or {@code null} if none is maximized.
	 */
	public ReactPanelControl getMaximizedPanel() {
		return _maximizedPanel;
	}

	/**
	 * Structural: the root only provides the area a panel maximizes into and is elided from the
	 * headless projection. Whether a panel is maximized is the state of that panel.
	 */
	@Override
	public boolean scriptingTransparent() {
		return true;
	}

}
