/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;

/**
 * {@link ValueConverter} converting a script value to a label.
 *
 * <p>
 * The value is {@link ScriptValues#asString(Object, String) converted to a string}: a text is
 * taken literally, a number is formatted independently of the locale of the user, any other value
 * is replaced with its own label. For <code>null</code>, the label is empty.
 * </p>
 *
 * @see ScriptConversion
 * @see LabelProvider#getLabel(Object)
 */
public final class ToLabel implements ValueConverter {

	/** Singleton {@link ToLabel} instance. */
	public static final ToLabel INSTANCE = new ToLabel();

	private ToLabel() {
		// Singleton constructor.
	}

	@Override
	public String fromScript(Object scriptValue) {
		return ScriptValues.asString(scriptValue, "");
	}

}
