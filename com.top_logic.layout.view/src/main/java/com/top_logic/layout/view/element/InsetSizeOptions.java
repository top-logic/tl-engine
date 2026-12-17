/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.react.control.layout.ReactInsetControl.InsetSize;

/**
 * How far an element that insets its content keeps it from the border of its container.
 */
public interface InsetSizeOptions extends ConfigurationItem {

	/** Configuration name for {@link #getInsetSize()}. */
	String INSET_SIZE = "inset-size";

	/**
	 * How far inset content is kept from the container border.
	 *
	 * <p>
	 * {@code default} is the distance of the place the content stands in: wider on a page than in a
	 * panel. {@code compact} reduces the distance above and below the content, e.g. for the entries
	 * of a list; at the sides, the content still lines up with the title of a panel around it.
	 * </p>
	 */
	@Name(INSET_SIZE)
	InsetSize getInsetSize();

}
