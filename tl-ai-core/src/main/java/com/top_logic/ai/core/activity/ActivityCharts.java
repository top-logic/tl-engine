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
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.util.Resources;

/**
 * Charts of the agent activity monitor, as configurations of Chart.js.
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
 *
 * @param <T>
 *        What the charts count: runs, or the usage of an hour.
 *
 * @see RunCharts
 * @see UsageCharts
 */
abstract class ActivityCharts<T> {

	/** Beyond this number of days between the first and the last one, a bar stands for a month. */
	private static final int MAX_DAILY_SPAN = 120;

	/** How many bars a ranking shows at most; what is behind is the business of the tables. */
	private static final int MAX_RANKED = 10;

	private static final int MAX_BAR_THICKNESS = 26;

	private static final String DAY_PATTERN = "dd.MM.";

	private static final String MONTH_PATTERN = "MM.yyyy";

	static final String GREEN = "#04a38d";

	static final String RED = "#d3181b";

	static final String YELLOW = "#d3a118";

	static final String GRAY = "#8a8a8a";

	static final String BLUE = "#2968c8";

	static final String PINK = "#c82968";

	static final String PURPLE = "#6829c8";

	/** The color of dollars, which tells them apart from the system currency at a glance. */
	static final String VIOLET = "#8a3ffc";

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

	static final String SCALES = "scales";

	static final String X = "x";

	private static final String Y = "y";

	private static final String STACKED = "stacked";

	private static final String BEGIN_AT_ZERO = "beginAtZero";

	static final String TICKS = "ticks";

	private static final String PRECISION = "precision";

	private static final String FORMAT = "format";

	private static final String MINIMUM_FRACTION_DIGITS = "minimumFractionDigits";

	private static final String MAXIMUM_FRACTION_DIGITS = "maximumFractionDigits";

	private final ActivityPeriod _period;

	private final List<T> _items;

	private final Function<T, Date> _time;

	private final ResKey _emptyText;

	private final boolean _colors;

	/**
	 * Creates {@link ActivityCharts}.
	 *
	 * @param period
	 *        The period the charts show.
	 * @param items
	 *        What happened in the period.
	 * @param time
	 *        When it happened.
	 * @param emptyText
	 *        What a chart says when nothing happened.
	 * @param colors
	 *        Whether the configurations name the colors of the series and the title.
	 */
	ActivityCharts(ActivityPeriod period, List<T> items, Function<T, Date> time, ResKey emptyText, boolean colors) {
		_period = period;
		_items = items;
		_time = time;
		_emptyText = emptyText;
		_colors = colors;
	}

	/** What happened in the period. */
	final List<T> items() {
		return _items;
	}

	/**
	 * One of the parts the bars of a chart over time are stacked of.
	 *
	 * @param value
	 *        The height of the part in a bar standing for the given items.
	 * @param color
	 *        The color where the configuration names colors.
	 * @param role
	 *        The color role where the theme decides about the color, <code>null</code> for a series
	 *        whose color has no meaning.
	 */
	record TimeSeries<T>(String label, Function<List<T>, Number> value, String color, ValueColor role) {

		/** The series adding up the given number of each item. */
		static <T> TimeSeries<T> sum(String label, ToLongFunction<T> count, String color, ValueColor role) {
			return new TimeSeries<>(label, items -> Long.valueOf(items.stream().mapToLong(count).sum()), color,
				role);
		}
	}

	/** A chart over time of numbers that are counted. */
	final Map<String, Object> countsOverTime(List<TimeSeries<T>> allSeries) {
		return overTime(allSeries, _items.isEmpty(), _emptyText, wholeNumbers());
	}

	/**
	 * A chart with a bar for each day of the period, or for each month of a long one.
	 *
	 * <p>
	 * A day on which nothing happened keeps its place: a gap is as much of a finding as a peak.
	 * </p>
	 *
	 * @param empty
	 *        Whether the chart shows nothing but the given text.
	 * @param ticks
	 *        How the axis of the values is divided.
	 */
	final Map<String, Object> overTime(List<TimeSeries<T>> allSeries, boolean empty, ResKey emptyText,
			Map<String, Object> ticks) {
		// A period without start begins with the oldest item.
		LocalDate first = _period.first() != null ? _period.first()
			: _items.stream().map(this::day).min(Comparator.naturalOrder()).orElse(_period.last());
		LocalDate last = _period.last();
		boolean monthly = ChronoUnit.DAYS.between(first, last) > MAX_DAILY_SPAN;

		Map<LocalDate, List<T>> buckets = new TreeMap<>();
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
		for (T item : _items) {
			LocalDate day = day(item);
			buckets.get(monthly ? day.withDayOfMonth(1) : day).add(item);
		}

		DateTimeFormatter format =
			DateTimeFormatter.ofPattern(monthly ? MONTH_PATTERN : DAY_PATTERN, ThreadContext.getLocale());
		List<Object> datasets = new ArrayList<>();
		for (TimeSeries<T> series : allSeries) {
			datasets.add(dataset(series.label(), buckets.values().stream().map(series.value()).toList(),
				series.color(), series.role()));
		}
		return chart(buckets.keySet().stream().map(format::format).toList(), datasets,
			map(
				MAINTAIN_ASPECT_RATIO, Boolean.FALSE,
				PLUGINS, map(
					LEGEND, map(POSITION, "bottom"),
					TITLE, emptyTitle(empty, emptyText)),
				SCALES, map(
					X, map(STACKED, Boolean.TRUE),
					Y, map(STACKED, Boolean.TRUE, BEGIN_AT_ZERO, Boolean.TRUE, TICKS, ticks))));
	}

	private LocalDate day(T item) {
		return _period.dayOf(_time.apply(item));
	}

	/** A chart of the groups of items with the highest sums. */
	final Map<String, Object> ranking(Function<T, String> group, ToLongFunction<T> value, ResKey seriesLabel) {
		Map<String, Long> sums = new HashMap<>();
		groups(_items, group).forEach(
			(name, items) -> sums.put(name, Long.valueOf(items.stream().mapToLong(value).sum())));
		List<String> names = ranked(sums, Long::doubleValue);
		return ranking(names, List.of(rankedDataset(text(seriesLabel), names.stream().map(sums::get).toList(), BLUE)),
			false, _items.isEmpty(), _emptyText, wholeNumbers());
	}

	/**
	 * A chart with horizontal bars: their labels are words, which would be rotated or cut off below
	 * vertical ones.
	 *
	 * @param ticks
	 *        How the axis of the values is divided.
	 */
	final Map<String, Object> ranking(List<String> names, List<Object> datasets, boolean legend, boolean empty,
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

	/** The ticks of an axis that counts: there is no half run or token. */
	private static Map<String, Object> wholeNumbers() {
		return map(PRECISION, Integer.valueOf(0));
	}

	/**
	 * The ticks of an axis of amounts of money, written with two to four decimals like the cost of a
	 * run. Chart.js writes the values of a tooltip in the format of the ticks, too.
	 */
	static Map<String, Object> amounts() {
		return map(FORMAT, map(
			MINIMUM_FRACTION_DIGITS, Integer.valueOf(2),
			MAXIMUM_FRACTION_DIGITS, Integer.valueOf(4)));
	}

	static <T> Map<String, List<T>> groups(List<T> items, Function<T, String> group) {
		Map<String, List<T>> result = new HashMap<>();
		for (T item : items) {
			result.computeIfAbsent(StringServices.nonNull(group.apply(item)), name -> new ArrayList<>()).add(item);
		}
		return result;
	}

	/** The names with the highest values, the highest first, those with the same value by name. */
	static <V> List<String> ranked(Map<String, V> values, ToDoubleFunction<V> value) {
		return values.entrySet().stream()
			.sorted(Comparator
				.comparing((Map.Entry<String, V> entry) -> Double.valueOf(value.applyAsDouble(entry.getValue())),
					Collections.reverseOrder())
				.thenComparing(Map.Entry::getKey))
			.limit(MAX_RANKED)
			.map(Map.Entry::getKey)
			.toList();
	}

	final Map<String, Object> rankedDataset(String label, List<?> values, String color) {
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

	static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	static Map<String, Object> map(Object... keysAndValues) {
		Map<String, Object> result = new LinkedHashMap<>();
		for (int n = 0; n < keysAndValues.length; n += 2) {
			result.put((String) keysAndValues[n], keysAndValues[n + 1]);
		}
		return result;
	}
}
