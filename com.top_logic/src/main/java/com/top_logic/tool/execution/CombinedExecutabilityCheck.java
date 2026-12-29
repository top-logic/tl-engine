/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.List;
import java.util.Map;

import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * {@link ExecutabilityCheck} combining two other {@link ExecutabilityCheck}s to a single one.
 *
 * <p>
 * The checks are evaluated in the given order. Checking aborts with the first hidden state
 * returned. Otherwise, the strongest restriction is the result, and the first one of several equally
 * strong restrictions.
 * </p>
 *
 * @see #combine(List)
 */
public final class CombinedExecutabilityCheck implements ExecutabilityCheck {

	private static final ExecutabilityCheck ALLOW = (context, model, arguments) -> ExecutableState.EXECUTABLE;

	private final ExecutabilityCheck _first;

	private final ExecutabilityCheck _next;

	private CombinedExecutabilityCheck(ExecutabilityCheck first, ExecutabilityCheck next) {
		_first = first;
		_next = next;
	}

	@Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> arguments) {
		return evaluate(_first, _next, context, model, arguments);
	}

	/**
	 * The combined result of the two given checks.
	 *
	 * @param first
	 *        The check to evaluate first.
	 * @param next
	 *        The check to evaluate, if the first one does not hide the command.
	 * @param context
	 *        See {@link ExecutabilityCheck#isExecutable(ApprovalContext, Object, Map)}.
	 * @param model
	 *        See {@link ExecutabilityCheck#isExecutable(ApprovalContext, Object, Map)}.
	 * @param arguments
	 *        See {@link ExecutabilityCheck#isExecutable(ApprovalContext, Object, Map)}.
	 */
	static ExecutableState evaluate(ExecutabilityCheck first, ExecutabilityCheck next, ApprovalContext context,
			Object model, Map<String, Object> arguments) {
		ExecutableState state = first.isExecutable(context, model, arguments);
		if (state.isHidden()) {
			// Return the first hidden state, no need to compare more states.
			return state;
		}

		return state.combine(next.isExecutable(context, model, arguments));
	}

	/**
	 * Combines the given {@link ExecutabilityCheck}s into a single one.
	 *
	 * @param checks
	 *        The checks to evaluate in order. Without any check, the execution is allowed.
	 */
	public static ExecutabilityCheck combine(List<? extends ExecutabilityCheck> checks) {
		switch (checks.size()) {
			case 0:
				return ALLOW;
			case 1:
				return checks.get(0);
			default:
				return new CombinedExecutabilityCheck(checks.get(0), combine(checks.subList(1, checks.size())));
		}
	}

}
