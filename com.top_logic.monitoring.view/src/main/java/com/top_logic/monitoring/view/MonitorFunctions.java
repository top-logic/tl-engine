/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.view;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.knowledge.monitor.UserMonitor;
import com.top_logic.knowledge.monitor.UserSession;
import com.top_logic.layout.view.command.CommandMetrics;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.metrics.MetricDisplay;
import com.top_logic.util.metrics.MetricInfo;
import com.top_logic.util.metrics.MetricPoint;
import com.top_logic.util.metrics.MetricTimeline;
import com.top_logic.util.metrics.MetricsService;
import com.top_logic.util.metrics.OperationResult;

/**
 * TL-Script functions reporting how the application is used over time: its metrics and the
 * logins of its users.
 *
 * @see PeriodCounts
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #runningCommands()} is called <code>monitorRunningCommands</code>. The functions
 *           describe the internals of the running application, which requires the operation
 *           {@link FunctionOperations#ADMINISTRATION} in a script evaluated with the access rights
 *           of the current user.
 */
@ScriptPrefix(MonitorFunctions.PREFIX)
@RequiresOperation(FunctionOperations.ADMINISTRATION)
public class MonitorFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "monitor";

	/** Key of the name of a metric. */
	public static final String NAME = "name";

	/** Key of the name of a metric for users. */
	public static final String LABEL = "label";

	/** Key of the unit of a metric defined by the application. */
	public static final String UNIT = "unit";

	/** Key of the information, whether a metric is defined by the application. */
	public static final String CUSTOM = "custom";

	/** Key of the name of a cluster node. */
	public static final String NODE = "node";

	/** Key of the tag values of a history. */
	public static final String TAGS = "tags";

	/** Key of the values of a history. */
	public static final String POINTS = "points";

	/** Key of the start of the time a value belongs to. */
	public static final String TIME = "time";

	/** Key of the number of measurements. */
	public static final String COUNT = "count";

	/** Key of the sum of the measured values. */
	public static final String SUM = "sum";

	/** Key of the smallest measured value. */
	public static final String MIN = "min";

	/** Key of the largest measured value. */
	public static final String MAX = "max";

	/** Key of the average of the measured values. */
	public static final String MEAN = "mean";

	/** Key of the name of a command. */
	public static final String COMMAND = "command";

	/** Key of the view containing a command. */
	public static final String VIEW = "view";

	/** Key of the number of executions of a command that ended with an error. */
	public static final String ERRORS = "errors";

	/** Key of a duration as text. */
	public static final String DURATION = "duration";

	/** Key of the longest duration as text. */
	public static final String MAX_DURATION = "maxDuration";

	private static final int MAX_COMMANDS = 10;

	/**
	 * The metrics whose history is recorded.
	 *
	 * <p>
	 * Each metric is a dictionary with its name under {@value #NAME}, its name for users under {@value #LABEL}
	 * and its unit under {@value #UNIT}. The value of {@value #CUSTOM} is <code>true</code> for a metric defined
	 * by the application.
	 * </p>
	 *
	 * @return The metrics, empty if the service <i>Metrics</i> is not running.
	 */
	@Label("Recorded metrics")
	public static List<Map<String, Object>> metrics() {
		if (!MetricsService.Module.INSTANCE.isActive()) {
			return List.of();
		}
		List<Map<String, Object>> result = new ArrayList<>();
		for (MetricInfo info : MetricsService.getInstance().getMetrics()) {
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put(NAME, info.name());
			entry.put(LABEL, info.label());
			entry.put(UNIT, info.unit());
			entry.put(CUSTOM, Boolean.valueOf(info.custom()));
			result.add(entry);
		}
		return result;
	}

	/**
	 * The cluster nodes that have recorded metrics.
	 *
	 * @param period
	 *        The time range ending now: {@value PeriodCounts#HOUR}, {@value PeriodCounts#DAY},
	 *        {@value PeriodCounts#WEEK}, {@value PeriodCounts#MONTH} or {@value PeriodCounts#YEAR}.
	 * @return The names of the nodes in alphabetical order.
	 */
	@Label("Cluster nodes with metrics")
	public static List<String> metricNodes(@StringDefault(PeriodCounts.DAY) String period) {
		if (!MetricsService.Module.INSTANCE.isActive()) {
			return List.of();
		}
		MetricsService service = MetricsService.getInstance();
		ChartPeriod range = period(service, period);
		return read(() -> service.getNodes(range.start(), range.end()));
	}

	/**
	 * The history of a metric.
	 *
	 * <p>
	 * There is one entry for each cluster node and each combination of tag values. It is a dictionary with the
	 * name of the node under {@value #NODE}, a dictionary with the tag values under {@value #TAGS} and the list
	 * of values under {@value #POINTS}. A metric that is the same on all nodes has no node.
	 * </p>
	 *
	 * <p>
	 * Each value is a dictionary with the start of its minute or hour under {@value #TIME}, the number of
	 * measurements under {@value #COUNT}, their sum under {@value #SUM}, their average under {@value #MEAN},
	 * and the smallest and largest value under {@value #MIN} and {@value #MAX}. For a duration, the values are
	 * seconds. For a counter, the sum is the number of events.
	 * </p>
	 *
	 * <p>
	 * A time range of up to one day has a value for each minute while these values are kept, any other one a value for each
	 * hour.
	 * </p>
	 *
	 * @param metric
	 *        The name of the metric, e.g. <code>jvm.memory.used</code>.
	 * @param from
	 *        The start of the time range, <code>null</code> for one day before its end.
	 * @param to
	 *        The end of the time range (exclusive), <code>null</code> for now.
	 * @param node
	 *        The name of the cluster node, <code>null</code> for all nodes.
	 * @return The history, empty if there are no values in the time range.
	 */
	@Label("History of a metric")
	public static List<Map<String, Object>> metricHistory(@Mandatory String metric, Date from, Date to, String node) {
		if (!MetricsService.Module.INSTANCE.isActive()) {
			return List.of();
		}
		MetricsService service = MetricsService.getInstance();
		metric(service, metric);
		long end = to == null ? System.currentTimeMillis() : to.getTime();
		long start = from == null ? end - TimeUnit.DAYS.toMillis(1) : from.getTime();

		List<Map<String, Object>> result = new ArrayList<>();
		for (MetricTimeline timeline : read(() -> service.query(metric, node, start, end))) {
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put(NODE, timeline.node());
			entry.put(TAGS, timeline.tags());
			entry.put(POINTS, timeline.points().stream().map(MonitorFunctions::toMap).toList());
			result.add(entry);
		}
		return result;
	}

	private static Map<String, Object> toMap(MetricPoint point) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(TIME, new Date(point.time()));
		result.put(COUNT, Long.valueOf(point.count()));
		result.put(SUM, Double.valueOf(point.sum()));
		result.put(MEAN, Double.valueOf(point.mean()));
		result.put(MIN, point.min());
		result.put(MAX, point.max());
		return result;
	}

	/**
	 * A chart with the history of metrics.
	 *
	 * <p>
	 * The result is a dictionary. The value of {@value MetricChart#CHART} is the configuration for a
	 * <code>&lt;chart&gt;</code>. It has a line for each cluster node and each combination of tag values, and the
	 * limits of the metrics. The value of {@value MetricChart#VALUE} is a text with the current value, for a
	 * number of events the total of the time range. If there are several lines, it is the most critical
	 * value of the first metric, or of the metric that has reached a limit.
	 * The value of {@value MetricChart#VALUES} is a text with the values of all lines. The value of
	 * {@value MetricChart#STATE} is <code>"ok"</code>, <code>"warning"</code> or <code>"error"</code>,
	 * depending on the limits the current values have reached.
	 * </p>
	 *
	 * @param metrics
	 *        The name of a metric or a list of names. All of them must have the same unit.
	 * @param period
	 *        The time range ending now: {@value PeriodCounts#HOUR}, {@value PeriodCounts#DAY},
	 *        {@value PeriodCounts#WEEK}, {@value PeriodCounts#MONTH} or {@value PeriodCounts#YEAR}.
	 * @param node
	 *        The name of the cluster node, <code>null</code> for all nodes.
	 * @param value
	 *        The displayed value: the average ({@value MetricChart#MEAN}) or the largest value
	 *        ({@value MetricChart#MAX}), the number of events of a counter ({@value MetricChart#SUM}) or the
	 *        number of measured durations ({@value MetricChart#COUNT}).
	 * @param tags
	 *        A dictionary with the list of displayed values for the names of tags, e.g.
	 *        <code>{"level": ["warn", "error"]}</code>. Without it, all values are displayed.
	 * @return The dictionary, <code>null</code> if the service <i>Metrics</i> is not running.
	 */
	@Label("Chart of metrics")
	public static Map<String, Object> metricChart(@Mandatory Object metrics,
			@StringDefault(PeriodCounts.DAY) String period, String node,
			@StringDefault(MetricChart.MEAN) String value, Object tags) {
		if (!MetricsService.Module.INSTANCE.isActive()) {
			return null;
		}
		MetricsService service = MetricsService.getInstance();
		List<MetricInfo> infos = new ArrayList<>();
		for (Object name : asList(metrics)) {
			infos.add(metric(service, (String) name));
		}
		Map<String, Collection<?>> displayedTags = new HashMap<>();
		if (tags instanceof Map<?, ?> map) {
			map.forEach((tag, values) -> displayedTags.put((String) tag, asList(values)));
		}
		ChartPeriod range = period(service, period);
		return read(() -> new MetricChart(service, infos, range, node, value, displayedTags,
			System.currentTimeMillis()).create());
	}

	private static Collection<?> asList(Object value) {
		return value instanceof Collection<?> list ? list : Collections.singletonList(value);
	}

	private static MetricInfo metric(MetricsService service, String name) {
		MetricInfo result = service.getMetric(name);
		if (result == null) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_METRIC__NAME.fill(name));
		}
		return result;
	}

	private static ChartPeriod period(MetricsService service, String period) {
		return ChartPeriod.create(period, Instant.now(), service.getInterval());
	}

	private static <T> T read(Query<T> query) {
		try {
			return query.execute();
		} catch (SQLException ex) {
			throw new TopLogicException(I18NConstants.ERROR_METRICS_NOT_READABLE, ex);
		}
	}

	/** Access to the stored history. */
	private interface Query<T> {
		T execute() throws SQLException;
	}

	/**
	 * The commands with the longest average duration.
	 *
	 * <p>
	 * Each command is a dictionary with its name under {@value #COMMAND}, its view under {@value #VIEW}, the
	 * number of its executions under {@value #COUNT}, the number of those that ended with an error under
	 * {@value #ERRORS}, the average and the longest duration in seconds under {@value #MEAN} and {@value #MAX}
	 * and as text under {@value #DURATION} and {@value #MAX_DURATION}. The executions on all selected cluster nodes are
	 * counted together.
	 * </p>
	 *
	 * @param period
	 *        The time range ending now: {@value PeriodCounts#HOUR}, {@value PeriodCounts#DAY},
	 *        {@value PeriodCounts#WEEK}, {@value PeriodCounts#MONTH} or {@value PeriodCounts#YEAR}. The values are
	 *        stored for whole hours.
	 * @param node
	 *        The name of the cluster node, <code>null</code> for all nodes.
	 * @return Up to ten commands, the slowest first.
	 */
	@Label("Slowest commands")
	public static List<Map<String, Object>> slowCommands(@StringDefault(PeriodCounts.DAY) String period, String node) {
		if (!MetricsService.Module.INSTANCE.isActive()) {
			return List.of();
		}
		MetricsService service = MetricsService.getInstance();
		ChartPeriod range = period(service, period);
		Map<List<String>, CommandTotal> totals = new HashMap<>();
		List<MetricTimeline> history =
			read(() -> service.queryDetails(CommandMetrics.COMMANDS, node, range.start(), range.end()));
		for (MetricTimeline timeline : history) {
			Map<String, String> tags = timeline.tags();
			String command = tags.get(CommandMetrics.COMMAND_TAG);
			String view = tags.get(CommandMetrics.VIEW_TAG);
			boolean error = OperationResult.ERROR.getTagValue().equals(tags.get(OperationResult.TAG));
			for (MetricPoint point : timeline.points()) {
				totals.merge(List.of(command, view), new CommandTotal(point.count(), error ? point.count() : 0,
					point.sum(), point.max() == null ? point.mean() : point.max()), CommandTotal::add);
			}
		}
		return totals.entrySet().stream()
			.filter(entry -> entry.getValue().count() > 0)
			.sorted(Comparator.comparingDouble(entry -> -entry.getValue().mean()))
			.limit(MAX_COMMANDS)
			.map(entry -> {
				CommandTotal total = entry.getValue();
				Map<String, Object> result = new LinkedHashMap<>();
				result.put(COMMAND, entry.getKey().get(0));
				result.put(VIEW, entry.getKey().get(1));
				result.put(COUNT, Long.valueOf(total.count()));
				result.put(ERRORS, Long.valueOf(total.errors()));
				result.put(MEAN, Double.valueOf(total.mean()));
				result.put(MAX, Double.valueOf(total.max()));
				result.put(DURATION, MetricDisplay.SECONDS.format(total.mean()));
				result.put(MAX_DURATION, MetricDisplay.SECONDS.format(total.max()));
				return result;
			}).toList();
	}

	/** Summary of the executions of a command. */
	private record CommandTotal(long count, long errors, double sum, double max) {

		CommandTotal add(CommandTotal other) {
			return new CommandTotal(count + other.count, errors + other.errors, sum + other.sum,
				Math.max(max, other.max));
		}

		double mean() {
			return sum / count;
		}
	}

	/**
	 * The commands currently running on this cluster node.
	 *
	 * <p>
	 * Each command is a dictionary with its name under {@value #COMMAND}, its view under {@value #VIEW} and the
	 * number of its running executions under {@value #COUNT}. The time since the start of the oldest one is given
	 * in seconds under {@value #MAX} and as text under {@value #MAX_DURATION}. A command waiting for the user is
	 * not running.
	 * </p>
	 *
	 * @return The commands, the one running for the longest time first.
	 */
	@Label("Running commands")
	public static List<Map<String, Object>> runningCommands() {
		return CommandMetrics.getRunning().stream().map(running -> {
			Map<String, Object> result = new LinkedHashMap<>();
			result.put(COMMAND, running.tags().get(CommandMetrics.COMMAND_TAG));
			result.put(VIEW, running.tags().get(CommandMetrics.VIEW_TAG));
			result.put(COUNT, Integer.valueOf(running.count()));
			result.put(MAX, Double.valueOf(running.seconds()));
			result.put(MAX_DURATION, MetricDisplay.SECONDS.format(running.seconds()));
			return result;
		}).toList();
	}

	/**
	 * The number of user sessions begun in each period of a time range.
	 *
	 * <p>
	 * The periods are hours, days, weeks, months or years in the time zone of the current user,
	 * the first one being the one containing the start of the range. Each period is a dictionary
	 * with its start under {@value PeriodCounts#START} and the number of logins in it under
	 * {@value PeriodCounts#COUNT}; a period without login is reported with a count of zero.
	 * </p>
	 *
	 * @param from
	 *        The start of the range (inclusive), <code>null</code> to start with the first
	 *        recorded login.
	 * @param to
	 *        The end of the range (exclusive), <code>null</code> to end now.
	 * @param period
	 *        The length of a period: {@value PeriodCounts#HOUR}, {@value PeriodCounts#DAY},
	 *        {@value PeriodCounts#WEEK}, {@value PeriodCounts#MONTH} or {@value PeriodCounts#YEAR}.
	 * @return The periods in their order in time, empty if the range contains no login and has no
	 *         start.
	 */
	@Label("Logins per period")
	public static List<Map<String, Object>> sessionLogins(Date from, Date to,
			@StringDefault(PeriodCounts.DAY) String period) {
		Date end = to == null ? new Date() : to;
		List<Date> logins = new ArrayList<>();
		for (UserSession session : UserMonitor.userSessions(from == null ? new Date(0) : from, end)) {
			Date login = session.getLogin();
			if (login != null) {
				logins.add(login);
			}
		}
		return PeriodCounts.count(logins, from, end, period, CalendarUtil.createCalendarInUserTimeZone());
	}

}
