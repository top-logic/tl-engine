/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.table;

import java.awt.Color;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.config.annotation.ConfigType;
import com.top_logic.element.meta.complex.ColorValueProvider;
import com.top_logic.element.meta.kbbased.storage.mappings.BooleanMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.IntMapping;
import com.top_logic.layout.view.form.PasswordInputControlProvider;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLType;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.ui.MultiLine;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.ColumnFilterState;
import com.top_logic.table.MatchCounts;
import com.top_logic.table.Option;
import com.top_logic.table.TableView;
import com.top_logic.table.filter.BoundCodec;
import com.top_logic.table.filter.ComparisonOperator;
import com.top_logic.table.filter.FilterEditor;
import com.top_logic.table.filter.FilterEditors;
import com.top_logic.table.filter.FilterField;
import com.top_logic.table.filter.OptionsColumnFilter;
import com.top_logic.table.filter.OptionsFilterState;
import com.top_logic.table.filter.RangeFilterState;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.table.filter.TextFilterState;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;

/**
 * Test for the kinds of filter the {@link ColumnProviderService} gives a column by the type of its
 * values, and for the list of the values occurring in it.
 */
public class TestColumnFilterDefaults extends TestCase {

	/** Name of the column under test, and the key of its value in a row map. */
	private static final String VALUE = "value";

	private TLModule _module;

	private TLClass _rowType;

	private TLEnumeration _level;

	private TLPrimitive _integer;

	private TLPrimitive _string;

	private TLPrimitive _date;

	private TLPrimitive _time;

	private TLPrimitive _dateTime;

	private TLPrimitive _boolean;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TLModelImpl model = new TLModelImpl();
		_module = TLModelUtil.addModule(model, "test.filterDefaults");
		_rowType = TLModelUtil.addClass(_module, "Row");
		_level = TLModelUtil.addEnumeration(_module, "Level");
		TLModelUtil.addClassifier(_level, "medium");
		TLModelUtil.addClassifier(_level, "high");
		TLModelUtil.addClassifier(_level, "low");
		_integer = datatype("Integer", Kind.INT, IntMapping.INSTANCE);
		_string = datatype("String", Kind.STRING, directMapping(String.class));
		_boolean = datatype("Boolean", Kind.BOOLEAN, BooleanMapping.INSTANCE);
		_date = dateType("Date", null);
		_time = dateType("Time", "TIME");
		_dateTime = dateType("DateTime", "DATE_TIME");
	}

	/** The kinds of filter per type of the column's values. */
	public void testKindsPerType() {
		assertKinds("Enumeration", List.of(ColumnFilter.KIND_VALUES), _level, false);
		assertKinds("Multi-valued enumeration", List.of(ColumnFilter.KIND_VALUES), _level, true);
		assertKinds("Reference", List.of(ColumnFilter.KIND_VALUES, ColumnFilter.KIND_TEXT), _rowType, false);
		assertKinds("Multi-valued reference", List.of(ColumnFilter.KIND_VALUES, ColumnFilter.KIND_TEXT), _rowType,
			true);
		assertKinds("Number", List.of(ColumnFilter.KIND_RANGE, ColumnFilter.KIND_VALUES), _integer, false);
		assertKinds("Date", List.of(ColumnFilter.KIND_RANGE, ColumnFilter.KIND_VALUES), _date, false);
		assertKinds("Time of day", List.of(ColumnFilter.KIND_RANGE, ColumnFilter.KIND_VALUES), _time, false);
		assertKinds("Text", List.of(ColumnFilter.KIND_TEXT, ColumnFilter.KIND_VALUES), _string, false);
		assertKinds("Multi-valued text", List.of(ColumnFilter.KIND_VALUES, ColumnFilter.KIND_TEXT), _string, true);
		assertKinds("Truth value", List.of(ColumnFilter.KIND_BOOLEAN), _boolean, false);
		assertKinds("Unresolved", List.of(ColumnFilter.KIND_VALUES, ColumnFilter.KIND_TEXT), null, false);
	}

	/**
	 * Content - a rich text, a script, a text of several lines, a file - is filtered by its text,
	 * however few distinct values occur: two documents are hardly ever equal. Its list of values
	 * holds only "no value", to find the empty cells.
	 */
	public void testContentFilteredByTextAndNoValue() throws ConfigurationException {
		List<String> textAndNoValue = List.of(ColumnFilter.KIND_TEXT, ColumnFilter.KIND_VALUES);
		TLPrimitive html = html();
		assertKinds("Rich text, a listed content type", textAndNoValue, html, false);
		assertKinds("Several rich texts", textAndNoValue, html, true);

		TLModule search = TLModelUtil.addModule(_module.getModel(), "tl.model.search");
		TLPrimitive expr = TLModelUtil.addDatatype(search, search, "Expr", Kind.CUSTOM, directMapping(Object.class));
		assertKinds("Script, a listed content type", textAndNoValue, expr, false);

		TLPrimitive text = datatype("Text", Kind.STRING, directMapping(String.class));
		text.setAnnotation(TypedConfiguration.newConfigItem(MultiLine.class));
		assertKinds("Text of several lines, by the annotation of its type", textAndNoValue, text, false);

		TLProperty notes = TLModelUtil.addProperty(_rowType, "notes", _string);
		notes.setAnnotation(TypedConfiguration.newConfigItem(MultiLine.class));
		assertKindsOf("Text of several lines, by the annotation of its attribute", textAndNoValue,
			ColumnType.of(notes));

		TLPrimitive binary = datatype("Binary", Kind.BINARY, directMapping(Object.class));
		assertKinds("File", textAndNoValue, binary, false);

		Column<Object, ?> column = column(html, false);
		ListRowSource<Object> source = source(column, new StringBuilder("<p>a</p>"), null);
		assertEquals("Only no value, no document.", List.of(Option.NO_VALUE),
			valueOptions(column, source.matchCounts(VALUE, ColumnFilter.KIND_VALUES)));
		TableView<Object> view = view(column, new StringBuilder("<p>a</p>"), null);
		view.filter(VALUE, new ColumnFilterState(ColumnFilter.KIND_VALUES,
			new OptionsFilterState(Set.of(Option.NO_VALUE)), false));
		assertEquals(1, view.rowCount());

		MatchCounts blank = source(column, new StringBuilder("<p>a</p>"), new StringBuilder(" \n"), null)
			.matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		assertEquals("A document showing no text is no value.", 2, blank.count(Option.NO_VALUE));
		TableView<Object> blankView = view(column, new StringBuilder("<p>a</p>"), new StringBuilder(" \n"), null);
		blankView.filter(VALUE, new ColumnFilterState(ColumnFilter.KIND_VALUES,
			new OptionsFilterState(Set.of(Option.NO_VALUE)), false));
		assertEquals(2, blankView.rowCount());
	}

	/**
	 * The list of values of every column that can be empty offers "no value" as its last option,
	 * also while no cell is empty; a two-valued truth value has no list of values.
	 */
	public void testNoValueOfferedPerType() throws ConfigurationException {
		assertNoValueOffered("Text", column(_string, false), "a");
		assertNoValueOffered("Date", column(_date, false), date(2024, 1, 1, 0, 0));
		assertNoValueOffered("Number", column(_integer, false), Long.valueOf(1));
		assertNoValueOffered("Reference", column(_rowType, false), "row");
		assertNoValueOffered("Rich text", column(html(), false), new StringBuilder("<p>a</p>"));
		assertNoValueOffered("Enumeration", column(_level, false), _level.getClassifier("low"));
		assertTrue("A truth value has no list of values.",
			column(_boolean, false).filter(ColumnFilter.KIND_VALUES).isEmpty());
	}

	private static void assertNoValueOffered(String message, Column<Object, ?> column, Object value) {
		MatchCounts counts = source(column, value).matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		List<Object> options = valueOptions(column, counts);
		assertEquals(message, Option.NO_VALUE, options.get(options.size() - 1));
		assertEquals(message, 0, counts.count(Option.NO_VALUE));
	}

	private static List<Object> valueOptions(Column<Object, ?> column, MatchCounts counts) {
		OptionsColumnFilter<?> filter = (OptionsColumnFilter<?>) column.filter(ColumnFilter.KIND_VALUES).get();
		return filter.options(counts, null).stream().map(Option::value).toList();
	}

	private TLPrimitive html() throws ConfigurationException {
		TLModule wysiwyg = TLModelUtil.addModule(_module.getModel(), "tl.model.wysiwyg");
		return TLModelUtil.addDatatype(wysiwyg, wysiwyg, "Html", Kind.STRING, directMapping(StringBuilder.class));
	}

	/**
	 * A value shown as a graphic - a color, an icon - is filtered by the list of its values only:
	 * its text is a technical name the user never sees.
	 */
	public void testGraphicFilteredByValuesOnly() throws ConfigurationException {
		TLModule util = TLModelUtil.addModule(_module.getModel(), "tl.util");
		TLPrimitive color = TLModelUtil.addDatatype(util, util, "Color", Kind.CUSTOM, ColorValueProvider.INSTANCE);
		assertKinds("Color", List.of(ColumnFilter.KIND_VALUES), color, false);

		TLModule core = TLModelUtil.addModule(_module.getModel(), "tl.core");
		TLPrimitive icon = TLModelUtil.addDatatype(core, core, "Icon", Kind.CUSTOM, directMapping(Object.class));
		assertKinds("Icon", List.of(ColumnFilter.KIND_VALUES), icon, false);

		Column<Object, ?> column = column(color, false);
		MatchCounts counts = source(column, Color.RED, Color.BLUE, null, Color.RED)
			.matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		assertEquals(2, counts.count(Color.RED));
		assertEquals("An empty cell is offered as no value.", 1, counts.count(Option.NO_VALUE));

		ColumnFilter<?> values = column.filter(ColumnFilter.KIND_VALUES).get();
		OptionsFilterState selection = new OptionsFilterState(Set.of(Color.RED, Option.NO_VALUE));
		assertEquals("A value of a datatype is stored as its storage mapping stores it.", selection,
			values.fromJson(values.toJson(selection)));
	}

	/**
	 * A secret, entered in a password field, offers no filter, and its text - searched, sorted,
	 * exported - is masked.
	 */
	public void testSecretNotFiltered() throws ConfigurationException {
		TLProperty password = TLModelUtil.addProperty(_rowType, "password", _string);
		TLInputControl control = TypedConfiguration.newConfigItem(TLInputControl.class);
		control.setImpl(TypedConfiguration.createConfigItemForImplementationClass(PasswordInputControlProvider.class));
		password.setAnnotation(control);
		Column<Object, ?> column = ColumnProviderService.getInstance().createColumn(VALUE, ResKey.text(VALUE),
			ColumnType.of(password), row -> ((Map<?, ?>) row).get(VALUE));
		assertEquals(List.of(), column.filters());
		@SuppressWarnings("unchecked")
		Column<Object, Object> secret = (Column<Object, Object>) column;
		assertEquals(PasswordInputControlProvider.MASK, secret.searchText(Map.of(VALUE, "secret")));
	}

	/** Several numbers in a cell are listed by size, not by their text. */
	public void testMultipleNumbersBySize() {
		Column<Object, ?> column = column(_integer, true);
		MatchCounts counts = source(column, List.of(Long.valueOf(10), Long.valueOf(2)), List.of(Long.valueOf(1)))
			.matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		assertEquals(List.of(Long.valueOf(1), Long.valueOf(2), Long.valueOf(10)), counts.values());
	}

	/** The types listed as content and as graphics are configured in the service. */
	public void testShippedTypeLists() {
		ColumnProviderService.Config config = ColumnProviderService.getInstance().getConfig();
		List<String> content = config.getContentTypes().stream().map(TLModelPartRef::qualifiedName).toList();
		assertTrue(content.containsAll(List.of("tl.model.wysiwyg:Html", "tl.model.i18n:I18NHtml",
			"tl.model.search:Expr", "tl.util:JSON")));
		assertEquals(List.of("tl.util:Color", "tl.core:Icon"),
			config.getGraphicTypes().stream().map(TLModelPartRef::qualifiedName).toList());
	}

	/** A values filter offers the cells without a value, of a typed column as well. */
	public void testNoValueOfTypedColumn() {
		Column<Object, ?> column = column(_integer, false);
		ListRowSource<Object> source = source(column, Long.valueOf(1), null, Long.valueOf(2), null);
		MatchCounts counts = source.matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		assertEquals(List.of(Long.valueOf(1), Long.valueOf(2), Option.NO_VALUE), counts.values());
		assertEquals(2, counts.count(Option.NO_VALUE));

		TableView<Object> view = DefaultTableView.create(List.<Column<Object, ?>> of(column), source);
		view.filter(VALUE, new ColumnFilterState(ColumnFilter.KIND_VALUES,
			new OptionsFilterState(Set.of(Option.NO_VALUE)), false));
		assertEquals(2, view.rowCount());

		Column<Object, ?> level = column(_level, false);
		MatchCounts levels = source(level, _level.getClassifier("high"), null).matchCounts(VALUE);
		List<Object> options = new ArrayList<>();
		for (Option option : ((OptionsColumnFilter<?>) level.filter().get()).options(levels, null)) {
			options.add(option.value());
		}
		assertEquals("An enumeration offers no value after its classifiers.",
			List.of(_level.getClassifier("medium"), _level.getClassifier("high"), _level.getClassifier("low"),
				Option.NO_VALUE),
			options);
	}

	/** The classifiers of an enumeration are all offered, however many values occur. */
	public void testEnumerationOffersAllClassifiers() {
		Column<Object, ?> column = column(_level, false);
		OptionsColumnFilter<?> filter = (OptionsColumnFilter<?>) column.filter().get();
		assertFalse(filter.isOccurring());
		assertEquals(3, filter.options().size());
		assertTrue(filter.offered(MatchCounts.NONE));
	}

	/** A cell of several texts matches if one of them is selected; the texts are the values. */
	public void testMultipleTextsMatchOne() {
		Column<Object, ?> column = column(_string, true);
		TableView<Object> view = view(column, List.of("x", "y"), List.of("y"), List.of());
		view.filter(VALUE, new OptionsFilterState(Set.of("x")));
		assertEquals(1, view.rowCount());
		assertEquals("No text is no value.", List.of("x", "y", Option.NO_VALUE),
			view.columnMatchCounts(VALUE, ColumnFilter.KIND_VALUES).values());

		view.filter(VALUE, new ColumnFilterState(ColumnFilter.KIND_TEXT, TextFilterState.contains("y"), false));
		assertEquals("The text kind matches the text of the cell.", 2, view.rowCount());
	}

	/**
	 * A column holding more distinct values than the maximum offers its list of values with a
	 * search.
	 */
	public void testMaximumNumberOfValues() {
		int max = ColumnProviderService.getInstance().getConfig().getMaxValueOptions();
		assertEquals("Shipped maximum.", 15, max);
		Column<Object, ?> column = column(_string, false);
		OptionsColumnFilter<?> values = (OptionsColumnFilter<?>) column.filter(ColumnFilter.KIND_VALUES).get();

		MatchCounts atMaximum = source(column, texts(max)).matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		assertTrue(values.offered(atMaximum));
		assertFalse(values.needsSearch(atMaximum));
		MatchCounts beyond = source(column, texts(max + 1)).matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		assertTrue(values.offered(beyond));
		assertTrue(values.needsSearch(beyond));
		assertEquals("At most the maximum at a time, and no value.", max + 1,
			values.options(beyond, null).size());
	}

	/** Points in time of the same day are one value; times of day are values of their own. */
	public void testDayBasis() {
		Date morning = date(2026, 3, 1, 8, 15);
		Date evening = date(2026, 3, 1, 19, 45);
		Date nextDay = date(2026, 3, 2, 8, 15);
		for (TLPrimitive type : List.of(_date, _dateTime)) {
			Column<Object, ?> column = column(type, false);
			ListRowSource<Object> source = source(column, evening, morning, nextDay);
			MatchCounts counts = source.matchCounts(VALUE, ColumnFilter.KIND_VALUES);
			assertEquals(type.getName(), List.of(date(2026, 3, 1, 0, 0), date(2026, 3, 2, 0, 0)), counts.values());
			assertEquals(2, counts.count(date(2026, 3, 1, 0, 0)));

			TableView<Object> view = DefaultTableView.create(List.of(column), source);
			view.filter(VALUE, new ColumnFilterState(ColumnFilter.KIND_VALUES,
				new OptionsFilterState(Set.of(date(2026, 3, 1, 0, 0))), false));
			assertEquals(2, view.rowCount());
		}

		Column<Object, ?> time = column(_time, false);
		MatchCounts counts =
			source(time, evening, morning, nextDay, morning).matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		assertEquals("Times of day by their exact value.", List.of(morning, evening, nextDay), counts.values());
		assertEquals(2, counts.count(morning));
	}

	/**
	 * A point in time is listed under the day its cell shows, the day in the time zone of the user, and
	 * is found by this day. The value for a day is the same for every user.
	 */
	public void testDayDisplayedInTheColumn() {
		LocalDate local = LocalDate.of(2026, 12, 24);
		DistinctTimeZones.forEachUser(() -> {
			Date early = DistinctTimeZones.inUserZone(local.atTime(0, 30));
			Date late = DistinctTimeZones.inUserZone(local.atTime(23, 30));
			Date nextDay = DistinctTimeZones.inUserZone(local.plusDays(1).atTime(0, 30));
			Date day = DistinctTimeZones.inSystemZone(local.atStartOfDay());
			Date following = DistinctTimeZones.inSystemZone(local.plusDays(1).atStartOfDay());

			Column<Object, ?> column = column(_dateTime, false);
			assertDays(column, day, following, early, late, nextDay);
			assertDays(column(_date, false), day, following, day, day, following);

			ColumnFilter<?> values = column.filter(ColumnFilter.KIND_VALUES).get();
			OptionsFilterState state = new OptionsFilterState(Set.of(day));
			assertEquals(state, values.fromJson(values.toJson(state)));
			Object label = ((OptionsColumnFilter<?>) values).options(MatchCounts.NONE, state).get(0).label();
			assertEquals(ResKey.text(HTMLFormatter.getInstance().getDateFormat().format(day)), label);
		});
	}

	/** Checks that the first two of the given values are listed and found under the first day. */
	private static void assertDays(Column<Object, ?> column, Date day, Date following, Object... values) {
		ListRowSource<Object> source = source(column, values);
		MatchCounts counts = source.matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		assertEquals(List.of(day, following), counts.values());
		assertEquals(2, counts.count(day));

		TableView<Object> view = DefaultTableView.create(List.of(column), source);
		view.filter(VALUE, new ColumnFilterState(ColumnFilter.KIND_VALUES, new OptionsFilterState(Set.of(day)), false));
		assertEquals(2, view.rowCount());
	}

	/** Texts are values by their exact, case-sensitive text. */
	public void testTextValuesExact() {
		Column<Object, ?> column = column(_string, false);
		MatchCounts counts = source(column, "b", "B", "a", "b", "").matchCounts(VALUE, ColumnFilter.KIND_VALUES);
		assertEquals("The empty text is no value.", List.of("a", "b", "B", Option.NO_VALUE), counts.values());
		assertEquals(2, counts.count("b"));
		assertEquals(1, counts.count(Option.NO_VALUE));
	}

	/** The bounds of a range are edited as typed values, with the column's codec as text fallback. */
	@SuppressWarnings("unchecked")
	public void testTypedRangeBounds() {
		Column<Object, ?> column = column(_integer, false);
		ColumnFilter<?> range = column.filter(ColumnFilter.KIND_RANGE).get();
		FilterEditor editor =
			FilterEditors.kindEditor(range, RangeFilterState.of(ComparisonOperator.GE, Long.valueOf(7)), MatchCounts.NONE);
		FilterField bound = editor.fields().get(1);
		assertEquals(Long.valueOf(7), bound.model().getValue());
		assertEquals("7", ((BoundCodec<Object>) bound.valueCodec()).format(bound.model().getValue()));

		bound.model().setValue(Long.valueOf(12));
		assertEquals(Long.valueOf(12), ((RangeFilterState<?>) editor.read()).primary());

		TableView<Object> view = view(column, Long.valueOf(5), Long.valueOf(12), null);
		view.filter(VALUE, editor.read());
		assertEquals(1, view.rowCount());
	}

	/** Numbers are values of the column, written and read back from their stored form. */
	public void testNumberValuesPersisted() {
		ColumnFilter<?> values = column(_integer, false).filter(ColumnFilter.KIND_VALUES).get();
		OptionsFilterState state = new OptionsFilterState(Set.of(Long.valueOf(3), Long.valueOf(5)));
		assertEquals(state, values.fromJson(values.toJson(state)));
	}

	/** A column with a filter of its own keeps it as its only kind. */
	public void testCustomFilterKept() {
		TextColumnFilter<String> custom = TextColumnFilter.forStrings();
		Column<Object, ?> column = ColumnProviderService.getInstance().createColumn(VALUE, ResKey.text(VALUE),
			ColumnType.of(_integer, false), row -> ((Map<?, ?>) row).get(VALUE), custom);
		assertEquals(1, column.filters().size());
		assertEquals(ColumnFilter.KIND_TEXT, column.filter().get().kind());
	}

	private void assertKinds(String message, List<String> expected, TLType type, boolean multiple) {
		assertKindsOf(message, expected, type == null ? ColumnType.UNRESOLVED : ColumnType.of(type, multiple));
	}

	private void assertKindsOf(String message, List<String> expected, ColumnType type) {
		List<String> kinds = new ArrayList<>();
		for (ColumnFilter<?> filter : ColumnProviderService.getInstance()
			.createColumn(VALUE, ResKey.text(VALUE), type, row -> ((Map<?, ?>) row).get(VALUE)).filters()) {
			kinds.add(filter.kind());
		}
		assertEquals(message, expected, kinds);
	}

	private static Column<Object, ?> column(TLType type, boolean multiple) {
		return ColumnProviderService.getInstance().createColumn(VALUE, ResKey.text(VALUE),
			type == null ? ColumnType.UNRESOLVED : ColumnType.of(type, multiple), row -> ((Map<?, ?>) row).get(VALUE));
	}

	@SuppressWarnings("unchecked")
	private static ListRowSource<Object> source(Column<Object, ?> column, Object... values) {
		List<Object> rows = new ArrayList<>();
		for (Object value : values) {
			rows.add(value == null ? Map.of() : Map.of(VALUE, value));
		}
		return new ListRowSource<>(rows, List.<Column<Object, ?>> of(column));
	}

	private static ListRowSource<Object> source(Column<Object, ?> column, List<String> values) {
		return source(column, values.toArray());
	}

	private static TableView<Object> view(Column<Object, ?> column, Object... values) {
		return DefaultTableView.create(List.<Column<Object, ?>> of(column), source(column, values));
	}

	private static List<String> texts(int count) {
		List<String> result = new ArrayList<>();
		for (int n = 0; n < count; n++) {
			result.add("text" + n);
		}
		return result;
	}

	private static Date date(int year, int month, int day, int hour, int minute) {
		return new GregorianCalendar(year, month - 1, day, hour, minute).getTime();
	}

	private TLPrimitive datatype(String name, Kind kind, StorageMapping<?> mapping) {
		return TLModelUtil.addDatatype(_module, _module, name, kind, mapping);
	}

	private TLPrimitive dateType(String name, String configType) throws ConfigurationException {
		TLPrimitive type = datatype(name, Kind.DATE, directMapping(Date.class));
		if (configType != null) {
			ConfigType annotation = TypedConfiguration.newConfigItem(ConfigType.class);
			annotation.setValue(configType);
			type.setAnnotation(annotation);
		}
		return type;
	}

	private static StorageMapping<?> directMapping(Class<?> applicationType) throws ConfigurationException {
		PolymorphicConfiguration<?> config =
			TypedConfiguration.createConfigItemForImplementationClass(DirectMapping.class);
		config.update(config.descriptor().getProperty(DirectMapping.Config.APPLICATION_TYPE), applicationType);
		return (StorageMapping<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * Test suite requiring the {@link ColumnProviderService} building the columns under test and the
	 * {@link AttributeSettings} its display of a value consults.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestColumnFilterDefaults.class,
				TimeZones.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				AttributeSettings.Module.INSTANCE));
	}

}
