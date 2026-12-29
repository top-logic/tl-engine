/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import com.top_logic.layout.react.ReactContext;

/**
 * Learns on which element of its content a context menu is being opened.
 *
 * <p>
 * An element offering a context menu over its content puts a sink into the
 * {@link ReactContext#getContextMenuTargetSink() context} of that content. A control displaying
 * objects - the rows of a table, the nodes of a tree - reports the object of the element the user
 * asked the menu for. The report arrives before the request to open the menu, since both travel in
 * the order the gesture passes the elements on the client: from the clicked element outwards. A menu
 * opened without a report was opened on no element.
 * </p>
 *
 * @see ContextMenuSupport The part a control displaying objects uses.
 */
@FunctionalInterface
public interface ContextMenuTargetSink {

	/**
	 * Announces what the menu about to be opened was requested on.
	 */
	void openingOn(ContextMenuTarget target);

}
