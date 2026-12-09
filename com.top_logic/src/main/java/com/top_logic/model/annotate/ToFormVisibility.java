/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate;

import java.util.Arrays;
import java.util.stream.Collectors;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ValueConverter} converting a script value to the {@link FormVisibility} of a form field.
 *
 * <ul>
 * <li><code>null</code> is {@link FormVisibility#DEFAULT}.</li>
 * <li><code>true</code> is {@link FormVisibility#EDITABLE}, <code>false</code> is
 * {@link FormVisibility#HIDDEN}.</li>
 * <li>A text is the {@link FormVisibility#getExternalName() name} of the mode, ignoring case.</li>
 * <li>A {@link FormVisibility} is used as it is.</li>
 * <li>Every other value is an error listing the valid modes.</li>
 * </ul>
 *
 * @see ScriptConversion
 * @see ModeSelector#getMode(com.top_logic.model.TLObject, com.top_logic.model.TLStructuredTypePart,
 *      boolean)
 */
public final class ToFormVisibility implements ValueConverter {

	/** Singleton {@link ToFormVisibility} instance. */
	public static final ToFormVisibility INSTANCE = new ToFormVisibility();

	private ToFormVisibility() {
		// Singleton constructor.
	}

	@Override
	public FormVisibility fromScript(Object scriptValue) {
		if (scriptValue == null) {
			return FormVisibility.DEFAULT;
		}
		if (scriptValue instanceof FormVisibility visibility) {
			return visibility;
		}
		if (scriptValue instanceof Boolean) {
			return ((Boolean) scriptValue).booleanValue() ? FormVisibility.EDITABLE : FormVisibility.HIDDEN;
		}
		if (scriptValue instanceof String) {
			try {
				return FormVisibility.fromExternalName(((String) scriptValue).toLowerCase());
			} catch (IllegalArgumentException ex) {
				// Problem reported below.
			}
		}
		throw new TopLogicException(I18NConstants.ERROR_MODE__VALUE_OPTIONS.fill(scriptValue,
			Arrays.stream(FormVisibility.values()).map(FormVisibility::getExternalName)
				.collect(Collectors.joining(", "))));
	}

}
