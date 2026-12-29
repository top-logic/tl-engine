/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.TLResKeyUtil;

/**
 * {@link ValueConverter} converting a script value to the {@link ExecutableState} of a command.
 *
 * <ul>
 * <li><code>null</code> and <code>true</code> allow the execution
 * ({@link ExecutableState#EXECUTABLE}).</li>
 * <li><code>false</code> hides the command ({@link ExecutableState#NOT_EXEC_HIDDEN}).</li>
 * <li>A {@link ResKey} or a text displays the command disabled with that reason, a text is not
 * internationalized.</li>
 * <li>An {@link ExecutableState} is used as it is.</li>
 * <li>Every other value displays the command disabled with a general reason.</li>
 * </ul>
 *
 * @see ScriptConversion
 * @see ExecutabilityCheck#isExecutable(com.top_logic.tool.execution.service.ApprovalContext, Object,
 *      java.util.Map)
 */
public final class ToExecutableState implements ValueConverter {

	/** Singleton {@link ToExecutableState} instance. */
	public static final ToExecutableState INSTANCE = new ToExecutableState();

	private ToExecutableState() {
		// Singleton constructor.
	}

	@Override
	public ExecutableState fromScript(Object scriptValue) {
		if (scriptValue == null || Boolean.TRUE.equals(scriptValue)) {
			return ExecutableState.EXECUTABLE;
		}
		if (Boolean.FALSE.equals(scriptValue)) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		if (scriptValue instanceof ExecutableState state) {
			return state;
		}
		return ExecutableState.createDisabledState(TLResKeyUtil.toResKey(scriptValue, I18NConstants.ERROR_DISABLED));
	}

}
