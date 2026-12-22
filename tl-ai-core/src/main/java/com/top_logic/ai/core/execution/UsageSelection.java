/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import com.top_logic.knowledge.wrap.person.Person;

/**
 * Which part of the {@link UsageLedger} is summed: the usage that matches every given
 * characteristic. A characteristic that is <code>null</code> is not asked for.
 *
 * <p>
 * Two selections with the same characteristics are equal, and stand for the same usage.
 * </p>
 *
 * @param account
 *        The account the usage is booked on.
 * @param agent
 *        The name of the agent that made the requests.
 * @param provider
 *        The id of the provider that served the model, see {@link UsageAttribution#provider()}.
 * @param model
 *        The name of the model that answered.
 *
 * @see UsageLedger#spent(UsageSelection, java.util.Date)
 * @see UsageSum#read(UsageSelection, java.util.Date, java.util.Date, java.util.Set)
 */
public record UsageSelection(Person account, String agent, String provider, String model) {

	/** The usage of the whole installation. */
	public static final UsageSelection ALL = new UsageSelection(null, null, null, null);

	/** Everything the given account consumed. */
	public static UsageSelection ofAccount(Person account) {
		return new UsageSelection(account, null, null, null);
	}

}
