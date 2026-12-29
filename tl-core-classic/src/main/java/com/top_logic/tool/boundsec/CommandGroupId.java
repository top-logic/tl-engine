/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec;

import com.top_logic.basic.config.script.ScriptArgumentConversion;
import com.top_logic.basic.config.script.ScriptArgumentConverter;

/**
 * {@link ScriptArgumentConverter} passing a {@link BoundCommandGroup} to a script as its
 * {@link BoundCommandGroup#getID() identifier}.
 *
 * @see ScriptArgumentConversion
 */
public final class CommandGroupId implements ScriptArgumentConverter {

	/** Singleton {@link CommandGroupId} instance. */
	public static final CommandGroupId INSTANCE = new CommandGroupId();

	private CommandGroupId() {
		// Singleton constructor.
	}

	@Override
	public Object toScript(Object javaValue) {
		return javaValue instanceof BoundCommandGroup group ? group.getID() : javaValue;
	}

}
