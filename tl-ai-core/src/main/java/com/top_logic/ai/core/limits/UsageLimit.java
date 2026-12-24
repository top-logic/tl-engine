/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.Date;

import com.top_logic.ai.core.execution.UsageLedger;
import com.top_logic.ai.core.execution.UsageSelection;
import com.top_logic.basic.config.script.NoScriptImplementation;
import com.top_logic.basic.util.ResKey;

/**
 * A ceiling on what is consumed of the models, one entry of {@link BudgetConfig#getLimits()}.
 *
 * <p>
 * This is an extension point: an application implements a rule of its own, usually as subclass of
 * {@link AbstractUsageLimit}, and lists it beside the {@link ScopedUsageLimit} of the engine. A limit
 * only states the rule. {@link RunLimits} reads the recorded usage, refuses the run that has nothing
 * left, and stops the one that spends the rest while it works.
 * </p>
 *
 * <p>
 * All limits apply together, and independently of each other. A request counts against each limit
 * that has a {@link #selection(UsageRequest) selection} for it.
 * </p>
 *
 * <p>
 * An implementation is asked by several threads at the same time, and once or more for each request.
 * It answers from what it is given and from its configuration, without reading the database. Its
 * {@link Object#toString()} names it in the log.
 * </p>
 */
@NoScriptImplementation
public interface UsageLimit {

	/**
	 * The recorded usage the given request adds to, whose sum the ceilings bound.
	 *
	 * <p>
	 * The answer has to include the request itself. Requests with equal selections share what is left.
	 * </p>
	 *
	 * @param request
	 *        The request. The agent or the model may not be known yet; a limit that needs it does not
	 *        apply then, and is asked again when it is known.
	 * @return The usage to sum, or <code>null</code> when this limit does not apply to the request.
	 */
	UsageSelection selection(UsageRequest request);

	/**
	 * The start of the time whose usage counts for a request made now.
	 *
	 * <p>
	 * The usage is recorded per hour, and an hour that lies partly after the start counts in full. The
	 * {@link UsageLedger} keeps every record from here on, however short its retention time is.
	 * </p>
	 *
	 * @param now
	 *        The current time.
	 * @return The start, or <code>null</code> when all recorded usage counts; no record is ever
	 *         deleted then.
	 */
	Date since(Date now);

	/** How many tokens the selected usage may reach; {@code 0} for no ceiling on tokens. */
	long tokens();

	/**
	 * How much money the selected usage may reach, in the system currency; {@code 0} for no ceiling on
	 * money.
	 *
	 * <p>
	 * Checked only while a rate converts US dollars into the system currency, like
	 * {@link BudgetConfig#getMoneyBudget()}.
	 * </p>
	 */
	double money();

	/**
	 * Names the time the limit counts, as it is inserted into the messages to the user, for example "This
	 * month".
	 */
	ResKey window();

	/**
	 * What the user is told whose run is refused because this limit is spent.
	 *
	 * @param spent
	 *        This limit, and what was spent of it.
	 */
	default ResKey refusal(LimitUsage spent) {
		return LimitMessages.refusal(this, spent);
	}

	/**
	 * What the user is told whose run stopped because this limit ran out while the run was working.
	 *
	 * @param spent
	 *        This limit, and what was spent of it.
	 */
	default ResKey stopNotice(LimitUsage spent) {
		return LimitMessages.stopNotice(this, spent);
	}

}
