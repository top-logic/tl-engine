/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.Map;

import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * {@link ExecutabilityCheck} that always allows to execute the command.
 * 
 * @author    <a href=mailto:fsc@top-logic.com>fsc</a>
 */
public final class AlwaysExecutable implements ExecutabilityCheck {

	/** Singleton instance of {@link AlwaysExecutable}. */
	public static final ExecutabilityCheck INSTANCE = new AlwaysExecutable();
	
	@Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		return ExecutableState.EXECUTABLE;
	}

}
