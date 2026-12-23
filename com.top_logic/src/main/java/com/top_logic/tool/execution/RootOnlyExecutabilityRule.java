/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.Map;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * Rule for allowing something only for root.
 * 
 * @author    <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
public final class RootOnlyExecutabilityRule implements ExecutabilityCheck {

	/**
	 * Singleton {@link RootOnlyExecutabilityRule} instance.
	 */
	public static final RootOnlyExecutabilityRule INSTANCE = new RootOnlyExecutabilityRule();

	private RootOnlyExecutabilityRule() {
		// Singleton constructor.
	}

    @Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		if (ThreadContext.isAdmin()) {
			return ExecutableState.EXECUTABLE;
		} else {
			return ExecutableState.NOT_EXEC_HIDDEN;
        }
    }
}

