/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.office.excel.handler.POITypeProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.config.annotation.TLOptions;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.provider.CollectionLabelProvider;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.ValueOrder;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.state.TextState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnBinding;
import com.top_logic.layout.view.table.ColumnExport;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.config.annotation.UnorderedEnum;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.providers.OptionsByExpression;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.table.Column;
import com.top_logic.table.CellContent;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.tool.export.tableview.ExportMonitor;
import com.top_logic.tool.export.tableview.TableViewExcelExport;
import com.top_logic.util.model.ModelService;

/**
 * Tests the order a select field displays the values of a multi-valued reference in, and that this
 * order never becomes part of the value, see {@link ValueOrder}.
 */
@SuppressWarnings("javadoc")
public class TestReferenceValueOrder extends AbstractTicketFormTest {

	/** Unordered reference to an enumeration whose order is not the alphabetical one. */
	private static final String DAYS = "days";

	/** Like {@link #DAYS}, with values the user arranges. */
	private static final String ARRANGED_DAYS = "arrangedDays";

	/** Like {@link #DAYS}, with options computed in an order of their own. */
	private static final String COMPUTED_DAYS = "computedDays";

	/** Like {@link #DAYS}, with computed options no order is asked for. */
	private static final String DEFAULT_DAYS = "defaultDays";

	/** Reference to an enumeration without order. */
	private static final String TAGS = "tags";

	/** Unordered reference to objects, with options computed in an order of their own. */
	private static final String RELATED = "related";

	/** Unordered attribute that may hold a value several times. */
	private static final String DAY_BAG = "dayBag";

	/** The attributes written to a ticket, in the order they are written. */
	private final List<String> _writtenAttributes = new ArrayList<>();

	private TLClassifier _monday;

	private TLClassifier _wednesday;

	private TLClassifier _saturday;

	private TLClassifier _zebra;

	private TLClassifier _ant;

	@Override
	protected void addAttributes(TLModule module, TLPrimitive text) {
		TLEnumeration weekday = TLModelUtil.addEnumeration(module, "Weekday");
		_monday = TLModelUtil.addClassifier(weekday, "monday");
		_wednesday = TLModelUtil.addClassifier(weekday, "wednesday");
		_saturday = TLModelUtil.addClassifier(weekday, "saturday");

		TLEnumeration tag = TLModelUtil.addEnumeration(module, "Tag");
		tag.setAnnotation(TypedConfiguration.newConfigItem(UnorderedEnum.class));
		_zebra = TLModelUtil.addClassifier(tag, "zebra");
		_ant = TLModelUtil.addClassifier(tag, "ant");

		addMultiple(DAYS, weekday);
		addMultiple(ARRANGED_DAYS, weekday).setOrdered(true);
		addMultiple(COMPUTED_DAYS, weekday).setAnnotation(computedOptions(null));
		addMultiple(DEFAULT_DAYS, weekday).setAnnotation(computedOptions(null, null));
		addMultiple(DAY_BAG, weekday).setBag(true);
		addMultiple(TAGS, tag);
		addMultiple(RELATED, _ticketType).setAnnotation(computedOptions(TitleLabels.class));
	}

	/** A ticket recording the attributes written to it. */
	@Override
	protected IdentifiedObject newTicket(String title, String status) {
		IdentifiedObject result = new IdentifiedObject(_ticketType) {
			@Override
			public void tUpdate(TLStructuredTypePart part, Object value) {
				_writtenAttributes.add(part.getName());
				super.tUpdate(part, value);
			}
		};
		result.tUpdateByName(TITLE, title);
		result.tUpdateByName(STATUS, status);
		return result;
	}

	/** Labels a ticket by its title. */
	public static class TitleLabels implements LabelProvider {
		@Override
		public String getLabel(Object object) {
			return (String) ((TLObject) object).tValueByName(TITLE);
		}
	}

	private TLStructuredTypePart addMultiple(String name, TLType type) {
		TLStructuredTypePart part = TLModelUtil.addProperty(_ticketType, name, type);
		part.setMultiple(true);
		return part;
	}

	/** Classifiers are displayed in the order of their enumeration, in view and in edit mode. */
	public void testClassifiersFollowTheirEnumeration() {
		AttributeFieldControl field = field(DAYS, _saturday, _wednesday, _monday);

		assertEquals(labels(_monday, _wednesday, _saturday), shownLabels(field));
		_form.enterEditMode();
		assertEquals(labels(_monday, _wednesday, _saturday), shownLabels(field));
	}

	/** The order of the values does not depend on the options, which are not sorted either. */
	public void testClassifiersWithComputedOptions() {
		AttributeFieldControl field = field(COMPUTED_DAYS, _saturday, _wednesday, _monday);

		assertEquals(labels(_monday, _wednesday, _saturday), shownLabels(field));

		_form.enterEditMode();
		((SelectFieldModel) model(field)).setOptions(List.of(_wednesday, _saturday, _monday));
		field.getInnerControl().executeCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		assertEquals(labels(_wednesday, _saturday, _monday),
			labels(descriptors(field.getInnerControl(), DropdownSelectState.OPTIONS__PROP)));
		assertEquals(labels(_monday, _wednesday, _saturday), shownLabels(field));
	}

	/**
	 * Classifiers computed as options without a stated order are offered in the order the chosen ones
	 * are displayed in: the one of their enumeration, in view and edit mode and in a table cell.
	 */
	public void testComputedClassifiersAreOfferedAsTheyAreDisplayed() {
		List<String> expected = labels(_monday, _wednesday, _saturday);
		AttributeFieldControl field = field(DEFAULT_DAYS, _saturday, _wednesday, _monday);
		assertEquals(expected, shownLabels(field));

		_form.enterEditMode();
		((SelectFieldModel) model(field)).setOptions(List.of(_wednesday, _saturday, _monday));
		field.getInnerControl().executeCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		assertEquals(expected, labels(descriptors(field.getInnerControl(), DropdownSelectState.OPTIONS__PROP)));
		assertEquals(expected, shownLabels(field));

		Column<Object, ?> column = setup(DEFAULT_DAYS, null, null).buildColumn();
		assertEquals(expected, cellLabels(column.renderCell(List.of(_saturday, _wednesday, _monday))));
	}

	/** The classifiers of an enumeration without order are sorted by label. */
	public void testUnorderedEnumerationByLabel() {
		assertEquals(labels(_ant, _zebra), shownLabels(field(TAGS, _zebra, _ant)));
	}

	/** An ordered reference shows the values as the user arranged them. */
	public void testOrderedReferenceIsUnchanged() {
		AttributeFieldControl field = field(ARRANGED_DAYS, _saturday, _monday, _wednesday);

		assertEquals(labels(_saturday, _monday, _wednesday), shownLabels(field));

		_form.enterEditMode();
		sendValue(field, List.of(_monday, _saturday));
		assertEquals(List.of(_monday, _saturday), _form.getOverlay().tValueByName(ARRANGED_DAYS));
	}

	/** Objects are sorted by the label they are displayed with, also with options as computed. */
	public void testObjectsByLabel() {
		IdentifiedObject b = newTicket("b", "open");
		IdentifiedObject a = newTicket("a", "open");
		IdentifiedObject c = newTicket("c", "open");

		assertEquals(List.of("a", "b", "c"), shownLabels(field(RELATED, b, c, a)));
	}

	/** Displaying the values and sending them back as displayed changes nothing. */
	public void testTheDisplayedOrderIsNotWrittenBack() {
		AttributeFieldControl field = field(DAYS, _saturday, _wednesday, _monday);
		_form.enterEditMode();
		Object held = model(field).getValue();

		for (List<?> order : List.of(List.of(_monday, _wednesday, _saturday), List.of(_saturday, _wednesday, _monday),
			List.of(_wednesday, _monday, _saturday))) {
			sendValue(field, order);
			assertEquals(held, model(field).getValue());
		}
		assertFalse(model(field).isDirty());
		assertFalse(_form.isDirty());
	}

	/** Removing a value keeps the others in their stored order, an added one follows them. */
	public void testAnEditKeepsTheStoredOrder() {
		AttributeFieldControl field = field(DAYS, _saturday, _wednesday, _monday);
		_form.enterEditMode();

		List<Object> kept = new ArrayList<>((Collection<?>) model(field).getValue());
		kept.remove(_wednesday);

		sendValue(field, List.of(_monday, _saturday));
		assertEquals(kept, model(field).getValue());
		sendValue(field, List.of(_saturday, _monday));
		assertEquals(kept, model(field).getValue());
		assertTrue(_form.isDirty());

		field.getInnerControl().executeCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		sendValue(field, List.of(_monday, _saturday, _wednesday));
		kept.add(_wednesday);
		assertEquals(kept, model(field).getValue());
		assertEquals(labels(_monday, _wednesday, _saturday), shownLabels(field));
	}

	/** Removing a value and choosing it again is no change, although it is held last then. */
	public void testChoosingARemovedValueAgainIsNoChange() {
		AttributeFieldControl field = field(DAYS, _saturday, _wednesday, _monday);
		_form.enterEditMode();

		List<Object> values = new ArrayList<>((Collection<?>) model(field).getValue());
		Object first = values.remove(0);

		sendValue(field, values);
		assertTrue(model(field).isDirty());
		assertTrue(_form.isDirty());

		values.add(first);
		field.getInnerControl().executeCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		sendValue(field, values);
		assertEquals(values, model(field).getValue());
		assertUnchanged(field);
	}

	/** The values of an unordered attribute in another order are no change and are not stored. */
	public void testAnotherOrderOfAnUnorderedAttributeIsNoChange() {
		AttributeFieldControl field = field(DAYS, _saturday, _wednesday, _monday);
		_form.enterEditMode();
		List<String> announced = announcedAttributes();

		model(field).setValue(reversed(field));

		assertEquals(List.of(), announced);
		assertUnchanged(field);
	}

	/** An unchanged attribute is not stored along with a changed one. */
	public void testOnlyChangedAttributesAreStored() {
		AttributeFieldControl field = field(DAYS, _saturday, _wednesday, _monday);
		_form.enterEditMode();

		model(field).setValue(reversed(field));
		_form.getOverlay().tUpdateByName(TITLE, "other title");

		assertFalse(model(field).isDirty());
		assertTrue(_form.isDirty());
		assertEquals(List.of(TITLE), storedAttributes());
	}

	/** Another order of an ordered reference is a change. */
	public void testAnotherOrderOfAnOrderedReferenceIsAChange() {
		AttributeFieldControl field = field(ARRANGED_DAYS, _saturday, _wednesday, _monday);
		_form.enterEditMode();
		List<String> announced = announcedAttributes();

		model(field).setValue(List.of(_monday, _saturday, _wednesday));

		assertEquals(List.of(ARRANGED_DAYS), announced);
		assertChanged(field, ARRANGED_DAYS);
		assertEquals(List.of(_monday, _saturday, _wednesday), _ticket.tValueByName(ARRANGED_DAYS));
	}

	/** A value more or less is a change of an unordered attribute. */
	public void testOtherValuesAreAChange() {
		AttributeFieldControl field = field(DAYS, _saturday, _monday);
		_form.enterEditMode();

		model(field).setValue(List.of(_monday));
		assertTrue(model(field).isDirty());
		assertTrue(_form.isDirty());

		model(field).setValue(List.of(_monday, _wednesday));
		assertTrue(model(field).isDirty());
		assertTrue(_form.isDirty());

		model(field).setValue(List.of(_wednesday, _monday, _saturday));
		assertChanged(field, DAYS);
	}

	/** How often an unordered attribute holds a value matters, the order does not. */
	public void testDuplicatesCount() {
		AttributeFieldControl field = field(DAY_BAG, _saturday, _monday, _monday);
		_form.enterEditMode();

		model(field).setValue(List.of(_monday, _saturday));
		assertTrue(model(field).isDirty());
		assertTrue(_form.isDirty());

		model(field).setValue(List.of(_monday, _saturday, _monday));
		assertUnchanged(field);

		model(field).setValue(List.of(_saturday, _saturday, _monday));
		assertChanged(field, DAY_BAG);
	}

	/** The values the field holds, in the opposite order. */
	private static List<Object> reversed(AttributeFieldControl field) {
		List<Object> result = new ArrayList<>((Collection<?>) model(field).getValue());
		Collections.reverse(result);
		return result;
	}

	private void assertUnchanged(AttributeFieldControl field) {
		assertFalse(model(field).isDirty());
		assertFalse(_form.isDirty());
		assertEquals(List.of(), storedAttributes());
	}

	private void assertChanged(AttributeFieldControl field, String attribute) {
		assertTrue(model(field).isDirty());
		assertTrue(_form.isDirty());
		assertEquals(List.of(attribute), storedAttributes());
	}

	/** Collects the attributes whose change the form announces from here on. */
	private List<String> announcedAttributes() {
		List<String> result = new ArrayList<>();
		_form.addFieldChangeListener((object, part) -> result.add(part.getName()));
		return result;
	}

	/** Stores the edited values to the ticket and returns the attributes written to it. */
	private List<String> storedAttributes() {
		_writtenAttributes.clear();
		ThreadContext.withoutSecurityChecks(_form.getOverlay()::apply);
		return List.copyOf(_writtenAttributes);
	}

	/** A text standing for several values names them in the order the field displays them in. */
	public void testTextOfSeveralValues() {
		ReactFormFieldControl input = (ReactFormFieldControl) field(DAYS, _monday).getInnerControl();

		assertEquals(String.join(", ", labels(_monday, _wednesday, _saturday)),
			input.formatValue(List.of(_saturday, _monday, _wednesday)));
	}

	/** A value displayed outside of a form, in a table cell say, follows the same order. */
	public void testDisplayOfAValue() {
		ReactControl display = FieldControlService.getInstance().createDisplayControl(_context,
			ColumnType.of(_ticketType.getPart(DAYS)), List.of(_saturday, _wednesday, _monday));

		assertEquals(labels(_monday, _wednesday, _saturday),
			labels(descriptors(display, FieldState.VALUE__PROP)));
	}

	/** The text a column is searched and sorted by and its export name the values as the cell does. */
	public void testColumn() {
		List<?> stored = List.of(_saturday, _wednesday, _monday);
		List<?> displayed = List.of(_monday, _wednesday, _saturday);

		for (String attribute : List.of(DAYS, COMPUTED_DAYS)) {
			Column<Object, ?> column = setup(attribute, null, null).buildColumn();

			assertEquals(labels(displayed.toArray()), cellLabels(column.renderCell(stored)));
			assertEquals(text(displayed), column.searchText(stored));
			assertEquals(displayed, column.exportValue(stored));
			assertEquals(0, compare(column, stored, displayed));
			assertEquals(0, compare(column, List.of(_wednesday, _saturday, _monday), displayed));
		}
	}

	/** The cells of an ordered reference name the values as the user arranged them. */
	public void testColumnOfAnOrderedReference() {
		List<?> stored = List.of(_saturday, _monday);
		Column<Object, ?> column = setup(ARRANGED_DAYS, null, null).buildColumn();

		assertEquals(labels(_saturday, _monday), cellLabels(column.renderCell(stored)));
		assertEquals(text(stored), column.searchText(stored));
		assertEquals(stored, column.exportValue(stored));
		assertTrue(compare(column, stored, List.of(_monday, _saturday)) != 0);
	}

	/** A comparator declared by the column sees the values as displayed. */
	public void testColumnWithComparator() {
		Comparator<Object> byName = Comparator.comparing(value -> ((TLClassifier) value).getName());
		Column<Object, ?> column = setup(DAYS, ColumnSetup.elementwise(byName), null).buildColumn();

		assertEquals(0, compare(column, List.of(_saturday, _monday), List.of(_monday, _saturday)));
	}

	/** A column displaying the values itself arranges them, too. */
	public void testColumnWithDisplay() {
		List<?> stored = List.of(_saturday, _wednesday, _monday);
		Column<Object, ?> column = setup(DAYS, null, new NameDisplay()).buildColumn();

		assertEquals("monday, wednesday, saturday", column.searchText(stored));
		assertEquals(List.of("monday", "wednesday", "saturday"), column.exportValue(stored));
		assertEquals(List.of("monday", "wednesday", "saturday"), shownTexts(column.renderCell(stored)));
		assertEquals(0, compare(column, stored, List.of(_monday, _saturday, _wednesday)));
	}

	/** Objects are sorted by the labels they are displayed with: of the options, or of the column. */
	public void testColumnOfObjects() {
		IdentifiedObject b = newTicket("b", "1");
		IdentifiedObject a = newTicket("a", "2");
		List<?> stored = List.of(b, a);

		Column<Object, ?> byOptionLabel = setup(RELATED, null, null).buildColumn();
		assertEquals(List.of("a", "b"), cellLabels(byOptionLabel.renderCell(stored)));
		assertEquals("a, b", byOptionLabel.searchText(stored));
		assertEquals("The export names the values by the labels the cell shows.", List.of("a", "b"),
			byOptionLabel.exportValue(stored));

		Column<Object, ?> byDisplay = setup(RELATED, null, new StatusDisplay()).buildColumn();
		assertEquals("1, 2", byDisplay.searchText(stored));
		assertEquals("1, 2", byDisplay.searchText(List.of(a, b)));
		assertEquals(List.of("1", "2"), shownTexts(byDisplay.renderCell(List.of(a, b))));
	}

	/**
	 * One sheet separates the values of a cell the same way in every column, whether the column
	 * exports the values, the labels its options state for them, or the labels of its display.
	 */
	public void testExportSeparatesValuesUniformly() throws IOException {
		Map<String, List<?>> row = Map.of(
			DAYS, List.of(_saturday, _monday),
			RELATED, List.of(newTicket("b", "open"), newTicket("a", "open")),
			TAGS, List.of(_zebra, _ant));
		List<Column<Object, ?>> columns = List.of(
			exportColumn(DAYS, null),
			exportColumn(RELATED, null),
			exportColumn(TAGS, new NameDisplay()));
		DefaultTableView<Object> view =
			DefaultTableView.create(columns, new ListRowSource<>(List.<Object> of(row), columns));

		TableViewExcelExport export = new TableViewExcelExport(column -> null);
		BinaryData file = export.write(export.snapshot(view), "test", ExportMonitor.NONE).data();

		try (InputStream in = file.getStream(); Workbook workbook = WorkbookFactory.create(in)) {
			Row cells = workbook.getSheetAt(0).getRow(1);
			assertEquals(String.join("; ", labels(_monday, _saturday)), cells.getCell(0).getStringCellValue());
			assertEquals("a; b", cells.getCell(1).getStringCellValue());
			assertEquals("ant; zebra", cells.getCell(2).getStringCellValue());
		}
	}

	/** A column over the given attribute, whose rows map the attributes to their values. */
	private Column<Object, ?> exportColumn(String attribute, ReactControlProvider display) {
		ColumnSetup setup = new ColumnSetup(attribute, ResKey.text(attribute),
			ColumnType.of(_ticketType.getPart(attribute)), row -> ((Map<?, ?>) row).get(attribute), null,
			ColumnBinding.TYPE_DERIVED, 0, null, null, null, false, ColumnExport.DEFAULT, null, null, display);
		assertNull("Written by the default renderer.", setup.exportRenderer());
		return setup.buildColumn();
	}

	/** The single line of text standing for the values names them as the field displays them. */
	public void testPreview() {
		TLStructuredTypePart days = _ticketType.getPart(DAYS);
		assertEquals(text(List.of(_monday, _wednesday, _saturday)), FieldControlService.getInstance()
			.previewText(days, days, true, null, List.of(_saturday, _wednesday, _monday)));

		TLStructuredTypePart related = _ticketType.getPart(RELATED);
		List<?> tickets = List.of(newTicket("b", "open"), newTicket("a", "open"));
		assertEquals("a, b",
			FieldControlService.getInstance().previewText(related, related, true, null, tickets));
	}

	/** The labels of the given values as a single text. */
	private static String text(List<?> values) {
		return new CollectionLabelProvider(MetaLabelProvider.INSTANCE, ", ").getLabel(values);
	}

	/** Displays and labels a value by its technical name. */
	private static class NameDisplay implements ReactControlProvider, LabelProvider {
		@Override
		public String getLabel(Object object) {
			return ((TLClassifier) object).getName();
		}

		@Override
		public ReactControl createControl(ReactContext context, Object model) {
			return new ReactTextControl(context, getLabel(model));
		}
	}

	/** Displays and labels a ticket by its status. */
	private static class StatusDisplay extends NameDisplay {
		@Override
		public String getLabel(Object object) {
			return (String) ((TLObject) object).tValueByName(STATUS);
		}
	}

	/** A column over the given attribute, whose rows are the values of their cells. */
	private ColumnSetup setup(String attribute, Comparator<Object> comparator, ReactControlProvider display) {
		return new ColumnSetup(attribute, ResKey.text(attribute), ColumnType.of(_ticketType.getPart(attribute)),
			row -> row, null, ColumnBinding.TYPE_DERIVED, 0, null, null, comparator, false, ColumnExport.DEFAULT, null,
			null, display);
	}

	private static <V> int compare(Column<Object, V> column, Object row1, Object row2) {
		return column.sort().get().comparator().compare(column.value(row1), column.value(row2));
	}

	private ReactControl control(CellContent content) {
		return (ReactControl) ((CellControlFactory) ((CellContent.Raw) content).payload()).create(_context);
	}

	private List<String> cellLabels(CellContent content) {
		return labels(descriptors(control(content), FieldState.VALUE__PROP));
	}

	/** The texts of the controls the given cell shows its values with, in display order. */
	private List<String> shownTexts(CellContent content) {
		List<String> result = new ArrayList<>();
		for (ReactControl child : control(content).displayedChildren()) {
			result.add((String) child.scriptingScalarState().get(TextState.TEXT__PROP));
		}
		return result;
	}

	/** Values of several types: classifiers by enumeration and position, objects, other values. */
	public void testValuesOfSeveralTypes() {
		IdentifiedObject ticket = newTicket("a", "open");

		assertEquals(List.of(_ant, _zebra, _monday, _saturday, ticket, "y", "x"),
			ValueOrder.sorted(Arrays.asList("y", _saturday, _zebra, ticket, "x", _monday, _ant), new ValueOrder()));
	}

	/** An order that is kept compares the labels in the language at the time of the sort. */
	public void testOrderFollowsLanguage() throws Exception {
		IdentifiedObject doctors = newTicket("Ärzte", "open");
		IdentifiedObject zoo = newTicket("Zoo", "open");
		ValueOrder order = new ValueOrder(new TitleLabels());
		List<Object> stored = List.of(zoo, doctors);

		executeInLocale(Locale.GERMAN,
			() -> assertEquals(List.of(doctors, zoo), ValueOrder.sorted(stored, order)));
		executeInLocale(Locale.forLanguageTag("sv"),
			() -> assertEquals(List.of(zoo, doctors), ValueOrder.sorted(stored, order)));
	}

	/** The order of objects of the same label does not depend on the order they are stored in. */
	public void testEqualLabelsHaveAFixedOrder() {
		IdentifiedObject first = newTicket("same", "open");
		IdentifiedObject second = newTicket("same", "open");
		ValueOrder order = new ValueOrder(value -> "same");

		assertEquals(0, order.compare(first, second));
		assertEquals(ValueOrder.sorted(List.of(first, second), order),
			ValueOrder.sorted(List.of(second, first), order));
	}

	/** The field of the given attribute of a ticket holding the given values. */
	private AttributeFieldControl field(String attribute, Object... values) {
		_ticket.tUpdateByName(attribute, List.of(values));
		return field(attribute);
	}

	/** Sets the value as the client does, naming the values by their ids. */
	private static void sendValue(AttributeFieldControl field, List<?> values) {
		List<Object> ids = new ArrayList<>();
		for (Object value : values) {
			ids.add(field.getInnerControl().objectIdentities().idOf(value));
		}
		field.getInnerControl().executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, ids));
	}

	private static List<String> shownLabels(AttributeFieldControl field) {
		return labels(descriptors(field.getInnerControl(), FieldState.VALUE__PROP));
	}

	/** The options the client is sent in the given property. */
	private static Collection<?> descriptors(ReactControl control, String property) {
		try {
			return (Collection<?>) ((Map<?, ?>) JSON.fromString(control.stateAsJSON())).get(property);
		} catch (JSON.ParseException ex) {
			throw new AssertionError(ex);
		}
	}

	private static List<String> labels(Collection<?> descriptors) {
		List<String> result = new ArrayList<>();
		for (Object descriptor : descriptors) {
			result.add((String) ((Map<?, ?>) descriptor).get(DropdownSelectState.Option.LABEL__PROP));
		}
		return result;
	}

	private static List<String> labels(Object... values) {
		List<String> result = new ArrayList<>();
		for (Object value : values) {
			result.add(MetaResourceProvider.INSTANCE.getLabel(value));
		}
		return result;
	}

	/**
	 * Options computed by an expression that keeps the order it computes.
	 *
	 * @param labels
	 *        The labels of the options, {@code null} for the labels any object has.
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static TLOptions computedOptions(Class<? extends LabelProvider> labels) {
		return computedOptions(labels, Boolean.FALSE);
	}

	/**
	 * @param alphabetical
	 *        Whether the options are asked to be sorted alphabetically, {@code null} to state nothing.
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static TLOptions computedOptions(Class<? extends LabelProvider> labels, Boolean alphabetical) {
		try {
			OptionsByExpression.Config<?> generator =
				TypedConfiguration.newConfigItem(OptionsByExpression.Config.class);
			generator.update(generator.descriptor().getProperty(OptionsByExpression.Config.FUNCTION),
				ExprFormat.INSTANCE.getValue(OptionsByExpression.Config.FUNCTION, "x -> []"));
			if (alphabetical != null) {
				generator.update(generator.descriptor().getProperty(OptionsByExpression.Config.ALPHABETICAL_ORDER),
					alphabetical);
			}
			if (labels != null) {
				generator.update(generator.descriptor().getProperty(OptionsByExpression.Config.OPTION_LABELS),
					TypedConfiguration.createConfigItemForImplementationClass(labels));
			}
			TLOptions result = TypedConfiguration.newConfigItem(TLOptions.class);
			result.setGenerator((PolymorphicConfiguration) generator);
			return result;
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * Runs the test in the system context: an options expression is compiled against the
	 * application model, which reads the knowledge base.
	 */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> inSystemContext(TestReferenceValueOrder.class,
			() -> {
				super.runTest();
				return null;
			});
	}

	/**
	 * Test suite requiring a knowledge base and the {@link FieldControlService} building the inputs
	 * of the fields.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestReferenceValueOrder.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE, ColumnProviderService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE, POITypeProvider.Module.INSTANCE));
	}

}
