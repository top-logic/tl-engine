/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.admin.component;

import java.util.Map;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.tool.execution.ExecutabilityCheck;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * Checks whether a {@link BasicRuntimeModule} service is in app editable, see {@link InApp}.
 * 
 * @author <a href="mailto:sfo@top-logic.com">sfo</a>
 */
public final class TLServiceInAppExecutabilityRule implements ExecutabilityCheck {

	@Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		if (model instanceof BasicRuntimeModule<?> module && !TLServiceUtils.isInAppEditable(module)) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}

		return ExecutableState.EXECUTABLE;
	}

}
