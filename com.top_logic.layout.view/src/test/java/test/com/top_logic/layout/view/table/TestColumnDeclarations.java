/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.kbbased.storage.mappings.IntMapping;
import com.top_logic.basic.format.DecimalFormatDefinition;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.I18NConstants;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnBinding;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnsConfig;
import com.top_logic.layout.view.table.ComputedColumn;
import com.top_logic.model.TLClass;
import com.top_logic.table.filter.OptionsColumnFilter;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.annotate.TLI18NKey;
import com.top_logic.model.annotate.ui.Format;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortDirection;
import com.top_logic.table.SortSpec;
import com.top_logic.table.filter.ComparableColumnFilter;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.util.Resources;
import com.top_logic.util.model.CompatibilityService;

/**
 * Test for the columns a {@link ColumnDeclaration} contributes: what an
 * {@link AttributeColumn} takes from the attribute it shows, what a {@link ComputedColumn} takes
 * from the type it declares, and what a table derives from them before it has any rows.
 */
public class TestColumnDeclarations extends TestCase {

	/** The module holding the test model. */
	private static final String MODULE = "test.columnDeclarations";

	/** The type the declared columns show attributes of. */
	private TLClass _rowType;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLModelImpl model = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(model, MODULE);
		_rowType = TLModelUtil.addClass(module, "Row");
		TLModelUtil.addProperty(_rowType, "count",
			TLModelUtil.addDatatype(module, module, "Integer", Kind.INT, IntMapping.INSTANCE));
		TLModelUtil.addProperty(_rowType, "name", TLModelUtil.addClass(module, "Value"));
	}

	/**
	 * A {@code <column>} shows the attribute it names, with the label and the affordances the
	 * attribute's type gives it.
	 */
	public void testAttributeColumnTakesTheAttribute() {
		ColumnSetup setup = single(attributeColumn("count", null));

		assertEquals("count", setup.name());
		assertEquals("The column is labelled as the attribute is.",
			TLModelNamingConvention.getTypePartLabelKey(_rowType.getPart("count")), setup.label());
		assertEquals("The column shows the attribute's values.", _rowType.getPart("count"),
			setup.type().part());
		assertNotNull("A column over an attribute is edited by writing that attribute.", setup.editing());
		assertNull("A column aggregates nothing unless it says so.", setup.aggregate());

		Column<Object, ?> column = setup.buildColumn();
		assertTrue("A whole number is filtered by a numeric range.",
			column.filter().get() instanceof ComparableColumnFilter);
		assertEquals("A whole number is shown in the number width.",
			ColumnProviderService.getInstance().getConfig().getNumberWidth(), column.defaultWidth());
		assertTrue("A column that aggregates nothing leaves its group cell empty.",
			column.aggregate().isEmpty());
	}

	/**
	 * What a {@code <column>} declares about its column reaches the resolved column: its label, its
	 * width, and that it is not edited.
	 */
	public void testAttributeColumnOverridesWhatItDeclares() {
		AttributeColumn.Config config = attributeColumn("count", null);
		set(config, AttributeColumn.Config.LABEL, ResKey.text("Amount"));
		set(config, AttributeColumn.Config.WIDTH, Integer.valueOf(220));
		set(config, AttributeColumn.Config.READONLY, Boolean.TRUE);

		ColumnSetup setup = single(config);

		assertEquals(ResKey.text("Amount"), setup.label());
		assertEquals(220, setup.width());
		assertNull("A column declared read-only is not edited.", setup.editing());
		assertEquals("The column is displayed in the width it declares.", 220,
			setup.buildColumn().defaultWidth());
	}

	/**
	 * A {@code <column>} naming an attribute the row type does not hold - and one resolved without
	 * a row type at all - shows its values by their display label.
	 */
	public void testUnknownAttributeFallsBackToTheLabelColumn() {
		ColumnSetup setup = single(attributeColumn("missing", null));

		assertEquals(ResKey.text("missing"), setup.label());
		assertFalse("Nothing is known about the values.", setup.type().resolved());
		assertEquals("Such a column text-filters by the display label.", TextColumnFilter.class,
			setup.buildColumn().filter(ColumnFilter.KIND_TEXT).get().getClass());
	}

	/**
	 * A {@code <computed-column>} is named and labelled after itself, and the type it declares
	 * gives it the display, sort and filter of that kind of value.
	 */
	public void testComputedColumnTakesItsDeclaredType() {
		ColumnSetup setup = single(computedColumn("total", MODULE + ":Integer"));

		assertEquals("total", setup.name());
		assertEquals("A column without a label is named after itself.", ResKey.text("total"),
			setup.label());
		assertNull("No attribute holds a computed value.", setup.type().part());
		assertEquals("The declared type says what the values are.", MODULE + ":Integer",
			TLModelUtil.qualifiedName(setup.type().type()));

		Column<Object, ?> column = setup.buildColumn();
		assertTrue("A computed whole number is filtered by a numeric range, too.",
			column.filter().get() instanceof ComparableColumnFilter);
		assertEquals("A computed whole number is shown in the number width, too.",
			ColumnProviderService.getInstance().getConfig().getNumberWidth(), column.defaultWidth());
	}

	/**
	 * A display annotation a {@code <computed-column>} declares decides how its values are
	 * written: a whole number formatted by the pattern {@code 0} has no grouping separator.
	 */
	public void testComputedColumnFormatsByItsAnnotation() {
		ComputedColumn.Config config = computedColumn("revision", MODULE + ":Integer");
		config.getAnnotations().add(plainNumberFormat());

		ColumnSetup setup = single(config);

		assertEquals("The declared format writes the number without grouping.", "1234567",
			FieldControlService.numberFormat(setup.type().annotations(), setup.type().type())
				.format(Integer.valueOf(1234567)));
	}

	/**
	 * A display annotation a {@code <column>} declares takes precedence over the attribute's
	 * annotations, while the column still shows the attribute.
	 */
	public void testAttributeColumnAnnotationOverridesTheAttribute() {
		AttributeColumn.Config config = attributeColumn("count", null);
		config.getAnnotations().add(plainNumberFormat());

		ColumnSetup setup = single(config);

		assertEquals("The column still shows the attribute.", _rowType.getPart("count"), setup.type().part());
		assertEquals("The declared format writes the number without grouping.", "1234567",
			FieldControlService.numberFormat(setup.type().annotations(), setup.type().type())
				.format(Integer.valueOf(1234567)));
	}

	/**
	 * A {@code <computed-column>} declaring no type shows its values by their display label.
	 */
	public void testComputedColumnWithoutATypeShowsLabels() {
		ColumnSetup setup = single(computedColumn("total", null));

		assertFalse("Nothing is known about the values.", setup.type().resolved());
		assertEquals("Such a column text-filters by the display label.", TextColumnFilter.class,
			setup.buildColumn().filter(ColumnFilter.KIND_TEXT).get().getClass());
	}

	/**
	 * A {@code <computed-column>} is edited exactly when it declares how an edited value is written
	 * back.
	 */
	public void testComputedColumnIsEditedWhenItUpdates() {
		assertNull("A computed column that cannot write its value back is not edited.",
			single(computedColumn("total", MODULE + ":Integer")).editing());

		ComputedColumn.Config updating = computedColumn("total", MODULE + ":Integer");
		set(updating, ComputedColumn.Config.UPDATE, script(updating, ComputedColumn.Config.UPDATE, "null"));

		assertNotNull("The column writes an edited value through its update function.",
			single(updating).editing());

		ComputedColumn.Config readonly = TypedConfiguration.copy(updating);
		set(readonly, ComputedColumn.Config.READONLY, Boolean.TRUE);

		assertNull("A column declared read-only is not edited, whatever it could write.",
			single(readonly).editing());
	}

	/**
	 * A {@code <computed-column>} that is edited must say what its values are - nothing else could
	 * say which control enters them.
	 */
	public void testEditedComputedColumnWithoutATypeIsReported() {
		ComputedColumn.Config config = computedColumn("total", null);
		set(config, ComputedColumn.Config.UPDATE, script(config, ComputedColumn.Config.UPDATE, "null"));

		ColumnsConfig columns = TypedConfiguration.newConfigItem(ColumnsConfig.class);
		columns.getColumns().add(config);

		BufferingProtocol log = new BufferingProtocol();
		ColumnDeclarations.instantiate(new DefaultInstantiationContext(log), columns);

		assertFalse("The column is reported.", log.getErrors().isEmpty());
		assertTrue("The column is reported by name: " + log.getErrors(),
			log.getErrors().get(0).contains("total"));
	}

	/**
	 * A column declaring a sort direction sorts the table it is in, and the declaration order
	 * decides which column sorts first.
	 */
	public void testDefaultSortFollowsTheDeclarationOrder() {
		AttributeColumn.Config count = attributeColumn("count", "DESC");
		ComputedColumn.Config total = computedColumn("total", null);
		set(total, ComputedColumn.Config.SORT, SortDirection.ASC);

		SortSpec sort = ColumnDeclarations.defaultSort(instantiate(count, total));

		assertEquals(List.of(new SortColumn("count", false), new SortColumn("total", true)),
			sort.columns());
		assertEquals("A table whose columns declare no direction starts unsorted.", SortSpec.NONE,
			ColumnDeclarations.defaultSort(instantiate(attributeColumn("count", null))));
	}

	/**
	 * A column declared not to be sortable offers no sorting, while a declaration saying nothing
	 * about it sorts.
	 */
	public void testUnsortableColumnDoesNotSort() {
		ComputedColumn.Config unsortable = computedColumn("total", MODULE + ":Integer");
		set(unsortable, ComputedColumn.Config.SORTABLE, false);

		ColumnSetup setup = single(unsortable);
		assertFalse(setup.sortable());
		assertTrue("The column offers no sorting.", setup.buildColumn().sort().isEmpty());

		ColumnSetup sortable = single(attributeColumn("count", null));
		assertTrue("A column sorts by default.", sortable.sortable());
		assertTrue(sortable.buildColumn().sort().isPresent());
	}

	/**
	 * The label a column declares for the group of the rows without a value reaches the built
	 * column; a column declaring none keeps the neutral label.
	 */
	public void testEmptyGroupLabel() {
		AttributeColumn.Config labeled = attributeColumn("count", null);
		set(labeled, AttributeColumn.Config.EMPTY_GROUP_LABEL, ResKey.text("Not counted"));

		ColumnSetup setup = single(labeled);
		assertEquals(ResKey.text("Not counted"), setup.emptyGroupLabel());
		assertEquals(ResKey.text("Not counted"), setup.buildColumn().emptyGroupLabel());

		assertNotNull("The column is edited.", setup.editing());
		ColumnSetup restricted = setup.restrictedTo(row -> true);
		assertNotSame(setup, restricted);
		assertEquals("Restricting the edited rows keeps the label.",
			ResKey.text("Not counted"), restricted.buildColumn().emptyGroupLabel());

		ColumnSetup plain = single(attributeColumn("count", null));
		assertNull(plain.emptyGroupLabel());
		assertEquals(com.top_logic.table.I18NConstants.EMPTY_GROUP, plain.buildColumn().emptyGroupLabel());
	}

	/**
	 * A column declared not to be sortable can neither sort the table in a direction nor order its
	 * values by a comparator.
	 */
	public void testUnsortableColumnWithASortIsReported() {
		AttributeColumn.Config sorted = attributeColumn("count", "ASC");
		set(sorted, AttributeColumn.Config.SORTABLE, false);
		assertReported(sorted);

		ComputedColumn.Config compared = computedColumn("total", null);
		set(compared, ComputedColumn.Config.SORTABLE, false);
		set(compared, ComputedColumn.Config.COMPARATOR, script(compared, ComputedColumn.Config.COMPARATOR, "null"));
		assertReported(compared);
	}

	/** Checks that the given declaration is reported when it is instantiated. */
	private static void assertReported(PolymorphicConfiguration<? extends ColumnDeclaration> config) {
		ColumnsConfig columns = TypedConfiguration.newConfigItem(ColumnsConfig.class);
		columns.getColumns().add(config);

		BufferingProtocol log = new BufferingProtocol();
		ColumnDeclarations.instantiate(new DefaultInstantiationContext(log), columns);

		assertFalse("The column is reported.", log.getErrors().isEmpty());
		assertTrue("The report names the option: " + log.getErrors(),
			log.getErrors().get(0).contains(AttributeColumn.Config.SORTABLE));
	}

	/**
	 * The channels the declared columns read are collected once each, in declaration order; a
	 * {@code <column>} over an attribute reads none.
	 */
	public void testInputsOfTheDeclarations() {
		ComputedColumn.Config total = computedColumn("total", null);
		set(total, Inputs.INPUTS,
			List.of(new InputRef(new ChannelRef("selected")), new InputRef(new ChannelRef("factor"))));
		ComputedColumn.Config share = computedColumn("share", null);
		set(share, Inputs.INPUTS, List.of(new InputRef(new ChannelRef("factor"))));

		List<ColumnDeclaration> declarations = instantiate(attributeColumn("count", null), total, share);

		assertEquals(List.of(), declarations.get(0).inputs());
		assertEquals(List.of("selected", "factor"), names(ColumnDeclarations.inputs(declarations)));
	}

	/**
	 * The channels a column's filter reads count among the inputs of its declaration: the filter
	 * decides which rows are displayed, and follows its channels by the table being refreshed.
	 */
	public void testFilterInputsOfTheDeclarations() {
		AttributeColumn.Config count = attributeColumn("count", null);
		set(count, AttributeColumn.Config.FILTER, inputFilter("threshold"));
		ComputedColumn.Config total = computedColumn("total", null);
		set(total, Inputs.INPUTS, List.of(new InputRef(new ChannelRef("factor"))));
		set(total, ComputedColumn.Config.FILTER, inputFilter("selected"));

		List<ColumnDeclaration> declarations = instantiate(count, total);

		assertEquals(List.of("threshold"), names(declarations.get(0).inputs()));
		assertEquals(List.of("factor", "selected"), names(declarations.get(1).inputs()));
		assertEquals(List.of("threshold", "factor", "selected"),
			names(ColumnDeclarations.inputs(declarations)));
	}

	/** The argument names of the given input references, in order. */
	private static List<String> names(List<InputRef> refs) {
		List<String> result = new ArrayList<>();
		for (InputRef ref : refs) {
			result.add(ref.getName());
		}
		return result;
	}

	/** The configuration of an {@link InputFilter} reading the given channel. */
	private static InputFilter.Config inputFilter(String channel) {
		InputFilter.Config config = TypedConfiguration.newConfigItem(InputFilter.Config.class);
		set(config, Inputs.INPUTS, List.of(new InputRef(new ChannelRef(channel))));
		return config;
	}

	/**
	 * A column filter with inputs of its own, as a {@link com.top_logic.layout.view.table.ScriptedFilter}
	 * has them: it integrates through {@link ColumnBinding} and names its inputs there.
	 */
	public static class InputFilter extends TextColumnFilter<Object> implements ColumnBinding {

		/**
		 * Configuration of an {@link InputFilter}.
		 */
		public interface Config extends PolymorphicConfiguration<InputFilter>, Inputs {
			@Override
			@ClassDefault(InputFilter.class)
			Class<? extends InputFilter> getImplementationClass();
		}

		private final List<InputRef> _inputs;

		/**
		 * Creates an {@link InputFilter} from configuration.
		 */
		public InputFilter(InstantiationContext context, Config config) {
			super(String::valueOf);
			_inputs = config.getInputs();
		}

		@Override
		public Column<Object, ?> createColumn(ColumnSetup setup) {
			return ColumnBinding.TYPE_DERIVED.createColumn(setup);
		}

		@Override
		public List<InputRef> inputs() {
			return _inputs;
		}
	}

	/**
	 * A table refers to its columns by name, so two declarations naming the same column are
	 * reported and the second is not added.
	 */
	public void testDuplicateColumnNameIsReported() {
		ColumnsConfig columns = TypedConfiguration.newConfigItem(ColumnsConfig.class);
		columns.getColumns().add(attributeColumn("count", null));
		columns.getColumns().add(computedColumn("count", null));

		BufferingProtocol log = new BufferingProtocol();
		List<ColumnDeclaration> declarations =
			ColumnDeclarations.instantiate(new DefaultInstantiationContext(log), columns);

		assertEquals("Only the first declaration of the name contributes its column.", 1,
			declarations.size());
		assertEquals(List.of("count"), ColumnDeclarations.declaredNames(declarations));
		assertFalse("The duplicate is reported.", log.getErrors().isEmpty());
	}

	/**
	 * A column that is only offered says so itself, so a table starts out hiding exactly the
	 * columns nobody chose to show.
	 */
	public void testOfferedColumnsStartOutHidden() {
		List<ColumnDeclaration> declarations = new ArrayList<>(instantiate(attributeColumn("count", null)));
		declarations.add(AttributeColumn.offered(_rowType.getPart("name")));

		List<ColumnSetup> columns = ColumnDeclarations.resolve(declarations, scope());

		assertFalse("A declared column is shown from the start.", columns.get(0).hiddenByDefault());
		assertTrue("An offered column is shown once the user selects it.",
			columns.get(1).hiddenByDefault());
		assertEquals("Only the offered column is hidden.", List.of("name"),
			List.copyOf(ColumnDeclarations.hiddenByDefault(columns)));
	}

	/**
	 * A {@code <column>} and a {@code <computed-column>} declared not to be visible start out
	 * hidden, while a declaration saying nothing about it is shown from the start.
	 */
	public void testDeclaredInvisibleColumnsStartOutHidden() {
		AttributeColumn.Config hiddenAttribute = attributeColumn("count", null);
		set(hiddenAttribute, AttributeColumn.Config.VISIBLE, false);
		ComputedColumn.Config hiddenComputed = computedColumn("total", MODULE + ":Integer");
		set(hiddenComputed, ComputedColumn.Config.VISIBLE, false);
		ComputedColumn.Config shown = computedColumn("shown", MODULE + ":Integer");

		List<ColumnSetup> columns =
			ColumnDeclarations.resolve(instantiate(hiddenAttribute, hiddenComputed, shown), scope());

		assertEquals("Exactly the columns declared not to be visible start out hidden.",
			List.of("count", "total"), List.copyOf(ColumnDeclarations.hiddenByDefault(columns)));
		assertFalse("A column saying nothing about its visibility is shown from the start.",
			columns.get(2).hiddenByDefault());
	}

	/**
	 * A table over rows of several types resolves a {@code <column>} at the first of them holding
	 * the attribute it names, even if that is not the first type: the column takes that attribute's
	 * label, filter and order, and the rows of a type without the attribute sort last.
	 */
	public void testAttributeColumnResolvesAtTheTypeHoldingIt() {
		TLModule module = _rowType.getModule();
		TLEnumeration level = TLModelUtil.addEnumeration(module, "Level");
		TLModelUtil.addClassifier(level, "medium");
		TLModelUtil.addClassifier(level, "high");
		TLModelUtil.addClassifier(level, "low");
		TLClass task = TLModelUtil.addClass(module, "Task");
		TLStructuredTypePart taskLevel = TLModelUtil.addProperty(task, "level", level);

		ColumnSetup setup =
			single(attributeColumn("level", null), new ColumnResolution(List.of(_rowType, task), null));

		assertEquals("The column is labelled as the attribute of the type holding it.",
			TLModelNamingConvention.getTypePartLabelKey(taskLevel), setup.label());
		assertEquals("The column shows the attribute of the type holding it.", taskLevel, setup.type().part());

		@SuppressWarnings("unchecked")
		Column<Object, Object> column = (Column<Object, Object>) setup.buildColumn();
		assertTrue("A classifier is filtered by the options of its enumeration.",
			column.filter().get() instanceof OptionsColumnFilter);

		TLObject row = TransientObjectFactory.INSTANCE.createObject(_rowType, null);
		TLObject low = levelTask(task, taskLevel, level, "low");
		TLObject medium = levelTask(task, taskLevel, level, "medium");
		TLObject high = levelTask(task, taskLevel, level, "high");
		List<Object> rows = new ArrayList<>(List.of(row, low, high, medium));
		rows.sort(Comparator.comparing(column::value, Comparator.nullsLast(column.sort().get().comparator())));
		assertEquals("Sorted in the order of the enumeration, a row without the attribute last.",
			List.of(medium, high, low, row), rows);
	}

	/**
	 * A {@code <column>} naming an attribute none of the row types holds shows its values by their
	 * display label.
	 */
	public void testAttributeColumnHeldByNoRowType() {
		TLClass other = TLModelUtil.addClass(_rowType.getModule(), "Other");

		ColumnSetup setup =
			single(attributeColumn("missing", null), new ColumnResolution(List.of(_rowType, other), null));

		assertEquals(ResKey.text("missing"), setup.label());
		assertNull("No attribute holds the values.", setup.type().part());
	}

	/**
	 * Should several row types hold an attribute of the name a {@code <column>} names, the column
	 * takes its display, filter and order from the one of the type listed first.
	 */
	public void testAttributeColumnOfSeveralRowTypesTakesTheFirst() {
		TLModule module = _rowType.getModule();
		TLClass other = TLModelUtil.addClass(module, "Other");
		TLModelUtil.addProperty(other, "count", module.getType("Value"));

		ColumnSetup otherFirst =
			single(attributeColumn("count", null), new ColumnResolution(List.of(other, _rowType), null));
		assertEquals(other.getPart("count"), otherFirst.type().part());
		assertEquals("Attributes of the same label have this label.", "Count", text(otherFirst));

		ColumnSetup rowFirst =
			single(attributeColumn("count", null), new ColumnResolution(List.of(_rowType, other), null));
		assertEquals(_rowType.getPart("count"), rowFirst.type().part());
	}

	/** A column showing unrelated attributes of several row types is labelled by all their labels. */
	public void testLabelOfUnrelatedAttributesNamesAll() {
		TLClass other = TLModelUtil.addClass(_rowType.getModule(), "Other");
		TLModelUtil.addProperty(other, "count", _rowType.getModule().getType("Value"));
		label(_rowType.getPart("count"), I18NConstants.SUBSESSION_LOAD);
		label(other.getPart("count"), I18NConstants.SUBSESSION_CANCEL);

		String load = text(I18NConstants.SUBSESSION_LOAD);
		String cancel = text(I18NConstants.SUBSESSION_CANCEL);
		assertEquals(load + TLModelI18N.LABEL_SEPARATOR + cancel, countLabel(_rowType, other));
		assertEquals(cancel + TLModelI18N.LABEL_SEPARATOR + load, countLabel(other, _rowType));
		assertEquals("A single type keeps the label of its attribute.", load, countLabel(_rowType));
		assertEquals("A single type keeps the label of its attribute.", cancel, countLabel(other));

		ColumnSetup offered = ColumnDeclarations.resolve(
			ColumnDeclarations.offeredColumns(List.of(), List.of(_rowType, other)),
			new ColumnResolution(List.of(_rowType, other), null)).stream()
			.filter(setup -> "count".equals(setup.name())).findFirst().get();
		assertEquals("An offered column is labelled as a declared one.",
			load + TLModelI18N.LABEL_SEPARATOR + cancel, text(offered));
	}

	/** A column showing overrides of a common attribute is labelled as this common attribute. */
	public void testLabelOfOverridesIsTheCommonOne() {
		TLModule module = _rowType.getModule();
		label(_rowType.getPart("count"), I18NConstants.SUBSESSION_LOAD);
		TLClass special = TLModelUtil.addClass(module, "Special");
		TLClass other = TLModelUtil.addClass(module, "Other");
		for (TLClass type : List.of(special, other)) {
			type.getGeneralizations().add(_rowType);
			TLModelUtil.addProperty(type, "count", module.getType("Integer"));
		}
		label(special.getPart("count"), I18NConstants.SUBSESSION_CANCEL);

		String load = text(I18NConstants.SUBSESSION_LOAD);
		assertEquals(load, countLabel(special, other));
		assertEquals(load, countLabel(special, _rowType));
		assertEquals("A single type keeps the label of its attribute.", text(I18NConstants.SUBSESSION_CANCEL),
			countLabel(special));
	}

	/** The displayed label of the column "count" of a table over rows of the given types. */
	private String countLabel(TLClass... rowTypes) {
		return text(single(attributeColumn("count", null), new ColumnResolution(List.of(rowTypes), null)));
	}

	private static String text(ColumnSetup setup) {
		return text(setup.label());
	}

	private static String text(ResKey label) {
		return Resources.getInstance(Locale.ENGLISH).getString(label);
	}

	/** Annotates the given attribute with the given label. */
	private static void label(TLStructuredTypePart part, ResKey label) {
		TLI18NKey annotation = TypedConfiguration.newConfigItem(TLI18NKey.class);
		annotation.setValue(label);
		part.setAnnotation(annotation);
	}

	/** A task of the given type, holding the classifier of the given name. */
	private static TLObject levelTask(TLClass task, TLStructuredTypePart attribute, TLEnumeration level,
			String classifier) {
		TLObject result = TransientObjectFactory.INSTANCE.createObject(task, null);
		result.tUpdate(attribute, level.getClassifier(classifier));
		return result;
	}

	/** The single column the given declaration contributes. */
	private ColumnSetup single(PolymorphicConfiguration<? extends ColumnDeclaration> config) {
		return single(config, scope());
	}

	/** The single column the given declaration contributes, resolved against the given rows. */
	private ColumnSetup single(PolymorphicConfiguration<? extends ColumnDeclaration> config,
			ColumnResolution scope) {
		List<ColumnSetup> setups = ColumnDeclarations.resolve(instantiate(config), scope);
		assertEquals("A declaration naming one column contributes one.", 1, setups.size());
		return setups.get(0);
	}

	/** What the declarations under test are resolved against. */
	private ColumnResolution scope() {
		return new ColumnResolution(_rowType, null);
	}

	/** The instantiated declarations, failing the test when one of them is reported. */
	@SafeVarargs
	private static List<ColumnDeclaration> instantiate(
			PolymorphicConfiguration<? extends ColumnDeclaration>... configs) {
		ColumnsConfig columns = TypedConfiguration.newConfigItem(ColumnsConfig.class);
		for (PolymorphicConfiguration<? extends ColumnDeclaration> config : configs) {
			columns.getColumns().add(config);
		}
		BufferingProtocol log = new BufferingProtocol();
		List<ColumnDeclaration> result =
			ColumnDeclarations.instantiate(new DefaultInstantiationContext(log), columns);
		assertEquals("The declarations are accepted.", List.of(), log.getErrors());
		return result;
	}

	/** A {@code <column>} over the given attribute, sorted in the given direction. */
	private static AttributeColumn.Config attributeColumn(String attribute, String sort) {
		AttributeColumn.Config config = TypedConfiguration.newConfigItem(AttributeColumn.Config.class);
		set(config, AttributeColumn.Config.ATTRIBUTE, attribute);
		if (sort != null) {
			set(config, AttributeColumn.Config.SORT, SortDirection.valueOf(sort));
		}
		return config;
	}

	/** A {@code <computed-column>} over values of the given type, or of an undeclared one. */
	private static ComputedColumn.Config computedColumn(String name, String type) {
		ComputedColumn.Config config = TypedConfiguration.newConfigItem(ComputedColumn.Config.class);
		set(config, ComputedColumn.Config.NAME, name);
		set(config, ComputedColumn.Config.VALUE, script(config, ComputedColumn.Config.VALUE, "null"));
		if (type != null) {
			set(config, ComputedColumn.Config.TYPE, TLModelPartRef.ref(type));
		}
		return config;
	}

	/** A {@link Format} annotation writing a number by the pattern {@code 0}. */
	private static Format plainNumberFormat() {
		DecimalFormatDefinition.Config<?> definition =
			TypedConfiguration.newConfigItem(DecimalFormatDefinition.Config.class);
		set(definition, DecimalFormatDefinition.Config.PATTERN, "0");
		Format format = TypedConfiguration.newConfigItem(Format.class);
		set(format, Format.DEFINITION, definition);
		return format;
	}

	/** The function of the given property that the given script implements. */
	private static PolymorphicConfiguration<?> script(ConfigurationItem config, String property, String source) {
		try {
			return ScriptImplementations.getProvider().parse(config.descriptor().getProperty(property), source);
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	private static void set(ConfigurationItem config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	/**
	 * Runs the test without access checks: it builds columns over a model of its own, for which no
	 * security configuration exists, and tests their structure rather than the access rights.
	 */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> withoutSecurityChecks(() -> {
			super.runTest();
			return null;
		});
	}

	/**
	 * Test suite requiring the {@link ColumnProviderService}, which every declared column is built
	 * through, the {@link AttributeSettings} its display of an attribute value consults, the
	 * {@link CompatibilityService} an attribute is asked about its storage through, and the
	 * {@link ResourcesModule} with the labels of the attributes.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestColumnDeclarations.class,
				ColumnProviderService.Module.INSTANCE,
				AttributeSettings.Module.INSTANCE,
				CompatibilityService.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE));
	}

}
