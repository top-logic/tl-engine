/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import com.top_logic.layout.view.channel.ChannelRef;

/**
 * The failure of {@link ViewContext#resolveChannel(ChannelRef)} for a reference naming no channel:
 * a mistake in the text of the view, whatever values the view is built with.
 */
public class UnknownChannelException extends IllegalArgumentException {

	/**
	 * Creates an {@link UnknownChannelException}.
	 *
	 * @param message
	 *        Names the missing channel and the ones there are.
	 */
	public UnknownChannelException(String message) {
		super(message);
	}

}
