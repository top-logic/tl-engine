/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.util.Date;
import java.util.List;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions naming the periods of the agent activity monitor.
 *
 * <p>
 * They tell nothing about recorded runs. The functions reading runs are those of {@link AgentActivityFunctions}.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #periodPresets()} is called <code>aiActivityPeriodPresets</code>.
 */
@ScriptPrefix(AgentActivityFunctions.PREFIX)
public class ActivityPeriodFunctions extends TLScriptFunctions {

	private static final List<Integer> PRESETS =
		List.of(1, 7, ActivityPeriod.DEFAULT, 90, ActivityPeriod.ALL, ActivityPeriod.CUSTOM);

	/**
	 * The periods the agent activity monitor offers for selection.
	 *
	 * @return A positive number stands for that many days before today plus today, 0 for all
	 *         recorded runs, and -1 for days entered by hand.
	 */
	@SideEffectFree
	@Label("Periods of the agent activity")
	public static List<Integer> periodPresets() {
		return PRESETS;
	}

	/**
	 * The name of a period offered for selection.
	 *
	 * @param preset
	 *        One of the numbers the function <code>aiActivityPeriodPresets</code> returns.
	 * @return The name in the language of the current user.
	 */
	@SideEffectFree
	@Label("Name of a period offered for selection")
	public static String periodPresetLabel(@Mandatory int preset) {
		return ActivityPeriod.presetLabel(preset);
	}

	/**
	 * What to call a period next to a number that counts something in it.
	 *
	 * @param period
	 *        The period, as the function <code>aiActivityPeriod</code> creates it. Without one, the
	 *        last 30 days.
	 * @return The name of the selected period, or its first and last day if they were entered by
	 *         hand, in the language of the current user.
	 */
	@SideEffectFree
	@Label("Name of a period")
	public static String periodLabel(TLObject period) {
		return ActivityPeriod.of(period).label();
	}

	/**
	 * The period entered by hand that starts at a day.
	 *
	 * @param period
	 *        The period shown so far, which is not changed. Without one, the last 30 days.
	 * @param day
	 *        The first day of the result. Without one, the period keeps its first day.
	 * @return A new period that keeps the last day, or consists of the given day only if the last day
	 *         was before it.
	 */
	@SideEffectFree
	@Label("Period starting at a day")
	public static TLObject periodFrom(TLObject period, Date day) {
		ActivityPeriod current = ActivityPeriod.of(period).asCustom();
		return (day == null ? current : current.startingAt(ActivityPeriod.fromDateValue(day))).toObject();
	}

	/**
	 * The period entered by hand that ends at a day.
	 *
	 * @param period
	 *        The period shown so far, which is not changed. Without one, the last 30 days.
	 * @param day
	 *        The last day of the result. Without one, the period keeps its last day.
	 * @return A new period that keeps the first day, or consists of the given day only if the first
	 *         day was after it.
	 */
	@SideEffectFree
	@Label("Period ending at a day")
	public static TLObject periodUntil(TLObject period, Date day) {
		ActivityPeriod current = ActivityPeriod.of(period).asCustom();
		return (day == null ? current : current.endingAt(ActivityPeriod.fromDateValue(day))).toObject();
	}
}
