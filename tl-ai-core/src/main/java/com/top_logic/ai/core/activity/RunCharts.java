/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.util.List;
import java.util.Map;

import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.ExecutionStatus;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.annotate.ui.ValueColor;

/**
 * The charts of the agent activity monitor that count the runs started in a period.
 */
class RunCharts extends ActivityCharts<AgentExecution> {

	/**
	 * Creates {@link RunCharts}.
	 *
	 * @param runs
	 *        The runs started in the period.
	 *
	 * @see ActivityCharts#ActivityCharts
	 */
	RunCharts(ActivityPeriod period, List<AgentExecution> runs, boolean colors) {
		super(period, runs, AgentExecution::getStartedAt, I18NConstants.CHART_NO_RUNS, colors);
	}

	/** The number of runs over time, stacked by their status. */
	Map<String, Object> runsPerDay() {
		return AgentActivity.withLoaded(items(), () -> countsOverTime(List.of(
			byStatus(TlAiExecutionFactory.getCOMPLETEExecutionStatusClassifier(), GREEN, ValueColor.SUCCESS),
			byStatus(TlAiExecutionFactory.getERRORExecutionStatusClassifier(), RED, ValueColor.ERROR),
			byStatus(TlAiExecutionFactory.getREJECTEDExecutionStatusClassifier(), YELLOW, ValueColor.WARNING),
			byStatus(TlAiExecutionFactory.getCANCELLEDExecutionStatusClassifier(), GRAY, ValueColor.NEUTRAL),
			byStatus(TlAiExecutionFactory.getRUNNINGExecutionStatusClassifier(), BLUE, ValueColor.BRAND),
			byStatus(ExecutionStatus.waitingClassifier(), VIOLET, ValueColor.INFO))),
			TlAiExecutionFactory.getStatusAgentExecutionAttr());
	}

	/** The agents with the most runs. */
	Map<String, Object> topAgents() {
		return ranking(AgentExecution::getAgentName, run -> 1, I18NConstants.CHART_RUNS);
	}

	private static TimeSeries<AgentExecution> byStatus(TLClassifier status, String color, ValueColor role) {
		return TimeSeries.sum(AgentActivity.label(status), run -> status.equals(run.getStatus()) ? 1 : 0, color,
			role);
	}

}
