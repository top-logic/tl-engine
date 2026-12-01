/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import com.top_logic.layout.basic.ThemeImage;

/**
 * A page of a menu, shown in place of the first level of the menu when the user opens it.
 *
 * <p>
 * The {@link ContextMenuContribution}s that belong to the same page share one {@link MenuPage}
 * instance: the {@link ContextMenuOpener} groups them by identity, so two pages with the same
 * {@link #label() title} stay two pages.
 * </p>
 */
public final class MenuPage {

	private final String _label;

	private final ThemeImage _image;

	/**
	 * Creates a {@link MenuPage} without icon.
	 *
	 * @param label
	 *        The title of the page, already resolved for the session the menu is built for.
	 */
	public MenuPage(String label) {
		this(label, null);
	}

	/**
	 * Creates a {@link MenuPage}.
	 *
	 * @param label
	 *        The title of the page, already resolved for the session the menu is built for.
	 * @param image
	 *        The icon of the row that opens the page, or {@code null} for none.
	 */
	public MenuPage(String label, ThemeImage image) {
		_label = label;
		_image = image;
	}

	/**
	 * The title of the page, shown on the row that opens it.
	 */
	public String label() {
		return _label;
	}

	/**
	 * The icon of the row that opens the page, or {@code null} for none.
	 */
	public ThemeImage image() {
		return _image;
	}

}
