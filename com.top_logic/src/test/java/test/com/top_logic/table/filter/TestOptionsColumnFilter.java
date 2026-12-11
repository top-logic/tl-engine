/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.table.filter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import junit.framework.TestCase;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.WithEmptiness;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilterState;
import com.top_logic.table.MatchCounts;
import com.top_logic.table.Option;
import com.top_logic.table.TableView;
import com.top_logic.table.filter.BoundCodec;
import com.top_logic.table.filter.FilterEditor;
import com.top_logic.table.filter.FilterEditors;
import com.top_logic.table.filter.FilterField;
import com.top_logic.table.filter.I18NConstants;
import com.top_logic.table.filter.OptionsColumnFilter;
import com.top_logic.table.filter.OptionsColumnFilter.OptionList;
import com.top_logic.table.filter.OptionsFilterState;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;

/**
 * Test of the option "no value" and the search of the values of an {@link OptionsColumnFilter}.
 */
public class TestOptionsColumnFilter extends TestCase {

	private static final int MAX_VALUES = 3;

	private static final BoundCodec<Object> TEXT = BoundCodec.text(String::valueOf);

	/** The values a cell stands for: the elements of a collection, or the value itself. */
	private static Collection<Object> elements(Object value) {
		if (value instanceof Collection<?> collection) {
			return new ArrayList<>(collection);
		}
		return value == null ? List.of() : List.of(value);
	}

	private static OptionsColumnFilter<Object> occurring() {
		return OptionsColumnFilter.<Object, Object> occurring(TestOptionsColumnFilter::elements, TEXT, MAX_VALUES);
	}

	private static OptionsColumnFilter<Object> fixed(boolean noValue) {
		return new OptionsColumnFilter<>(
			List.of(new Option("a", ResKey.text("a")), new Option("b", ResKey.text("b"))),
			TestOptionsColumnFilter::elements, noValue);
	}

	/** Facet counts of a column holding the given distinct values, each in one row. */
	private static MatchCounts counts(Object... values) {
		List<Object> distinct = Arrays.asList(values);
		return new MatchCounts() {
			@Override
			public int count(Object optionValue) {
				return distinct.contains(optionValue) ? 1 : 0;
			}

			@Override
			public boolean isAvailable() {
				return true;
			}

			@Override
			public List<Object> values() {
				return distinct;
			}
		};
	}

	private static List<Object> values(List<Option> options) {
		return options.stream().map(Option::value).toList();
	}

	/** "No value" is offered as the last option, also while no cell is empty. */
	public void testNoValueAlwaysOffered() {
		MatchCounts full = counts("Bern", "Hamburg");
		assertEquals(List.of("Bern", "Hamburg", Option.NO_VALUE), values(occurring().options(full, null)));
		assertEquals(List.of("a", "b", Option.NO_VALUE), values(fixed(true).options(full, null)));
		assertEquals("Without counts, too.", List.of("a", "b", Option.NO_VALUE),
			values(fixed(true).options(MatchCounts.NONE, null)));
		assertEquals("Without counts, an occurring filter offers just no value.", List.of(Option.NO_VALUE),
			values(occurring().options(MatchCounts.NONE, null)));
		assertTrue(occurring().offersNoValue());
	}

	/** "No value" is offered with count 0 while no cell is empty. */
	public void testNoValueCountZero() {
		FilterEditor editor = FilterEditors.kindEditor(occurring(), null, counts("Bern"));
		List<FilterField> fields = editor.fields();
		FilterField noValue = fields.get(fields.size() - 1);
		assertSame(Option.NO_VALUE, noValue.option().value());
		assertEquals(Integer.valueOf(0), noValue.count());
	}

	/** A filter of a column whose cells always hold a value offers no "no value". */
	public void testWithoutNoValue() {
		OptionsColumnFilter<Object> filter = fixed(false);
		assertFalse(filter.offersNoValue());
		assertEquals(List.of("a", "b"), values(filter.options(counts("a", Option.NO_VALUE), null)));

		OptionsColumnFilter<Object> occurring = OptionsColumnFilter.<Object, Object> occurring(
			TestOptionsColumnFilter::elements, TEXT, MAX_VALUES, null, false);
		assertEquals(List.of("x"), values(occurring.options(counts("x"), null)));
		assertFalse("Without counts, there is nothing to offer.", occurring.offered(MatchCounts.NONE));

		assertEquals("A selection of no value is kept.", List.of("a", "b", Option.NO_VALUE),
			values(filter.options(MatchCounts.NONE, new OptionsFilterState(Set.of(Option.NO_VALUE)))));
	}

	/** The list of values is offered also for more values than are shown at a time. */
	public void testOfferedForManyValues() {
		MatchCounts many = counts("a", "b", "c", "d", "e", Option.NO_VALUE);
		assertTrue(occurring().offered(many));
		assertTrue(occurring().needsSearch(many));
		assertFalse("No value is no value of its own.", occurring().needsSearch(counts("a", "b", "c", Option.NO_VALUE)));
		assertTrue(occurring().offered(MatchCounts.NONE));
		assertFalse(fixed(true).needsSearch(many));
	}

	/**
	 * The search text narrows the values down to those containing it, at most the maximum of them;
	 * selected values and no value stay.
	 */
	public void testSearch() {
		MatchCounts many = counts("Aachen", "Bern", "Berlin", "Bergen", "Bernau", "Hamburg", Option.NO_VALUE);
		OptionsColumnFilter<Object> filter = occurring();

		OptionList all = filter.options(many, null, null);
		assertEquals(List.of("Aachen", "Bern", "Berlin", Option.NO_VALUE), values(all.options()));
		assertTrue(all.truncated());

		OptionList ber = filter.options(many, null, "bEr");
		assertEquals("Case is ignored.", List.of("Bern", "Berlin", "Bergen", Option.NO_VALUE), values(ber.options()));
		assertTrue(ber.truncated());

		OptionList berl = filter.options(many, null, "berl");
		assertEquals(List.of("Berlin", Option.NO_VALUE), values(berl.options()));
		assertFalse(berl.truncated());

		OptionList selected = filter.options(many, new OptionsFilterState(Set.of("Hamburg", "Paris")), "berl");
		assertEquals("Selected values stay, also one no longer occurring.",
			List.of("Berlin", "Hamburg", "Paris", Option.NO_VALUE), values(selected.options()));

		OptionList none = filter.options(many, null, "xyz");
		assertEquals(List.of(Option.NO_VALUE), values(none.options()));
		assertFalse(none.truncated());
	}

	/** The editor offers a search field for many values, and keeps the selection while searching. */
	public void testEditorSearch() {
		MatchCounts many = counts("Aachen", "Bern", "Berlin", "Bergen", "Bernau", "Hamburg");
		FilterEditor editor = FilterEditors.kindEditor(occurring(), null, many);
		List<FilterField> fields = editor.fields();
		FilterField search = fields.get(0);
		assertTrue(search.isRebuilding());
		assertEquals(I18NConstants.VALUE_SEARCH, search.label());
		FilterField notice = fields.get(fields.size() - 1);
		assertTrue(notice.isNotice());
		assertEquals(I18NConstants.MORE_VALUES_NOTICE, notice.label());
		assertEquals(List.of("Aachen", "Bern", "Berlin", Option.NO_VALUE), optionValues(fields));

		fields.get(1).model().setValue(Boolean.TRUE);
		search.model().setValue("ham");
		fields = editor.fields();
		assertEquals("A checked value stays.", List.of("Aachen", "Hamburg", Option.NO_VALUE), optionValues(fields));
		assertFalse("Nothing left out.", fields.get(fields.size() - 1).isNotice());
		fields.get(2).model().setValue(Boolean.TRUE);
		assertEquals(new OptionsFilterState(Set.of("Aachen", "Hamburg")), editor.read());

		FilterEditor few = FilterEditors.kindEditor(occurring(), null, counts("Bern"));
		assertFalse("Few values need no search.", few.fields().get(0).isRebuilding());
	}

	/** The editor reads an initial selection, also before showing its fields. */
	public void testEditorKeepsInitialSelection() {
		OptionsFilterState current = new OptionsFilterState(Set.of("Bern", Option.NO_VALUE));
		FilterEditor editor = FilterEditors.kindEditor(occurring(), current, counts("Bern", "Hamburg"));
		assertEquals(current, editor.read());
	}

	private static List<Object> optionValues(List<FilterField> fields) {
		return fields.stream().filter(field -> field.option() != null).map(field -> field.option().value()).toList();
	}

	/**
	 * "No value" matches a cell holding nothing, an empty text, an empty collection, a value
	 * reporting itself empty - not a text, zero, false or a value reporting itself not empty;
	 * inverted, exactly the other cells.
	 */
	public void testNoValuePredicate() {
		List<Object> empty = Arrays.asList(null, "", List.of(), new Document(true));
		List<Object> filled = List.of("x", 0, false, List.of("x"), new Document(false));
		List<Object> cells = new ArrayList<>(empty);
		cells.addAll(filled);
		OptionsFilterState noValue = new OptionsFilterState(Set.of(Option.NO_VALUE));
		for (OptionsColumnFilter<Object> filter : List.of(occurring(), fixed(true))) {
			Predicate<Object> matches = filter.predicate(noValue);
			for (Object cell : empty) {
				assertTrue("Empty: " + cell, matches.test(cell));
			}
			for (Object cell : filled) {
				assertFalse("Value: " + cell, matches.test(cell));
			}

			TableView<Cell> view = view(filter, cells);
			view.filter(VALUE, noValue);
			assertEquals(empty, cellValues(view));
			view.filter(VALUE, ColumnFilterState.invert(noValue));
			assertEquals("Inverted, exactly the other cells.", filled, cellValues(view));
		}
	}

	private static final String VALUE = "value";

	private record Cell(Object value) {
		// Test fixture.
	}

	/** A value reporting whether it is empty, as a rich text does. */
	private record Document(boolean isEmpty) implements WithEmptiness {
		// Test fixture.
	}

	private static TableView<Cell> view(OptionsColumnFilter<Object> filter, List<Object> values) {
		List<Column<Cell, ?>> columns =
			List.of(DefaultColumn.<Cell, Object> builder(VALUE, Cell::value).filter(filter).build());
		List<Cell> rows = values.stream().map(Cell::new).toList();
		return DefaultTableView.create(columns, new ListRowSource<>(rows, columns));
	}

	private static List<Object> cellValues(TableView<Cell> view) {
		return view.rows(0, view.rowCount()).stream().map(row -> row.data().value()).toList();
	}

}
