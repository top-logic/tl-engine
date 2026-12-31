/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.config.annotation.ConfigType;
import com.top_logic.element.meta.kbbased.storage.mappings.BooleanMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.FloatMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.IntMapping;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.table.ColumnBinding;
import com.top_logic.layout.view.table.ColumnExport;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.layout.view.table.ScriptedFilter;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.config.annotation.UnorderedEnum;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.Option;
import com.top_logic.table.Row;
import com.top_logic.table.RowKind;
import com.top_logic.table.RowSource;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TreeStructure;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.table.impl.TreeRowSource;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.filter.ComparableColumnFilter;
import com.top_logic.table.filter.TextColumnFilter;

/**
 * Test for the columns a {@link ColumnProviderService} builds from a {@link ColumnType} descriptor
 * and a value function: the affordances of the values' type, and the width configured for the kind
 * of value the column shows.
 */
public class TestColumnProviderService extends TestCase {

	/** The name of the column over values nothing is known about. */
	private static final String UNRESOLVED_COLUMN = "unresolved";

	/** The type the columns under test show attributes of. */
	private TLClass _rowType;

	/** An enumeration in its default order, whose classifiers are not declared alphabetically. */
	private TLEnumeration _level;

	/** An enumeration like {@link #_level}, annotated as {@link UnorderedEnum unordered}. */
	private TLEnumeration _unorderedLevel;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLModelImpl model = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(model, "test.columnWidth");
		_rowType = TLModelUtil.addClass(module, "Row");

		TLEnumeration priority = TLModelUtil.addEnumeration(module, "Priority");
		TLModelUtil.addClassifier(priority, "low");
		TLModelUtil.addClassifier(priority, "high");

		_level = levels(module, "Level");
		_unorderedLevel = levels(module, "UnorderedLevel");
		_unorderedLevel.setAnnotation(TypedConfiguration.newConfigItem(UnorderedEnum.class));

		addProperty("flag", datatype(module, "Boolean", Kind.BOOLEAN, BooleanMapping.INSTANCE));
		addProperty("state", datatype(module, "Tristate", Kind.TRISTATE, directMapping(Boolean.class)));
		addProperty("count", datatype(module, "Integer", Kind.INT, IntMapping.INSTANCE));
		addProperty("amount", datatype(module, "Float", Kind.FLOAT, FloatMapping.INSTANCE));
		addProperty("day", dateType(module, "Date", null));
		addProperty("startTime", dateType(module, "Time", "TIME"));
		addProperty("timestamp", dateType(module, "DateTime", "DATE_TIME"));
		addProperty("name", datatype(module, "String", Kind.STRING, directMapping(String.class)));
		addProperty("priority", priority);
		addProperty("owner", _rowType);
		addProperty("color", datatype(module, "Color", Kind.CUSTOM, directMapping(Integer.class)));

		TLProperty tags = TLModelUtil.addProperty(_rowType, "tags",
			datatype(module, "Tag", Kind.STRING, directMapping(String.class)));
		tags.setMultiple(true);
	}

	/** The configured widths, the seam an application retunes the column widths through. */
	private static ColumnProviderService.Config config() {
		return ColumnProviderService.getInstance().getConfig();
	}

	public void testBooleanWidth() {
		assertWidth("A truth value is shown in the boolean width.", config().getBooleanWidth(), "flag");
		assertWidth("A tri-state truth value is shown in the boolean width, too.",
			config().getBooleanWidth(), "state");
	}

	public void testNumberWidth() {
		assertWidth("A whole number is shown in the number width.", config().getNumberWidth(), "count");
		assertWidth("A fractional number is shown in the number width, too.", config().getNumberWidth(), "amount");
	}

	public void testTemporalWidths() {
		assertWidth("A date is shown in the date width.", config().getDateWidth(), "day");
		assertWidth("A time of day is shown in the time width.", config().getTimeWidth(), "startTime");
		assertWidth("A date with a time of day is shown in the date-time width.",
			config().getDateTimeWidth(), "timestamp");
	}

	public void testStringWidth() {
		assertWidth("A text is shown in the string width.", config().getStringWidth(), "name");
	}

	/**
	 * A column over an enumeration sorts in the declaration order of its classifiers, not by their
	 * labels, and a value that is no classifier of it comes last.
	 */
	public void testEnumerationSortsInDeclarationOrder() {
		Comparator<Object> order = valueOrder(enumerationColumn(_level));

		assertEquals(List.of("medium", "high", "low"), names(sorted(order, _level)));
		assertTrue("A value that is no classifier comes after every classifier.",
			order.compare("medium", classifier(_level, "low")) > 0);
	}

	/**
	 * A column over an enumeration annotated as unordered sorts its classifiers by their labels.
	 */
	public void testUnorderedEnumerationSortsByLabel() {
		Comparator<Object> order = valueOrder(enumerationColumn(_unorderedLevel));

		assertEquals(List.of("high", "low", "medium"), names(sorted(order, _unorderedLevel)));
	}

	/**
	 * A table grouped by a column over an enumeration orders its groups in the enumeration's order.
	 */
	public void testEnumerationGroupsInDeclarationOrder() {
		List<Object> rows = new ArrayList<>();
		for (String name : List.of("low", "medium", "high", "low")) {
			rows.add(Map.of(LEVEL, classifier(_level, name)));
		}
		ListRowSource<Object> source = new ListRowSource<>(rows, List.of(enumerationColumn(_level)));
		source.withGrouping(new GroupSpec(List.of(LEVEL)));

		List<String> groups = new ArrayList<>();
		for (Row<Object> row : source.window(0, source.size())) {
			if (row.kind() == RowKind.GROUP_HEADER) {
				Object value = ((Map<?, ?>) row.group().members().get(0)).get(LEVEL);
				groups.add(((TLClassifier) value).getName());
			}
		}
		assertEquals(List.of("medium", "high", "low"), groups);
	}

	public void testEnumerationWidth() {
		assertWidth("A classifier is shown in the enumeration width.", config().getEnumerationWidth(), "priority");
	}

	public void testLabelWidth() {
		assertWidth("A reference is shown by the display label of its values, in the label width.",
			config().getLabelWidth(), "owner");
		assertWidth("An application-defined datatype is shown by its display label, in the label width.",
			config().getLabelWidth(), "color");
		assertWidth("A multi-valued attribute is shown by the display label of its values, in the label width.",
			config().getLabelWidth(), "tags");
	}

	public void testUnresolvedDescriptorHasTheLabelColumn() {
		Column<Object, ?> column = ColumnProviderService.getInstance()
			.createColumn(UNRESOLVED_COLUMN, ResKey.text("Unresolved"), ColumnType.UNRESOLVED,
				row -> ColumnProviderService.attributeValue(row, UNRESOLVED_COLUMN));

		assertEquals("A column whose type is unresolved is shown by its display label, in the label width.",
			config().getLabelWidth(), column.defaultWidth());
		assertTrue("The label column text-filters by the display label.",
			column.filter(ColumnFilter.KIND_TEXT).get() instanceof TextColumnFilter);
	}

	/**
	 * A column whose values no attribute holds: the descriptor says what they are, the value
	 * function says where they come from.
	 */
	public void testComputedColumnOverANonModelRow() {
		String name = "count";
		ColumnType type = ColumnType.of(part(name).getType(), false);
		Column<Object, ?> column = ColumnProviderService.getInstance()
			.createColumn(name, ResKey.text(name), type, row -> ((Map<?, ?>) row).get(name));

		assertEquals("The value comes from the column's own value function.",
			Long.valueOf(42), column.value(Map.of(name, Long.valueOf(42))));
		assertEquals("A whole number is shown in the number width, attribute or not.",
			config().getNumberWidth(), column.defaultWidth());
		assertTrue("A whole number is filtered by a numeric range, attribute or not.",
			column.filter().get() instanceof ComparableColumnFilter);
	}

	/**
	 * A column bringing a filter of its own is displayed in the width of its kind of attribute -
	 * the filter decides what the column finds, not how wide it is.
	 */
	public void testCustomFilterColumnKeepsTheKindWidth() {
		assertEquals("A truth value with a filter of its own is shown in the boolean width.",
			config().getBooleanWidth(), customFilterColumn("flag").defaultWidth());
		assertEquals("A date with a time of day and a filter of its own is shown in the date-time width.",
			config().getDateTimeWidth(), customFilterColumn("timestamp").defaultWidth());
		assertEquals("A reference with a filter of its own is shown in the label width.",
			config().getLabelWidth(), customFilterColumn("owner").defaultWidth());
	}

	/**
	 * A binding building a column of its own - a {@link ScriptedFilter} is one - asks for the width
	 * the attribute's kind gives, so such a column is as wide as the type-derived one.
	 */
	public void testABindingBuildingItsOwnColumnAsksForTheKindWidth() {
		ColumnProviderService service = ColumnProviderService.getInstance();

		assertEquals("A whole number gives the number width.",
			config().getNumberWidth(), service.defaultWidth(ColumnType.of(part("count"))));
		assertEquals("An unresolved descriptor gives the label width.",
			config().getLabelWidth(), service.defaultWidth(ColumnType.UNRESOLVED));

		assertEquals("The column such a binding builds is displayed in that width.",
			config().getNumberWidth(), ownColumn("count", 0).defaultWidth());
		assertEquals("A width configured at the column still wins.",
			220, ownColumn("count", 220).defaultWidth());
	}

	/**
	 * The column of a binding that builds its own, as {@code <table>} builds it: through the setup,
	 * which applies a width configured at the column.
	 */
	private Column<Object, ?> ownColumn(String attribute, int configuredWidth) {
		ColumnBinding binding = setup -> DefaultColumn.builder(setup.name(), setup.value())
			.label(setup.label())
			.width(ColumnProviderService.getInstance().defaultWidth(setup.type()))
			.build();
		return setup(attribute, binding, configuredWidth).buildColumn();
	}

	/** The descriptor of a column over the given attribute of the row type. */
	private ColumnSetup setup(String attribute, ColumnBinding binding, int configuredWidth) {
		return new ColumnSetup(attribute, ResKey.text(attribute), ColumnType.of(part(attribute)),
			row -> ColumnProviderService.attributeValue(row, attribute), null, binding, configuredWidth);
	}

	/** The widths an application starts out with, before it configures any of its own. */
	public void testShippedWidths() {
		assertEquals(80, config().getBooleanWidth());
		assertEquals(100, config().getNumberWidth());
		assertEquals(150, config().getDateWidth());
		assertEquals(140, config().getTimeWidth());
		assertEquals(220, config().getDateTimeWidth());
		assertEquals(120, config().getEnumerationWidth());
		assertEquals(150, config().getStringWidth());
		assertEquals(150, config().getLabelWidth());
	}

	/** A column of numbers ends at the end of its cells. */
	public void testNumbersAlignToTheEnd() {
		assertEquals(ColumnAlignment.END, setup("count", ColumnBinding.TYPE_DERIVED, 0).alignment());
		assertEquals(ColumnAlignment.END, setup("amount", ColumnBinding.TYPE_DERIVED, 0).alignment());
		assertEquals("The column built from it reports it.", ColumnAlignment.END,
			setup("count", ColumnBinding.TYPE_DERIVED, 0).buildColumn().alignment());
	}

	/** Every column that does not show numbers starts at the start of its cells. */
	public void testOtherKindsAlignToTheStart() {
		for (String attribute : List.of("name", "flag", "state", "day", "startTime", "timestamp", "priority",
			"owner", "color", "tags")) {
			assertEquals(attribute, ColumnAlignment.START,
				setup(attribute, ColumnBinding.TYPE_DERIVED, 0).alignment());
		}
		assertEquals("Values nothing is known about.", ColumnAlignment.START,
			new ColumnSetup("x", ResKey.text("x"), ColumnType.UNRESOLVED, row -> null, null,
				ColumnBinding.TYPE_DERIVED, 0).alignment());
		assertEquals("A column built from a text attribute reports the start.", ColumnAlignment.START,
			setup("name", ColumnBinding.TYPE_DERIVED, 0).buildColumn().alignment());
	}

	/** A declared alignment wins over what the type of the values calls for. */
	public void testDeclaredAlignmentWinsOverTheType() {
		ColumnSetup number = new ColumnSetup("count", ResKey.text("count"), ColumnType.of(part("count")),
			row -> ColumnProviderService.attributeValue(row, "count"), null, ColumnBinding.TYPE_DERIVED, 0, null, null,
			null, false, ColumnExport.DEFAULT, null, null, null, null, true, ColumnAlignment.START,
			ChannelCondition.ALWAYS, null);
		ColumnSetup text = new ColumnSetup("name", ResKey.text("name"), ColumnType.of(part("name")),
			row -> ColumnProviderService.attributeValue(row, "name"), null, ColumnBinding.TYPE_DERIVED, 0, null, null,
			null, false, ColumnExport.DEFAULT, null, null, null, null, true, ColumnAlignment.END,
			ChannelCondition.ALWAYS, null);

		assertEquals(ColumnAlignment.START, number.buildColumn().alignment());
		assertEquals(ColumnAlignment.END, text.buildColumn().alignment());
	}

	/** A column of a binding building its own column is aligned like any other. */
	public void testABindingBuildingItsOwnColumnIsAligned() {
		ColumnBinding binding = setup -> DefaultColumn.builder(setup.name(), setup.value())
			.label(setup.label())
			.build();

		assertEquals(ColumnAlignment.END, setup("count", binding, 0).buildColumn().alignment());
		assertEquals(ColumnAlignment.START, setup("name", binding, 0).buildColumn().alignment());
	}

	/** The key of the value in a row of the columns over texts. */
	private static final String TEXT = "text";

	/** A language that places "Ä" and "Ö" after "Z", in contrast to German. */
	private static final Locale SWEDISH = Locale.forLanguageTag("sv");

	/** Names in German and English order, and in no other order by character code. */
	private static final List<String> NAMES = List.of("apfel", "Apotheke", "Arzt", "Ärzte", "Bank", "Ofen", "Öl",
		"Post", "Zebra", "Zoo");

	/** The {@link #NAMES} in Swedish order. */
	private static final List<String> SWEDISH_NAMES = List.of("apfel", "Apotheke", "Arzt", "Bank", "Ofen", "Post",
		"Zebra", "Zoo", "Ärzte", "Öl");

	/**
	 * Every column showing texts sorts them by the rules of the user's language in both directions,
	 * empty cells last.
	 */
	public void testTextsSortInLanguage() {
		for (Locale locale : List.of(Locale.GERMAN, Locale.ENGLISH)) {
			inLocale(locale, () -> textColumns().forEach((kind, column) -> {
				assertEquals(kind, withEmpty(NAMES), texts(source(column, true)));
				List<String> descending = new ArrayList<>(NAMES);
				Collections.reverse(descending);
				assertEquals(kind, withEmpty(descending), texts(source(column, false)));
			}));
		}
	}

	/** The groups of a table have the order of the column, and similar texts have their own group. */
	public void testTextGroupsInLanguage() {
		inLocale(Locale.GERMAN, () -> textColumns().forEach((kind, column) -> {
			ListRowSource<Object> source = new ListRowSource<>(rows(NAMES), List.of(column));
			source.withGrouping(new GroupSpec(List.of(TEXT)));
			List<String> groups = new ArrayList<>();
			for (Row<Object> row : source.window(0, source.size())) {
				if (row.kind() == RowKind.GROUP_HEADER) {
					assertEquals(kind, 1, row.group().members().size());
					groups.add(text(row.group().members().get(0)));
				}
			}
			assertEquals(kind, withEmpty(NAMES), groups);
		}));
	}

	/** The list of values offered by the filter of a column has the order of the column. */
	public void testFilterValuesInLanguage() {
		inLocale(Locale.GERMAN, () -> {
			Map<String, Column<Object, ?>> columns = textColumns();
			for (String kind : List.of(KIND_STRING, KIND_LABEL, KIND_MULTIPLE)) {
				List<Object> expected = new ArrayList<>(NAMES);
				expected.add(Option.NO_VALUE);
				assertEquals(kind, expected, new ListRowSource<>(rows(NAMES), List.of(columns.get(kind)))
					.matchCounts(TEXT, ColumnFilter.KIND_VALUES).values());
			}
		});
	}

	/**
	 * A list of numbers offered by the filter is ordered by size, a value that is no number follows
	 * in the order of its text.
	 */
	public void testFilterValuesOfUnexpectedType() {
		inLocale(Locale.GERMAN, () -> {
			Column<Object, ?> column = textColumn(ColumnType.of(part("count").getType(), true), row -> row);
			List<Object> cells = List.of(List.of("Zoo", 10L), List.of(9L, "Ärzte"), List.of("Bank"));
			assertEquals(List.of(9L, 10L, "Ärzte", "Bank", "Zoo"),
				new ListRowSource<>(cells, List.of(column)).matchCounts(TEXT, ColumnFilter.KIND_VALUES).values());
		});
	}

	/** A new row and a renamed one are displayed where the language places them. */
	public void testNewRowIsInsertedInLanguage() {
		inLocale(Locale.GERMAN, () -> textColumns().forEach((kind, column) -> {
			ListRowSource<Object> source = new ListRowSource<>(rows(List.of("Zoo", "Bank", "Arzt")), List.of(column));
			source.withOrder(new SortSpec(List.of(new SortColumn(TEXT, true))));

			source.setElements(rows(List.of("Zoo", "Bank", "Arzt", "Ärzte")));
			assertEquals(kind, withEmpty(List.of("Arzt", "Ärzte", "Bank", "Zoo")), texts(source));

			source.setElements(rows(List.of("Öl", "Bank", "Arzt", "Ärzte")));
			assertEquals(kind, withEmpty(List.of("Arzt", "Ärzte", "Bank", "Öl")), texts(source));
		}));
	}

	/** The siblings of a tree table are sorted in the language, also those of an export. */
	public void testTreeSortsInLanguage() {
		TreeStructure<Object, Object> structure = new TreeStructure<>() {
			@Override
			public List<Object> roots() {
				return List.of(row("Root"));
			}

			@Override
			public List<Object> children(Object node) {
				return isLeaf(node) ? List.of() : rows(NAMES);
			}

			@Override
			public boolean isLeaf(Object node) {
				return !row("Root").equals(node);
			}

			@Override
			public Object businessObject(Object node) {
				return node;
			}
		};
		inLocale(Locale.GERMAN, () -> textColumns().forEach((kind, column) -> {
			TreeRowSource<Object, Object> source =
				new TreeRowSource<>(structure, List.of(column), List.of(row("Root")));
			source.withOrder(new SortSpec(List.of(new SortColumn(TEXT, true))));
			List<String> expected = new ArrayList<>(List.of("Root"));
			expected.addAll(withEmpty(NAMES));
			assertEquals(kind, expected, texts(source));
			assertEquals(kind, expected, source.allRows().stream().map(row -> text(row.data())).toList());
		}));
	}

	/**
	 * A column sorts in the language the user has at the time of the sort, also after the column
	 * was used in another language.
	 */
	public void testSortFollowsLanguageChange() {
		ThreadContext session = ThreadContextManager.getManager().newSubSessionContext();
		session.setCurrentLocale(Locale.GERMAN);
		ThreadContextManager.inContext(session, () -> textColumns().forEach((kind, column) -> {
			session.setCurrentLocale(Locale.GERMAN);
			ListRowSource<Object> source = source(column, true);
			assertEquals(kind, withEmpty(NAMES), texts(source));

			session.setCurrentLocale(SWEDISH);
			source.setElements(source.elements());
			assertEquals(kind, withEmpty(SWEDISH_NAMES), texts(source));
		}));
	}

	private static final String KIND_STRING = "text";

	private static final String KIND_LABEL = "label";

	private static final String KIND_MULTIPLE = "multiple values";

	private static final String KIND_CUSTOM_FILTER = "own filter";

	/** Columns showing the {@link #TEXT} of a row map, one for each way a column sorts texts. */
	private Map<String, Column<Object, ?>> textColumns() {
		TLType string = part("name").getType();
		Function<Object, Object> value = row -> ((Map<?, ?>) row).get(TEXT);
		Map<String, Column<Object, ?>> result = new LinkedHashMap<>();
		result.put(KIND_STRING, textColumn(ColumnType.of(string, false), value));
		result.put(KIND_LABEL, textColumn(ColumnType.UNRESOLVED, value));
		result.put(KIND_MULTIPLE, textColumn(ColumnType.of(string, true), row -> {
			Object text = value.apply(row);
			return text == null ? List.of() : List.of(text);
		}));
		result.put(KIND_CUSTOM_FILTER, ColumnProviderService.getInstance().createColumn(TEXT, ResKey.text(TEXT),
			ColumnType.of(string, false), value, TextColumnFilter.forStrings()));
		return result;
	}

	private static Column<Object, ?> textColumn(ColumnType type, Function<Object, Object> value) {
		return ColumnProviderService.getInstance().createColumn(TEXT, ResKey.text(TEXT), type, value);
	}

	/** The rows of the {@link #NAMES} and of an empty cell, sorted by the given column. */
	private static ListRowSource<Object> source(Column<Object, ?> column, boolean ascending) {
		ListRowSource<Object> result = new ListRowSource<>(rows(NAMES), List.of(column));
		result.withOrder(new SortSpec(List.of(new SortColumn(TEXT, ascending))));
		return result;
	}

	/** An empty row, followed by the rows of the given texts in the order of their character codes, reversed. */
	private static List<Object> rows(List<String> texts) {
		List<Object> result = new ArrayList<>();
		result.add(Map.of());
		texts.stream().sorted(Comparator.reverseOrder()).map(TestColumnProviderService::row).forEach(result::add);
		return result;
	}

	private static Object row(String text) {
		return Map.of(TEXT, text);
	}

	private static String text(Object row) {
		return (String) ((Map<?, ?>) row).get(TEXT);
	}

	private static List<String> texts(RowSource<Object> source) {
		List<String> result = new ArrayList<>();
		for (Row<Object> row : source.window(0, source.size())) {
			result.add(text(row.data()));
		}
		return result;
	}

	/** The given texts, followed by the <code>null</code> of the empty cell. */
	private static List<String> withEmpty(List<String> texts) {
		List<String> result = new ArrayList<>(texts);
		result.add(null);
		return result;
	}

	private static void inLocale(Locale locale, Runnable check) {
		ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
		user.setCurrentLocale(locale);
		ThreadContextManager.inContext(user, check::run);
	}

	/** The name of the column over an enumeration, and the key of its value in a row. */
	private static final String LEVEL = "level";

	/**
	 * An enumeration whose classifiers are declared in an order differing from the alphabetic one.
	 */
	private static TLEnumeration levels(TLModule module, String name) {
		TLEnumeration result = TLModelUtil.addEnumeration(module, name);
		TLModelUtil.addClassifier(result, "medium");
		TLModelUtil.addClassifier(result, "high");
		TLModelUtil.addClassifier(result, "low");
		return result;
	}

	/** The type-derived column over classifiers of the given enumeration, read from a row map. */
	private static Column<Object, ?> enumerationColumn(TLEnumeration enumeration) {
		return ColumnProviderService.getInstance().createColumn(LEVEL, ResKey.text(LEVEL),
			ColumnType.of(enumeration, false), row -> ((Map<?, ?>) row).get(LEVEL));
	}

	/** The order the sort capability of the given column establishes on its values. */
	@SuppressWarnings("unchecked")
	private static Comparator<Object> valueOrder(Column<Object, ?> column) {
		return (Comparator<Object>) column.sort().get().comparator();
	}

	/** The classifiers of the given enumeration, in reverse declaration order, sorted by the order. */
	private static List<Object> sorted(Comparator<Object> order, TLEnumeration enumeration) {
		List<Object> result = new ArrayList<>(enumeration.getClassifiers());
		Collections.reverse(result);
		result.sort(order);
		return result;
	}

	/** The names of the given classifiers. */
	private static List<String> names(List<Object> classifiers) {
		List<String> result = new ArrayList<>();
		for (Object classifier : classifiers) {
			result.add(((TLClassifier) classifier).getName());
		}
		return result;
	}

	private static TLClassifier classifier(TLEnumeration enumeration, String name) {
		TLClassifier result = enumeration.getClassifier(name);
		assertNotNull("No classifier '" + name + "' in " + enumeration.getName() + ".", result);
		return result;
	}

	private void assertWidth(String message, int expectedWidth, String attribute) {
		assertEquals(message, expectedWidth, column(attribute).defaultWidth());
	}

	/** The type-derived column over the given attribute of the row type. */
	private Column<Object, ?> column(String attribute) {
		return ColumnProviderService.getInstance().createColumn(attribute, ResKey.text(attribute),
			ColumnType.of(part(attribute)), row -> ColumnProviderService.attributeValue(row, attribute));
	}

	/** The column over the given attribute that matches a search term against the cell's text. */
	private Column<Object, ?> customFilterColumn(String attribute) {
		return ColumnProviderService.getInstance().createColumn(attribute, ResKey.text(attribute),
			ColumnType.of(part(attribute)), row -> ColumnProviderService.attributeValue(row, attribute),
			TextColumnFilter.forStrings());
	}

	private TLStructuredTypePart part(String attribute) {
		TLStructuredTypePart part = _rowType.getPart(attribute);
		assertNotNull("No attribute '" + attribute + "' in the test model.", part);
		return part;
	}

	private void addProperty(String name, TLType valueType) {
		TLModelUtil.addProperty(_rowType, name, valueType);
	}

	/**
	 * A datatype of the given kind, whose values the given mapping translates.
	 */
	private static TLPrimitive datatype(TLModule module, String name, Kind kind, StorageMapping<?> mapping) {
		return TLModelUtil.addDatatype(module, module, name, kind, mapping);
	}

	/**
	 * A datatype holding a point in time, annotated as the given configuration type - what says
	 * whether it is a date, a time of day or a date with a time of day.
	 *
	 * @param configType
	 *        The {@link ConfigType} value, or {@code null} for a plain date, which needs none.
	 */
	private static TLPrimitive dateType(TLModule module, String name, String configType)
			throws ConfigurationException {
		TLPrimitive type = datatype(module, name, Kind.DATE, directMapping(Date.class));
		if (configType != null) {
			ConfigType annotation = TypedConfiguration.newConfigItem(ConfigType.class);
			annotation.setValue(configType);
			type.setAnnotation(annotation);
		}
		return type;
	}

	/**
	 * A mapping storing the values as they are, as the core datatypes of that application type use
	 * it.
	 */
	private static StorageMapping<?> directMapping(Class<?> applicationType) throws ConfigurationException {
		PolymorphicConfiguration<?> config =
			TypedConfiguration.createConfigItemForImplementationClass(DirectMapping.class);
		config.update(config.descriptor().getProperty(DirectMapping.Config.APPLICATION_TYPE), applicationType);
		return (StorageMapping<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * Test suite requiring the {@link ColumnProviderService} that builds the columns under test and
	 * the {@link AttributeSettings} its display of an attribute value consults.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestColumnProviderService.class,
				ThreadContextManager.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				AttributeSettings.Module.INSTANCE));
	}

}
