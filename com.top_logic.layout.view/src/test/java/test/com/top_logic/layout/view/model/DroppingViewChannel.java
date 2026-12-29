/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.model;

import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * {@link DefaultViewChannel} that takes a value on its own, as an attached channel does when it
 * drops deleted objects: the value is no {@link ViewChannel#isRequested() requested} one.
 */
class DroppingViewChannel extends DefaultViewChannel {

	/**
	 * Creates a {@link DroppingViewChannel}.
	 */
	DroppingViewChannel(String name) {
		super(name);
	}

	/**
	 * Takes the given value as the channel's own, like the drop of a deleted object.
	 */
	void drop(Object value) {
		replace(value);
	}
}
