/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import static com.top_logic.model.TLObject.T_TYPE_ATTR;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.config.annotation.MainProperties;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.CellContent;
import com.top_logic.table.ColumnOption;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Row;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableView;
import com.top_logic.table.filter.TextFilterState;

/**
 * Tests the columns a table offers in its column selection in addition to those it shows, see
 * {@link ColumnDeclarations#offeredColumns(java.util.Collection, List)}: the remaining attributes of
 * the types of its rows, and the type of the row, {@link TLObject#T_TYPE_ATTR}, where the rows can be
 * of more than one concrete type.
 */
public class TestOfferedColumns extends AbstractModelAccessTest {

	/** An abstract type with the two concrete specializations {@link #SPEC} and {@link #PLAN}. */
	private static final String DELIVERABLE = "Deliverable";

	private static final String SPEC = "Spec";

	private static final String PLAN = "Plan";

	/** The {@link #PROJECT} composition of {@link #DELIVERABLE}s. */
	private static final String DELIVERABLES = "deliverables";

	/** The {@link #PROJECT} reference to several {@link #DELIVERABLE}s, which is no composition. */
	private static final String REVIEWED_DELIVERABLES = "reviewedDeliverables";

	/** An abstract type with a single concrete specialization. */
	private static final String ARCHIVE = "Archive";

	/** The {@link #PROJECT} composition of {@link #ARCHIVE} entries. */
	private static final String ARCHIVE_REF = "archive";

	/** A concrete type with a concrete specialization. */
	private static final String MEMO = "Memo";

	/** The {@link #PROJECT} reference to a single {@link #TASK}. */
	private static final String MAIN_TASK = "mainTask";

	private static final String TYPE_COLUMN = "<column attribute='" + T_TYPE_ATTR + "'/>";

	private static final String NAME_COLUMN = "<column attribute='" + NAME + "'/>";

	private ReactContext _reactContext;

	private DefaultViewContext _context;

	/** The type or reference {@link #setMainProperties(TLModelPart, List) annotated} by a test. */
	private TLModelPart _annotated;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_context = new DefaultViewContext(_reactContext);
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		if (_annotated != null) {
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				_annotated.removeAnnotation(MainProperties.class);
				tx.commit();
			}
			_annotated = null;
		}
		_context = null;
		_reactContext = null;
		super.tearDown();
	}

	/** An abstract type with several concrete specializations offers the type, hidden at first. */
	public void testAbstractTypeWithSeveralSpecializations() throws Exception {
		TableView<?> view = table(types(DELIVERABLE), "");

		assertEquals("Rows without attributes are shown themselves.", List.of(ColumnDeclarations.OBJECT_COLUMN),
			shown(view));
		assertEquals(List.of(T_TYPE_ATTR), offered(view));
	}

	/** A concrete type with a concrete specialization has rows of two types. */
	public void testConcreteTypeWithSpecialization() throws Exception {
		assertEquals(List.of(T_TYPE_ATTR), offered(table(types(MEMO), "")));
	}

	/** Where all rows are of the same type, the type is not offered. */
	public void testSingleConcreteType() throws Exception {
		TableView<?> view = table(types(TASK), NAME_COLUMN);

		assertEquals(List.of(NAME), shown(view));
		assertTrue("The remaining attributes are offered.", offered(view).contains(SECRET));
		assertFalse(offered(view).contains(T_TYPE_ATTR));
	}

	/** An abstract type with a single concrete specialization has rows of one type only. */
	public void testAbstractTypeWithSingleSpecialization() throws Exception {
		assertEquals(List.of(), offered(table(types(ARCHIVE), "")));
	}

	/** Two types that are of a single concrete type each make up rows of two types. */
	public void testUnrelatedTypes() throws Exception {
		List<String> offered = offered(table(types(TASK, ITEM), NAME_COLUMN));

		assertEquals("Offered once: " + offered, 1, offered.stream().filter(T_TYPE_ATTR::equals).count());
		assertFalse("The same type twice is one type.",
			offered(table(types(TASK, TASK), NAME_COLUMN)).contains(T_TYPE_ATTR));
	}

	/** Without stated types, a table offers nothing, whatever its rows are. */
	public void testWithoutTypes() throws Exception {
		assertEquals(List.of(), offered(table("", NAME_COLUMN)));
	}

	/** A declared type column is displayed and not offered a second time. */
	public void testDeclaredTypeColumn() throws Exception {
		TableView<?> polymorphic = table(types(TASK, ITEM), NAME_COLUMN + TYPE_COLUMN);
		assertEquals(List.of(NAME, T_TYPE_ATTR), shown(polymorphic));
		assertFalse(offered(polymorphic).contains(T_TYPE_ATTR));

		TableView<?> monomorphic = table(types(TASK), NAME_COLUMN + TYPE_COLUMN);
		assertEquals(List.of(NAME, T_TYPE_ATTR), shown(monomorphic));
		assertFalse(offered(monomorphic).contains(T_TYPE_ATTR));
	}

	/** A type naming the type attribute among its main properties shows it, whatever the rows are. */
	public void testTypeAsMainProperty() throws Exception {
		setMainProperties(type(TASK), List.of(NAME, T_TYPE_ATTR));

		TableView<?> monomorphic = table(types(TASK), "");
		assertEquals(List.of(NAME, T_TYPE_ATTR), shown(monomorphic));
		assertFalse(offered(monomorphic).contains(T_TYPE_ATTR));

		TableView<?> polymorphic = table(types(TASK, ITEM), "");
		assertEquals(List.of(NAME, T_TYPE_ATTR), shown(polymorphic));
		assertFalse(offered(polymorphic).contains(T_TYPE_ATTR));

		assertEquals(List.of(NAME, T_TYPE_ATTR), shown(attributeTable(TASKS, "")));
	}

	/** A tree table follows the same rule. */
	public void testTreeTable() throws Exception {
		TableView<?> polymorphic = treeTable(types(TASK, ITEM), NAME_COLUMN);
		assertEquals(List.of(NAME), shown(polymorphic));
		assertTrue(offered(polymorphic).contains(T_TYPE_ATTR));

		assertFalse(offered(treeTable(types(TASK), NAME_COLUMN)).contains(T_TYPE_ATTR));
	}

	/** Embedded columns offer the type of the embedded object, judged by the type of the reference. */
	public void testEmbeddedColumns() throws Exception {
		List<String> offered = offered(table(types(PROJECT), NAME_COLUMN
			+ "<embedded-columns reference='" + DELIVERABLES + "'/>"
			+ "<embedded-columns reference='" + ARCHIVE_REF + "'/>"
			+ "<embedded-columns reference='" + MAIN_TASK + "'>" + NAME_COLUMN + "</embedded-columns>"));

		assertTrue("Got: " + offered, offered.contains(DELIVERABLES + "." + T_TYPE_ATTR));
		assertFalse(offered.contains(ARCHIVE_REF + "." + T_TYPE_ATTR));
		assertTrue(offered.contains(MAIN_TASK + "." + SECRET));
		assertFalse(offered.contains(MAIN_TASK + "." + T_TYPE_ATTR));
		assertFalse("The projects themselves are of a single type.", offered.contains(T_TYPE_ATTR));
	}

	/**
	 * The table of a composition shows what it declares, and offers the remaining attributes of its
	 * parts, in view and in edit mode.
	 */
	public void testAttributeTable() throws Exception {
		Set<String> remaining = new TreeSet<>(offered(table(types(TASK), NAME_COLUMN)));
		assertFalse(remaining.isEmpty());

		RowSetTableControl control = attributeControl(TASKS, NAME_COLUMN);
		TableView<?> view = control.getTableControl().getView();
		assertEquals(List.of(NAME), shown(view));
		assertEquals(remaining, new TreeSet<>(offered(view)));

		assertTrue(form().enterEditMode());
		TableView<?> edited = control.getTableControl().getView();
		assertEquals(List.of(NAME, RowSetTableControl.COLUMN_COPY, RowSetTableControl.COLUMN_DELETE), shown(edited));
		assertEquals(remaining, new TreeSet<>(offered(edited)));

		// The offered columns take no part in the edit.
		TLObject row = control.session().currentRows().get(0);
		row.tUpdateByName(NAME, "renamed");
		form().executeSave();
		assertFalse(form().isEditMode());
		assertEquals("renamed", _task.tValueByName(NAME));
	}

	/** Without columns, the table of a composition shows the main columns and offers the others. */
	public void testAttributeTableWithoutColumns() throws Exception {
		assertEquals("All attributes are shown.", List.of(), offered(attributeTable(TASKS, "")));

		setMainProperties(type(TASK), List.of(NAME));

		TableView<?> view = attributeTable(TASKS, "");
		assertEquals(List.of(NAME), shown(view));
		assertTrue(offered(view).contains(SECRET));
		assertFalse(offered(view).contains(T_TYPE_ATTR));
	}

	/** The table of a composition offers the type of its parts by the type of the composition. */
	public void testTypeOfParts() throws Exception {
		TableView<?> polymorphic = attributeTable(DELIVERABLES, "");
		assertEquals("Parts without attributes are shown themselves.", List.of(ColumnDeclarations.OBJECT_COLUMN),
			shown(polymorphic));
		assertEquals(List.of(T_TYPE_ATTR), offered(polymorphic));

		TableView<?> monomorphic = attributeTable(ARCHIVE_REF, "");
		assertEquals(List.of(ColumnDeclarations.OBJECT_COLUMN), shown(monomorphic));
		assertEquals(List.of(), offered(monomorphic));

		TableView<?> declared = attributeTable(DELIVERABLES, TYPE_COLUMN);
		assertEquals(List.of(T_TYPE_ATTR), shown(declared));
		assertEquals(List.of(), offered(declared));
	}

	/**
	 * The table of a reference that is no composition shows the main properties the reference names,
	 * and offers the remaining attributes of its values, in view and in edit mode.
	 */
	public void testAttributeTableOfReference() throws Exception {
		setCategories(_category);
		setMainProperties(type(PROJECT).getPart(CATEGORIES), List.of(READER));

		RowSetTableControl control = attributeControl(CATEGORIES, "");
		assertEquals(List.of(READER), shown(view(control)));
		List<String> remaining = offered(view(control));
		assertTrue("Got: " + remaining, remaining.contains(NAME));
		assertFalse("The values are of a single type.", remaining.contains(T_TYPE_ATTR));

		view(control).setColumnVisible(NAME, true);
		assertTrue(form().enterEditMode());
		assertEquals("The choice of the user survives the switch.",
			List.of(READER, NAME, RowSetTableControl.COLUMN_DELETE), shown(view(control)));

		// The rows are not edited, neither in a declared nor in an offered column.
		Row<TLObject> row = view(control).rows(0, 1).get(0);
		for (String column : List.of(READER, NAME)) {
			if (view(control).cell(row, column) instanceof CellContent.Raw raw
				&& raw.payload() instanceof CellControlFactory factory) {
				factory.create(_context).cleanupTree();
			}
		}
		assertTrue("The cells have no input.",
			control.session().findRowModel(row.data()).getColumnModels().isEmpty());

		form().executeCancel();
		assertEquals(List.of(READER, NAME), shown(view(control)));
	}

	/** The table of a reference that is no composition offers the type of its values. */
	public void testTypeOfReferencedObjects() throws Exception {
		TableView<?> polymorphic = attributeTable(REVIEWED_DELIVERABLES, "");
		assertEquals("Values without attributes are shown themselves.",
			List.of(ColumnDeclarations.OBJECT_COLUMN), shown(polymorphic));
		assertEquals(List.of(T_TYPE_ATTR), offered(polymorphic));

		TableView<?> declared = attributeTable(REVIEWED_DELIVERABLES, TYPE_COLUMN);
		assertEquals(List.of(T_TYPE_ATTR), shown(declared));
		assertEquals(List.of(), offered(declared));

		setMainProperties(type(PROJECT).getPart(REVIEWED_DELIVERABLES), List.of(T_TYPE_ATTR));
		TableView<?> annotated = attributeTable(REVIEWED_DELIVERABLES, "");
		assertEquals(List.of(T_TYPE_ATTR), shown(annotated));
		assertEquals(List.of(), offered(annotated));
	}

	/** The type of a part is displayed read-only while the parts are edited, also of a new part. */
	public void testTypeIsNotEdited() throws Exception {
		TLObject spec = newDeliverable(SPEC);
		RowSetTableControl control = attributeControl(DELIVERABLES, TYPE_COLUMN);
		assertTrue(form().enterEditMode());
		TLObject added = control.addRowOfType(type(PLAN));
		assertNotNull(added);

		AttributeCellEditing editing = new AttributeCellEditing(T_TYPE_ATTR, false);
		TableView<TLObject> view = control.getTableControl().getView();
		assertEquals(2, view.rowCount());
		List<Object> types = new ArrayList<>();
		for (Row<TLObject> row : view.rows(0, view.rowCount())) {
			TLObject object = row.data();
			assertFalse(editing.canEdit(object));
			types.add(ColumnProviderService.attributeValue(object, T_TYPE_ATTR));
			if (view.cell(row, T_TYPE_ATTR) instanceof CellContent.Raw raw
				&& raw.payload() instanceof CellControlFactory factory) {
				factory.create(_context).cleanupTree();
			}
			assertFalse("The cell has no input.",
				control.session().findRowModel(object).getColumnModels().containsKey(T_TYPE_ATTR));
		}
		assertEquals(List.of(type(SPEC), type(PLAN)), types);

		form().executeCancel();
		assertSame(type(SPEC), spec.tType());
	}

	/** The column showing the parts themselves has no input while the parts are edited. */
	public void testObjectColumnIsNotEdited() throws Exception {
		newDeliverable(SPEC);
		RowSetTableControl control = attributeControl(DELIVERABLES, "");
		assertTrue(form().enterEditMode());
		assertNotNull(control.addRowOfType(type(PLAN)));

		TableView<TLObject> view = control.getTableControl().getView();
		assertEquals(List.of(ColumnDeclarations.OBJECT_COLUMN, RowSetTableControl.COLUMN_COPY,
			RowSetTableControl.COLUMN_DELETE), shown(view));
		assertEquals(2, view.rowCount());
		for (Row<TLObject> row : view.rows(0, view.rowCount())) {
			if (view.cell(row, ColumnDeclarations.OBJECT_COLUMN) instanceof CellContent.Raw raw
				&& raw.payload() instanceof CellControlFactory factory) {
				factory.create(_context).cleanupTree();
			}
			assertTrue("The cell has no input.",
				control.session().findRowModel(row.data()).getColumnModels().isEmpty());
		}

		form().executeSave();
		assertFalse(form().isEditMode());
		assertEquals(2, ((Collection<?>) _project.tValueByName(DELIVERABLES)).size());
		assertEquals(List.of(ColumnDeclarations.OBJECT_COLUMN), shown(control.getTableControl().getView()));
	}

	/**
	 * A column the user shows stays when the form switches between view and edit mode, and in another
	 * display of the table.
	 */
	public void testShownColumnSurvivesModeSwitch() throws Exception {
		RowSetTableControl control = attributeControl(TASKS, NAME_COLUMN);
		view(control).setColumnVisible(SECRET, true);
		assertEquals(List.of(NAME, SECRET), shown(view(control)));

		assertTrue(form().enterEditMode());
		assertEquals("The action columns are the last ones.",
			List.of(NAME, SECRET, RowSetTableControl.COLUMN_COPY,
			RowSetTableControl.COLUMN_DELETE), shown(view(control)));
		assertTrue("The choice is stored.", view(control).isPersonalized());

		form().executeCancel();
		assertEquals(List.of(NAME, SECRET), shown(view(control)));

		assertEquals("Another display of the table shows the stored choice.", List.of(NAME, SECRET),
			shown(attributeTable(TASKS, NAME_COLUMN)));
	}

	/** A declared column the user hides while editing stays hidden, also in the next edit. */
	public void testHiddenColumnSurvivesModeSwitch() throws Exception {
		RowSetTableControl control =
			attributeControl(TASKS, NAME_COLUMN + "<column attribute='" + SECRET + "'/>");
		assertTrue(form().enterEditMode());
		view(control).setColumnVisible(SECRET, false);

		form().executeCancel();
		assertEquals(List.of(NAME), shown(view(control)));
		assertTrue(offered(view(control)).contains(SECRET));

		assertTrue(form().enterEditMode());
		assertEquals(List.of(NAME, RowSetTableControl.COLUMN_COPY,
			RowSetTableControl.COLUMN_DELETE), shown(view(control)));
	}

	/** The order, the widths, the frozen columns, the sort and the search survive the switch. */
	public void testArrangementSurvivesModeSwitch() throws Exception {
		RowSetTableControl control =
			attributeControl(TASKS, NAME_COLUMN + "<column attribute='" + SECRET + "'/>");
		SortSpec sort = new SortSpec(List.of(new SortColumn(NAME, false)));
		view(control).moveColumn(SECRET, 0);
		view(control).resizeColumn(NAME, 321);
		view(control).setFrozenColumnCount(1);
		view(control).sort(sort);
		TextFilterState search = TextFilterState.contains("no such task");
		view(control).search(search);

		assertTrue(form().enterEditMode());
		assertEquals(List.of(SECRET, NAME, RowSetTableControl.COLUMN_COPY,
			RowSetTableControl.COLUMN_DELETE), shown(view(control)));
		assertArrangement(view(control), sort, search);

		form().executeCancel();
		assertEquals(List.of(SECRET, NAME), shown(view(control)));
		assertArrangement(view(control), sort, search);
	}

	private static void assertArrangement(TableView<?> view, SortSpec sort, TextFilterState search) {
		assertEquals(Integer.valueOf(321), view.state().getWidths().get(NAME));
		assertEquals(1, view.frozenColumnCount());
		assertEquals(sort.columns(), view.state().getSort());
		assertEquals(search, view.state().getSearch());
		assertEquals("The search is in effect.", 0, view.rowCount());
	}

	private static TableView<TLObject> view(RowSetTableControl control) {
		return control.getTableControl().getView();
	}

	/** A user reading an object reads its type. */
	public void testTypeFollowsReadRight() {
		becomeUser(_responsible);
		assertSame(type(TASK), ColumnProviderService.attributeValue(_task, T_TYPE_ATTR));
		becomeUser(_roleless);
		assertTrue(ColumnProviderService.isUnreadable(ColumnProviderService.attributeValue(_task, T_TYPE_ATTR)));
	}

	/** The read-only table of given objects offers what the table of the type offers. */
	public void testReadOnlyObjectTable() {
		TableView<Object> polymorphic =
			ReadOnlyObjectTable.create(_context, type(DELIVERABLE), List.of()).getView();
		assertEquals(List.of(ColumnDeclarations.OBJECT_COLUMN), shown(polymorphic));
		assertEquals(List.of(T_TYPE_ATTR), offered(polymorphic));

		setMainProperties(type(TASK), List.of(NAME));
		TableView<Object> monomorphic = ReadOnlyObjectTable.create(_context, type(TASK), List.of(_task)).getView();
		assertEquals(List.of(NAME), shown(monomorphic));
		assertTrue(offered(monomorphic).contains(SECRET));
		assertFalse(offered(monomorphic).contains(T_TYPE_ATTR));
	}

	private TLObject newDeliverable(String type) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result =
				DynamicModelService.getFactoryFor(MODULE).createObject(type(type));
			_project.tUpdateByName(DELIVERABLES, List.of(result));
			tx.commit();
			return result;
		}
	}

	private void setCategories(TLObject category) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(CATEGORIES, List.of(category));
			tx.commit();
		}
	}

	private void setMainProperties(TLModelPart part, List<String> names) {
		MainProperties annotation = TypedConfiguration.newConfigItem(MainProperties.class);
		annotation.update(annotation.descriptor().getProperty(MainProperties.PROPERTIES), names);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			part.setAnnotation(annotation);
			tx.commit();
		}
		_annotated = part;
	}

	private static String types(String... types) {
		return " types='" + String.join(",", List.of(types).stream().map(name -> qualified(name)).toList()) + "'";
	}

	private TableView<?> table(String attributes, String columns) throws ConfigurationException {
		return view(element("table", TableElement.Config.class,
			"<table rows='[]'" + attributes + ">" + columns(columns) + "</table>"));
	}

	private TableView<?> treeTable(String attributes, String columns) throws ConfigurationException {
		return view(element("tree-table", TreeTableElement.Config.class,
			"<tree-table root='1' children='[]'" + attributes + ">" + columns(columns) + "</tree-table>"));
	}

	private TableView<?> view(UIElement element) {
		return ((TableViewControl<?>) element.createControl(_context)).getView();
	}

	private TableView<?> attributeTable(String attribute, String columns) throws ConfigurationException {
		return attributeControl(attribute, columns).getTableControl().getView();
	}

	/** The table of the given attribute in a form displaying the project. */
	private RowSetTableControl attributeControl(String attribute, String columns) throws ConfigurationException {
		_context.setFormModel(new FormControl(_reactContext, _project, "no model", NoTokenHandling.INSTANCE));
		return (RowSetTableControl) element("attribute-table", AttributeTableElement.Config.class,
			"<attribute-table attribute='" + attribute + "'>" + columns(columns) + "</attribute-table>")
				.createControl(_context);
	}

	private FormControl form() {
		return (FormControl) _context.getFormModel();
	}

	private static String columns(String columns) {
		return columns.isEmpty() ? "" : "<columns>" + columns + "</columns>";
	}

	private static List<String> shown(TableView<?> view) {
		return view.columns().stream().map(ColumnView::name).toList();
	}

	private static List<String> offered(TableView<?> view) {
		return view.columnOptions().stream().filter(option -> !option.visible()).map(ColumnOption::name).toList();
	}

	private static UIElement element(String tag, Class<? extends UIElement.Config> type, String xml)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestOfferedColumns.class);
		Map<String, ConfigurationDescriptor> descriptors =
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type));
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(xml));
		UIElement result = (UIElement) context.getInstance((PolymorphicConfiguration<?>) reader.read());
		context.checkErrors();
		return result;
	}

	/**
	 * The test suite, starting the theme and resources the tables need for their icons, and the
	 * services building their columns and cells.
	 */
	public static Test suite() {
		return suiteWith(TestOfferedColumns.class, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, ColumnProviderService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
