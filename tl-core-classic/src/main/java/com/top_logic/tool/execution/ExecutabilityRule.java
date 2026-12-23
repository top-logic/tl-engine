/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.Map;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptHidden;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * The rule calculates if a command is executable within the given
 * {@link com.top_logic.mig.html.layout.LayoutComponent}'s context.
 * 
 * <p>
 * A rule that does not need the component implements {@link ExecutabilityCheck} directly.
 * </p>
 * 
 * @author    <a href=mailto:fsc@top-logic.com>Friedemann Schneider</a>
 */
@Options(fun = AllInAppImplementations.class)
public interface ExecutabilityRule extends ExecutabilityRuleSPI, ExecutabilityCheck {

	/**
	 * The {@link AlwaysExecutable} check as rule of a command.
	 */
	ExecutabilityRule ALWAYS_EXECUTABLE = (component, model, arguments) -> ExecutableState.EXECUTABLE;

	/**
	 * {@inheritDoc}
	 *
	 * @implNote A script implementing this method receives the target model only. Its result is
	 *           converted by {@link ToExecutableState}: <code>true</code> or <code>null</code>
	 *           allows the execution, <code>false</code> hides the command, a {@link ResKey} or a
	 *           text displays the command disabled with that reason.
	 */
	@Override
	@ScriptConversion(ToExecutableState.class)
	ExecutableState isExecutable(@ScriptHidden LayoutComponent aComponent, Object model,
			@ScriptHidden Map<String, Object> someValues);

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Checks the rule for the component given as context, or without a component, if there is no
	 * context. A context that is no {@link LayoutComponent} is nothing the rule can decide on:
	 * the execution is denied with {@link ExecutableState#NO_EXEC_NOT_SUPPORTED}, and a warning is
	 * logged.
	 * </p>
	 */
	@Override
	@ScriptHidden
	default ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> arguments) {
		if (context == null || context instanceof LayoutComponent) {
			return isExecutable((LayoutComponent) context, model, arguments);
		}

		Logger.warn("Rule '" + this + "' needs a component, but is checked in the context '" + context + "'.",
			ExecutabilityRule.class);
		return ExecutableState.NO_EXEC_NOT_SUPPORTED;
	}

	/**
	 * The given check as {@link ExecutabilityRule} of a command.
	 *
	 * @param check
	 *        The check to use. May be <code>null</code>, if it could not be instantiated.
	 * @return The given check, if it is an {@link ExecutabilityRule}, {@link #ALWAYS_EXECUTABLE} for
	 *         {@link AlwaysExecutable}, otherwise a rule asking the check. <code>null</code>, if the given check is <code>null</code>.
	 */
	static ExecutabilityRule of(ExecutabilityCheck check) {
		if (check == null || check instanceof ExecutabilityRule) {
			return (ExecutabilityRule) check;
		}
		if (check instanceof AlwaysExecutable) {
			return ALWAYS_EXECUTABLE;
		}
		return (component, model, arguments) -> check.isExecutable(component, model, arguments);
	}

}
