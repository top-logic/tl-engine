/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.BoundCancelScope;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.CancelTrigger;
import com.top_logic.basic.thread.EvalCancelScope;
import com.top_logic.basic.thread.TimeLimitTrigger;

/**
 * The {@link EvalCancelScope} one tool call of an agent run evaluates TL-Script in.
 *
 * <p>
 * The TL-Script evaluation checks the {@link EvalCancelScope} of its thread before each expression
 * and checks each collection it builds. This scope is bound to the thread for the time of one tool
 * call and
 * </p>
 * <ul>
 * <li>is cancelled when the run is cancelled (its parent),</li>
 * <li>is cancelled when the call takes longer than the time limit, which it carries as its
 * {@link CancelScope#getDeadline() deadline},</li>
 * <li>carries the limits for collections and for the nesting of expressions.</li>
 * </ul>
 *
 * <p>
 * It is a {@link BoundCancelScope} with a {@link CancelTrigger#parent(CancelScope, String) parent
 * trigger} and a {@link TimeLimitTrigger}.
 * </p>
 *
 * <p>
 * It is bound as the scope of TL-Script only, not as the general {@link CancelScope#current() scope
 * of the thread}: what else the tool does - an HTTP request, waiting for a user - is not limited by
 * it.
 * </p>
 *
 * <p>
 * {@link #close()} unbinds the scope and ends its links: a function value the script returned and
 * that is evaluated later still sees the scope, but the scope no longer cancels itself.
 * </p>
 *
 * @see AgentRuntimeService#getScriptLimits()
 */
public final class ScriptLimitScope implements AutoCloseable {

	/**
	 * The limits of a {@link ScriptLimitScope}.
	 *
	 * @param timeLimit
	 *        How long the scope may live before it is cancelled; {@code null} for no limit.
	 * @param maxElements
	 *        The {@link CancelScope#getMaxElements() limit for one collection}; zero for no limit.
	 * @param maxTotalElements
	 *        The {@link CancelScope#getMaxTotalElements() limit for all collections together}; zero
	 *        for no limit.
	 * @param maxDepth
	 *        The {@link CancelScope#getMaxDepth() limit for the nesting of expressions}; zero for no
	 *        limit.
	 */
	public record Limits(Duration timeLimit, int maxElements, long maxTotalElements, int maxDepth) {

		/** No limit at all. */
		public static final Limits NONE = new Limits(null, 0, 0, 0);

	}

	private final BoundCancelScope _bound;

	private ScriptLimitScope(CancelScope parent, Limits limits) {
		CancelScope scope = new CancelScope();
		if (limits.maxElements() > 0) {
			scope.setMaxElements(limits.maxElements());
		}
		if (limits.maxTotalElements() > 0) {
			scope.setMaxTotalElements(limits.maxTotalElements());
		}
		if (limits.maxDepth() > 0) {
			scope.setMaxDepth(limits.maxDepth());
		}
		List<CancelTrigger> triggers = new ArrayList<>(2);
		if (parent != null) {
			triggers.add(CancelTrigger.parent(parent, "Script evaluation aborted: the run was cancelled."));
		}
		Duration timeLimit = limits.timeLimit();
		if (timeLimit != null) {
			triggers.add(CancelTrigger.timeLimit(timeLimit, "Script evaluation aborted: it ran longer than the limit of "
				+ TimeLimitTrigger.seconds(timeLimit) + " s."));
		}
		_bound = BoundCancelScope.open(scope, EvalCancelScope::bind, triggers);
	}

	/**
	 * Opens a new scope and binds it to the current thread as {@link EvalCancelScope}.
	 *
	 * @param parent
	 *        The scope whose cancellation cancels the new one, typically the token of the run;
	 *        {@code null} for none.
	 * @param limits
	 *        The limits of the new scope. Without a running {@link SchedulerService} nothing measures
	 *        the time, and there is no time limit.
	 * @return The open scope, to be closed by the caller.
	 */
	public static ScriptLimitScope open(CancelScope parent, Limits limits) {
		return new ScriptLimitScope(parent, limits);
	}

	/**
	 * The scope bound while this one is open.
	 */
	public CancelScope scope() {
		return _bound.scope();
	}

	@Override
	public void close() {
		_bound.close();
	}

}
