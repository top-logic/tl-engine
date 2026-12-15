/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;

import com.top_logic.ai.core.cost.CostTotals;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.util.Resources;

/**
 * The charts of the agent activity monitor, as configurations of Chart.js.
 *
 * <p>
 * A configuration consists of nested maps and lists with localized texts, which the chart component
 * of the classic user interface and the <code>&lt;chart&gt;</code> element of a React view both
 * display. Whether it names colors is up to the caller: a React chart colors series without a color,
 * and all texts, with the colors of its theme, while Chart.js on its own needs the color of every
 * series. Where the theme decides, a series that stands for an outcome still names the meaning of its
 * color.
 * </p>
 *
 * <p>
 * A chart that has nothing to show says so in its title, and whether that is because nothing
 * happened or because the period has not started yet.
 * </p>
 */
class ActivityCharts {

	/** Beyond this number of days between the first and the last one, a bar stands for a month. */
	private static final int MAX_DAILY_SPAN = 120;

	/** How many bars a ranking shows at most; what is behind is the business of the table of runs. */
	private static final int MAX_RANKED = 10;

	private static final int MAX_BAR_THICKNESS = 26;

	private static final String DAY_PATTERN = "dd.MM.";

	private static final String MONTH_PATTERN = "MM.yyyy";

	private static final String GREEN = "#04a38d";

	private static final String RED = "#d3181b";

	private static final String YELLOW = "#d3a118";

	private static final String GRAY = "#8a8a8a";

	private static final String BLUE = "#2968c8";

	private static final String PINK = "#c82968";

	private static final String PURPLE = "#6829c8";

	/** The color of dollars, which tells them apart from the system currency at a glance. */
	private static final String VIOLET = "#8a3ffc";

	/** Keys of a configuration of Chart.js. */
	static final String TYPE = "type";

	static final String DATA = "data";

	static final String LABELS = "labels";

	static final String DATASETS = "datasets";

	static final String LABEL = "label";

	static final String BACKGROUND_COLOR = "backgroundColor";

	/** Key of a dataset naming the {@link ValueColor} the theme of a React view colors it with. */
	static final String COLOR_ROLE = "colorRole";

	static final String OPTIONS = "options";

	static final String PLUGINS = "plugins";

	static final String TITLE = "title";

	static final String DISPLAY = "display";

	static final String TEXT = "text";

	private static final String BAR = "bar";

	private static final String MAX_BAR_THICKNESS_KEY = "maxBarThickness";

	private static final String MAINTAIN_ASPECT_RATIO = "maintainAspectRatio";

	private static final String INDEX_AXIS = "indexAxis";

	private static final String LEGEND = "legend";

	private static final String POSITION = "position";

	private static final String COLOR = "color";

	private static final String SCALES = "scales";

	private static final String X = "x";

	private static final String Y = "y";

	private static final String STACKED = "stacked";

	private static final String BEGIN_AT_ZERO = "beginAtZero";

	private static final String TICKS = "ticks";

	private static final String PRECISION = "precision";

	private final ActivityPeriod _period;

	private final List<AgentExecution> _runs;

	private final boolean _colors;

	private final boolean _usesSecurity;

	/**
	 * Creates {@link ActivityCharts}.
	 *
	 * @param period
	 *        The period the charts show.
	 * @param runs
	 *        The runs started in the period.
	 * @param colors
	 *        Whether the configurations name the colors of the series and the title.
	 * @param usesSecurity
	 *        Whether an account is named only if the current user may discover it.
	 */
	ActivityCharts(ActivityPeriod period, List<AgentExecution> runs, boolean colors, boolean usesSecurity) {
		_period = period;
		_runs = runs;
		_colors = colors;
		_usesSecurity = usesSecurity;
	}

	/** The number of runs over time, stacked by their status. */
	Map<String, Object> runsPerDay() {
		return AgentActivity.withLoaded(_runs, () -> overTime(List.of(
			byStatus(TlAiExecutionFactory.getCOMPLETEExecutionStatusClassifier(), GREEN, ValueColor.SUCCESS),
			byStatus(TlAiExecutionFactory.getERRORExecutionStatusClassifier(), RED, ValueColor.ERROR),
			byStatus(TlAiExecutionFactory.getREJECTEDExecutionStatusClassifier(), YELLOW, ValueColor.WARNING),
			byStatus(TlAiExecutionFactory.getCANCELLEDExecutionStatusClassifier(), GRAY, ValueColor.NEUTRAL),
			byStatus(TlAiExecutionFactory.getRUNNINGExecutionStatusClassifier(), BLUE, ValueColor.BRAND))),
			TlAiExecutionFactory.getStatusAgentExecutionAttr());
	}

	/**
	 * The tokens over time, stacked by the kinds that are billed separately.
	 *
	 * @implNote The thinking tokens are part of the output tokens. Stacked on all of them, they would
	 *           count twice.
	 */
	Map<String, Object> tokensPerDay() {
		return overTime(List.of(
			byCount(TlAiExecutionFactory.getInputTokensAgentExecutionAttr(), AgentExecution::getInputTokens, BLUE),
			new TimeSeries(text(I18NConstants.CHART_OUTPUT_WITHOUT_THINKING),
				run -> AgentActivity.count(run.getOutputTokens()) - AgentActivity.count(run.getThinkingTokens()),
				YELLOW, null),
			byCount(TlAiExecutionFactory.getThinkingTokensAgentExecutionAttr(), AgentExecution::getThinkingTokens,
				GREEN),
			byCount(TlAiExecutionFactory.getCacheReadTokensAgentExecutionAttr(), AgentExecution::getCacheReadTokens,
				PINK),
			byCount(TlAiExecutionFactory.getCacheWriteTokensAgentExecutionAttr(),
				AgentExecution::getCacheWriteTokens, PURPLE)));
	}

	/** The agents with the most runs. */
	Map<String, Object> topAgents() {
		return ranking(AgentExecution::getAgentName, run -> 1, I18NConstants.CHART_RUNS);
	}

	/** The billable tokens of the models using the most. */
	Map<String, Object> tokensByModel() {
		return ranking(AgentExecution::getModel, AgentActivity::billableTokens, I18NConstants.CHART_BILLABLE_TOKENS);
	}

	/** The billable tokens of the agents using the most. */
	Map<String, Object> tokensByAgent() {
		return ranking(AgentExecution::getAgentName, AgentActivity::billableTokens,
			I18NConstants.CHART_BILLABLE_TOKENS);
	}

	/**
	 * The cost of the accounts whose runs cost most, one series for each currency.
	 */
	Map<String, Object> costByAccount() {
		return AgentActivity.withLoaded(_runs, () -> {
			List<AgentExecution> priced = _runs.stream().filter(run -> run.getCost() != null).toList();
			Map<String, CostTotals> costs = new HashMap<>();
			SortedSet<String> currencies = new TreeSet<>();
			groups(priced, this::accountName).forEach((account, runs) -> {
				CostTotals totals = CostTotals.of(runs);
				costs.put(account, totals);
				currencies.addAll(totals.currencies());
			});
			List<String> accounts = ranked(costs, CostTotals::rank);

			List<Object> datasets = new ArrayList<>();
			for (String currency : currencies) {
				datasets.add(rankedDataset(currency,
					accounts.stream().map(account -> Double.valueOf(costs.get(account).amount(currency))).toList(),
					Money.USD.equals(currency) ? VIOLET : BLUE));
			}
			// The currency is the legend: with one currency, it names the unit of the axis.
			return ranking(accounts, datasets, !currencies.isEmpty(), priced.isEmpty(), I18NConstants.CHART_NO_COSTS,
				map());
		}, TlAiExecutionFactory.getSessionAgentExecutionAttr(), TlAiExecutionFactory.getCostAgentExecutionAttr());
	}

	private String accountName(AgentExecution run) {
		Object owner = run.getSession() == null ? null : run.getSession().getOwner();
		if (owner == null) {
			return Resources.getInstance().getString(I18NConstants.CHART_NO_ACCOUNT);
		}
		Object visible = SearchExpression.discoverable(owner, _usesSecurity);
		return visible == null ? Resources.getInstance().getString(I18NConstants.CHART_OTHER_ACCOUNTS)
			: AgentActivity.label(visible);
	}

	/**
	 * @param color
	 *        The color where the configuration names colors.
	 * @param role
	 *        The color role where the theme decides about the color, <code>null</code> for a series
	 *        whose color has no meaning.
	 */
	private record TimeSeries(String label, ToLongFunction<AgentExecution> value, String color, ValueColor role) {
		// Pure data.
	}

	private static TimeSeries byStatus(TLClassifier status, String color, ValueColor role) {
		return new TimeSeries(AgentActivity.label(status), run -> status.equals(run.getStatus()) ? 1 : 0, color,
			role);
	}

	private static TimeSeries byCount(TLStructuredTypePart attribute, Function<AgentExecution, Long> count,
			String color) {
		return new TimeSeries(AgentActivity.label(attribute), run -> AgentActivity.count(count.apply(run)), color,
			null);
	}

	/**
	 * A chart with a bar for each day of the period, or for each month of a long one.
	 *
	 * <p>
	 * A day without runs keeps its place: a gap is as much of a finding as a peak.
	 * </p>
	 */
	private Map<String, Object> overTime(List<TimeSeries> allSeries) {
		// A period without start begins with its oldest run.
		LocalDate first = _period.first() != null ? _period.first()
			: _runs.stream().map(this::day).min(Comparator.naturalOrder()).orElse(_period.last());
		LocalDate last = _period.last();
		boolean monthly = ChronoUnit.DAYS.between(first, last) > MAX_DAILY_SPAN;

		Map<LocalDate, List<AgentExecution>> buckets = new TreeMap<>();
		if (monthly) {
			YearMonth lastMonth = YearMonth.from(last);
			for (YearMonth month = YearMonth.from(first); !month.isAfter(lastMonth); month = month.plusMonths(1)) {
				buckets.put(month.atDay(1), new ArrayList<>());
			}
		} else {
			for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
				buckets.put(day, new ArrayList<>());
			}
		}
		for (AgentExecution run : _runs) {
			LocalDate day = day(run);
			buckets.get(monthly ? day.withDayOfMonth(1) : day).add(run);
		}

		DateTimeFormatter format =
			DateTimeFormatter.ofPattern(monthly ? MONTH_PATTERN : DAY_PATTERN, ThreadContext.getLocale());
		List<Object> datasets = new ArrayList<>();
		for (TimeSeries series : allSeries) {
			datasets.add(dataset(series.label(),
				buckets.values().stream().map(runs -> Long.valueOf(runs.stream().mapToLong(series.value()).sum()))
					.toList(),
				series.color(), series.role()));
		}
		return chart(buckets.keySet().stream().map(format::format).toList(), datasets,
			map(
				MAINTAIN_ASPECT_RATIO, Boolean.FALSE,
				PLUGINS, map(
					LEGEND, map(POSITION, "bottom"),
					TITLE, emptyTitle(_runs.isEmpty(), I18NConstants.CHART_NO_RUNS)),
				SCALES, map(
					X, map(STACKED, Boolean.TRUE),
					Y, map(STACKED, Boolean.TRUE, BEGIN_AT_ZERO, Boolean.TRUE, TICKS, wholeNumbers()))));
	}

	private LocalDate day(AgentExecution run) {
		return _period.dayOf(run.getStartedAt());
	}

	/** A chart of the groups of runs with the highest sums. */
	private Map<String, Object> ranking(Function<AgentExecution, String> group, ToLongFunction<AgentExecution> value,
			ResKey seriesLabel) {
		Map<String, Long> sums = new HashMap<>();
		groups(_runs, group).forEach(
			(name, runs) -> sums.put(name, Long.valueOf(runs.stream().mapToLong(value).sum())));
		List<String> names = ranked(sums, Long::doubleValue);
		return ranking(names, List.of(rankedDataset(text(seriesLabel), names.stream().map(sums::get).toList(), BLUE)),
			false, _runs.isEmpty(), I18NConstants.CHART_NO_RUNS, wholeNumbers());
	}

	/**
	 * A chart with horizontal bars: their labels are words, which would be rotated or cut off below
	 * vertical ones.
	 *
	 * @param ticks
	 *        How the axis of the values is divided.
	 */
	private Map<String, Object> ranking(List<String> names, List<Object> datasets, boolean legend, boolean empty,
			ResKey emptyText, Map<String, Object> ticks) {
		return chart(names, datasets,
			map(
				INDEX_AXIS, Y,
				MAINTAIN_ASPECT_RATIO, Boolean.FALSE,
				PLUGINS, map(
					LEGEND, map(DISPLAY, Boolean.valueOf(legend)),
					TITLE, emptyTitle(empty, emptyText)),
				SCALES, map(X, map(BEGIN_AT_ZERO, Boolean.TRUE, TICKS, ticks))));
	}

	/** The ticks of an axis that counts: there is no half run. */
	private static Map<String, Object> wholeNumbers() {
		return map(PRECISION, Integer.valueOf(0));
	}

	private static Map<String, List<AgentExecution>> groups(List<AgentExecution> runs,
			Function<AgentExecution, String> group) {
		Map<String, List<AgentExecution>> result = new HashMap<>();
		for (AgentExecution run : runs) {
			result.computeIfAbsent(StringServices.nonNull(group.apply(run)), name -> new ArrayList<>()).add(run);
		}
		return result;
	}

	/** The names with the highest values, the highest first, those with the same value by name. */
	private static <T> List<String> ranked(Map<String, T> values, ToDoubleFunction<T> value) {
		return values.entrySet().stream()
			.sorted(Comparator
				.comparing((Map.Entry<String, T> entry) -> Double.valueOf(value.applyAsDouble(entry.getValue())),
					Collections.reverseOrder())
				.thenComparing(Map.Entry::getKey))
			.limit(MAX_RANKED)
			.map(Map.Entry::getKey)
			.toList();
	}

	private Map<String, Object> rankedDataset(String label, List<?> values, String color) {
		Map<String, Object> result = dataset(label, values, color, null);
		result.put(MAX_BAR_THICKNESS_KEY, Integer.valueOf(MAX_BAR_THICKNESS));
		return result;
	}

	private Map<String, Object> dataset(String label, List<?> values, String color, ValueColor role) {
		Map<String, Object> result = map(LABEL, label, DATA, values);
		if (_colors) {
			result.put(BACKGROUND_COLOR, color);
		} else if (role != null) {
			result.put(COLOR_ROLE, role.getExternalName());
		}
		return result;
	}

	/** The title saying why the chart shows nothing, hidden if it shows something. */
	private Map<String, Object> emptyTitle(boolean empty, ResKey emptyText) {
		Map<String, Object> result = map(
			DISPLAY, Boolean.valueOf(empty),
			TEXT, text(_period.inFuture() ? I18NConstants.CHART_PERIOD_IN_FUTURE : emptyText));
		if (_colors) {
			result.put(COLOR, GRAY);
		}
		return result;
	}

	private static Map<String, Object> chart(List<String> labels, List<Object> datasets, Map<String, Object> options) {
		return map(TYPE, BAR, DATA, map(LABELS, labels, DATASETS, datasets), OPTIONS, options);
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	private static Map<String, Object> map(Object... keysAndValues) {
		Map<String, Object> result = new LinkedHashMap<>();
		for (int n = 0; n < keysAndValues.length; n += 2) {
			result.put((String) keysAndValues[n], keysAndValues[n + 1]);
		}
		return result;
	}
}
