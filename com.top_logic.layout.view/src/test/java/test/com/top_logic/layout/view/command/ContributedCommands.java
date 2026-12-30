/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.view.command.CommandScope;

/**
 * Access of tests to the commands displayed elements contribute to a {@link CommandScope}.
 */
public class ContributedCommands {

	/**
	 * The command of the given name the scope currently holds, declared or contributed, {@code null}
	 * for none.
	 */
	public static CommandModel find(CommandScope scope, String name) {
		return scope.getAllCommands().stream().filter(command -> name.equals(command.getName())).findFirst()
			.orElse(null);
	}
}
