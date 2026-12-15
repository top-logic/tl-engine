/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.instance.importer.resolver;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.layout.ScriptValues;

/**
 * {@link ValueConverter} converting a script value to the textual identifier of an object.
 *
 * <p>
 * A <code>null</code> value is the empty identifier, every other value is used as text.
 * </p>
 *
 * @see ScriptConversion
 * @see InstanceResolver#buildId(com.top_logic.model.TLObject)
 */
public final class ToGlobalId implements ValueConverter {

	/** Singleton {@link ToGlobalId} instance. */
	public static final ToGlobalId INSTANCE = new ToGlobalId();

	private ToGlobalId() {
		// Singleton constructor.
	}

	@Override
	public String fromScript(Object scriptValue) {
		return ScriptValues.asString(scriptValue, "");
	}

}
