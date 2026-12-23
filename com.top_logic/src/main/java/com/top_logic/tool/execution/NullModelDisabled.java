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
public final class NullModelDisabled implements ExecutabilityCheck {

	/** {@link ExecutableState#isDisabled() Disabled} rule that states "There is no model". */
	public static final ExecutableState EXEC_STATE_DISABLED =
		ExecutableState.createDisabledState(I18NConstants.ERROR_NO_MODEL_2);
    
	/** Singleton instance of {@link NullModelDisabled}. */
	public static final NullModelDisabled INSTANCE = new NullModelDisabled();
	
	@Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		if (model == null) {
			return NullModelDisabled.EXEC_STATE_DISABLED;
		}
		return ExecutableState.EXECUTABLE;
	}

}
