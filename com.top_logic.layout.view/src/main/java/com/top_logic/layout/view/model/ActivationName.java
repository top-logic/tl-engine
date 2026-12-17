/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.layout.ItemAction;
import com.top_logic.layout.view.element.I18NConstants;
import com.top_logic.util.Resources;

/**
 * The name activating an element is offered under where the command run has no label of its own.
 *
 * @param label
 *        The text announcing the activation.
 * @param namedByContent
 *        Whether the label does not tell which element is activated, see
 *        {@link ItemAction#namedByContent()}.
 */
public record ActivationName(String label, boolean namedByContent) {

	/**
	 * The name of activating an element of the given name: "Open" followed by that name. Without
	 * one, the general "Open", which the client completes by the title the content displays.
	 *
	 * @param element
	 *        The name of the activated element, {@code null} or empty for none.
	 */
	public static ActivationName of(String element) {
		boolean unnamed = element == null || element.isEmpty();
		ResKey key = unnamed
			? I18NConstants.TABLE_ACTIVATE_ROW
			: I18NConstants.TILE_ACTIVATE__TITLE.fill(element);
		return new ActivationName(Resources.getInstance().getString(key), unnamed);
	}

}
