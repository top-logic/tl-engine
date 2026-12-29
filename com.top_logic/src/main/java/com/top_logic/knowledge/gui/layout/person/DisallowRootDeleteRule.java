/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.gui.layout.person;

import java.util.Map;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tool.execution.ExecutabilityCheck;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * {@link ExecutabilityCheck} to prevent deleting users with administrative rights.
 * 
 * <p>
 * This rule is required to prevent users that have no administrative rights (but delete access to
 * the users table) from deleting (the last) root user.
 * </p>
 */
public final class DisallowRootDeleteRule implements ExecutabilityCheck {

	/** Singleton {@link DisallowRootDeleteRule} instance. */
	public static final DisallowRootDeleteRule INSTANCE = new DisallowRootDeleteRule();

	/**
	 * Creates a new instance of this class.
	 */
	protected DisallowRootDeleteRule() {
	}

	@Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		{
			if (model instanceof Person && Person.isAdmin(((Person) model))) {
				return ExecutableState.createDisabledState(I18NConstants.ERROR_CANNOT_DELETE_ADMIN_USER);
			}
		}
		return ExecutableState.EXECUTABLE;
	}

}
