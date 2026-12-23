/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.admin.component;

import java.util.Map;

import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.tooling.ModuleLayoutConstants;
import com.top_logic.tool.execution.ExecutabilityCheck;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * Checks if a custom in app configuration exists in {@link ModuleLayoutConstants#AUTOCONF_PATH} for
 * a given service.
 * 
 * @author <a href="mailto:sfo@top-logic.com">sfo</a>
 */
public final class HasInAppServiceConfigExecutabilityRule implements ExecutabilityCheck {

	@Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		if (model instanceof BasicRuntimeModule<?> module && TLServiceUtils.hasInAppConfiguration(module)) {
			return ExecutableState.EXECUTABLE;
		}

		return ExecutableState.NOT_EXEC_HIDDEN;
	}

}
