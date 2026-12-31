/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.view.element.WindowElement;

/**
 * The size the opener of a dialog gives the window of the dialog view.
 *
 * <p>
 * It takes the place of the size configured at the {@link WindowElement window} of the view. A size
 * the user has given the window takes precedence over both.
 * </p>
 *
 * @param width
 *        The width of the window, {@code null} for the {@link WindowElement.Config#getWidth() width
 *        configured at the window}.
 * @param height
 *        The height of the window, {@code null} for the {@link WindowElement.Config#getHeight()
 *        height configured at the window}.
 */
public record DialogSize(DisplayDimension width, DisplayDimension height) {

	/** The size configured at the window. */
	public static final DialogSize OF_WINDOW = new DialogSize(null, null);

	/**
	 * The size of the given numbers of pixels, zero standing for the size configured at the window.
	 */
	public static DialogSize ofPixels(int width, int height) {
		return new DialogSize(pixels(width), pixels(height));
	}

	private static DisplayDimension pixels(int value) {
		return value > 0 ? DisplayDimension.px(value) : null;
	}

}
