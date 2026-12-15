/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table.filter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.table.FilterState;
import com.top_logic.table.MatchCounts;
import com.top_logic.table.Option;
import com.top_logic.table.filter.OptionsColumnFilter.OptionList;

/**
 * {@link FilterEditor} for an {@link OptionsColumnFilter}: a checkbox per option, labelled
 * with the option label and (when available) its {@link MatchCounts facet count}.
 *
 * <p>
 * For a column holding more values than are shown at a time (see
 * {@link OptionsColumnFilter#needsSearch(MatchCounts)}), the checkboxes are preceded by a search
 * field narrowing down the values offered, and followed by a {@link FilterField#notice(ResKey)
 * notice} while values are left out. The search field is {@link FilterField#isRebuilding()
 * rebuilding}: the checkboxes follow its text. A value checked stays selected and offered while
 * the search text changes.
 * </p>
 */
public class OptionsFilterEditor implements FilterEditor {

	private final BiFunction<String, OptionsFilterState, OptionList> _options;

	private final AbstractFieldModel _search;

	private final Set<Object> _initial;

	private final Map<Object, AbstractFieldModel> _checks = new LinkedHashMap<>();

	private final MatchCounts _counts;

	private final boolean _columnValues;

	/**
	 * Creates an {@link OptionsFilterEditor} over a fixed list of options.
	 *
	 * @param options
	 *        The available options.
	 * @param current
	 *        The current selection, or {@code null}.
	 * @param counts
	 *        Facet counts, or {@link MatchCounts#NONE}.
	 * @param columnValues
	 *        Whether the values of the options are values of the column, apart from
	 *        {@link Option#NO_VALUE}, see {@link FilterField#isColumnValue()}.
	 */
	public OptionsFilterEditor(List<Option> options, OptionsFilterState current, MatchCounts counts,
			boolean columnValues) {
		this((search, selection) -> new OptionList(options, false), false, current, counts, columnValues);
	}

	/**
	 * Creates an {@link OptionsFilterEditor} for the options the given filter offers, which are
	 * values of the column (or {@link Option#NO_VALUE no value}).
	 *
	 * @param filter
	 *        The filter whose {@link OptionsColumnFilter#options(MatchCounts, OptionsFilterState,
	 *        String) options} are offered.
	 * @param current
	 *        The current selection, or {@code null}.
	 * @param counts
	 *        Facet counts, or {@link MatchCounts#NONE}.
	 */
	public OptionsFilterEditor(OptionsColumnFilter<?> filter, OptionsFilterState current, MatchCounts counts) {
		this((search, selection) -> filter.options(counts, selection, search), filter.needsSearch(counts), current,
			counts, true);
	}

	private OptionsFilterEditor(BiFunction<String, OptionsFilterState, OptionList> options, boolean search,
			OptionsFilterState current, MatchCounts counts, boolean columnValues) {
		_options = options;
		_search = search ? new AbstractFieldModel("") : null;
		_initial = current != null ? current.selected() : Set.of();
		_counts = counts;
		_columnValues = columnValues;
	}

	/**
	 * The search field, if offered, the checkboxes of the options offered for its text, and a
	 * notice if values are left out.
	 */
	@Override
	public List<FilterField> fields() {
		OptionList offered = _options.apply(searchText(), selection());
		List<Option> options = offered.options();
		List<FilterField> fields = new ArrayList<>(options.size() + 2);
		if (_search != null) {
			fields.add(new FilterField(I18NConstants.VALUE_SEARCH, _search).rebuilding());
		}
		for (Option option : options) {
			Integer count = _counts.isAvailable() ? Integer.valueOf(_counts.count(option.value())) : null;
			boolean columnValue = _columnValues && option.value() != Option.NO_VALUE;
			fields.add(FilterField.option(label(option), check(option.value()), option, count, columnValue));
		}
		if (offered.truncated()) {
			fields.add(FilterField.notice(I18NConstants.MORE_VALUES_NOTICE));
		}
		return fields;
	}

	private String searchText() {
		if (_search == null) {
			return null;
		}
		Object text = _search.getValue();
		return text == null ? null : text.toString().trim();
	}

	private AbstractFieldModel check(Object value) {
		return _checks.computeIfAbsent(value, key -> new AbstractFieldModel(_initial.contains(key)));
	}

	private ResKey label(Option option) {
		if (_counts.isAvailable()) {
			return I18NConstants.OPTION_LABEL__NAME_COUNT.fill(option.label(),
				Integer.valueOf(_counts.count(option.value())));
		}
		return option.label();
	}

	/**
	 * The selected option values: the ones checked, and the initially selected ones not offered
	 * yet.
	 */
	private OptionsFilterState selection() {
		Set<Object> selected = new LinkedHashSet<>(_initial);
		for (Map.Entry<Object, AbstractFieldModel> entry : _checks.entrySet()) {
			if (TextFilterEditor.bool(entry.getValue())) {
				selected.add(entry.getKey());
			} else {
				selected.remove(entry.getKey());
			}
		}
		return new OptionsFilterState(selected);
	}

	@Override
	public FilterState read() {
		return selection();
	}

}
