/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.view;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.util.Resources;
import com.top_logic.util.metrics.MetricDisplay;
import com.top_logic.util.metrics.MetricInfo;
import com.top_logic.util.metrics.MetricPoint;
import com.top_logic.util.metrics.MetricState;
import com.top_logic.util.metrics.MetricTimeline;
import com.top_logic.util.metrics.MetricsService;
import com.top_logic.util.metrics.TagLabels;
import com.top_logic.util.metrics.ThresholdConfig;

/**
 * Chart of the history of metrics as configuration of Chart.js, with their current value.
 *
 * <p>
 * Each cluster node and each combination of tag values has a line of its own. Values of different nodes are
 * never added.
 * </p>
 */
class MetricChart {

	/** Key of the configuration of the chart in the {@link #create() result}. */
	static final String CHART = "chart";

	/** Key of the text with the current value in the {@link #create() result}. */
	static final String VALUE = "value";

	/** Key of the text with the values of all lines in the {@link #create() result}. */
	static final String VALUES = "values";

	/** Key of the name of the {@link MetricState} in the {@link #create() result}. */
	static final String STATE = "state";

	/** Displays the average of the measured values. */
	static final String MEAN = "mean";

	/** Displays the largest measured value. */
	static final String MAX = "max";

	/** Displays the number of events a counter has counted. */
	static final String SUM = "sum";

	/** Displays the number of measured durations. */
	static final String COUNT = "count";

	private static final double BYTES_PER_MEGABYTE = 1024 * 1024;

	/** Number of recordings, after which a value is not current any more. */
	private static final int CURRENT_RECORDINGS = 3;

	/** Colors of tag values with a meaning. */
	private static final Map<String, ValueColor> ROLES = Map.of(
		"success", ValueColor.SUCCESS,
		"rejected", ValueColor.WARNING,
		"conflict", ValueColor.WARNING,
		"warning", ValueColor.WARNING,
		"warn", ValueColor.WARNING,
		"failure", ValueColor.ERROR,
		"error", ValueColor.ERROR);

	private final MetricsService _service;

	private final List<MetricInfo> _metrics;

	private final ChartPeriod _period;

	private final String _node;

	private final String _aggregation;

	private final Map<String, ? extends Collection<?>> _tags;

	private final long _now;

	/**
	 * Creates a {@link MetricChart}.
	 *
	 * @param metrics
	 *        The metrics to display, all of the same {@link MetricDisplay}.
	 * @param node
	 *        The cluster node, <code>null</code> for all nodes.
	 * @param aggregation
	 *        {@link #MEAN}, {@link #MAX}, {@link #SUM} or {@link #COUNT}.
	 * @param tags
	 *        The displayed values of tags by the names of the tags. All values of other tags are displayed.
	 * @param now
	 *        The current time in milliseconds since the epoch.
	 */
	MetricChart(MetricsService service, List<MetricInfo> metrics, ChartPeriod period, String node, String aggregation,
			Map<String, ? extends Collection<?>> tags, long now) {
		_service = service;
		_metrics = metrics;
		_period = period;
		_node = node;
		_aggregation = aggregation;
		_tags = tags;
		_now = now;
	}

	/**
	 * The result for the dashboard.
	 */
	Map<String, Object> create() throws SQLException {
		List<Line> lines = new ArrayList<>();
		List<Line> current = new ArrayList<>();
		long currentStart = _now - CURRENT_RECORDINGS * Math.max(_service.getInterval(), 60 * 1000L);
		for (MetricInfo metric : _metrics) {
			lines.addAll(load(metric, _period.start(), _period.end()));
			current.addAll(load(metric, currentStart, _now + 1));
		}
		boolean showNode = lines.stream().map(line -> line.timeline().node()).filter(Objects::nonNull).distinct().count() > 1;

		List<Object> datasets = new ArrayList<>();
		for (Line line : lines) {
			datasets.add(dataset(line, showNode));
		}
		if (!isTotal() && !lines.isEmpty()) {
			addLimits(datasets);
		}

		Map<String, Object> result = new LinkedHashMap<>();
		result.put(CHART, chart(datasets));
		addValue(result, isTotal() ? lines : current, current, showNode);
		return result;
	}

	private boolean isTotal() {
		return SUM.equals(_aggregation) || COUNT.equals(_aggregation);
	}

	private List<Line> load(MetricInfo metric, long from, long to) throws SQLException {
		return _service.query(metric.name(), _node, from, to).stream()
			.filter(timeline -> !timeline.points().isEmpty() && isDisplayed(timeline.tags()))
			.map(timeline -> new Line(metric, timeline))
			.sorted(Comparator.comparing((Line line) -> line.timeline().tags().toString())
				.thenComparing(line -> Objects.requireNonNullElse(line.timeline().node(), "")))
			.toList();
	}

	private boolean isDisplayed(Map<String, String> tags) {
		return _tags.entrySet().stream().allMatch(entry -> entry.getValue().contains(tags.get(entry.getKey())));
	}

	private Map<String, Object> dataset(Line line, boolean showNode) {
		Object[] values = values(line);
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("label", text(label(line, _metrics.size() > 1, showNode)));
		result.put("data", Arrays.asList(values));
		line.timeline().tags().values().stream().map(ROLES::get).filter(Objects::nonNull).findFirst()
			.ifPresent(role -> result.put("colorRole", role.getExternalName()));
		if (!isTotal()) {
			result.put("pointRadius", pointSizes(values));
			result.put("borderWidth", Integer.valueOf(2));
		}
		return result;
	}

	private Object[] values(Line line) {
		MetricPoint[] sections = new MetricPoint[_period.starts().size()];
		for (MetricPoint point : line.timeline().points()) {
			// An hour can start before the first section.
			int index = Math.max(0, _period.indexOf(point.time()));
			sections[index] = append(sections[index], point);
		}
		Object[] result = new Object[sections.length];
		for (int n = 0; n < result.length; n++) {
			if (sections[n] != null) {
				result[n] = Double.valueOf(scale(line.metric().display(), value(sections[n])));
			}
		}
		return result;
	}

	private static MetricPoint append(MetricPoint a, MetricPoint b) {
		if (a == null) {
			return b;
		}
		return new MetricPoint(a.time(), a.count() + b.count(), a.sum() + b.sum(),
			a.min() == null || b.min() == null ? null : Double.valueOf(Math.min(a.min(), b.min())),
			a.max() == null || b.max() == null ? null : Double.valueOf(Math.max(a.max(), b.max())));
	}

	private double value(MetricPoint point) {
		return switch (_aggregation) {
			case SUM -> point.sum();
			case COUNT -> point.count();
			case MAX -> point.max() == null ? point.mean() : point.max().doubleValue();
			default -> point.mean();
		};
	}

	/** Only a value without neighbors needs a point, since there is no line to see. */
	private static List<Integer> pointSizes(Object[] values) {
		List<Integer> result = new ArrayList<>(values.length);
		for (int n = 0; n < values.length; n++) {
			boolean isolated = (n == 0 || values[n - 1] == null) && (n == values.length - 1 || values[n + 1] == null);
			result.add(Integer.valueOf(isolated ? 3 : 0));
		}
		return result;
	}

	private void addLimits(List<Object> datasets) {
		for (MetricInfo metric : _metrics) {
			ThresholdConfig threshold = _service.getThreshold(metric.name());
			if (threshold != null) {
				addLimit(datasets, metric, threshold.getWarning(), I18NConstants.LIMIT_WARNING, ValueColor.WARNING);
				addLimit(datasets, metric, threshold.getError(), I18NConstants.LIMIT_ERROR, ValueColor.ERROR);
			}
		}
	}

	private void addLimit(List<Object> datasets, MetricInfo metric, Double limit, ResKey label, ValueColor role) {
		if (limit == null) {
			return;
		}
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("label", text(label));
		result.put("data", Collections.nCopies(_period.starts().size(),
			Double.valueOf(scale(metric.display(), limit.doubleValue()))));
		result.put("colorRole", role.getExternalName());
		result.put("borderDash", List.of(Integer.valueOf(6), Integer.valueOf(4)));
		result.put("borderWidth", Integer.valueOf(1));
		result.put("pointRadius", Integer.valueOf(0));
		datasets.add(result);
	}

	private Map<String, Object> chart(List<Object> datasets) {
		MetricInfo first = _metrics.get(0);
		boolean count = COUNT.equals(_aggregation);
		String unit = count ? null : switch (first.display()) {
			case BYTES -> "MB";
			case SECONDS -> "s";
			default -> first.unit();
		};
		Map<String, Object> ticks = !count && first.display() == MetricDisplay.PERCENT
			? Map.of("format", Map.of("style", "percent", "maximumFractionDigits", Integer.valueOf(1)))
			: isTotal() ? Map.of("precision", Integer.valueOf(0)) : Map.of();
		Boolean stacked = Boolean.valueOf(isTotal());
		Map<String, Object> valueAxis = new LinkedHashMap<>();
		valueAxis.put("stacked", stacked);
		valueAxis.put("beginAtZero", Boolean.TRUE);
		valueAxis.put("ticks", ticks);
		valueAxis.put("title", Map.of("display", Boolean.valueOf(unit != null), "text", unit == null ? "" : unit));
		// Tiny values are not worth a scale of their own.
		if (!count && first.display() == MetricDisplay.PERCENT) {
			valueAxis.put("suggestedMax", Double.valueOf(0.1));
		} else if (!count && first.display() == MetricDisplay.SECONDS) {
			valueAxis.put("suggestedMax", Double.valueOf(0.01));
		}
		return Map.of(
			"type", isTotal() ? "bar" : "line",
			"data", Map.of("labels", _period.labels(), "datasets", datasets),
			"options", Map.of(
				"maintainAspectRatio", Boolean.FALSE,
				"animation", Boolean.FALSE,
				"interaction", Map.of("mode", "index", "intersect", Boolean.FALSE),
				"plugins", Map.of("legend",
					Map.of("display", Boolean.valueOf(datasets.size() > 1), "position", "bottom",
						"labels", Map.of("boxWidth", Integer.valueOf(12)))),
				"scales", Map.of(
					"x", Map.of("stacked", stacked,
						"ticks", Map.of("autoSkip", Boolean.TRUE, "autoSkipPadding", Integer.valueOf(16), "maxRotation",
							Integer.valueOf(0))),
					"y", valueAxis)));
	}

	/** The value in the unit of the axis. */
	private double scale(MetricDisplay display, double value) {
		return display == MetricDisplay.BYTES && !COUNT.equals(_aggregation) ? value / BYTES_PER_MEGABYTE : value;
	}

	/**
	 * Adds the value for the head of the tile: for numbers of events, the total of the period on the node with
	 * the most events, otherwise the {@link #mostCritical(List) most critical} current value.
	 */
	private void addValue(Map<String, Object> result, List<Line> lines, List<Line> current, boolean showNode) {
		MetricState state = current.stream().map(this::state).filter(Objects::nonNull)
			.max(Comparator.naturalOrder()).orElse(null);
		result.put(STATE, state == null ? null : state.getExternalName());

		if (lines.isEmpty()) {
			return;
		}
		MetricInfo first = lines.get(0).metric();
		result.put(VALUE, isTotal() ? format(first, highestTotal(lines)) : mostCritical(lines));
		result.put(VALUES, lines.stream()
			.map(line -> text(label(line, true, showNode)) + ": " + format(line.metric(), currentValue(line)))
			.collect(Collectors.joining("\n")));
	}

	/** The state of the last value of a line, <code>null</code> for a metric without limits. */
	private MetricState state(Line line) {
		ThresholdConfig threshold = _service.getThreshold(line.metric().name());
		if (threshold == null || COUNT.equals(_aggregation)) {
			return null;
		}
		double value = value(line.last());
		return exceeds(threshold, threshold.getError(), value) ? MetricState.ERROR
			: exceeds(threshold, threshold.getWarning(), value) ? MetricState.WARNING : MetricState.OK;
	}

	private static boolean exceeds(ThresholdConfig threshold, Double limit, double value) {
		return limit != null && threshold.getDirection().exceeds(value, limit.doubleValue());
	}

	/** Without a limit that has been reached, only the first metric counts, e.g. the used, not the reserved memory. */
	private String mostCritical(List<Line> lines) {
		boolean limitReached = lines.stream().map(this::state).anyMatch(state -> state != null && state != MetricState.OK);
		MetricInfo first = lines.get(0).metric();
		Line result = lines.stream()
			.filter(line -> limitReached || line.metric() == first)
			.max(Comparator.comparing(this::state, Comparator.nullsFirst(Comparator.naturalOrder()))
				.thenComparingDouble(this::criticality))
			.get();
		return format(result.metric(), currentValue(result));
	}

	private double criticality(Line line) {
		ThresholdConfig threshold = _service.getThreshold(line.metric().name());
		double value = currentValue(line);
		return threshold != null && threshold.getDirection() == ThresholdConfig.Direction.BELOW ? -value : value;
	}

	private double highestTotal(List<Line> lines) {
		Map<String, Double> totals = new HashMap<>();
		for (Line line : lines) {
			totals.merge(Objects.requireNonNullElse(line.timeline().node(), ""), currentValue(line), Double::sum);
		}
		return Collections.max(totals.values());
	}

	private double currentValue(Line line) {
		return isTotal() ? line.timeline().points().stream().mapToDouble(this::value).sum() : value(line.last());
	}

	private String format(MetricInfo metric, double value) {
		return COUNT.equals(_aggregation) ? MetricDisplay.NUMBER.format(value) : metric.format(value);
	}

	private ResKey label(Line line, boolean showMetric, boolean showNode) {
		MetricInfo metric = line.metric();
		Map<String, String> tags = new LinkedHashMap<>(line.timeline().tags());
		// The only displayed value distinguishes nothing.
		tags.keySet().removeIf(tag -> _tags.containsKey(tag) && _tags.get(tag).size() == 1);
		ResKey tagsLabel = tags.isEmpty() ? null : TagLabels.label(tags);
		ResKey result = tagsLabel == null ? metric.label()
			: showMetric ? I18NConstants.LINE__METRIC_PART.fill(metric.label(), tagsLabel) : tagsLabel;
		return showNode ? I18NConstants.LINE__METRIC_PART.fill(result, line.timeline().node()) : result;
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	/**
	 * The history of a metric for one combination of tag values on one cluster node.
	 */
	private record Line(MetricInfo metric, MetricTimeline timeline) {

		MetricPoint last() {
			List<MetricPoint> points = timeline.points();
			return points.get(points.size() - 1);
		}
	}

}
