/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.security;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.tool.execution.service.CommandApprovalService;
import com.top_logic.tool.execution.service.filter.CommandOfComponent;

/**
 * Configuration of a check that identifies the checked command to the approval rules of the
 * application.
 *
 * <p>
 * An approval rule refuses operations on the objects of a type depending on their state, for all
 * commands of the application. A rule may exclude single commands by their ID.
 * </p>
 *
 * @see CommandApprovalService
 */
public interface WithCommandId extends ConfigurationItem {

	/** Configuration name for {@link #getCommandId()}. */
	String COMMAND_ID = "command-id";

	/**
	 * The ID under which the approval rules of the application know the command.
	 *
	 * <p>
	 * An approval rule refuses an operation on the objects of a type for all commands, e.g. writing
	 * a locked object. Set an ID for a command that must work nevertheless, e.g. the one removing the
	 * lock, and list the same ID in the excluded contexts of the rule:
	 * </p>
	 *
	 * <pre>
	 * &lt;excluded-contexts&gt;
	 *   &lt;command-of-component command-id="unlockPlan"/&gt;
	 * &lt;/excluded-contexts&gt;
	 * </pre>
	 *
	 * <p>
	 * Only the rules listing this ID as excluded context are skipped. All other approval rules still
	 * apply, and the access rights of the user are checked in any case. Without an ID, no exclusion
	 * by command ID applies to the command.
	 * </p>
	 *
	 * <p>
	 * The ID need not be unique. The ID of a command of the classic user interface may be used to
	 * share the exclusion configured for that command.
	 * </p>
	 *
	 * @see CommandOfComponent
	 */
	@Name(COMMAND_ID)
	@Nullable
	String getCommandId();

}
