/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form;

import com.top_logic.basic.listener.EventType.Bubble;
import com.top_logic.basic.listener.PropertyListener;

/**
 * {@link PropertyListener} for {@link FormField#isValueInherited()}.
 */
public interface ValueInheritedListener extends PropertyListener {

	/**
	 * Informs this listener that the value of a field has become an inherited one, or a value of its
	 * own.
	 *
	 * @param sender
	 *        The changed field.
	 * @param oldValue
	 *        Whether the value was inherited before.
	 * @param newValue
	 *        Whether the value is inherited now.
	 * @return Whether the event should bubble to containers.
	 */
	Bubble handleValueInheritedChanged(FormField sender, Boolean oldValue, Boolean newValue);

}
