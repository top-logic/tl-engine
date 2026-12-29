/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.Map;

import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * This class disables commands if the model of the component is null.
 * 
 * @author    <a href=mailto:fsc@top-logic.com>fsc</a>
 */
public final class NullModelHidden implements ExecutabilityCheck {

	/** Singleton instance of {@link NullModelHidden}. */
	public static final NullModelHidden INSTANCE = new NullModelHidden();
	
	@Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		if (model == null) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		else {
			return ExecutableState.EXECUTABLE;
		}
	}

}
