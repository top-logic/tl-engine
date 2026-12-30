/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.TextState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.layout.view.form.TextInputControlProvider;
import com.top_logic.layout.view.table.AttributeCellEditing;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.layout.view.table.ValueCellEditing;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.ui.MultiLine;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.table.filter.TextMatchMode;
import com.top_logic.util.model.CompatibilityService;

/**
 * Test for values displayed and edited in a table cell: a value whose control needs more room than
 * a row offers is shown by a one-line preview with a button opening the control in a dialog, while
 * a form shows the control itself; and the parts of a composition are shown by their labels.
 */
public class TestCompactCells extends TestCase {

	/** The module holding the test model. */
	private static final String MODULE = "test.compactCells";

	/** The number of rows of a text displayed on several lines. */
	private static final int ROWS = 5;

	private ReactContext _context;

	/** Resolves the controls under test. */
	private FieldControlService _controls;

	/** The type the attributes under test belong to. */
	private TLClass _rowType;

	/** The type of the parts the composition under test holds. */
	private TLClass _partType;

	/** A datatype holding a text. */
	private TLPrimitive _textType;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		FieldControlService.Config config = TypedConfiguration.newConfigItem(FieldControlService.Config.class);
		config.setImplementationClass(FieldControlService.class);
		_controls =
			(FieldControlService) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);

		TLModelImpl model = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(model, MODULE);
		_rowType = TLModelUtil.addClass(module, "Row");
		_partType = TLModelUtil.addClass(module, "Part");
		_textType = TLModelUtil.addDatatype(module, module, "Text", Kind.STRING, directMapping(String.class));
		TLModelUtil.addProperty(_partType, "name", _textType);
	}

	/**
	 * Runs the test in an interaction: labelling a part of the test model looks up its meta type,
	 * which reads the knowledge base where one is running.
	 */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> inSystemContext(TestCompactCells.class, () -> {
			super.runTest();
			return null;
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_controls = null;
		_context = null;

		super.tearDown();
	}

	/** A table cell is compact, whatever field it describes. */
	public void testACellIsCompact() {
		FieldSpec field = FieldControlService.fieldSpec(_textType, _textType, null, false, new AbstractFieldModel(""));

		assertFalse("A form field has the room it needs.", field.isCompact());
		assertTrue(FieldControlService.cellSpec(field).isCompact());
	}

	/** A text of several lines is edited in a cell by its first line and a button opening its editor. */
	public void testAMultiLineTextIsEditedInADialog() {
		ReactControl control = _controls.createCellControl(_context, multiLineText(), new AbstractFieldModel("a\nb"));

		assertEquals(ReactCompactFieldControl.class, control.getClass());
	}

	/** Several texts are edited in a cell by their previews and a button opening the list of them. */
	public void testSeveralTextsAreEditedInADialog() {
		TLStructuredTypePart part = TLModelUtil.addProperty(_rowType, "texts", _textType);
		part.setMultiple(true);

		ReactControl control =
			_controls.createCellControl(_context, part, new AbstractFieldModel(List.of("first", "second")));

		assertEquals(ReactCompactFieldControl.class, control.getClass());
		assertEquals("first, second", ((ReactCompactFieldControl) control).getPreviewText());
	}

	/** A text of several lines stands in a cell with its first line, which names its invisible characters, too. */
	public void testMarkInvisibleReachesThePreviewInACell() {
		for (boolean mark : new boolean[] { true, false }) {
			TextInputControlProvider.Config config =
				TypedConfiguration.newConfigItem(TextInputControlProvider.Config.class);
			config.update(config.descriptor().getProperty(TextInputControlProvider.Config.MARK_INVISIBLE), mark);
			ReactControl cell = FieldControlRegistry.getInstance().createControl(_context,
				FieldSpec.of(String.class, "Text").setMultilineRows(3).setCompact(true),
				new AbstractFieldModel("a\nb"),
				SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config));

			assertEquals(ReactCompactFieldControl.class, cell.getClass());
			assertEquals(mark, cell.stateAsJSON().contains(TextState.MARK_INVISIBLE__PROP));
		}
	}

	/** The control a column declares displays the values of its attribute, before the one of the attribute. */
	public void testTheControlOfTheColumnDisplaysTheAttribute() {
		TLStructuredTypePart part = TLModelUtil.addProperty(_rowType, "title", _textType);
		assertMarks(false, _controls.createDisplayControl(_context, ColumnType.of(part), "a"));
		assertMarks(true, _controls.createDisplayControl(_context, ColumnType.of(part).annotatedBy(marking(true)), "a"));

		part.setAnnotation(marking(true).getAnnotation(TLInputControl.class));
		assertMarks(true, _controls.createDisplayControl(_context, ColumnType.of(part), "a"));
		assertMarks(false, _controls.createDisplayControl(_context, ColumnType.of(part).annotatedBy(marking(false)), "a"));
	}

	/** The control a column declares displays and edits computed values, which no attribute holds. */
	public void testTheControlOfTheColumnDisplaysAComputedValue() {
		ColumnType plain = ColumnType.of(_textType, false);
		ColumnType marked = plain.annotatedBy(marking(true));

		assertMarks(false, _controls.createDisplayControl(_context, plain, "a"));
		assertMarks(true, _controls.createDisplayControl(_context, marked, "a"));

		assertMarks(false, computedCell(plain));
		assertMarks(true, computedCell(marked));
	}

	private ReactControl computedCell(ColumnType type) {
		ValueCellEditing editing = new ValueCellEditing(type, row -> "a", (row, value) -> {
			// Not written.
		}, row -> true);
		return editing.createControl(_context, "row", editing.createModel("row", null, null));
	}

	/** The control a column declares edits the attribute in a row being edited. */
	public void testTheControlOfTheColumnEditsTheAttribute() {
		TLObject row = part("Alpha");

		assertMarks(false, attributeCell(row, new AttributeCellEditing("name", false)));
		assertMarks(true, attributeCell(row, new AttributeCellEditing("name", false, marking(true))));
	}

	private ReactControl attributeCell(TLObject row, AttributeCellEditing editing) {
		return editing.createControl(_context, row, editing.createModel(row, null, null));
	}

	private static void assertMarks(boolean expected, ReactControl control) {
		assertEquals(expected, control.stateAsJSON().contains(TextState.MARK_INVISIBLE__PROP));
	}

	/** Annotations of a column naming a text input that names invisible characters, or not. */
	private static AnnotationLookup marking(boolean mark) {
		TextInputControlProvider.Config impl = TypedConfiguration.newConfigItem(TextInputControlProvider.Config.class);
		impl.update(impl.descriptor().getProperty(TextInputControlProvider.Config.MARK_INVISIBLE), mark);
		TLInputControl control = TypedConfiguration.newConfigItem(TLInputControl.class);
		control.setImpl(impl);
		return new AnnotationLookup() {
			@Override
			public <T extends TLAnnotation> T getAnnotation(Class<T> annotationType) {
				return annotationType.isInstance(control) ? annotationType.cast(control) : null;
			}
		};
	}

	/** A single-line text fits into a cell and is edited there. */
	public void testASingleLineTextIsEditedInTheCell() {
		TLStructuredTypePart part = TLModelUtil.addProperty(_rowType, "title", _textType);

		ReactControl control = _controls.createCellControl(_context, part, new AbstractFieldModel("only one"));

		assertEquals(ReactTextInputControl.class, control.getClass());
	}

	/**
	 * A text of several lines is displayed in a cell by its first line and a button opening it,
	 * while a form displays it with all its lines.
	 */
	public void testAMultiLineTextIsDisplayedCompactOnlyInACell() {
		TLStructuredTypePart part = multiLineText();

		ReactControl cell = _controls.createDisplayControl(_context, ColumnType.of(part), "a\nb");
		ReactControl form = _controls.createDisplayControl(_context, part, "a\nb");

		assertEquals(ReactCompactFieldControl.class, cell.getClass());
		assertFalse("The value is displayed, not edited.", ((ReactCompactFieldControl) cell).getFieldModel().isEditable());
		assertEquals(ReactTextInputControl.class, form.getClass());
	}

	/**
	 * The parts of a composition are displayed by their labels, with a button opening a read-only
	 * table of the parts.
	 */
	public void testThePartsOfACompositionAreDisplayedByTheirLabels() {
		List<TLObject> parts = List.of(part("Alpha"), part("Beta"));

		ReactControl control = _controls.createDisplayControl(_context, ColumnType.of(composition()), parts);

		assertEquals(ReactCompactFieldControl.class, control.getClass());
		ReactCompactFieldControl compact = (ReactCompactFieldControl) control;
		assertFalse("The parts are displayed, not edited.", compact.getFieldModel().isEditable());
		assertEquals(String.join(", ", labels(parts)), compact.getPreviewText());
		assertTrue(compact.isOpenerShown());
	}

	/** A single part of a composition is displayed by its label as well. */
	public void testASinglePartIsDisplayedByItsLabel() {
		TLReference composition = composition();
		composition.setMultiple(false);
		TLObject part = part("Alpha");

		ReactControl control = _controls.createDisplayControl(_context, ColumnType.of(composition), part);

		assertEquals(ReactCompactFieldControl.class, control.getClass());
		assertEquals(String.join(", ", labels(List.of(part))), ((ReactCompactFieldControl) control).getPreviewText());
	}

	/** A column of the parts of a composition is searched, sorted and filtered by their labels. */
	public void testACompositionColumnIsSearchedByTheLabelsOfItsParts() {
		List<TLObject> alphaBeta = List.of(part("Alpha"), part("Beta"));
		List<TLObject> gamma = List.of(part("Gamma"));
		ColumnType type = ColumnType.of(composition());
		assertTrue("The column holds several parts per cell.", type.multiple());

		@SuppressWarnings("unchecked")
		Column<Object, Object> column = (Column<Object, Object>) ColumnProviderService.getInstance()
			.createColumn("parts", ResKey.text("parts"), type, row -> row);

		String expected = String.join(", ", labels(alphaBeta));
		assertEquals(expected, column.searchText(alphaBeta));

		Comparator<Object> order = column.sort().get().comparator();
		assertTrue("Sorted by the labels of the parts.", order.compare(alphaBeta, gamma) < 0);

		ColumnFilter<Object> filter = column.filter(ColumnFilter.KIND_TEXT).get();
		var state = filter.fromJson(Map.of(TextColumnFilter.PATTERN, labels(List.of(alphaBeta.get(1))).get(0),
			TextColumnFilter.CASE_SENSITIVE, Boolean.FALSE,
			TextColumnFilter.MODE, TextMatchMode.CONTAINS.name(),
			TextColumnFilter.WHOLE_FIELD, Boolean.FALSE));
		assertTrue("Filtered by the labels of the parts.", filter.predicate(state).test(alphaBeta));
		assertFalse(filter.predicate(state).test(gamma));
	}

	/** An attribute of the row type holding a text displayed on several lines. */
	private TLStructuredTypePart multiLineText() {
		TLStructuredTypePart part = TLModelUtil.addProperty(_rowType, "notes", _textType);
		MultiLine multiLine = TypedConfiguration.newConfigItem(MultiLine.class);
		multiLine.setValue(true);
		multiLine.setRows(ROWS);
		part.setAnnotation(multiLine);
		return part;
	}

	/**
	 * A value the user may not read ({@link ColumnProviderService#UNREADABLE}) is displayed by the
	 * plain text of the placeholder, whatever its type: no checkbox, no selection, no composition
	 * preview - also as an element of several values.
	 */
	public void testAnUnreadableValueIsDisplayedByThePlaceholder() throws ConfigurationException {
		Object unreadable = ColumnProviderService.UNREADABLE;
		TLStructuredTypePart text = multiLineText();
		TLPrimitive flagType = TLModelUtil.addDatatype(_rowType.getModule(), _rowType.getModule(), "Flag",
			Kind.BOOLEAN, directMapping(Boolean.class));
		TLStructuredTypePart flag = TLModelUtil.addProperty(_rowType, "flag", flagType);

		assertPlaceholder(_controls.createDisplayControl(_context, ColumnType.of(text), unreadable));
		assertPlaceholder(_controls.createDisplayControl(_context, text, unreadable));
		assertPlaceholder(_controls.createDisplayControl(_context, ColumnType.of(flag), unreadable));
		assertPlaceholder(_controls.createDisplayControl(_context, flag, unreadable));
		assertPlaceholder(_controls.createDisplayControl(_context, ColumnType.of(composition()), unreadable));
		assertPlaceholder(_controls.createDisplayControl(_context, ColumnType.of(_textType, false), unreadable));

		ReactControl several =
			_controls.createDisplayControl(_context, ColumnType.of(_textType, true), List.of("a", unreadable));
		assertEquals(ReactTextControl.class, several.getClass());
		assertEquals("a, *****", ((ReactTextControl) several).getText());
	}

	private static void assertPlaceholder(ReactControl control) {
		assertEquals(ReactTextControl.class, control.getClass());
		assertEquals("*****", ((ReactTextControl) control).getText());
	}

	/** A composition of the row type holding several parts. */
	private TLReference composition() {
		TLModelUtil.addReference(_rowType, "parts", _partType, null);
		TLReference result = (TLReference) _rowType.getPart("parts");
		result.getEnd().setComposite(true);
		result.setMultiple(true);
		return result;
	}

	/** A part of the given name, living only in this test. */
	private TLObject part(String name) {
		TLObject result = TransientObjectFactory.INSTANCE.createObject(_partType, null);
		result.tUpdate(_partType.getPart("name"), name);
		return result;
	}

	/** The labels the given objects are displayed by. */
	private static List<String> labels(List<TLObject> objects) {
		List<String> result = new ArrayList<>();
		for (TLObject object : objects) {
			result.add(ColumnProviderService.label(object));
		}
		return result;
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
	 * Test suite requiring the {@link ColumnProviderService} building the columns under test, the
	 * {@link FieldControlService} building the cells being edited, the
	 * {@link AttributeSettings} the test model is built with, the {@link CompatibilityService} the
	 * transient parts hold their values through, the {@link ThemeFactory} providing the icon of the
	 * button opening a compact field, the resources and label providers the displays use, and the
	 * {@link ThreadContextManager} each test runs its interaction in, started on a knowledge base
	 * these services depend on.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestCompactCells.class,
			ServiceTestSetup.createStarterFactoryForModules(
				ThreadContextManager.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				AttributeSettings.Module.INSTANCE,
				CompatibilityService.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE));
	}

}
