/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table.filter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.WithEmptiness;

import com.top_logic.table.ColumnFilter;
import com.top_logic.table.FilterInput;
import com.top_logic.table.FilterState;
import com.top_logic.table.MatchCounts;
import com.top_logic.table.Option;

/**
 * A {@link ColumnFilter} accepting cell values contained in a user-selected set of
 * {@link Option}s. Reports {@link #countsMatches()} so a view can show facet counts.
 *
 * <p>
 * The options are either fixed (e.g. the classifiers of an enumeration), or the values
 * {@link #occurring(Function, BoundCodec, int) occurring} in the rows of the table. A cell value
 * stands for the option values its {@link #keys(Object) keys} name: the value itself by default,
 * the elements of a cell holding several values, or the day of a point in time. A cell matches if
 * one of its keys is selected.
 * </p>
 *
 * <p>
 * Unless created for a column whose cells always hold a value, the filter offers
 * {@link Option#NO_VALUE "no value"} as the last option, whether or not a cell of the table is
 * currently empty, so that a filter for the empty cells can be set up in advance.
 * </p>
 *
 * <p>
 * The occurring values are always offered. A column holding more distinct values than the maximum
 * {@link #needsSearch(MatchCounts) needs a search}: only the values whose label contains a search
 * text are shown, at most the maximum number at a time, see
 * {@link #options(MatchCounts, OptionsFilterState, String)}.
 * </p>
 *
 * @param <V>
 *        The cell value type.
 */
public class OptionsColumnFilter<V> implements ColumnFilter<V> {

	/** The option standing for the cells holding no value, see {@link Option#NO_VALUE}. */
	private static final Option NO_VALUE_OPTION = new Option(Option.NO_VALUE, I18NConstants.VALUE_NONE);

	/** The {@link #keys(Object) keys} of a cell holding no value. */
	private static final List<Object> NO_VALUE_KEYS = List.of(Option.NO_VALUE);

	private final List<Option> _options;

	private final Function<? super V, ? extends Collection<?>> _keys;

	private final BoundCodec<Object> _codec;

	private final int _maxValues;

	private final Comparator<Object> _order;

	private final boolean _noValue;

	/**
	 * Creates an {@link OptionsColumnFilter} over the given options, a cell value standing for
	 * itself.
	 */
	public OptionsColumnFilter(List<Option> options) {
		this(options, OptionsColumnFilter::self);
	}

	/**
	 * Creates an {@link OptionsColumnFilter} over the given options.
	 *
	 * @param options
	 *        The options offered.
	 * @param keys
	 *        The option values a cell value stands for, see {@link #keys(Object)}.
	 */
	public OptionsColumnFilter(List<Option> options, Function<? super V, ? extends Collection<?>> keys) {
		this(options, keys, true);
	}

	/**
	 * Creates an {@link OptionsColumnFilter} over the given options.
	 *
	 * @param options
	 *        The options offered.
	 * @param keys
	 *        The option values a cell value stands for, see {@link #keys(Object)}.
	 * @param noValue
	 *        Whether {@link Option#NO_VALUE "no value"} is offered, see {@link #offersNoValue()};
	 *        {@code false} only for a column whose cells always hold a value.
	 */
	public OptionsColumnFilter(List<Option> options, Function<? super V, ? extends Collection<?>> keys,
			boolean noValue) {
		this(List.copyOf(options), keys, null, 0, null, noValue);
	}

	private OptionsColumnFilter(List<Option> options, Function<? super V, ? extends Collection<?>> keys,
			BoundCodec<Object> codec, int maxValues, Comparator<Object> order, boolean noValue) {
		_options = options;
		_keys = keys;
		_codec = codec;
		_maxValues = maxValues;
		_order = order;
		_noValue = noValue;
	}

	/**
	 * An {@link OptionsColumnFilter} whose options are the values occurring in the rows of the
	 * table, the {@link MatchCounts#values() facet values} of its column.
	 *
	 * <p>
	 * Of a column holding more than the given number of distinct values, at most that number is
	 * shown at a time, narrowed down by a search text, see {@link #needsSearch(MatchCounts)}.
	 * </p>
	 *
	 * @param keys
	 *        The option values a cell value stands for, see {@link #keys(Object)}. A cell value
	 *        that is no single value of the column (e.g. a collection of values) must be mapped to
	 *        the keys of its elements.
	 * @param codec
	 *        Writes an option value as its label and to and from its persistent form. An option
	 *        value it cannot write persistently ({@link BoundCodec#toJson(Object)} answering
	 *        {@code null}) makes a selection holding it not persistable.
	 * @param maxValues
	 *        The maximum number of values shown at a time.
	 */
	public static <V, K> OptionsColumnFilter<V> occurring(Function<? super V, ? extends Collection<? extends K>> keys,
			BoundCodec<K> codec, int maxValues) {
		return occurring(keys, codec, maxValues, null);
	}

	/**
	 * An {@link OptionsColumnFilter} whose options are the values occurring in the rows of the
	 * table, as {@link #occurring(Function, BoundCodec, int)}, listed in the given order.
	 *
	 * @param order
	 *        The order of the values, see {@link #facetOrder()}; {@code null} for the order of the
	 *        column.
	 */
	public static <V, K> OptionsColumnFilter<V> occurring(Function<? super V, ? extends Collection<? extends K>> keys,
			BoundCodec<K> codec, int maxValues, Comparator<? super K> order) {
		return occurring(keys, codec, maxValues, order, true);
	}

	/**
	 * An {@link OptionsColumnFilter} whose options are the values occurring in the rows of the
	 * table, as {@link #occurring(Function, BoundCodec, int, Comparator)}.
	 *
	 * @param noValue
	 *        Whether {@link Option#NO_VALUE "no value"} is offered, see {@link #offersNoValue()};
	 *        {@code false} only for a column whose cells always hold a value.
	 */
	@SuppressWarnings("unchecked")
	public static <V, K> OptionsColumnFilter<V> occurring(Function<? super V, ? extends Collection<? extends K>> keys,
			BoundCodec<K> codec, int maxValues, Comparator<? super K> order, boolean noValue) {
		return new OptionsColumnFilter<>(null, keys, (BoundCodec<Object>) codec, maxValues,
			(Comparator<Object>) order, noValue);
	}

	@Override
	public Comparator<Object> facetOrder() {
		return _order;
	}

	private static Collection<Object> self(Object value) {
		return value == null ? List.of() : List.of(value);
	}

	/**
	 * Whether the options are the values occurring in the rows of the table, instead of fixed
	 * {@link #options()}.
	 */
	public boolean isOccurring() {
		return _options == null;
	}

	/**
	 * The fixed options offered by this filter, empty for a filter offering the
	 * {@link #isOccurring() occurring values}.
	 */
	public List<Option> options() {
		return _options == null ? List.of() : _options;
	}

	/**
	 * Whether this filter offers {@link Option#NO_VALUE "no value"} as its last option, whether or
	 * not a cell of the table is currently empty.
	 *
	 * <p>
	 * Only a filter of a column whose cells always hold a value does not.
	 * </p>
	 */
	public boolean offersNoValue() {
		return _noValue;
	}

	/**
	 * The options a filter editor offers for a column with the given facet counts and the given
	 * current selection, without search text.
	 *
	 * @see #options(MatchCounts, OptionsFilterState, String)
	 */
	public List<Option> options(MatchCounts counts, OptionsFilterState current) {
		return options(counts, current, null).options();
	}

	/**
	 * The options a filter editor offers for a column with the given facet counts, the given
	 * current selection and the given search text.
	 *
	 * <p>
	 * These are the {@link #options() fixed options}, or the {@link MatchCounts#values() values
	 * occurring} in the rows, followed by the selected values that no longer occur, so that a
	 * selection is never lost by opening the editor, followed by {@link Option#NO_VALUE "no value"}
	 * where the filter {@link #offersNoValue() offers it} or the selection holds it.
	 * </p>
	 *
	 * <p>
	 * Of the occurring values, only those whose label contains the search text, ignoring case, are
	 * offered, and at most the maximum number of values given at {@link #occurring(Function,
	 * BoundCodec, int) creation}; {@link OptionList#truncated()} tells whether further values were
	 * left out. A selected value is always offered and does not count against the maximum.
	 * </p>
	 *
	 * @param counts
	 *        The facet counts of the column as this filter buckets its values.
	 * @param current
	 *        The current selection, or {@code null}.
	 * @param search
	 *        The text the label of an occurring value must contain, {@code null} or empty for every
	 *        value.
	 */
	public OptionList options(MatchCounts counts, OptionsFilterState current, String search) {
		Set<Object> selected = current == null ? Set.of() : current.selected();
		boolean noValue = _noValue || selected.contains(Option.NO_VALUE);
		if (!isOccurring()) {
			if (!noValue) {
				return new OptionList(_options, false);
			}
			List<Option> result = new ArrayList<>(_options);
			result.add(NO_VALUE_OPTION);
			return new OptionList(result, false);
		}
		Predicate<String> matcher =
			search == null || search.isEmpty() ? null : TextFilterState.contains(search).matcher();
		Set<Object> values = new LinkedHashSet<>();
		int shown = 0;
		boolean truncated = false;
		for (Object value : counts.values()) {
			if (value == Option.NO_VALUE) {
				continue;
			}
			if (selected.contains(value)) {
				values.add(value);
				continue;
			}
			if (matcher != null && !matcher.test(label(value))) {
				continue;
			}
			if (shown >= _maxValues) {
				truncated = true;
				continue;
			}
			values.add(value);
			shown++;
		}
		values.addAll(selected);
		// The option for no value follows the values.
		values.remove(Option.NO_VALUE);
		List<Option> result = new ArrayList<>(values.size() + 1);
		for (Object value : values) {
			result.add(new Option(value, ResKey.text(label(value))));
		}
		if (noValue) {
			result.add(NO_VALUE_OPTION);
		}
		return new OptionList(result, truncated);
	}

	/**
	 * Whether a filter editor offers a search text narrowing down the options for a column with
	 * the given facet counts: whether the column holds more distinct {@link #isOccurring()
	 * occurring values} than are shown at a time.
	 *
	 * <p>
	 * The cells holding {@link Option#NO_VALUE no value} do not count as a value of their own.
	 * </p>
	 *
	 * @param counts
	 *        The facet counts of the column as this filter buckets its values.
	 */
	public boolean needsSearch(MatchCounts counts) {
		if (!isOccurring() || !counts.isAvailable()) {
			return false;
		}
		List<Object> values = counts.values();
		int distinct = values.contains(Option.NO_VALUE) ? values.size() - 1 : values.size();
		return distinct > _maxValues;
	}

	private String label(Object value) {
		String label = _codec.format(value);
		return label == null ? String.valueOf(value) : label;
	}

	/**
	 * The option values the given cell value stands for: the cell matches if one of them is
	 * selected.
	 *
	 * <p>
	 * A cell holding {@link #isNoValue(Object) no value} stands for {@link Option#NO_VALUE}.
	 * </p>
	 */
	public Collection<?> keys(V value) {
		if (isNoValue(value)) {
			return NO_VALUE_KEYS;
		}
		Collection<?> keys = _keys.apply(value);
		return keys == null ? List.of() : keys;
	}

	/**
	 * Whether the given cell value is no value: nothing, an empty text, an empty collection of
	 * values, or a value {@link WithEmptiness reporting itself empty} (e.g. a rich text without
	 * source).
	 */
	public static boolean isNoValue(Object value) {
		return value == null || value instanceof CharSequence text && text.isEmpty()
			|| value instanceof Collection<?> collection && collection.isEmpty()
			|| value instanceof WithEmptiness emptiness && emptiness.isEmpty();
	}

	@Override
	public FilterInput input() {
		return new FilterInput.Options(options(), isOccurring());
	}

	/**
	 * The list of values is offered for every column, also for one holding more distinct values
	 * than are shown at a time, see {@link #needsSearch(MatchCounts)}.
	 *
	 * <p>
	 * Only a filter over the occurring values that does not {@link #offersNoValue() offer "no
	 * value"} has nothing to offer while the values of the column are not counted.
	 * </p>
	 */
	@Override
	public boolean offered(MatchCounts counts) {
		return !isOccurring() || _noValue || counts.isAvailable();
	}

	@Override
	public Predicate<V> predicate(FilterState state) {
		Set<Object> selected = ((OptionsFilterState) state).selected();
		return value -> {
			for (Object key : keys(value)) {
				// No option stands for an empty cell, and the immutable selection rejects a null
				// lookup.
				if (key != null && selected.contains(key)) {
					return true;
				}
			}
			return false;
		};
	}

	@Override
	public boolean countsMatches() {
		return true;
	}

	@Override
	public Collection<Object> facetKeys(V value) {
		List<Object> result = new ArrayList<>();
		for (Object key : keys(value)) {
			if (key != null) {
				result.add(key);
			}
		}
		return result;
	}

	/**
	 * The selection of the option, or the options, the given value names.
	 *
	 * @see OptionsFilterState#select(Object, Collection)
	 */
	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A filter over the {@link #isOccurring() occurring values} expresses no declared value: the
	 * values it offers depend on the rows, so a declared value is left to another kind of filter
	 * of the column, e.g. a text filter matching the label of the value.
	 * </p>
	 */
	@Override
	public FilterState stateFor(Object value) {
		if (isOccurring()) {
			return null;
		}
		return OptionsFilterState.select(value, optionValues());
	}

	private Collection<Object> optionValues() {
		List<Object> values = new ArrayList<>(_options.size());
		for (Option option : _options) {
			values.add(option.value());
		}
		return values;
	}

	/**
	 * Serializes the selection as the indices of the selected options. Option values can be
	 * arbitrary business objects (classifiers, enums); their position in the stable option list is a
	 * type-agnostic identity that round-trips without an object-serialization strategy.
	 *
	 * <p>
	 * A selection of {@link #isOccurring() occurring values} has no stable option list: it is
	 * serialized as the list of the persistent forms of its values, see
	 * {@link BoundCodec#toJson(Object)}, or not at all if one of them has none.
	 * </p>
	 *
	 * <p>
	 * The option standing for no value, {@link Option#NO_VALUE}, is written as {@code null} in
	 * either list.
	 * </p>
	 */
	@Override
	public Object toJson(FilterState state) {
		Set<Object> selected = ((OptionsFilterState) state).selected();
		if (isOccurring()) {
			List<Object> values = new ArrayList<>(selected.size());
			for (Object value : selected) {
				if (value == Option.NO_VALUE) {
					values.add(null);
					continue;
				}
				Object json = _codec.toJson(value);
				if (json == null) {
					return null;
				}
				values.add(json);
			}
			return values;
		}
		List<Object> indices = new ArrayList<>();
		for (int n = 0; n < _options.size(); n++) {
			if (selected.contains(_options.get(n).value())) {
				indices.add(Integer.valueOf(n));
			}
		}
		if (selected.contains(Option.NO_VALUE)) {
			indices.add(null);
		}
		return indices;
	}

	/**
	 * Restores a selection {@link #toJson(FilterState) serialized} as a list.
	 *
	 * <p>
	 * A stored value of {@link #isOccurring() occurring values} that cannot be read back (e.g. an
	 * object deleted in the meantime) is dropped from the selection.
	 * </p>
	 */
	@Override
	public FilterState fromJson(Object json) {
		if (!(json instanceof List<?> indices)) {
			return null;
		}
		if (isOccurring()) {
			Set<Object> values = new LinkedHashSet<>();
			for (Object stored : indices) {
				if (stored == null) {
					values.add(Option.NO_VALUE);
					continue;
				}
				Object value = _codec.fromJson(stored);
				if (value != null) {
					values.add(value);
				}
			}
			return new OptionsFilterState(values);
		}
		Set<Object> selected = new LinkedHashSet<>();
		for (Object index : indices) {
			if (index == null) {
				selected.add(Option.NO_VALUE);
			} else if (index instanceof Number number) {
				int n = number.intValue();
				if (n >= 0 && n < _options.size()) {
					selected.add(_options.get(n).value());
				}
			}
		}
		return new OptionsFilterState(selected);
	}

	/**
	 * The options a filter editor offers, see
	 * {@link OptionsColumnFilter#options(MatchCounts, OptionsFilterState, String)}.
	 *
	 * @param options
	 *        The options offered.
	 * @param truncated
	 *        Whether further values matching the search text were left out because more than the
	 *        maximum number of values match.
	 */
	public record OptionList(List<Option> options, boolean truncated) {
		// Pure value type.
	}

}
