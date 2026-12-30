/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.InputType;
import com.top_logic.layout.react.control.form.ReactCheckboxControl;
import com.top_logic.layout.react.control.form.ReactDatePickerControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.table.ColumnFilterDialog;
import com.top_logic.layout.react.navigation.ObjectNavigator;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnFilterFieldFactory;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableView;
import com.top_logic.table.filter.BoundCodec;
import com.top_logic.table.filter.FilterEditors;
import com.top_logic.table.filter.OptionsColumnFilter;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;

/**
 * Test for the {@link ColumnFilterFieldFactory}: a bound of a column is entered as a form field of
 * the column's type, a value shown as a cell of the column shows it.
 */
public class TestColumnFilterFieldFactory extends AbstractModelAccessTest {

	private static final String NUMBER = "number";

	private static final String DAY = "day";

	private static final String PROJECTS = "projects";

	private static final String UNKNOWN = "unknown";

	private static final String ADDRESS = "address";

	private static final String LINK = "\"link\":true";

	/** A context of an application displaying every object somewhere. */
	private static final ReactContext LINKING = new ForwardingReactContext(context()) {
		@Override
		public ObjectNavigator getObjectNavigator() {
			return new ObjectNavigator() {
				@Override
				public boolean canShow(Object value) {
					return true;
				}

				@Override
				public void show(ReactContext context, Object value) {
					// Not followed in these tests.
				}
			};
		}

		@Override
		public ModelScope getModelScope() {
			// Outside a browser window, nothing observes object changes.
			return null;
		}
	};

	/** The cells are read by a user who may read every value. */
	@Override
	protected Person initialUser() {
		return _root;
	}

	private ColumnFilterFieldFactory factory() {
		return new ColumnFilterFieldFactory(Map.of(
			NUMBER, ColumnType.of(TLModelPartRef.ref("tl.core:Integer").resolveType(), false),
			DAY, ColumnType.of(TLModelPartRef.ref("tl.core:Date").resolveType(), false),
			PROJECTS, ColumnType.of(type(PROJECT), true),
			UNKNOWN, ColumnType.UNRESOLVED));
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/** A number is entered in a number field, a date with a date picker. */
	public void testValueInputs() {
		ColumnFilterFieldFactory factory = factory();
		ReactControl number = factory.valueInput(context(), NUMBER, new AbstractFieldModel(Long.valueOf(3)));
		assertTrue("Got: " + number, number instanceof ReactNumberInputControl);
		ReactControl day = factory.valueInput(context(), DAY, new AbstractFieldModel(new Date()));
		assertTrue("Got: " + day, day instanceof ReactDatePickerControl);
	}

	/**
	 * An object is displayed as a cell shows it; a point in time, a truth value and an unknown column
	 * by label.
	 */
	public void testValueDisplays() {
		ColumnFilterFieldFactory factory = factory();
		assertNotNull(factory.valueDisplay(context(), PROJECTS, _project));
		assertNull("A day is shown by its label.", factory.valueDisplay(context(), DAY, new Date()));
		assertNull("A truth value is shown by its label, not as a second checkbox.",
			factory.valueDisplay(context(), PROJECTS, Boolean.TRUE));
		assertNull(factory.valueDisplay(context(), UNKNOWN, "x"));
		assertNull(factory.valueInput(context(), UNKNOWN, new AbstractFieldModel("x")));
		assertNull("A column the factory does not know.", factory.valueDisplay(context(), "other", "x"));
	}

	/**
	 * The values offered for filtering a column are no links, although the cells of the column link
	 * the same objects: neither those of a reference to one object nor those of one to several.
	 */
	public void testOfferedObjectsAreNoLinks() {
		for (boolean multiple : new boolean[] { false, true }) {
			ColumnFilterFieldFactory factory =
				new ColumnFilterFieldFactory(Map.of(PROJECTS, ColumnType.of(type(PROJECT), multiple)));
			assertTrue("The object is a link where links are offered.",
				stateOf(factory.valueDisplay(LINKING, PROJECTS, _project)).contains(LINK));

			List<ReactControl> values = offeredValues(factory, multiple ? List.of(_project) : _project);
			assertEquals("The project, no value, and the inversion of the filter.", 3, values.size());
			assertTrue("Got: " + values, values.get(0) instanceof ReactDropdownSelectControl);
			for (ReactControl value : values) {
				assertFalse(stateOf(value), stateOf(value).contains(LINK));
			}
		}
	}

	/**
	 * An address is a link in a cell, but a plain text where it is offered for filtering.
	 */
	public void testOfferedAddressIsNoLink() {
		ColumnFilterFieldFactory factory = new ColumnFilterFieldFactory(
			Map.of(ADDRESS, ColumnType.of(TLModelPartRef.ref("tl.util:URL").resolveType(), false)));

		ReactControl display = factory.valueDisplay(context(), ADDRESS, "https://www.top-logic.com/");

		assertEquals(InputType.TEXT, ((ReactTextInputControl) display).getInputType());
	}

	/** The labels of the checkboxes in the filter dialog of a column with the given cell value. */
	private static List<ReactControl> offeredValues(ColumnFilterFieldFactory factory, Object cellValue) {
		ColumnFilter<Object> filter = OptionsColumnFilter.<Object, Object> occurring(
			value -> value instanceof Collection<?> values ? List.copyOf(values) : List.of(value),
			BoundCodec.text(text -> text), 10);
		List<Column<Object, ?>> columns = List.of(DefaultColumn.<Object, Object> builder(PROJECTS, row -> row)
			.renderer(value -> CellContent.text(String.valueOf(value)))
			.filter(filter)
			.build());
		TableView<Object> view = DefaultTableView.create(columns, new ListRowSource<>(List.of(cellValue), columns),
			null, null, SortSpec.NONE, List.of(), List.of(), null);
		ColumnFilterDialog dialog = new ColumnFilterDialog(LINKING, PROJECTS,
			FilterEditors.create(view.columnFilters(PROJECTS), null, kind -> view.columnMatchCounts(PROJECTS, kind)),
			factory);

		List<ReactControl> result = new ArrayList<>();
		collectOffered(dialog.body(), result);
		return result;
	}

	/** Collects the controls labelling the checkboxes of the dialog. */
	private static void collectOffered(ReactControl control, List<ReactControl> result) {
		if (control instanceof ReactCheckboxControl) {
			result.addAll(control.displayedChildren());
			return;
		}
		control.displayedChildren().forEach(child -> collectOffered(child, result));
	}

	private static String stateOf(ReactControl control) {
		return control.stateAsJSON();
	}

	/**
	 * The test suite, additionally starting the services creating the controls.
	 */
	public static Test suite() {
		return suiteWith(TestColumnFilterFieldFactory.class, TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, ColumnProviderService.Module.INSTANCE);
	}

}
