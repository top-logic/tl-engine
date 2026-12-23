/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.button;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.messagebox.I18NConstants;
import com.top_logic.layout.messagebox.Icons;

/**
 * Type of a generic dialog button defining its standard label and icon.
 *
 * @see MessageButtons
 */
public enum MessageButtonType {

	/** Ok button. */
	OK,

	/** Yes button. */
	YES,

	/** Continue button. */
	CONTINUE,

	/** Cancel button. */
	CANCEL,

	/** No button. */
	NO,

	/** Close button. */
	CLOSE;

	/**
	 * The label of a button of this type.
	 */
	public ResKey getButtonLabelKey() {
		return switch (this) {
			case OK -> I18NConstants.BUTTON_OK_LABEL;
			case YES -> I18NConstants.BUTTON_YES_LABEL;
			case CONTINUE -> I18NConstants.BUTTON_CONTINUE_LABEL;
			case CANCEL -> I18NConstants.BUTTON_CANCEL_LABEL;
			case NO -> I18NConstants.BUTTON_NO_LABEL;
			case CLOSE -> I18NConstants.BUTTON_CLOSE_LABEL;
		};
	}

	/**
	 * The icon of a button of this type.
	 *
	 * @implNote Looked up on each access, since the constants of {@link Icons} are assigned only when
	 *           the theme icons are initialized.
	 */
	public ThemeImage getButtonImage() {
		return switch (this) {
			case OK -> Icons.BUTTON_OK_IMAGE;
			case YES -> Icons.BUTTON_YES_IMAGE;
			case CONTINUE -> Icons.BUTTON_CONTINUE_IMAGE;
			case CANCEL -> Icons.BUTTON_CANCEL_IMAGE;
			case NO -> Icons.BUTTON_NO_IMAGE;
			case CLOSE -> Icons.BUTTON_CLOSE_IMAGE;
		};
	}

}
