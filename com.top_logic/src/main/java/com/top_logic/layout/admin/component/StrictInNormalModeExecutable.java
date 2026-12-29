/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.admin.component;

import java.util.List;
import java.util.Map;

import com.top_logic.tool.execution.CombinedExecutabilityCheck;
import com.top_logic.tool.execution.ExecutabilityCheck;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * The {@link StrictInNormalModeExecutable} is executable when the system is not in maintenance mode
 * and is not about to enter maintenance mode.
 *
 * @author <a href="mailto:CBR@top-logic.com">CBR</a>
 */
public final class StrictInNormalModeExecutable implements ExecutabilityCheck {

    /** Singleton {@link StrictInNormalModeExecutable} instance. */
    public static final StrictInNormalModeExecutable INSTANCE = new StrictInNormalModeExecutable();

	/** Negation of {@link #INSTANCE}. */
	public static final ExecutabilityCheck NEGATED_INSTANCE =
		(context, model, arguments) -> INSTANCE.isExecutable(context, model, arguments).isExecutable()
			? ExecutableState.NOT_EXEC_HIDDEN
			: ExecutableState.EXECUTABLE;

	private static final ExecutabilityCheck EXEC_RULE = CombinedExecutabilityCheck.combine(List.of(
		InMaintenanceWindowExecutable.NEGATED_INSTANCE,
		AboutToEnterMaintenanceWindowExecutable.NEGATED_INSTANCE));

    @Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		return EXEC_RULE.isExecutable(context, model, someValues);
    }

}
