/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import java.util.Map;

import com.top_logic.layout.basic.ControlCommand;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * {@link CommandListener} that executes {@link ControlCommand}s.
 */
public interface ControlCommandListener extends CommandListener {

	/**
	 * Executes a {@link ControlCommand} registered under the given command name
	 * <code>commandName</code>.
	 */
	HandlerResult executeCommand(DisplayContext context, String commandName, Map<String, Object> arguments);

}
