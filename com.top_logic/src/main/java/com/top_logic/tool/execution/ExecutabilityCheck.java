/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.Map;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptHidden;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.tool.execution.service.ApprovalContext;
import com.top_logic.tool.execution.service.CommandApprovalService;

/**
 * Rule deciding whether an operation can be executed on its target model, independent of the user
 * interface offering the operation.
 *
 * <p>
 * A check can be used in the rules of the {@link CommandApprovalService}, where it protects a model
 * in every user interface, and wherever a command is configured with a list of executability rules.
 * </p>
 */
@Options(fun = AllInAppImplementations.class)
public interface ExecutabilityCheck {

	/**
	 * Tag name of an {@link ExecutabilityCheck} in a list of rules that is not named by a tag of
	 * its own, e.g. a rule implemented by a script.
	 */
	String RULE_TAG = "rule";

	/**
	 * Decides whether the operation can be executed on the given model.
	 *
	 * <p>
	 * This method only checks the conditions given by the business rules, not the access rights.
	 * </p>
	 *
	 * @param context
	 *        The part of the user interface in whose context the operation is checked. May be
	 *        <code>null</code>, if the operation is checked independent of a user interface.
	 * @param model
	 *        The target model of the operation.
	 * @param arguments
	 *        The arguments of the operation.
	 * @return The requested state, never <code>null</code>.
	 *
	 * @implNote A script implementing this method receives the target model only. Its result is
	 *           converted by {@link ToExecutableState}: <code>true</code> or <code>null</code>
	 *           allows the execution, <code>false</code> hides the command, a {@link ResKey} or a
	 *           text displays the command disabled with that reason.
	 */
	@ScriptConversion(ToExecutableState.class)
	ExecutableState isExecutable(@ScriptHidden ApprovalContext context, Object model,
			@ScriptHidden Map<String, Object> arguments);

}
