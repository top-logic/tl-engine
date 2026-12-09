/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.bpml.display;

import com.top_logic.basic.config.script.NoScriptImplementation;
import com.top_logic.basic.util.ResKey;
import com.top_logic.bpe.execution.model.ProcessExecution;

/**
 * Defines conditions that govern sequence flow transitions.
 *
 * <p>
 * A condition is not implemented by a script directly: the script deciding a condition is the
 * {@link ConfigurableCondition.Config#getCondition() condition} of a {@link ConfigurableCondition},
 * which adds the {@link ConfigurableCondition.Config#getRuleType() rule type} and the
 * {@link ConfigurableCondition.Config#getMessage() message} shown when the condition is not
 * satisfied.
 * </p>
 *
 * @author <a href="mailto:Jonathan.Hüsing@top-logic.com">Jonathan Hüsing</a>
 */
@NoScriptImplementation
public interface RuleCondition {

	/**
	 * Tests, whether this condition is satisfied.
	 *
	 * @param process
	 *        Current {@link ProcessExecution} object representing the state of the workflow to test
	 *        the condition on.
	 */
	default boolean getTestCondition(ProcessExecution process) {
		return getMessage(process) == null;
	}

	/**
	 * The error or warning message to show, if this condition is not satisfied.
	 * 
	 * @param process
	 *        Current {@link ProcessExecution} object representing the state of the workflow to test
	 *        the condition on.
	 */
	ResKey getMessage(ProcessExecution process);

	/**
	 * Specifies the UI behavior to show, when this condition is not satisfied.
	 */
	RuleType getRuleType();

}
