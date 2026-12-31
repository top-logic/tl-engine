/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.CollapsibleChild.CollapseContainer;

/**
 * Implementation of {@link CollapsibleChild} for a control that shows a single content, which may be
 * exchanged, and adds nothing beside it: the content takes part in the layout as if it stood in the place of
 * the control itself.
 *
 * <p>
 * The control keeps a forwarder, passes both calls of {@link CollapsibleChild} to it together with
 * its current content, and announces every exchange of the content with {@link #release(ReactControl)}
 * and {@link #handOver(ReactControl)}.
 * </p>
 *
 * <p>
 * Whether a content finds the place collapsed that the user collapsed around another one depends on
 * the control: contents that have nothing to do with each other each start in an open place, while
 * a control showing the same content again {@link #CollapseForwarder(boolean) restores} the state.
 * </p>
 */
public final class CollapseForwarder {

	private CollapseContainer _container;

	private boolean _shownAlone;

	/** @see #CollapseForwarder(boolean) */
	private final boolean _restoring;

	/** Whether the place was collapsed before it was {@link #open() opened} for another content. */
	private boolean _collapsedBefore;

	/**
	 * Creates a {@link CollapseForwarder} that opens the place whenever the content is exchanged.
	 */
	public CollapseForwarder() {
		this(false);
	}

	/**
	 * Creates a {@link CollapseForwarder}.
	 *
	 * @param restoring
	 *        Whether the place stays as the user left it when a content is {@link #release(ReactControl)
	 *        released}. It then opens only while a content is shown that cannot collapse, and is
	 *        collapsed again for the next one that can.
	 */
	public CollapseForwarder(boolean restoring) {
		_restoring = restoring;
	}

	/**
	 * Implements {@link CollapsibleChild#setCollapseContainer(CollapseContainer)}.
	 *
	 * @param content
	 *        The content currently shown, {@code null} for none.
	 */
	public void setCollapseContainer(CollapseContainer container, ReactControl content) {
		_container = container;
		_collapsedBefore = false;
		if (container != null) {
			handOver(content);
		} else if (content instanceof CollapsibleChild collapsible) {
			collapsible.setCollapseContainer(null);
		}
	}

	/**
	 * Implements {@link CollapsibleChild#setShownAlone(boolean)}.
	 *
	 * @param content
	 *        The current content, {@code null} for none.
	 */
	public void setShownAlone(boolean shownAlone, ReactControl content) {
		_shownAlone = shownAlone;
		if (content instanceof CollapsibleChild collapsible) {
			collapsible.setShownAlone(shownAlone);
		}
	}

	/**
	 * Takes the given content out of the container, because it is not shown any longer.
	 *
	 * <p>
	 * Neither a content shown in a browser window of its own nor one that asked for a size leaves its
	 * mark on the content that follows. The place is open afterwards, unless this forwarder
	 * {@link #CollapseForwarder(boolean) restores} its state.
	 * </p>
	 *
	 * @param content
	 *        The content shown so far, {@code null} for none.
	 */
	public void release(ReactControl content) {
		if (_container == null || content == null) {
			return;
		}
		if (content instanceof CollapsibleChild collapsible) {
			collapsible.setCollapseContainer(null);
		}
		if (_restoring) {
			_container.hidden(false);
			_container.releaseSize();
		} else {
			open();
		}
	}

	/**
	 * Puts the given content into the container.
	 *
	 * <p>
	 * In a collapsed place, a {@link CollapsibleChild} decides itself whether it takes this state
	 * over. Any other content could not be opened again, so the place opens for it.
	 * </p>
	 *
	 * @param content
	 *        The content to show, {@code null} for none.
	 */
	public void handOver(ReactControl content) {
		if (content instanceof CollapsibleChild collapsible) {
			collapsible.setShownAlone(_shownAlone);
			if (_container != null) {
				// The content starts in its place, not in a window of its own.
				_container.hidden(false);
				_container.releaseSize();
				if (_collapsedBefore && !_container.isCollapsed() && _container.canCollapse()) {
					// The content replaces the size by its own when it takes the state over.
					_container.collapsed(0);
				}
				boolean collapsed = _container.isCollapsed();
				collapsible.setCollapseContainer(_container);
				// A wrapper around something that cannot collapse has opened the place.
				_collapsedBefore = _restoring && collapsed && !_container.isCollapsed();
			}
		} else if (_container != null && content != null) {
			_collapsedBefore |= _restoring && _container.isCollapsed();
			open();
		}
	}

	/**
	 * Opens the place, because it shows something that cannot collapse.
	 */
	public void open() {
		if (_container == null) {
			return;
		}
		_container.hidden(false);
		_container.expanded();
		_container.releaseSize();
	}

}
