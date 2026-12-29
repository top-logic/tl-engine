/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.UsageCharacteristic;
import com.top_logic.ai.core.execution.UsageSum;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;

/**
 * TL-Script functions evaluating the recorded agent runs and what they consumed, for the agent activity
 * monitor.
 *
 * <p>
 * A function taking a period expects what {@link #period(Integer, TLObject, boolean)} creates; without a
 * period, it counts the last {@link ActivityPeriod#DEFAULT} days. A period consists of whole days in
 * the time zone of the current user. A run belongs to the period it was started in, consumption to the
 * period its hour starts in.
 * </p>
 *
 * <p>
 * What is about runs - their number, their outcome, their sessions - counts the runs that are still
 * stored. Tokens and cost are those of the usage records (<code>tl.ai.execution:UsageRecord</code>),
 * which the budgets and limits count as well: they contain the usage of deleted conversations, and that
 * of titles, drafts and summaries.
 * </p>
 *
 * <p>
 * The values of a single run, session, turn or question, such as its duration or its billable
 * tokens, are attributes of the model <code>tl.ai.execution</code>.
 * </p>
 *
 * <p>
 * In a script evaluated with the access rights of the current user, the model access rights decide
 * what the functions tell. A run, session or question counts only if the user may read all its
 * values the result is computed from: a list does not contain it otherwise, and numbers, texts and
 * charts leave it out. An administrator sees the runs of all accounts. The consumption is summed over all
 * accounts, therefore only a user who may read all usage records sees it, which is an administrator
 * unless the application grants more. For everybody else, it is empty.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #runningRuns(boolean)} is called <code>aiActivityRunningRuns</code>.
 */
@ScriptPrefix(AgentActivityFunctions.PREFIX)
public class AgentActivityFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "aiActivity";

	/**
	 * The period that is shown when the user selects one.
	 *
	 * @param preset
	 *        One of the numbers the function <code>aiActivityPeriodPresets</code> returns. For a
	 *        positive number, the period consists of that many days before today plus today. For 0,
	 *        it spans all recorded runs and usage the user may see, at least until today. For -1, it keeps the days of the
	 *        current period and is called by them. Without a value, the last 30 days.
	 * @param current
	 *        The period shown so far, if there is one. It is only used for -1 and is not changed.
	 * @return A new transient object of the type <code>tl.ai.monitor:Period</code> with the days in
	 *         the attributes <code>fromDay</code> and <code>toDay</code>, both counted in full.
	 */
	@SideEffectFree
	@Label("Period of the agent activity")
	public static TLObject period(Integer preset, TLObject current, @UsesSecurity boolean usesSecurity) {
		int selected = preset == null ? ActivityPeriod.DEFAULT : preset.intValue();
		ActivityPeriod result;
		if (selected > 0) {
			result = ActivityPeriod.lastDays(selected);
		} else if (selected == ActivityPeriod.ALL) {
			result = AgentActivity.wholePeriod(usesSecurity);
		} else {
			result = ActivityPeriod.of(current).asCustom();
		}
		return result.toObject();
	}

	/**
	 * The agent runs started in a period, sub-agents included.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @return The runs, the oldest first.
	 */
	@SideEffectFree
	@Label("Agent runs of a period")
	public static List<AgentExecution> runs(TLObject period, @UsesSecurity boolean usesSecurity) {
		return readableRuns(ActivityPeriod.of(period), usesSecurity);
	}

	/**
	 * The agent runs started in a period that ended with an error.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @return The runs, the oldest first.
	 */
	@SideEffectFree
	@Label("Failed agent runs of a period")
	public static List<AgentExecution> failedRuns(TLObject period, @UsesSecurity boolean usesSecurity) {
		return AgentActivity.failed(
			readableRuns(ActivityPeriod.of(period), usesSecurity, TlAiExecutionFactory.getStatusAgentExecutionAttr()));
	}

	/**
	 * The sessions with at least one agent run started in a period.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @return The sessions in the order of their first run in the period.
	 */
	@SideEffectFree
	@Label("Agent sessions of a period")
	public static List<AgentSession> sessions(TLObject period, @UsesSecurity boolean usesSecurity) {
		return AgentActivity.sessions(
			readableRuns(ActivityPeriod.of(period), usesSecurity, TlAiExecutionFactory.getSessionAgentExecutionAttr()));
	}

	/**
	 * The questions and approvals agents asked for in a period, answered or not.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @return The questions, the oldest first.
	 */
	@SideEffectFree
	@Label("Questions of agents in a period")
	public static List<InteractionRequest> requests(TLObject period, @UsesSecurity boolean usesSecurity) {
		return AgentActivity.readable(AgentActivity.requests(ActivityPeriod.of(period)), usesSecurity,
			TlAiExecutionFactory.getCreatedAtInteractionRequestAttr());
	}

	/**
	 * The questions and approvals agents asked for in a period, and those that still wait for a
	 * person, no matter when they were asked.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @return The questions, the oldest first.
	 */
	@SideEffectFree
	@Label("Questions of agents in a period and all waiting ones")
	public static List<InteractionRequest> requestsAndWaiting(TLObject period, @UsesSecurity boolean usesSecurity) {
		return AgentActivity.union(requests(period, usesSecurity), waitingRequests(usesSecurity));
	}

	/**
	 * The agent runs in progress.
	 *
	 * @return The runs, the oldest first.
	 */
	@SideEffectFree
	@Label("Agent runs in progress")
	public static List<AgentExecution> runningRuns(@UsesSecurity boolean usesSecurity) {
		return AgentActivity.readable(AgentActivity.runningRuns(), usesSecurity,
			TlAiExecutionFactory.getStatusAgentExecutionAttr(), TlAiExecutionFactory.getStartedAtAgentExecutionAttr());
	}

	/**
	 * The questions and approvals that still wait for a person.
	 *
	 * @return The questions, the oldest first.
	 */
	@SideEffectFree
	@Label("Waiting questions of agents")
	public static List<InteractionRequest> waitingRequests(@UsesSecurity boolean usesSecurity) {
		return AgentActivity.readable(AgentActivity.waitingRequests(), usesSecurity,
			TlAiExecutionFactory.getStateInteractionRequestAttr(),
			TlAiExecutionFactory.getCreatedAtInteractionRequestAttr());
	}

	/**
	 * The key figures of the agent runs started in a period, and of what was consumed in it.
	 *
	 * <p>
	 * The dictionary contains the number of runs under {@value ActivityFigures#RUNS}, how many of
	 * them are sub-agents under {@value ActivityFigures#SUB_AGENTS} and how many failed under
	 * {@value ActivityFigures#FAILURES}. The billable tokens, input plus output, are given under
	 * {@value ActivityFigures#TOKENS}, those read from the cache under
	 * {@value ActivityFigures#CACHED_TOKENS}, and both as short text under
	 * {@value ActivityFigures#TOKENS_TEXT} and {@value ActivityFigures#CACHED_TOKENS_TEXT}. The
	 * text under {@value ActivityFigures#COST} says what the consumption cost, one amount for each
	 * currency; it is missing if no cost was recorded.
	 * </p>
	 *
	 * <p>
	 * Tokens and cost are those of the usage records, which also cover deleted conversations. They
	 * are 0 and missing for a user who may not read these records.
	 * </p>
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @return A dictionary with the figures.
	 */
	@SideEffectFree
	@Label("Key figures of the agent activity in a period")
	public static Map<String, Object> periodFigures(TLObject period, @UsesSecurity boolean usesSecurity) {
		ActivityPeriod activityPeriod = ActivityPeriod.of(period);
		return ActivityFigures.ofPeriod(
			readableRuns(activityPeriod, usesSecurity,
				TlAiExecutionFactory.getParentExecutionAgentExecutionAttr(),
				TlAiExecutionFactory.getStatusAgentExecutionAttr()),
			AgentActivity.usage(activityPeriod, usesSecurity, Set.of(),
				TlAiExecutionFactory.getInputTokensUsageRecordAttr(),
				TlAiExecutionFactory.getOutputTokensUsageRecordAttr(),
				TlAiExecutionFactory.getCacheReadTokensUsageRecordAttr(),
				TlAiExecutionFactory.getCostUsageRecordAttr()));
	}

	/**
	 * The key figures of what agents are doing now.
	 *
	 * <p>
	 * The dictionary contains the number of runs in progress under
	 * {@value ActivityFigures#RUNNING} and the start of the oldest one under
	 * {@value ActivityFigures#OLDEST_RUN}. The number of questions waiting for a person is given
	 * under {@value ActivityFigures#WAITING}, how many of them are assigned to nobody under
	 * {@value ActivityFigures#UNASSIGNED}, and when the oldest one was asked under
	 * {@value ActivityFigures#OLDEST_REQUEST}. Without a run in progress or a waiting question, the
	 * respective time is missing.
	 * </p>
	 *
	 * @return A dictionary with the figures.
	 */
	@SideEffectFree
	@Label("Key figures of the current agent activity")
	public static Map<String, Object> currentFigures(@UsesSecurity boolean usesSecurity) {
		return ActivityFigures.current(
			runningRuns(usesSecurity),
			AgentActivity.readable(waitingRequests(usesSecurity), usesSecurity,
				TlAiExecutionFactory.getResponderInteractionRequestAttr()));
	}

	/**
	 * A chart of the number of agent runs over time, stacked by their status.
	 *
	 * <p>
	 * There is a bar for each day of the period, also for a day without runs, and a bar for each
	 * month if the period is longer than 120 days.
	 * </p>
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @param colors
	 *        Whether the chart names its colors. The chart component of the classic user interface
	 *        needs them. A chart of a React view colors the series with its theme if they are
	 *        missing.
	 * @return The configuration of the chart in the format of Chart.js.
	 */
	@SideEffectFree
	@Label("Chart of agent runs over time")
	public static Map<String, Object> runsPerDayChart(TLObject period, boolean colors,
			@UsesSecurity boolean usesSecurity) {
		return runChart(period, colors, usesSecurity, RunCharts::runsPerDay,
			TlAiExecutionFactory.getStatusAgentExecutionAttr());
	}

	/**
	 * A chart of the ten agents with the most runs.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @param colors
	 *        Whether the chart names its colors, see the function
	 *        <code>aiActivityRunsPerDayChart</code>.
	 * @return The configuration of the chart in the format of Chart.js.
	 */
	@SideEffectFree
	@Label("Chart of the most active agents")
	public static Map<String, Object> topAgentsChart(TLObject period, boolean colors,
			@UsesSecurity boolean usesSecurity) {
		return runChart(period, colors, usesSecurity, RunCharts::topAgents,
			TlAiExecutionFactory.getAgentNameAgentExecutionAttr());
	}

	/**
	 * A chart of the consumed tokens over time, stacked by their kind.
	 *
	 * <p>
	 * The kinds are input, output without thinking, thinking, read from the cache and written to the
	 * cache. There is a bar for each day of the period, also for a day without consumption, and a bar
	 * for each month if the period is longer than 120 days.
	 * </p>
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @param colors
	 *        Whether the chart names its colors, see the function
	 *        <code>aiActivityRunsPerDayChart</code>.
	 * @return The configuration of the chart in the format of Chart.js.
	 */
	@SideEffectFree
	@Label("Chart of tokens over time")
	public static Map<String, Object> tokensPerDayChart(TLObject period, boolean colors,
			@UsesSecurity boolean usesSecurity) {
		return usageChart(period, colors, usesSecurity, UsageCharts::tokensPerDay, Set.of(),
			TlAiExecutionFactory.getInputTokensUsageRecordAttr(),
			TlAiExecutionFactory.getOutputTokensUsageRecordAttr(),
			TlAiExecutionFactory.getThinkingTokensUsageRecordAttr(),
			TlAiExecutionFactory.getCacheReadTokensUsageRecordAttr(),
			TlAiExecutionFactory.getCacheWriteTokensUsageRecordAttr());
	}

	/**
	 * A chart of the ten models with the most billable tokens, input plus output.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @param colors
	 *        Whether the chart names its colors, see the function
	 *        <code>aiActivityRunsPerDayChart</code>.
	 * @return The configuration of the chart in the format of Chart.js.
	 */
	@SideEffectFree
	@Label("Chart of tokens by model")
	public static Map<String, Object> tokensByModelChart(TLObject period, boolean colors,
			@UsesSecurity boolean usesSecurity) {
		return usageChart(period, colors, usesSecurity, UsageCharts::tokensByModel, Set.of(UsageCharacteristic.MODEL),
			TlAiExecutionFactory.getInputTokensUsageRecordAttr(),
			TlAiExecutionFactory.getOutputTokensUsageRecordAttr());
	}

	/**
	 * A chart of the ten agents with the most billable tokens, input plus output.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @param colors
	 *        Whether the chart names its colors, see the function
	 *        <code>aiActivityRunsPerDayChart</code>.
	 * @return The configuration of the chart in the format of Chart.js.
	 */
	@SideEffectFree
	@Label("Chart of tokens by agent")
	public static Map<String, Object> tokensByAgentChart(TLObject period, boolean colors,
			@UsesSecurity boolean usesSecurity) {
		return usageChart(period, colors, usesSecurity, UsageCharts::tokensByAgent, Set.of(UsageCharacteristic.AGENT),
			TlAiExecutionFactory.getInputTokensUsageRecordAttr(),
			TlAiExecutionFactory.getOutputTokensUsageRecordAttr());
	}

	/**
	 * A chart of the cost over time.
	 *
	 * <p>
	 * There is a series for each currency: a cost that no exchange rate converts is shown in US
	 * dollars, and amounts in different currencies are not added. There is a bar for each day of the
	 * period, also for a day without a cost, and a bar for each month if the period is longer than
	 * 120 days.
	 * </p>
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @param colors
	 *        Whether the chart names its colors, see the function
	 *        <code>aiActivityRunsPerDayChart</code>.
	 * @return The configuration of the chart in the format of Chart.js.
	 */
	@SideEffectFree
	@Label("Chart of costs over time")
	public static Map<String, Object> costPerDayChart(TLObject period, boolean colors,
			@UsesSecurity boolean usesSecurity) {
		return usageChart(period, colors, usesSecurity, UsageCharts::costPerDay, Set.of(),
			TlAiExecutionFactory.getCostUsageRecordAttr());
	}

	/**
	 * A chart of the ten models that cost most, with a series for each currency.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @param colors
	 *        Whether the chart names its colors, see the function
	 *        <code>aiActivityRunsPerDayChart</code>.
	 * @return The configuration of the chart in the format of Chart.js.
	 */
	@SideEffectFree
	@Label("Chart of costs by model")
	public static Map<String, Object> costByModelChart(TLObject period, boolean colors,
			@UsesSecurity boolean usesSecurity) {
		return usageChart(period, colors, usesSecurity, UsageCharts::costByModel, Set.of(UsageCharacteristic.MODEL),
			TlAiExecutionFactory.getCostUsageRecordAttr());
	}

	/**
	 * A chart of the ten agents that cost most, with a series for each currency.
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @param colors
	 *        Whether the chart names its colors, see the function
	 *        <code>aiActivityRunsPerDayChart</code>.
	 * @return The configuration of the chart in the format of Chart.js.
	 */
	@SideEffectFree
	@Label("Chart of costs by agent")
	public static Map<String, Object> costByAgentChart(TLObject period, boolean colors,
			@UsesSecurity boolean usesSecurity) {
		return usageChart(period, colors, usesSecurity, UsageCharts::costByAgent, Set.of(UsageCharacteristic.AGENT),
			TlAiExecutionFactory.getCostUsageRecordAttr());
	}

	/**
	 * A chart of the ten accounts that cost most.
	 *
	 * <p>
	 * There is a series for each currency: a cost that no exchange rate converts is shown in US
	 * dollars, and amounts in different currencies are not added. A deleted account appears with the
	 * name it had. The usage without an account and that of the accounts the user may not see have a
	 * bar of their own each.
	 * </p>
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @param colors
	 *        Whether the chart names its colors, see the function
	 *        <code>aiActivityRunsPerDayChart</code>.
	 * @return The configuration of the chart in the format of Chart.js.
	 */
	@SideEffectFree
	@Label("Chart of costs by account")
	public static Map<String, Object> costByAccountChart(TLObject period, boolean colors,
			@UsesSecurity boolean usesSecurity) {
		return usageChart(period, colors, usesSecurity, UsageCharts::costByAccount, Set.of(UsageCharacteristic.ACCOUNT),
			TlAiExecutionFactory.getCostUsageRecordAttr());
	}

	/**
	 * What was consumed in a period, summed for each month, account, agent, provider, model and
	 * purpose.
	 *
	 * <p>
	 * Each row is a dictionary. {@value UsageRows#MONTH} is the month as <code>yyyy-MM</code>,
	 * {@value UsageRows#ACCOUNT} the name of the account, also of a deleted one,
	 * {@value UsageRows#AGENT}, {@value UsageRows#PROVIDER} and {@value UsageRows#MODEL} are names,
	 * and {@value UsageRows#PURPOSE} is a classifier of <code>tl.ai.execution:UsagePurpose</code>. The
	 * tokens are given under {@value UsageRows#INPUT_TOKENS}, {@value UsageRows#OUTPUT_TOKENS},
	 * {@value UsageRows#THINKING_TOKENS}, which are part of the output,
	 * {@value UsageRows#CACHE_READ_TOKENS} and {@value UsageRows#CACHE_WRITE_TOKENS}, and
	 * {@value UsageRows#TOKENS} is the number the budgets count: input, output and the cache
	 * traffic. {@value UsageRows#COST} is an amount in the currency {@value UsageRows#CURRENCY};
	 * both are missing if no cost was recorded.
	 * </p>
	 *
	 * <p>
	 * Usage of a day without an exchange rate has a row of its own, with its cost in US dollars. Of
	 * the first and the last month, only the days in the period count.
	 * </p>
	 *
	 * @param period
	 *        The period. Without one, the last 30 days.
	 * @return The rows in no particular order, none for a user who may not read the usage records.
	 */
	@SideEffectFree
	@Label("Consumption in a period")
	public static List<Map<String, Object>> usage(TLObject period, @UsesSecurity boolean usesSecurity) {
		ActivityPeriod activityPeriod = ActivityPeriod.of(period);
		List<UsageSum> usage = AgentActivity.usage(activityPeriod, usesSecurity,
			EnumSet.allOf(UsageCharacteristic.class),
			TlAiExecutionFactory.getInputTokensUsageRecordAttr(),
			TlAiExecutionFactory.getOutputTokensUsageRecordAttr(),
			TlAiExecutionFactory.getThinkingTokensUsageRecordAttr(),
			TlAiExecutionFactory.getCacheReadTokensUsageRecordAttr(),
			TlAiExecutionFactory.getCacheWriteTokensUsageRecordAttr(),
			TlAiExecutionFactory.getCostUsageRecordAttr());
		return UsageRows.of(activityPeriod, usage, usesSecurity);
	}

	/**
	 * Why the current user cannot cancel an agent run.
	 *
	 * @param run
	 *        The run, possibly none.
	 * @return The reason to show, or no value if the run can be cancelled.
	 */
	@SideEffectFree
	@Label("Reason against cancelling an agent run")
	public static ResKey cancelObstacle(Object run) {
		return RunCancellation.obstacle(run);
	}

	/**
	 * Requests the cancellation of a running agent run.
	 *
	 * <p>
	 * The run ends as cancelled at its next turn, not at once. Nothing happens if the function
	 * <code>aiActivityCancelObstacle</code> names a reason against it.
	 * </p>
	 *
	 * @param run
	 *        The run to cancel.
	 * @return The message to show to the user: that the cancellation was requested, or why not.
	 *
	 * @implNote The {@link AgentExecutionStore} writes the request in a transaction of its own, so
	 *           that this function needs none.
	 */
	@Label("Cancel an agent run")
	public static ResKey requestCancel(Object run) {
		return RunCancellation.request(run);
	}

	private static Map<String, Object> runChart(TLObject period, boolean colors, boolean usesSecurity,
			Function<RunCharts, Map<String, Object>> chart, TLStructuredTypePart... attributes) {
		ActivityPeriod activityPeriod = ActivityPeriod.of(period);
		List<AgentExecution> runs = readableRuns(activityPeriod, usesSecurity, attributes);
		return chart.apply(new RunCharts(activityPeriod, runs, colors));
	}

	/** See {@link AgentActivity#usage(ActivityPeriod, boolean, Set, TLStructuredTypePart...)}. */
	private static Map<String, Object> usageChart(TLObject period, boolean colors, boolean usesSecurity,
			Function<UsageCharts, Map<String, Object>> chart, Set<UsageCharacteristic> characteristics,
			TLStructuredTypePart... attributes) {
		ActivityPeriod activityPeriod = ActivityPeriod.of(period);
		List<UsageSum> usage = AgentActivity.usage(activityPeriod, usesSecurity, characteristics, attributes);
		return chart.apply(new UsageCharts(activityPeriod, usage, colors, usesSecurity));
	}

	/**
	 * The runs of the period the user may read the start and the given attributes of.
	 *
	 * @param attributes
	 *        What the result is computed from in addition to the start.
	 */
	private static List<AgentExecution> readableRuns(ActivityPeriod period, boolean usesSecurity,
			TLStructuredTypePart... attributes) {
		List<AgentExecution> runs = AgentActivity.readable(AgentActivity.runs(period), usesSecurity,
			TlAiExecutionFactory.getStartedAtAgentExecutionAttr());
		return AgentActivity.readable(runs, usesSecurity, attributes);
	}
}
