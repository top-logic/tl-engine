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
 */
public final class CollapseForwarder {

	private CollapseContainer _container;

	private boolean _shownAlone;

	/**
	 * Implements {@link CollapsibleChild#setCollapseContainer(CollapseContainer)}.
	 *
	 * @param content
	 *        The content currently shown, {@code null} for none.
	 */
	public void setCollapseContainer(CollapseContainer container, ReactControl content) {
		_container = container;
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
	 * The place is open afterwards: neither a collapsed content nor one shown in a browser window of
	 * its own nor one that asked for a size leaves its mark on the content that follows.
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
		open();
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
				collapsible.setCollapseContainer(_container);
			}
		} else if (_container != null && content != null) {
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
