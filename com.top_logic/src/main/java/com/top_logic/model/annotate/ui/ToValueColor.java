/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.ui;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.model.TLClassifier;

/**
 * {@link ValueConverter} converting a script value to a {@link ValueColor}.
 *
 * <p>
 * A {@link TLClassifier} stands for the color of its {@link TLColor} annotation. A string names a
 * {@link ValueColor} by its {@link ValueColor#getExternalName() external name}, a string that is
 * no such name stands for no color. Any other value, including <code>null</code>, stands for no
 * color.
 * </p>
 *
 * @see ScriptConversion
 * @see ValueColorProvider#colorOf(Object)
 */
public final class ToValueColor implements ValueConverter {

	/** Singleton {@link ToValueColor} instance. */
	public static final ToValueColor INSTANCE = new ToValueColor();

	private ToValueColor() {
		// Singleton constructor.
	}

	@Override
	public ValueColor fromScript(Object scriptValue) {
		if (scriptValue instanceof TLClassifier) {
			return AnnotationValueColorProvider.INSTANCE.colorOf(scriptValue);
		}
		if (scriptValue instanceof String name) {
			return ValueColor.byExternalName(name);
		}
		return null;
	}

}
