/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.util.InvisibleCharacters;

/**
 * TL-Script functions preparing texts for their display.
 */
@ScriptPrefix("text")
public class TextFunctions extends TLScriptFunctions {

	/**
	 * Replaces each invisible character of a text by its code.
	 *
	 * <p>
	 * A character that turns the writing direction, has no width or is a control character shows as its
	 * code, for example <code>U+202E</code>. So a text that comes from outside the application cannot
	 * hide something or pretend to be another text where it is displayed. Line breaks, tabs, letters of
	 * all scripts and emojis remain unchanged.
	 * </p>
	 *
	 * @param text
	 *        The text to display.
	 * @return The text with the codes, or <code>null</code> if no text is given.
	 */
	@Label("Name the invisible characters of a text")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String nameInvisibleCharacters(@Mandatory String text) {
		return InvisibleCharacters.name(text);
	}

}
