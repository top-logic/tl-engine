/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RecordingScope;
import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.ExpandArguments;
import com.top_logic.layout.react.control.table.SelectRowArguments;
import com.top_logic.layout.react.control.table.SelectSubtreeArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ChildControl;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.AbstractTableElement;
import com.top_logic.layout.view.element.TreeStructureConfig;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.CellContent;
import com.top_logic.table.Row;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.TableView;
import com.top_logic.util.Resources;

/**
 * Tests a {@code <tree-table>} with {@code row-edit} inside a form: the rows join the edit session
 * of the form when they are displayed - the top-level rows when the form enters edit mode, the
 * children of a row when it is opened -, the edits are buffered until the form is saved or
 * cancelled, the tree is frozen while the form is edited and follows the model again afterwards,
 * the expansion survives the switches between view and edit mode, an attribute is edited only in
 * the rows whose type has it, the {@link RowEditPolicy#SELECTED} policy edits the selected row
 * alone, and the options a row-editing tree table cannot have are reported.
 *
 * <p>
 * With {@code <add-child>}, a row is added as child of the selected row, or as top-level row
 * without a selection; with {@code on-remove="DELETE"}, rows are removed and deleted on save. While
 * the form is edited, the tree shows the edited state, and computes a child list again only when a
 * value it read changes.
 * </p>
 */
public class TestTreeTableRowEdit extends AbstractModelAccessTest {

	/** Tag of the tree table configurations under test. */
	private static final String TREE_TABLE = "tree-table";

	/**
	 * Attribute of a tree table showing its rows closed: which rows are displayed, and therefore
	 * join the edit, is what the tests open.
	 */
	private static final String COLLAPSED = " " + TreeStructureConfig.INITIAL_EXPANSION_DEPTH + "='0'";

	/** Name of the input channel holding the project the tree is built from. */
	private static final String PROJECT_CHANNEL = "project";

	/** Name of the selection channel. */
	private static final String SELECTED = "selected";

	/** Name of the channel of the displayed rows. */
	private static final String DISPLAYED = "displayed";

	/** Name of an attribute of a {@link #STEP} that an {@link #ITEM} lacks. */
	private static final String NOTE = "note";

	private static final String STEP_A = "A";

	private static final String STEP_B = "B";

	private static final String STEP_C = "C";

	private static final String SUBSTEP_A1 = "A1";

	private static final String ITEM_A = "item of A";

	private static final String RENAMED = "renamed";

	/** State key telling whether the input of a cell can be changed. */
	private static final String EDITABLE = "editable";

	/** State key of the value the input of a cell shows. */
	private static final String VALUE = "value";

	/** Name of the composition of a project holding its deliverables, of an abstract type. */
	private static final String DELIVERABLES = "deliverables";

	private static final String DELIVERABLE = "Deliverable";

	private static final String SPEC = "Spec";

	private static final String PLAN = "Plan";

	/**
	 * The children of the tree: the steps and deliverables of the project, the substeps and items of a
	 * step.
	 */
	private static final String CHILDREN = "if($node.instanceOf(`" + qualified(PROJECT) + "`), concat($node.get(`"
		+ qualified(PROJECT) + "#" + STEPS + "`), $node.get(`" + qualified(PROJECT) + "#" + DELIVERABLES
		+ "`)), if($node.instanceOf(`" + qualified(STEP) + "`), concat($node.get(`"
		+ qualified(STEP) + "#" + SUBSTEPS + "`), $node.get(`" + qualified(STEP) + "#" + ITEMS + "`)), []))";

	/**
	 * Adds an item to a step and a step to the project; an item gets no child.
	 */
	private static final String ADD_CHILD = "<add-child"
		+ " create-type=\"if($parent.instanceOf(`" + qualified(STEP) + "`), `" + qualified(ITEM) + "`, if($parent.instanceOf(`"
		+ qualified(PROJECT) + "`), `" + qualified(STEP) + "`, null))\""
		+ " insert=\"if($parent.instanceOf(`" + qualified(STEP) + "`), $parent.add(`" + qualified(STEP) + "#" + ITEMS
		+ "`, $child), $parent.add(`" + qualified(PROJECT) + "#" + STEPS + "`, $child))\""
		+ "/>";

	/**
	 * Adds a deliverable of a type the user chooses to the project, naming the variables otherwise.
	 */
	private static final String ADD_DELIVERABLE = "<add-child parent-as='p' child-as='c'"
		+ " create-type=\"if($p.instanceOf(`" + qualified(PROJECT) + "`), `" + qualified(DELIVERABLE) + "`, null)\""
		+ " insert=\"$p.add(`" + qualified(PROJECT) + "#" + DELIVERABLES + "`, $c)\""
		+ "/>";

	private ReactContext _reactContext;

	private DefaultViewContext _context;

	private RecordingScope _scope;

	private DefaultViewChannel _selected;

	private TLObject _stepA;

	private TLObject _stepB;

	private TLObject _substepA1;

	private TLObject _itemA;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scope = new RecordingScope();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")) {
			@Override
			public ModelScope getModelScope() {
				return _scope;
			}
		};
		_context = new DefaultViewContext(_reactContext);
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_project);
		_context.registerChannel(PROJECT_CHANNEL, project);
		_selected = new DefaultViewChannel(SELECTED);
		_context.registerChannel(SELECTED, _selected);

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_stepA = newNamed(STEP, STEP_A);
			_stepB = newNamed(STEP, STEP_B);
			_substepA1 = newNamed(STEP, SUBSTEP_A1);
			_itemA = newNamed(ITEM, ITEM_A);
			_stepA.tUpdateByName(NOTE, "note of A");
			_stepA.tUpdateByName(SUBSTEPS, List.of(_substepA1));
			_stepA.tUpdateByName(ITEMS, List.of(_itemA));
			_project.tUpdateByName(STEPS, List.of(_stepA, _stepB));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_stepA = null;
		_stepB = null;
		_substepA1 = null;
		_itemA = null;
		_selected = null;
		_context = null;
		_reactContext = null;
		_scope = null;
		super.tearDown();
	}

	private static TLObject newNamed(String typeName, String name) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(typeName));
		result.tUpdateByName(NAME, name);
		return result;
	}

	/**
	 * In edit mode, the displayed rows are the buffers the session edits the stored objects
	 * through, keyed by the stored objects; the session holds exactly the displayed rows.
	 */
	public void testTopLevelRowsAreBuffers() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL);

		assertEquals(List.of(_stepA, _stepB), rowData(table));
		assertTrue(form.enterEditMode());

		assertEquals(List.of(_stepA, _stepB), rowKeys(table));
		assertBuffersOf(List.of(_stepA, _stepB), rowData(table));
		assertEquals("Only the displayed rows join the session.", 2, table.session().currentRows().size());
		assertNull(table.session().findRow(_substepA1));
		assertFalse(form.isDirty());
	}

	/**
	 * A row-editing tree table saying nothing about its expansion opens its top-level rows, and
	 * keeps them open when it enters edit mode, where their children join the session.
	 */
	public void testTopLevelRowsOpenByDefault() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		String xml = "<" + TREE_TABLE + " inputs='" + PROJECT_CHANNEL + "' root='$" + PROJECT_CHANNEL + "'"
			+ " row-edit='ALL' types='" + qualified(STEP) + "," + qualified(ITEM) + "'>"
			+ "<children>" + CHILDREN + "</children>"
			+ "<columns><column attribute='" + NAME + "'/></columns>"
			+ "</" + TREE_TABLE + ">";
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTreeTableRowEdit.class);
		TreeTableElement element =
			(TreeTableElement) context.getInstance((PolymorphicConfiguration<?>) parseXml(xml));
		context.checkErrors();
		RowSetTableControl table = (RowSetTableControl) element.createControl(_context);

		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));

		assertTrue(form.enterEditMode());
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));
		assertBuffersOf(List.of(_stepA, _substepA1, _itemA, _stepB), rowData(table));
	}

	/**
	 * Opening a row in edit mode adopts its children; a change of an adopted row is buffered and
	 * stored when the form is saved.
	 */
	public void testOpenedRowsJoinAndAreSaved() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL);
		assertTrue(form.enterEditMode());

		expand(table, _stepA);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));
		List<Object> rows = rowData(table);
		assertBuffersOf(List.of(_stepA, _substepA1, _itemA, _stepB), rows);
		assertSame(rows.get(1), table.session().findRow(_substepA1));
		assertFalse("Adopting rows is no change.", form.isDirty());

		TLObject substepRow = (TLObject) rows.get(1);
		substepRow.tUpdateByName(NAME, RENAMED);
		assertTrue(form.isDirty());
		assertEquals("Nothing is stored before the save.", SUBSTEP_A1, _substepA1.tValueByName(NAME));

		form.executeSave();

		assertFalse(form.isEditMode());
		assertEquals(RENAMED, _substepA1.tValueByName(NAME));
		assertEquals("The edit writes no row into the objects holding them.", List.of(_substepA1),
			_stepA.tValueByName(SUBSTEPS));
		assertEquals(List.of(_stepA, _stepB), _project.tValueByName(STEPS));
		assertEquals("Back in view mode, the rows are the stored objects.",
			List.of(_stepA, _substepA1, _itemA, _stepB), rowData(table));
	}

	/**
	 * Cancelling the form discards the buffered changes.
	 */
	public void testCancelDiscards() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL);
		assertTrue(form.enterEditMode());

		((TLObject) rowData(table).get(0)).tUpdateByName(NAME, RENAMED);
		assertTrue(form.isDirty());

		form.executeCancel();

		assertFalse(form.isEditMode());
		assertEquals(STEP_A, _stepA.tValueByName(NAME));
		assertEquals(List.of(_stepA, _stepB), rowData(table));
	}

	/**
	 * The rows opened in view mode stay open in edit mode and after it, and a row opened in edit
	 * mode stays open after the save.
	 */
	public void testExpansionSurvivesModeSwitches() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL);

		expand(table, _stepA);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));

		assertTrue(form.enterEditMode());
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));
		assertBuffersOf(List.of(_stepA, _substepA1, _itemA, _stepB), rowData(table));

		form.executeCancel();
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));

		collapse(table, _stepA);
		assertTrue(form.enterEditMode());
		assertEquals(List.of(_stepA, _stepB), rowKeys(table));
		expand(table, _stepA);
		form.executeSave();
		assertEquals("The row opened in edit mode stays open.", List.of(_stepA, _substepA1, _itemA, _stepB),
			rowKeys(table));
	}

	/**
	 * While the form is edited, a change of the model does not change the tree; once the edit
	 * ends, the tree takes it up and follows the model again.
	 */
	public void testTreeFrozenWhileEdited() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL);
		table.attach();
		try {
			assertTrue(form.enterEditMode());

			TLObject stepC = addStep(STEP_C);
			_scope.reportCreation(stepC);
			_scope.reportUpdate(_project);
			assertEquals("The tree is frozen while it is edited.", List.of(_stepA, _stepB), rowKeys(table));

			form.executeCancel();
			assertEquals("After the edit the tree takes up what changed meanwhile.", List.of(_stepA, _stepB, stepC),
				rowKeys(table));

			TLObject stepD = addStep("D");
			_scope.reportCreation(stepD);
			_scope.reportUpdate(_project);
			assertEquals("In view mode the tree follows the model.", List.of(_stepA, _stepB, stepC, stepD),
				rowKeys(table));
		} finally {
			table.detach();
		}
	}

	/**
	 * An attribute column is edited in the rows whose type has the attribute only; a row lacking it
	 * has an empty cell, without any control.
	 */
	public void testAttributeEditedPerRowType() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);

		TLObject stepRow = table.session().findRow(_stepA);
		TLObject itemRow = table.session().findRow(_itemA);
		assertNotNull(itemRow);

		assertTrue("A step has a note.", isEdited(table, stepRow, NOTE));
		assertSame("An item has no note, so no cell in the column.", CellContent.empty(),
			cell(table, itemRow, NOTE));
		assertTrue("An item has a name.", isEdited(table, itemRow, NAME));
	}

	/**
	 * A Boolean attribute column has no cell for a row whose type lacks the attribute - no
	 * checkbox, in view mode as in edit mode -, while a row holding the attribute with the value
	 * {@code false} shows its checkbox.
	 */
	public void testBooleanCellOnlyWhereAttributeHeld() throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(APPROVED, Boolean.FALSE);
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = newForm();
		String xml = "<" + TREE_TABLE + COLLAPSED + " inputs='" + PROJECT_CHANNEL + "' root=\"'root'\" row-edit='ALL'"
			+ " types='" + qualified(PROJECT) + "," + qualified(STEP) + "'>"
			+ "<children>if($node == 'root', [$" + PROJECT_CHANNEL + "], " + CHILDREN + ")</children>"
			+ "<columns><column attribute='" + APPROVED + "'/><column attribute='" + NAME + "'/></columns>"
			+ "</" + TREE_TABLE + ">";
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTreeTableRowEdit.class);
		TreeTableElement element =
			(TreeTableElement) context.getInstance((PolymorphicConfiguration<?>) parseXml(xml));
		context.checkErrors();
		RowSetTableControl table = (RowSetTableControl) element.createControl(_context);

		expand(table, _project);
		assertEquals(List.of(_project, _stepA, _stepB), rowKeys(table));
		List<Object> rows = rowData(table);
		assertEquals("A project holds the attribute.", Boolean.FALSE,
			cellState(table, (TLObject) rows.get(0), APPROVED).get(VALUE));
		assertSame("A step lacks the attribute.", CellContent.empty(),
			cell(table, (TLObject) rows.get(1), APPROVED));

		assertTrue(form.enterEditMode());
		rows = rowData(table);
		Map<?, ?> projectCell = cellState(table, (TLObject) rows.get(0), APPROVED);
		assertEquals(Boolean.FALSE, projectCell.get(VALUE));
		assertEquals(Boolean.TRUE, projectCell.get(EDITABLE));
		assertSame("A step lacks the attribute.", CellContent.empty(),
			cell(table, (TLObject) rows.get(1), APPROVED));
	}

	/**
	 * Under {@link RowEditPolicy#SELECTED} exactly the selected row is edited; the selection channel
	 * holds its stored object in view and in edit mode, and the selection survives the switches
	 * between them.
	 */
	public void testSelectedRowEdited() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.SELECTED);

		_selected.set(_substepA1);
		assertEquals("The selected object is revealed.", List.of(_stepA, _substepA1, _itemA, _stepB),
			rowKeys(table));

		assertTrue(form.enterEditMode());
		TLObject substepRow = table.session().findRow(_substepA1);
		assertNotNull(substepRow);
		assertSame(_substepA1, _selected.get());
		assertTrue("The selection survives the switch into edit mode.",
			table.getTableControl().getSelectedKeys().contains(_substepA1));
		assertTrue(isEdited(table, substepRow, NAME));
		assertFalse(isEdited(table, table.session().findRow(_stepA), NAME));

		table.getTableControl().selectRow(_stepB);
		TLObject stepRow = table.session().findRow(_stepB);
		assertSame("In edit mode the channel holds the stored object.", _stepB, _selected.get());
		assertTrue(isEdited(table, stepRow, NAME));
		assertFalse(isEdited(table, substepRow, NAME));

		form.executeCancel();
		assertTrue("The selection survives the switch into view mode.",
			table.getTableControl().getSelectedKeys().contains(_stepB));
		assertSame(_stepB, _selected.get());
		table.getTableControl().selectRow(_stepA);
		assertSame("In view mode the channel holds the stored object.", _stepA, _selected.get());
	}

	/**
	 * In edit mode the checkbox of a row selects its subtree under the filter and the stop rows of
	 * the tree table, also below a closed row: the subtree of a step leaves out its items, which the filter rejects, and the
	 * rows below the substep it stops at; the channel holds the rows the session edits, and the step
	 * is completely selected. Deselecting the subtree takes everything below the step out of the
	 * selection.
	 */
	public void testSubtreeSelectionInEditMode() throws Exception {
		TLObject itemA1;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			itemA1 = newNamed(ITEM, "item of A1");
			_substepA1.tUpdateByName(ITEMS, List.of(itemA1));
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = newForm();
		String scripts = "<subtree-selection-filter>!$row.instanceOf(`" + qualified(ITEM)
			+ "`)</subtree-selection-filter>"
			+ "<subtree-selection-stop>if($row.instanceOf(`" + qualified(STEP) + "`), $row.get(`"
			+ qualified(STEP) + "#" + NAME + "`) == \"" + SUBSTEP_A1 + "\", false)</subtree-selection-stop>";
		RowSetTableControl table =
			editableTable(form, RowEditPolicy.ALL, " selection-mode='multi'", scripts);
		assertTrue(form.enterEditMode());
		assertEquals("The step is closed.", List.of(_stepA, _stepB), rowKeys(table));

		TableViewControl<TLObject> control = table.getTableControl();
		assertTrue(control.hasSubtreeSelection());
		control.executeCommand(TableViewControl.CMD_SELECT_SUBTREE,
			Map.of(SelectSubtreeArguments.ROW_ID, control.rowIdAt(0),
				SelectSubtreeArguments.SELECTED, Boolean.TRUE));

		assertEquals(Set.of(_stepA, _substepA1), control.getSelectedKeys());
		Object selected = _selected.get();
		assertTrue("Several rows selected: " + selected, selected instanceof Set<?>);
		for (Object object : (Set<?>) selected) {
			assertFalse("The channel holds the stored objects: " + object, object instanceof TLObjectOverlay);
		}
		assertEquals(Set.of(_stepA, _substepA1), selected);
		assertSubtreeState(control, 0, true, "all");
		assertSubtreeState(control, 1, false, "none");

		expand(table, _stepA);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));
		assertSubtreeState(control, 0, true, "all");
		assertSubtreeState(control, 1, true, "all");
		assertSubtreeState(control, 2, false, "none");

		control.executeCommand(TableViewControl.CMD_SELECT_SUBTREE,
			Map.of(SelectSubtreeArguments.ROW_ID, control.rowIdAt(0),
				SelectSubtreeArguments.SELECTED, Boolean.FALSE));
		assertEquals(Set.of(), control.getSelectedKeys());
		assertNull(_selected.get());
		assertSubtreeState(control, 0, false, "none");
	}

	/**
	 * The rules of the subtree selection follow an input they read while the rows are edited; an
	 * input leaving their results as they are changes nothing.
	 */
	public void testSubtreeRulesFollowInput() throws Exception {
		DefaultViewChannel skipped = new DefaultViewChannel("skipped");
		_context.registerChannel("skipped", skipped);
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = (RowSetTableControl) treeTable(RowEditPolicy.ALL, " selection-mode='multi'",
			"<subtree-selection-filter>$skipped != 'all'</subtree-selection-filter>", true, PROJECT_CHANNEL + ",skipped")
				.createControl(_context);
		table.attach();
		try {
			assertTrue(form.enterEditMode());
			TableViewControl<TLObject> control = table.getTableControl();
			control.selectRow(_substepA1);
			assertSubtreeState(control, 0, false, "some");

			skipped.set("none");
			assertSubtreeState(control, 0, false, "some");
			skipped.set("all");
			assertSame("The table stays.", control, table.getTableControl());
			assertSubtreeState(control, 0, false, "none");
			form.executeCancel();
		} finally {
			table.detach();
		}
	}

	/**
	 * Asserts what the client learns about the row at the given index to draw its checkbox: whether
	 * the row is selected itself, and how completely the rows of its subtree below it are selected.
	 *
	 * @implNote The state keys are restated here because {@link TableViewControl} keeps them
	 *           private.
	 */
	private static void assertSubtreeState(TableViewControl<TLObject> control, int index, boolean selected,
			String descendants) {
		Map<?, ?> state;
		try {
			state = (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control.", ex);
		}
		assertEquals("Selection of row " + index, selected,
			((List<?>) state.get("selectedRows")).stream().anyMatch(row -> ((Number) row).intValue() == index));
		for (Object entry : (List<?>) state.get("subtreeSelection")) {
			Map<?, ?> map = (Map<?, ?>) entry;
			if (((Number) map.get("index")).intValue() == index) {
				assertEquals("Descendants of row " + index, descendants, map.get("descendants"));
				return;
			}
		}
		fail("No subtree selection state of row " + index);
	}

	/**
	 * Without a selection channel, the selected row stays selected across the switches between view
	 * and edit mode, and under {@link RowEditPolicy#SELECTED} it is the edited one.
	 */
	public void testSelectionKeptWithoutChannel() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table =
			(RowSetTableControl) treeTable(RowEditPolicy.SELECTED, "", false).createControl(_context);

		table.getTableControl().selectRow(_stepB);
		assertTrue(form.enterEditMode());
		assertEquals(Set.of(_stepB), table.getTableControl().getSelectedKeys());
		assertTrue(isEdited(table, table.session().findRow(_stepB), NAME));
		assertFalse(isEdited(table, table.session().findRow(_stepA), NAME));

		table.getTableControl().selectRow(_stepA);
		form.executeCancel();
		assertEquals(Set.of(_stepA), table.getTableControl().getSelectedKeys());
		assertNull("No channel is written.", _selected.get());
	}

	/**
	 * A row-editing tree table outside a form edits its rows itself, row by row.
	 */
	public void testRowEditWithoutFormEditsRowByRow() throws Exception {
		becomeUser(_root);
		TreeTableElement element = treeTable(RowEditPolicy.ALL, "", true);
		RowSetTableControl table = (RowSetTableControl) element.createControl(_context);
		assertNotNull("The table edits its rows itself.", table.getRowEdit());
		assertTrue("The rows are edited while the table is displayed.", table.session().isRunning());
	}

	/**
	 * A row-editing tree table edited in place or offering a drag is a configuration error; one
	 * without these options is not.
	 */
	public void testOptionsReported() throws Exception {
		assertEquals(List.of(), errors(TREE_TABLE + " row-edit='ALL'", ""));
		assertContains(AbstractTableElement.Config.EDIT_IN_PLACE,
			errors(TREE_TABLE + " row-edit='ALL' edit-in-place='true'", ""));
		assertContains("<" + AbstractTableElement.Config.DRAG + ">",
			errors(TREE_TABLE + " row-edit='ALL'", "<drag kind='step'/>"));
		assertEquals("The options are those of a tree table without row-edit.", List.of(),
			errors(TREE_TABLE + " edit-in-place='true'", "<drag kind='step'/>"));
	}

	/**
	 * A child added to the selected row appears at once under the opened row, selected and
	 * edited; saving stores it as part of the parent's composition.
	 */
	public void testAddChildSaved() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.SELECTED, " on-remove='DELETE'", ADD_CHILD);
		assertTrue(form.enterEditMode());

		table.getTableControl().selectRow(_stepA);
		assertEquals(List.of(type(ITEM)), table.createTypes());
		assertTrue(table.getAddRowCommand().isExecutable());
		TLObject row = table.addRowOfType(type(ITEM));
		assertNotNull(row);
		TLObject newItem = ((TLObjectOverlay) row).getBase();
		assertTrue("Nothing is stored before the save.", newItem.tTransient());

		assertEquals("The parent is opened, the new row is its last child.",
			List.of(_stepA, _substepA1, _itemA, newItem, _stepB), rowKeys(table));
		assertSame(row, rowData(table).get(3));
		assertEquals(Set.of(newItem), table.getTableControl().getSelectedKeys());
		assertNull("The new row has no stored object yet.", _selected.get());
		assertTrue("The new row is edited.", isEdited(table, row, NAME));
		assertEquals("The insert is buffered.", List.of(_itemA), _stepA.tValueByName(ITEMS));
		assertTrue(form.isDirty());

		row.tUpdateByName(NAME, "new item");
		form.executeSave();

		List<?> items = (List<?>) _stepA.tValueByName(ITEMS);
		assertEquals("The new row is stored once, as part of its parent.", 2, items.size());
		TLObject stored = (TLObject) items.get(1);
		assertFalse(stored.tTransient());
		assertEquals("new item", stored.tValueByName(NAME));
		assertSame(_stepA, stored.tContainer());
		assertEquals("After the save the tree shows the stored rows.",
			List.of(_stepA, _substepA1, _itemA, stored, _stepB), rowKeys(table));
		assertEquals("The saved row stays selected.", Set.of(stored), table.getTableControl().getSelectedKeys());
		assertSame(stored, _selected.get());
	}

	/**
	 * In a tree over an object that is not stored yet, the new rows are parts of that object at any
	 * depth: saving the form stores none of them.
	 */
	public void testAddChildrenInNewObject() throws Exception {
		becomeUser(_root);
		TLObject draft = TransientObjectFactory.INSTANCE.createObject(type(PROJECT), null);
		_context.resolveChannel(new ChannelRef(PROJECT_CHANNEL)).set(draft);
		int steps = MetaElementUtil.getAllInstancesOf(type(STEP), TLObject.class).size();
		int items = MetaElementUtil.getAllInstancesOf(type(ITEM), TLObject.class).size();
		FormControl form = newForm(draft);
		RowSetTableControl table = editableTable(form, RowEditPolicy.SELECTED, " on-remove='DELETE'", ADD_CHILD);
		for (int round = 1; round <= 2; round++) {
			assertTrue(form.enterEditMode());
			table.getTableControl().selectRows(List.of());
			TLObject step = table.addRowOfType(type(STEP));
			step.tUpdateByName(NAME, "step");
			TLObject item = table.addRowOfType(type(ITEM));
			item.tUpdateByName(NAME, "item");
			form.executeSave();

			assertFalse(form.isEditMode());
			List<?> draftSteps = (List<?>) draft.tValueByName(STEPS);
			assertEquals(round, draftSteps.size());
			for (Object draftStep : draftSteps) {
				assertTrue(((TLObject) draftStep).tTransient());
				TLObject draftItem = single((List<?>) ((TLObject) draftStep).tValueByName(ITEMS));
				assertEquals("item", draftItem.tValueByName(NAME));
			}
			assertEquals(steps, MetaElementUtil.getAllInstancesOf(type(STEP), TLObject.class).size());
			assertEquals(items, MetaElementUtil.getAllInstancesOf(type(ITEM), TLObject.class).size());
		}
	}

	/**
	 * In a tree over stored objects in a form over an object that is not stored yet, a new row, a
	 * changed and a removed one are stored with the form.
	 */
	public void testStoredTreeInFormOfNewObject() throws Exception {
		becomeUser(_root);
		FormControl form = newForm(TransientObjectFactory.INSTANCE.createObject(type(PROJECT), null));
		RowSetTableControl table = editableTable(form, RowEditPolicy.SELECTED, " on-remove='DELETE'", ADD_CHILD);
		assertTrue(form.enterEditMode());
		table.getTableControl().selectRow(_stepA);
		table.addRowOfType(type(ITEM)).tUpdateByName(NAME, "new item");
		table.session().findRow(_stepA).tUpdateByName(NAME, RENAMED);
		table.removeRow(table.session().findRow(_stepB));
		form.executeSave();

		assertEquals(RENAMED, _stepA.tValueByName(NAME));
		assertEquals(2, ((List<?>) _stepA.tValueByName(ITEMS)).size());
		assertFalse(_stepB.tValid());
		assertEquals(List.of(_stepA), _project.tValueByName(STEPS));
	}

	/**
	 * A child added under the first of two top-level rows stays selected after the save - as its
	 * stored object, in the table and on the channel -, also while the table observes the model,
	 * which reports the save, and finds rows through the parents function.
	 */
	public void testSavedChildStaysSelected() throws Exception {
		for (RowEditPolicy policy : List.of(RowEditPolicy.SELECTED, RowEditPolicy.ALL)) {
			_selected.set(null);
			becomeUser(_root);
			FormControl form = newForm();
			String parents = "<parents>if($node.instanceOf(`" + qualified(STEP) + "`) || $node.instanceOf(`"
				+ qualified(ITEM) + "`), $node.container(), null)</parents>";
			RowSetTableControl table = editableTable(form, policy,
				" observed-types='" + qualified(STEP) + "," + qualified(ITEM) + "'", ADD_CHILD + parents);
			table.attach();
			try {
				assertTrue(form.enterEditMode());
				table.getTableControl().selectRow(_stepA);
				TLObject row = table.addRowOfType(type(ITEM));
				assertNotNull(row);
				row.tUpdateByName(NAME, "new item " + policy);

				form.executeSave();
				List<?> items = (List<?>) _stepA.tValueByName(ITEMS);
				TLObject stored = (TLObject) items.get(items.size() - 1);
				// The model reports the save after the interaction.
				_scope.reportCreation(stored);
				_scope.reportUpdate(_stepA);

				assertEquals(policy.name(), Set.of(stored), table.getTableControl().getSelectedKeys());
				assertSame(policy.name(), stored, _selected.get());

				// The next edit edits the saved row under SELECTED.
				assertTrue(form.enterEditMode());
				assertEquals(policy.name(), Set.of(stored), table.getTableControl().getSelectedKeys());
				assertTrue(policy.name(), isEdited(table, table.session().findRow(stored), NAME));
				form.executeCancel();
			} finally {
				table.detach();
			}
		}
	}

	/**
	 * Of several selected rows, the channel names the stored ones; the new child joins them when it
	 * is saved.
	 */
	public void testNewChildAmongSeveral() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table =
			editableTable(form, RowEditPolicy.ALL, " selection-mode='multi'", ADD_CHILD);
		assertTrue(form.enterEditMode());
		table.getTableControl().selectRow(_stepA);
		TLObject row = table.addRowOfType(type(ITEM));
		TLObject newItem = ((TLObjectOverlay) row).getBase();

		table.getTableControl().selectRows(List.of(_stepB, newItem));
		assertSame(_stepB, _selected.get());
		assertEquals(Set.of(_stepB, newItem), table.getTableControl().getSelectedKeys());

		row.tUpdateByName(NAME, "new item");
		form.executeSave();

		TLObject stored = (TLObject) ((List<?>) _stepA.tValueByName(ITEMS)).get(1);
		assertEquals(Set.of(_stepB, stored), table.getTableControl().getSelectedKeys());
		assertEquals(Set.of(_stepB, stored), _selected.get());
		for (Object object : (Set<?>) _selected.get()) {
			assertFalse(object instanceof TLObjectOverlay);
		}
	}

	/**
	 * While the form is edited, a stored object or a buffer written to the channel selects its row,
	 * and clearing the channel clears the selection.
	 */
	public void testChannelSelectsEditedRow() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL);
		assertTrue(form.enterEditMode());

		_selected.set(_stepB);
		assertEquals(Set.of(_stepB), table.getTableControl().getSelectedKeys());
		_selected.set(null);
		assertEquals(Set.of(), table.getTableControl().getSelectedKeys());
		_selected.set(table.session().findRow(_stepA));
		assertEquals(Set.of(_stepA), table.getTableControl().getSelectedKeys());
	}

	/**
	 * Cancelling the form discards an added child: nothing is stored and its row is gone.
	 */
	public void testAddChildCancelled() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());

		table.getTableControl().selectRow(_stepA);
		TLObject row = table.addRowOfType(type(ITEM));
		assertNotNull(row);
		assertEquals(4 + 1, rowKeys(table).size());
		assertNull(_selected.get());

		form.executeCancel();

		assertNull(_selected.get());
		assertEquals(Set.of(), table.getTableControl().getSelectedKeys());

		assertEquals(List.of(_itemA), _stepA.tValueByName(ITEMS));
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));
	}

	/**
	 * A parent for which the type function computes nothing gets no child, and several selected
	 * rows have no parent at all: the add command is not executable then.
	 */
	public void testAddChildNotOffered() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertFalse("No row is added in view mode.", table.getAddRowCommand().isVisible());
		assertTrue(form.enterEditMode());
		assertTrue(table.getAddRowCommand().isVisible());

		expand(table, _stepA);
		table.getTableControl().selectRow(_itemA);
		assertEquals(List.of(), table.createTypes());
		assertFalse(table.getAddRowCommand().isExecutable());
		assertTrue("Offered, though not for this row.", table.getAddRowCommand().isVisible());
		assertEquals(label(com.top_logic.layout.view.I18NConstants.ERROR_NO_ROW_CREATION),
			table.getAddRowCommand().getTooltip());

		table.setSelectionMode(SelectionMode.MULTI);
		table.getTableControl().setSelectionMode(SelectionMode.MULTI);
		table.getTableControl().selectRows(List.of(_stepA, _stepB));
		assertFalse(table.getAddRowCommand().isExecutable());
		assertEquals(label(com.top_logic.layout.view.I18NConstants.ERROR_NO_PARENT_ROW_SELECTED),
			table.getAddRowCommand().getTooltip());
		assertNull(table.addRowOfType(type(ITEM)));
		assertFalse(form.isDirty());
	}

	/**
	 * A copied child is a sibling directly after its source, created and inserted as a new child of
	 * the parent is: it holds the values typed into the source, is selected and edited, and is
	 * stored with the form as part of the parent.
	 */
	public void testCopyChildSaved() throws Exception {
		TLObject itemB;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			itemB = newNamed(ITEM, "item B");
			_stepA.tUpdateByName(ITEMS, List.of(_itemA, itemB));
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);
		assertTrue(table.offersRowCopy());

		TLObject source = table.session().findRow(_itemA);
		source.tUpdateByName(NAME, "typed");
		TLObject copy = table.copyRow(source);
		assertNotNull(copy);
		TLObject newItem = ((TLObjectOverlay) copy).getBase();
		assertTrue("Nothing is stored before the save.", newItem.tTransient());
		assertEquals("typed", copy.tValueByName(NAME));
		assertEquals("The copy is a sibling directly after its source.",
			List.of(_stepA, _substepA1, _itemA, newItem, itemB, _stepB), rowKeys(table));
		assertEquals(Set.of(newItem), table.getTableControl().getSelectedKeys());
		assertTrue("The copy is edited.", isEdited(table, copy, NAME));
		assertEquals("The insert is buffered.", List.of(_itemA, itemB), _stepA.tValueByName(ITEMS));

		copy.tUpdateByName(NAME, "copy");
		form.executeSave();

		List<?> items = (List<?>) _stepA.tValueByName(ITEMS);
		assertEquals(3, items.size());
		assertSame(_itemA, items.get(0));
		TLObject stored = (TLObject) items.get(1);
		assertFalse(stored.tTransient());
		assertEquals("copy", stored.tValueByName(NAME));
		assertSame(_stepA, stored.tContainer());
		assertSame(itemB, items.get(2));
		assertEquals("typed", _itemA.tValueByName(NAME));
	}

	/**
	 * With a form, a copy in an ordered reference that is no composition is stored directly after its
	 * source; where the insert function has put it between others, it stays there.
	 */
	public void testCopyInOrderedReference() throws Exception {
		TLObject itemB;
		TLObject itemC;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			itemB = newNamed(ITEM, "item B");
			itemC = newNamed(ITEM, "item C");
			_stepA.tUpdateByName(ITEMS, List.of(_itemA, itemB, itemC));
			tx.commit();
		}
		becomeUser(_root);
		for (boolean chosen : new boolean[] { false, true }) {
			for (String reference : List.of(ITEMS, FOCUS_ITEMS)) {
				try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
					_stepA.tUpdateByName(reference, List.of(_itemA, itemB, itemC));
					tx.commit();
				}
				String children = "if($node.instanceOf(`" + qualified(PROJECT) + "`), $node.get(`" + qualified(PROJECT)
					+ "#" + STEPS + "`), if($node.instanceOf(`" + qualified(STEP) + "`), $node.get(`" + qualified(STEP)
					+ "#" + reference + "`), []))";
				String addChild = "<add-child create-type=\"`" + qualified(ITEM) + "`\" insert=\"$parent.add(`"
					+ qualified(STEP) + "#" + reference + "`, " + (chosen ? "1, " : "") + "$child)\"/>";
				FormControl form = newForm();
				RowSetTableControl table = tableWithChildren(children, RowEditPolicy.ALL, "", addChild);
				assertTrue(form.enterEditMode());
				expand(table, _stepA);
				TLObject copy = table.copyRow(table.session().findRow(chosen ? itemC : _itemA));
				copy.tUpdateByName(NAME, "copy");
				form.executeSave();

				List<?> items = (List<?>) _stepA.tValueByName(reference);
				assertEquals(4, items.size());
				assertEquals("copy", ((TLObject) items.get(1)).tValueByName(NAME));
				assertEquals(List.of(_itemA, itemB, itemC), List.of(items.get(0), items.get(2), items.get(3)));
			}
		}
	}

	/**
	 * Copying a node copies its parts: the children found in a composition of the copied row are
	 * copied with it as new objects, an object it refers to otherwise is referred to by the copy as
	 * well. A copied top-level row is inserted into the object the tree is built from, directly
	 * after its source.
	 */
	public void testCopyNodeWithParts() throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_stepA.tUpdateByName(PREDECESSOR, _stepB);
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);

		TLObject copy = table.copyRow(table.session().findRow(_stepA));
		assertNotNull(copy);
		TLObject newStep = ((TLObjectOverlay) copy).getBase();
		List<Object> keys = rowKeys(table);
		assertEquals("The copy follows its source and the children of the source.",
			List.of(_stepA, _substepA1, _itemA, newStep), keys.subList(0, 4));
		assertSame(_stepB, keys.get(keys.size() - 1));
		assertEquals("The insert is buffered.", List.of(_stepA, _stepB), _project.tValueByName(STEPS));

		form.executeSave();

		List<?> steps = (List<?>) _project.tValueByName(STEPS);
		assertEquals(3, steps.size());
		TLObject stored = (TLObject) steps.get(1);
		assertNotSame(_stepA, stored);
		assertFalse(stored.tTransient());
		assertEquals(STEP_A, stored.tValueByName(NAME));
		assertEquals("note of A", stored.tValueByName(NOTE));
		assertSame("A reference to another object is kept.", _stepB, stored.tValueByName(PREDECESSOR));
		TLObject substep = single((List<?>) stored.tValueByName(SUBSTEPS));
		assertNotSame("A part is copied.", _substepA1, substep);
		assertFalse(substep.tTransient());
		assertEquals(SUBSTEP_A1, substep.tValueByName(NAME));
		assertSame(stored, substep.tContainer());
		TLObject item = single((List<?>) stored.tValueByName(ITEMS));
		assertNotSame(_itemA, item);
		assertEquals(ITEM_A, item.tValueByName(NAME));
		assertEquals("The source keeps its parts.", List.of(_substepA1), _stepA.tValueByName(SUBSTEPS));
		assertEquals(List.of(_itemA), _stepA.tValueByName(ITEMS));
	}

	/**
	 * Neither a row deleted elsewhere nor a child of a deleted parent is copied, while the other
	 * rows still are.
	 */
	public void testCopyDeletedRow() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);
		TLObject stepA = table.session().findRow(_stepA);
		TLObject itemA = table.session().findRow(_itemA);
		TLObject stepB = table.session().findRow(_stepB);

		delete(_itemA);
		assertNull(table.copyRow(itemA));
		delete(_stepA);
		assertNull(table.copyRow(stepA));
		assertNull(table.copyRow(itemA));

		assertNotNull(table.copyRow(stepB));
	}

	/**
	 * Cancelling the form discards a copy: nothing is stored and its row is gone.
	 */
	public void testCopyCancelled() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);

		assertNotNull(table.copyRow(table.session().findRow(_itemA)));
		assertTrue(form.isDirty());

		form.executeCancel();

		assertEquals(List.of(_itemA), _stepA.tValueByName(ITEMS));
		assertEquals(List.of(_stepA, _stepB), _project.tValueByName(STEPS));
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));
	}

	/**
	 * A row is copied only where its parent may get a new child of its type, by the rule the add
	 * command offers types: a substep is no child the create type function computes for a step,
	 * so it gets no copy, while an item of the same step does.
	 */
	public void testCopyFollowsCreateType() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertFalse("No copy in view mode.", table.offersRowCopy());
		assertTrue(form.enterEditMode());
		expand(table, _stepA);
		assertTrue(table.offersRowCopy());

		assertNull(table.copyRow(table.session().findRow(_substepA1)));
		assertFalse(form.isDirty());
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));
		assertNotNull(table.copyRow(table.session().findRow(_itemA)));
	}

	/**
	 * In a form, too, a new child is offered by the right to create it in the parent, and the save asks
	 * the same: not for the right to create the type at all.
	 */
	public void testAddChildByRightInParent() throws Exception {
		becomeUser(_responsible);
		String project = "$parent.instanceOf(`" + qualified(PROJECT) + "`)";
		String tasks = "<add-child create-type=\"if(" + project + ", `" + qualified(TASK) + "`, null)\" insert=\"$parent.add(`"
			+ qualified(PROJECT) + "#" + TASKS + "`, $child)\"/>";
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", tasks);
		assertTrue(form.enterEditMode());
		assertEquals("Allowed in the parent only.", List.of(type(TASK)), table.createTypes());
		TLObject row = table.addRowOfType(type(TASK));
		assertNotNull(row);
		row.tUpdateByName(NAME, "new task");
		form.executeSave();
		assertEquals(2, ((List<?>) _project.tValueByName(TASKS)).size());

		form = newForm();
		table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());
		assertEquals("Allowed everywhere.", List.of(type(STEP)), table.createTypes());

		String plans = "<add-child create-type=\"if(" + project + ", `" + qualified(PLAN) + "`, null)\" insert=\"$parent.add(`"
			+ qualified(PROJECT) + "#" + DELIVERABLES + "`, $child)\"/>";
		form = newForm();
		table = editableTable(form, RowEditPolicy.ALL, "", plans);
		assertTrue(form.enterEditMode());
		assertEquals("Allowed nowhere.", List.of(), table.createTypes());
	}

	/**
	 * A tree that takes no new top-level row asks for the selection of a row while none is selected.
	 */
	public void testAddChildAsksForParent() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		String itemOnly = "<add-child create-type=\"if($parent.instanceOf(`" + qualified(STEP) + "`), `" + qualified(ITEM)
			+ "`, null)\" insert=\"$parent.add(`" + qualified(STEP) + "#" + ITEMS + "`, $child)\"/>";
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", itemOnly);
		assertTrue(form.enterEditMode());
		assertFalse(table.getAddRowCommand().isExecutable());
		assertEquals(label(com.top_logic.layout.view.I18NConstants.ERROR_NO_PARENT_ROW_SELECTED),
			table.getAddRowCommand().getTooltip());

		table.getTableControl().selectRow(_stepA);
		assertTrue(table.getAddRowCommand().isExecutable());
		assertNull(table.getAddRowCommand().getTooltip());
	}

	/**
	 * A type the user may create at all, but not in the parent, is not offered there.
	 */
	public void testAddChildWithoutRightInParent() throws Exception {
		becomeUser(_responsible);
		FormControl form = newForm();
		String foreign = "<add-child create-type=\"`" + qualified(STEP) + "`\" insert=\"$parent.add(`" + qualified(PROJECT)
			+ "#" + STEPS + "`, $child)\"/>";
		((DefaultViewChannel) _context.resolveChannel(new ChannelRef(PROJECT_CHANNEL))).set(_otherProject);
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", foreign);
		assertTrue(form.enterEditMode());
		assertEquals(List.of(), table.createTypes());
		assertFalse(table.getAddRowCommand().isExecutable());
		assertNull(table.addRowOfType(type(STEP)));
	}

	/**
	 * A new child moved to another parent in the form is stored there, also when the parent it was
	 * added to is deleted before the save.
	 */
	public void testMovedChildSurvivesFormerParent() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());
		table.getTableControl().selectRow(_stepB);
		TLObject row = table.addRowOfType(type(ITEM));
		row.tUpdateByName(NAME, "moved");
		table.session().findRow(_stepB).tUpdateByName(ITEMS, List.of());
		table.session().findRow(_stepA).tUpdateByName(ITEMS, List.of(_itemA, row));
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_stepB.tDelete();
			tx.commit();
		}
		assertTrue(row.tValid());
		form.executeSave();
		List<?> items = (List<?>) _stepA.tValueByName(ITEMS);
		assertEquals(2, items.size());
		assertEquals("moved", ((TLObject) items.get(1)).tValueByName(NAME));
	}

	/**
	 * A row whose parent refuses to create in it by an approval rule is not copied, as the parent
	 * gets no added child. A row of another parent of the tree still is.
	 */
	public void testCopyVetoed() throws Exception {
		rename(_project, COMPLETED);
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);

		assertNull(table.copyRow(table.session().findRow(_stepA)));
		assertFalse(form.isDirty());

		TLObject copy = table.copyRow(table.session().findRow(_itemA));
		assertNotNull(copy);
		form.executeSave();
		assertEquals(2, ((List<?>) _stepA.tValueByName(ITEMS)).size());
		assertEquals(List.of(_stepA, _stepB), _project.tValueByName(STEPS));
	}

	/**
	 * A tree table without {@code <add-child>} creates no rows and copies none.
	 */
	public void testNoCopyWithoutAddChild() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);
		assertFalse(table.offersRowCopy());
		assertNull(table.copyRow(table.session().findRow(_itemA)));
	}

	/**
	 * A parent whose approval rule refuses to create in it gets no child: the add command is not
	 * executable for it, as the save would refuse the child. Another parent of the tree still gets one.
	 */
	public void testAddChildVetoed() throws Exception {
		rename(_project, COMPLETED);
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());

		assertEquals(List.of(), table.createTypes());
		assertFalse(table.getAddRowCommand().isExecutable());
		assertEquals("The project is completed.", table.getAddRowCommand().getTooltip());
		assertNull(table.addRowOfType(type(STEP)));

		table.getTableControl().selectRow(_stepA);
		assertNull(table.getAddRowCommand().getTooltip());
		assertEquals(List.of(type(ITEM)), table.createTypes());
		TLObject row = table.addRowOfType(type(ITEM));
		assertNotNull(row);
		row.tUpdateByName(NAME, "new item");
		form.executeSave();
		assertEquals(2, ((List<?>) _stepA.tValueByName(ITEMS)).size());
	}

	/**
	 * For an abstract type, its concrete specializations are offered; without a selected row, the
	 * new row is a top-level row inserted into the object the tree is built from - here the object
	 * of the form, which the form stores.
	 */
	public void testAddTopLevelOfAbstractType() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", ADD_DELIVERABLE);
		assertTrue(form.enterEditMode());

		assertEquals(List.of(type(PLAN), type(SPEC)), table.createTypes());
		TLObject row = table.addRowOfType(type(SPEC));
		assertNotNull(row);
		TLObject newSpec = ((TLObjectOverlay) row).getBase();
		assertEquals(List.of(_stepA, _stepB, newSpec), rowKeys(table));
		assertEquals("The insert is buffered.", List.of(), _project.tValueByName(DELIVERABLES));

		form.executeSave();

		List<?> deliverables = (List<?>) _project.tValueByName(DELIVERABLES);
		assertEquals("The new row is stored once.", 1, deliverables.size());
		TLObject stored = (TLObject) deliverables.get(0);
		assertSame(type(SPEC), stored.tType());
		assertSame(_project, stored.tContainer());
		assertEquals(List.of(_stepA, _stepB, stored), rowKeys(table));
	}

	/**
	 * A top-level row inserted into a stored object the tree is built from that is not the object
	 * of the form: the session stores that object with its rows.
	 */
	public void testAddTopLevelIntoOtherObject() throws Exception {
		becomeUser(_root);
		FormControl form = new FormControl(_reactContext, _otherProject, "no model", NoTokenHandling.INSTANCE);
		_context.setFormModel(form);
		RowSetTableControl table =
			(RowSetTableControl) treeTable(RowEditPolicy.ALL, "", ADD_CHILD, true).createControl(_context);
		assertTrue(form.enterEditMode());

		assertEquals(List.of(type(STEP)), table.createTypes());
		TLObject row = table.addRowOfType(type(STEP));
		assertNotNull(row);
		row.tUpdateByName(NAME, STEP_C);
		assertEquals(List.of(_stepA, _stepB, ((TLObjectOverlay) row).getBase()), rowKeys(table));
		assertTrue(form.isDirty());

		form.executeSave();

		List<?> steps = (List<?>) _project.tValueByName(STEPS);
		assertEquals(3, steps.size());
		TLObject stored = (TLObject) steps.get(2);
		assertEquals(STEP_C, stored.tValueByName(NAME));
		assertSame(_project, stored.tContainer());
		assertEquals(List.of(_stepA, _stepB, stored), rowKeys(table));
	}

	/**
	 * A removed row disappears at once with its subtree and is deleted on save together with its
	 * parts; a new row removed again is not stored.
	 */
	public void testRemoveDeletes() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, " on-remove='DELETE'", ADD_CHILD);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);

		table.getTableControl().selectRow(_stepB);
		TLObject newItem = table.addRowOfType(type(ITEM));
		assertNotNull(newItem);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB, ((TLObjectOverlay) newItem).getBase()),
			rowKeys(table));
		table.removeRow(newItem);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));

		table.removeRow(table.session().findRow(_stepA));
		assertEquals(List.of(_stepB), rowKeys(table));
		assertTrue(_stepA.tValid());
		assertTrue(form.isDirty());

		form.executeSave();

		assertFalse(_stepA.tValid());
		assertFalse("Parts are deleted with their container.", _substepA1.tValid());
		assertFalse(_itemA.tValid());
		assertEquals(List.of(_stepB), _project.tValueByName(STEPS));
		assertEquals("The removed new row is not stored.", List.of(), _stepB.tValueByName(ITEMS));
		assertEquals(List.of(_stepB), rowKeys(table));
	}

	/**
	 * The displayed rows are on their channel as the stored objects, in tree order, in view and in
	 * edit mode; a new child joins them when it is saved, a removed row leaves them at once.
	 */
	public void testDisplayedRows() throws Exception {
		becomeUser(_root);
		DefaultViewChannel displayed = new DefaultViewChannel(DISPLAYED);
		_context.registerChannel(DISPLAYED, displayed);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL,
			" on-remove='DELETE' displayed-rows='" + DISPLAYED + "'", ADD_CHILD);
		assertDisplayed(displayed, _stepA, _stepB);

		assertTrue(form.enterEditMode());
		assertDisplayed(displayed, _stepA, _stepB);
		expand(table, _stepA);
		assertDisplayed(displayed, _stepA, _substepA1, _itemA, _stepB);

		table.getTableControl().selectRow(_stepA);
		TLObject row = table.addRowOfType(type(ITEM));
		assertEquals(4 + 1, rowKeys(table).size());
		assertDisplayed(displayed, _stepA, _substepA1, _itemA, _stepB);
		table.removeRow(table.session().findRow(_itemA));
		assertDisplayed(displayed, _stepA, _substepA1, _stepB);

		row.tUpdateByName(NAME, "new item");
		form.executeSave();
		TLObject stored = (TLObject) ((List<?>) _stepA.tValueByName(ITEMS)).get(0);
		assertDisplayed(displayed, _stepA, _substepA1, stored, _stepB);
	}

	/** Asserts that the given channel holds a list of exactly the given objects: these instances. */
	private static void assertDisplayed(DefaultViewChannel channel, TLObject... objects) {
		List<?> displayed = (List<?>) channel.get();
		assertEquals(List.of(objects), displayed);
		for (int n = 0; n < objects.length; n++) {
			assertSame(objects[n], displayed.get(n));
		}
	}

	/**
	 * Cancelling the form brings a removed row back.
	 */
	public void testRemoveCancelled() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, " on-remove='DELETE'", "");
		assertTrue(form.enterEditMode());

		table.removeRow(table.session().findRow(_stepA));
		assertEquals(List.of(_stepB), rowKeys(table));

		form.executeCancel();

		assertTrue(_stepA.tValid());
		assertEquals(List.of(_stepA, _stepB), rowKeys(table));
	}

	/**
	 * A removed row comes back to its parent when the user may not delete it any longer, and a new
	 * row leaves it when the user may not create it any longer.
	 */
	public void testRowsFollowRights() throws Exception {
		becomeUser(_responsible);
		GlobalModelEventForwarder scope = CommittedModelChanges.modelScope();
		FormControl form = newForm();
		form.setModelScope(scope);
		form.attach();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, " on-remove='DELETE'", ADD_CHILD);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);
		table.getTableControl().selectRow(_stepB);
		assertNotNull(table.addRowOfType(type(ITEM)));
		table.removeRow(table.session().findRow(_substepA1));
		table.removeRow(table.session().findRow(_itemA));
		assertEquals(3, rowKeys(table).size());

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(RESPONSIBLE, _outsider);
			_project.tUpdateByName(VIEWER, _responsible);
			tx.commit();
		}
		scope.synthesizeModelEvents();

		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB), rowKeys(table));
		assertFalse("Nothing is left to save.", form.isDirty());
		form.executeCancel();
		form.cleanupTree();
	}

	/**
	 * While the form is edited, a child list is computed again when a value it read is written,
	 * and only then.
	 */
	public void testChildListsFollowTheirValuesOnly() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", "");
		assertTrue(form.enterEditMode());
		expand(table, _stepB);
		assertEquals(List.of(_stepA, _stepB), rowKeys(table));

		// A change of the stored objects the tree does not see while it is edited: a child list
		// computed again shows it.
		TLObject substepB1;
		TLObject itemB;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			substepB1 = newNamed(STEP, "B1");
			_stepB.tUpdateByName(SUBSTEPS, List.of(substepB1));
			itemB = newNamed(ITEM, "item of B");
			_stepA.tUpdateByName(ITEMS, List.of(_itemA, itemB));
			tx.commit();
		}

		TLObject stepARow = table.session().findRow(_stepA);
		TLObject stepBRow = table.session().findRow(_stepB);
		stepARow.tUpdateByName(NAME, RENAMED);
		stepBRow.tUpdateByName(NOTE, RENAMED);
		assertEquals("A value no child list read computes none again.", List.of(_stepA, _stepB), rowKeys(table));

		stepBRow.tUpdateByName(ITEMS, List.of(itemB));
		assertEquals("The child list reading the value is computed again.",
			List.of(_stepA, _stepB, substepB1, itemB), rowKeys(table));
	}

	/**
	 * The child list of the object the tree is built from follows a change made through the
	 * editing buffer of the form whose object it is - by a field of the form, say -, and only a
	 * change of a value it read.
	 */
	public void testRootFollowsFormBuffer() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = editableTable(form, RowEditPolicy.ALL, "", "");
		assertTrue(form.enterEditMode());
		assertEquals(List.of(_stepA, _stepB), rowKeys(table));

		// A change of the stored project the tree does not see while it is edited: the child list
		// of the root computed again shows it.
		TLObject spec;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			spec = DynamicModelService.getFactoryFor(MODULE).createObject(type(SPEC));
			_project.tUpdateByName(DELIVERABLES, List.of(spec));
			tx.commit();
		}

		form.getOverlay().tUpdateByName(NAME, RENAMED);
		assertEquals("A value the child list did not read computes it not again.", List.of(_stepA, _stepB),
			rowKeys(table));

		form.getOverlay().tUpdateByName(STEPS, List.of(_stepB));
		assertEquals("The child list follows the buffer of the form.", List.of(_stepB, spec), rowKeys(table));
		assertEquals("Nothing is stored before the save.", List.of(_stepA, _stepB), _project.tValueByName(STEPS));
	}

	/**
	 * A tree table removes its rows by deleting them, and adds rows only while they are edited.
	 */
	public void testRowChangesReported() throws Exception {
		assertEquals(List.of(), errors(TREE_TABLE + " row-edit='ALL' on-remove='DELETE'", ADD_CHILD));
		assertContains(AbstractTableElement.Config.ON_REMOVE,
			errors(TREE_TABLE + " row-edit='ALL' on-remove='UNLINK'", ""));
		assertContains("<" + TreeTableElement.Config.ADD_CHILD + ">", errors(TREE_TABLE, ADD_CHILD));
		assertFalse("The parent is named like an input.", errors(TREE_TABLE + " row-edit='ALL'",
			ADD_DELIVERABLE.replace("parent-as='p'", "parent-as='" + PROJECT_CHANNEL + "'")).isEmpty());
	}

	/**
	 * A row that cannot be selected leaves the selection and the channel while the tree is edited;
	 * a new row below it can be selected until it is saved.
	 */
	public void testLockedRow() throws Exception {
		String locked = "locked";
		String selectable = "<selectable>!$row.instanceOf(`" + qualified(ITEM) + "`) || $row.get(`" + qualified(ITEM)
			+ "#" + NAME + "`) != '" + locked + "'</selectable>";
		for (RowEditPolicy policy : List.of(RowEditPolicy.ALL, RowEditPolicy.SELECTED)) {
			_selected.set(null);
			becomeUser(_root);
			FormControl form = newForm();
			RowSetTableControl table = editableTable(form, policy, " selection-mode='multi'", ADD_CHILD + selectable);
			assertTrue(form.enterEditMode());
			table.getTableControl().selectRow(_stepA);
			TLObject added = table.addRowOfType(type(ITEM));
			added.tUpdateByName(NAME, locked);
			Object key = ((TLObjectOverlay) added).getBase();
			assertEquals(Set.of(key), table.getTableControl().getSelectedKeys());

			form.executeSave();
			assertNull(_selected.get());
			assertEquals(Set.of(), table.getTableControl().getSelectedKeys());

			List<?> items = (List<?>) _stepA.tValueByName(ITEMS);
			_selected.set(Set.of(items.get(items.size() - 1), _stepB));
			assertSame(_stepB, _selected.get());
			assertEquals(Set.of(_stepB), table.getTableControl().getSelectedKeys());
		}
	}

	/**
	 * Removing the selected row hands the selection to the row above it, unless that one cannot be
	 * selected.
	 */
	public void testRemovedRowBelowLockedRow() throws Exception {
		for (boolean lockParent : new boolean[] { false, true }) {
			_selected.set(null);
			becomeUser(_root);
			FormControl form = newForm();
			String selectable = "<selectable>!$row.instanceOf(`" + qualified(STEP) + "`) || $row.get(`"
				+ qualified(STEP) + "#" + NAME + "`) != '" + (lockParent ? STEP_A : "none") + "'</selectable>";
			RowSetTableControl table =
				editableTable(form, RowEditPolicy.ALL, " on-remove='DELETE'", ADD_CHILD + selectable);
			assertTrue(form.enterEditMode());
			expand(table, _stepA);
			table.getTableControl().selectRow(_itemA);
			assertSame(_itemA, _selected.get());

			table.removeRow(table.session().findRow(_itemA));
			assertSame(lockParent ? null : _stepA, _selected.get());
			assertEquals(lockParent ? Set.of() : Set.of(_stepA), table.getTableControl().getSelectedKeys());
			form.executeCancel();
		}
	}

	/**
	 * The rows of an object displayed at several places are edited through one buffer: a value
	 * entered in one is in the other, both are edited while one is selected, and changing from one to
	 * the other builds no input again. A removal removes both, a cancel brings both back.
	 */
	public void testRowsOfSharedObjectEditedTogether() throws Exception {
		shareItems();
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = sharingTable(RowEditPolicy.SELECTED, " on-remove='DELETE'", "");
		assertTrue(form.enterEditMode());
		expand(table, _stepA);
		expand(table, _stepB);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB, _itemA), objects(table));
		List<Object> data = rowData(table);
		assertSame("One buffer.", data.get(2), data.get(4));
		assertEquals("One row in the session.", 4, table.session().currentRows().size());

		TLObject row = (TLObject) data.get(4);
		assertFalse(isEdited(table, row, NAME));
		select(table, 4);
		assertSame(_itemA, _selected.get());
		assertEquals(List.of(4), selectedRows(table));
		assertTrue(isEdited(table, row, NAME));
		Object first = nameCell(table, 2).get(ChildControl.CONTROL_ID__PROP);
		Object second = nameCell(table, 4).get(ChildControl.CONTROL_ID__PROP);
		assertFalse("Each row has an input of its own.", first.equals(second));

		row.tUpdateByName(NAME, RENAMED);
		for (int index : new int[] { 2, 4 }) {
			assertEquals(RENAMED, inputState(nameCell(table, index)).get(VALUE));
		}

		select(table, 2);
		assertEquals("The other row takes over without losing an input.", first,
			nameCell(table, 2).get(ChildControl.CONTROL_ID__PROP));
		assertEquals(second, nameCell(table, 4).get(ChildControl.CONTROL_ID__PROP));

		table.removeRow(row);
		assertEquals(List.of(_stepA, _substepA1, _stepB), objects(table));

		form.executeCancel();
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB, _itemA), objects(table));
	}

	/**
	 * Entering and leaving the edit mode keeps the selected one of two rows of an object selected and
	 * expanded, and so does a move of the object in the edited state.
	 */
	public void testPlaceSurvivesSession() throws Exception {
		TLObject itemB;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			itemB = newNamed(ITEM, "item of B");
			_stepB.tUpdateByName(ITEMS, List.of(itemB));
			_stepB.tUpdateByName(PREDECESSOR, _stepA);
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = sharingTable(RowEditPolicy.ALL, "", "");
		expand(table, _stepA);
		expand(table, _stepB);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB, itemB, _itemA), objects(table));
		select(table, 5);
		Object key = rowKeys(table).get(5);

		assertTrue(form.enterEditMode());
		assertEquals(key, rowKeys(table).get(5));
		assertEquals(List.of(5), selectedRows(table));

		// In one interaction, an object displayed once moves to another parent.
		TLObject substepRow = table.session().findRow(_substepA1);
		select(table, 1);
		moveSubstep(table);
		assertEquals(List.of(_stepA, _itemA, _stepB, _substepA1, itemB, _itemA), objects(table));
		assertSame(substepRow, rowData(table).get(3));
		assertEquals(_substepA1, rowKeys(table).get(3));
		assertEquals(List.of(3), selectedRows(table));

		select(table, 5);
		form.executeSave();
		assertFalse(form.isEditMode());
		assertEquals(List.of(_stepA, _itemA, _stepB, _substepA1, itemB, _itemA), objects(table));
		assertEquals(key, rowKeys(table).get(5));
		assertEquals(List.of(5), selectedRows(table));
		assertTrue("The moved row is not deleted.", _substepA1.tValid());
		assertEquals(_stepB, _substepA1.tContainer());
		assertEquals(List.of(), _stepA.tValueByName(SUBSTEPS));
	}

	/**
	 * Cancelling an edit that moved a row to another parent displays the row where it was.
	 */
	public void testCancelledMove() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = sharingTable(RowEditPolicy.ALL, "", "");
		expand(table, _stepA);
		expand(table, _stepB);
		List<?> before = objects(table);
		assertTrue(form.enterEditMode());
		moveSubstep(table);
		assertFalse(before.equals(objects(table)));

		form.executeCancel();
		assertEquals(before, objects(table));
		assertEquals(_stepA, _substepA1.tContainer());
	}

	/**
	 * A row that was moved to another parent and then removed is deleted by the save, and so is a row
	 * moved below a removed one, while a row moved out of a removed one stays.
	 */
	public void testMoveAndRemove() throws Exception {
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = sharingTable(RowEditPolicy.ALL, " on-remove='DELETE'", "");
		expand(table, _stepA);
		expand(table, _stepB);
		assertTrue(form.enterEditMode());
		moveSubstep(table);
		table.removeRow(table.session().findRow(_stepA));
		assertNotNull("Moved out of the removed row.", table.session().findRow(_substepA1));
		form.executeSave();
		assertFalse(_stepA.tValid());
		assertTrue(_substepA1.tValid());
		assertEquals(_stepB, _substepA1.tContainer());

		TLObject stepC;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			stepC = newNamed(STEP, STEP_C);
			_project.tUpdateByName(STEPS, List.of(_stepB, stepC));
			tx.commit();
		}
		assertTrue(form.enterEditMode());
		DeliveryScope.enter();
		try {
			table.session().findRow(_stepB).tUpdateByName(SUBSTEPS, List.of());
			table.session().findRow(stepC).tUpdateByName(SUBSTEPS, List.of(_substepA1));
		} finally {
			DeliveryScope.exit();
		}
		expand(table, stepC);
		table.removeRow(table.session().findRow(_substepA1));
		form.executeSave();
		assertFalse("Moved and then removed.", _substepA1.tValid());
		assertTrue(stepC.tValid());
		assertEquals(List.of(), stepC.tValueByName(SUBSTEPS));
	}

	/**
	 * In a form over an object that is not stored yet, a row moved to another parent and a removed one
	 * are stored with the form, together with a new row.
	 */
	public void testMoveInFormOfNewObject() throws Exception {
		becomeUser(_root);
		FormControl form = newForm(TransientObjectFactory.INSTANCE.createObject(type(PROJECT), null));
		RowSetTableControl table = sharingTable(RowEditPolicy.ALL, " on-remove='DELETE'", ADD_CHILD);
		expand(table, _stepA);
		expand(table, _stepB);
		assertTrue(form.enterEditMode());
		moveSubstep(table);
		select(table, objects(table).indexOf(_substepA1));
		table.addRowOfType(type(ITEM)).tUpdateByName(NAME, "new item");
		table.removeRow(table.session().findRow(_itemA));
		form.executeSave();

		assertFalse(form.isEditMode());
		assertTrue(_substepA1.tValid());
		assertEquals(_stepB, _substepA1.tContainer());
		assertEquals(List.of(), _stepA.tValueByName(SUBSTEPS));
		assertFalse(_itemA.tValid());
		assertEquals("new item", single((List<?>) _substepA1.tValueByName(ITEMS)).tValueByName(NAME));
	}

	/**
	 * A new child that is removed again is not created, and one moved to another parent is created
	 * there only.
	 */
	public void testNewChildRemovedOrMoved() throws Exception {
		becomeUser(_root);
		int count = MetaElementUtil.getAllInstancesOf(type(ITEM), TLObject.class).size();
		FormControl form = newForm();
		RowSetTableControl table = sharingTable(RowEditPolicy.ALL, " on-remove='DELETE'", ADD_CHILD);
		expand(table, _stepA);
		expand(table, _stepB);
		assertTrue(form.enterEditMode());
		select(table, 0);
		TLObject removed = table.addRowOfType(type(ITEM));
		removed.tUpdateByName(NAME, "removed");
		select(table, 0);
		TLObject moved = table.addRowOfType(type(ITEM));
		moved.tUpdateByName(NAME, "moved");
		table.removeRow(removed);
		DeliveryScope.enter();
		try {
			table.session().findRow(_stepA).tUpdateByName(ITEMS, List.of(_itemA));
			table.session().findRow(_stepB).tUpdateByName(ITEMS, List.of(moved));
		} finally {
			DeliveryScope.exit();
		}
		form.executeSave();

		assertEquals(List.of(_itemA), _stepA.tValueByName(ITEMS));
		assertEquals("moved", single((List<?>) _stepB.tValueByName(ITEMS)).tValueByName(NAME));
		assertEquals(count + 1, MetaElementUtil.getAllInstancesOf(type(ITEM), TLObject.class).size());
	}

	/**
	 * The parts of a row moved out of a removed one are edited further, and removing one of them
	 * deletes it alone.
	 */
	public void testPartsOfMovedRow() throws Exception {
		TLObject kept;
		TLObject removed;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			kept = newNamed(ITEM, "kept");
			removed = newNamed(ITEM, "removed");
			_substepA1.tUpdateByName(ITEMS, List.of(kept, removed));
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = sharingTable(RowEditPolicy.ALL, " on-remove='DELETE'", "");
		expand(table, _stepA);
		expand(table, _stepB);
		assertTrue(form.enterEditMode());
		moveSubstep(table);
		table.removeRow(table.session().findRow(_stepA));
		expand(table, _substepA1);
		assertEquals(List.of(_stepB, _substepA1, kept, removed), objects(table));
		table.session().findRow(kept).tUpdateByName(NAME, RENAMED);
		table.removeRow(table.session().findRow(removed));
		form.executeSave();

		assertFalse(_stepA.tValid());
		assertFalse(removed.tValid());
		assertEquals(RENAMED, kept.tValueByName(NAME));
		assertEquals(_substepA1, kept.tContainer());
		assertEquals(_stepB, _substepA1.tContainer());
	}

	/**
	 * Edited row by row, a child added below an object displayed at two places is selected at the
	 * place the user works at; given up, the row selected before is selected again at its place.
	 */
	public void testChildAtSelectedPlaceRowByRow() throws Exception {
		TLObject stepC;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			stepC = newNamed(STEP, STEP_C);
			_stepA.tUpdateByName(SUBSTEPS, List.of(stepC));
			_stepB.tUpdateByName(PREDECESSOR, _stepA);
			tx.commit();
		}
		becomeUser(_root);
		RowSetTableControl table = tableWithChildren(childrenWithSharedSubsteps(), RowEditPolicy.SELECTED,
			" on-remove='DELETE'", ADD_CHILD);
		expand(table, _stepA);
		expand(table, _stepB);
		List<Object> before = List.of(_stepA, stepC, _itemA, _stepB, stepC);
		assertEquals(before, objects(table));
		interaction(() -> select(table, 4));
		Object place = rowKeys(table).get(4);

		for (boolean typed : new boolean[] { false, true }) {
			interaction(() -> table.addRowOfType(type(ITEM)));
			assertEquals(List.of(5), selectedRows(table));
			TLObject added = (TLObject) rowData(table).get(5);
			assertSame(added, table.getRowEdit().editedRow());
			if (typed) {
				interaction(() -> added.tUpdateByName(NAME, "given up"));
			}
			interaction(table.getRowEdit()::discardEditedRow);
			assertEquals(before, objects(table));
			assertEquals(List.of(4), selectedRows(table));
			assertEquals(place, rowKeys(table).get(4));
			assertSame(stepC, _selected.get());
		}

		// Another writer of the selection drops the row nothing was entered in.
		interaction(() -> table.addRowOfType(type(ITEM)));
		interaction(() -> _selected.set(_stepA));
		assertNull(table.getRowEdit().editedRow());
		assertEquals(before, objects(table));
		assertEquals(List.of(0), selectedRows(table));

		// Saved, the child is in its parent and stays selected at its place.
		interaction(() -> select(table, 4));
		interaction(() -> table.addRowOfType(type(ITEM)));
		interaction(() -> ((TLObject) rowData(table).get(5)).tUpdateByName(NAME, "new item"));
		interaction(table.getRowEdit()::saveEditedRow);
		TLObject stored = single((List<?>) stepC.tValueByName(ITEMS));
		assertEquals("new item", stored.tValueByName(NAME));
		assertEquals(List.of(_stepA, stepC, _itemA, _stepB, stepC, stored), objects(table));
		assertEquals(List.of(5), selectedRows(table));
		assertSame(stored, _selected.get());
	}

	/**
	 * Edited row by row, the edited row is not left by selecting its object at another place, neither
	 * in the table nor through the channel; selecting another object saves it.
	 */
	public void testEditedRowSelectedAtOtherPlace() throws Exception {
		shareItems();
		becomeUser(_root);
		RowSetTableControl table = sharingTable(RowEditPolicy.SELECTED, "", "");
		expand(table, _stepA);
		expand(table, _stepB);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB, _itemA), objects(table));
		interaction(() -> select(table, 4));
		TLObject row = (TLObject) rowData(table).get(4);
		interaction(() -> row.tUpdateByName(NAME, RENAMED));
		assertSame(row, table.getRowEdit().editedRow());
		interaction(() -> _selected.set(Set.of(_itemA)));
		assertSame("Still edited.", row, table.getRowEdit().editedRow());
		assertEquals(ITEM_A, _itemA.tValueByName(NAME));

		interaction(() -> click(table, 2));
		assertSame("Still edited.", row, table.getRowEdit().editedRow());
		assertEquals(List.of(2), selectedRows(table));
		assertEquals(ITEM_A, _itemA.tValueByName(NAME));

		interaction(() -> _selected.set(_itemA));
		interaction(() -> _selected.set(Set.of(_itemA)));
		assertSame("Still edited.", row, table.getRowEdit().editedRow());
		assertEquals(ITEM_A, _itemA.tValueByName(NAME));

		interaction(() -> _selected.set(_stepB));
		assertNull(table.getRowEdit().editedRow());
		assertEquals(RENAMED, _itemA.tValueByName(NAME));
		assertEquals(List.of(3), selectedRows(table));
	}

	/**
	 * Edited row by row, a copy into the parent of the copied row is selected at the place that was
	 * copied and counts as input; given up, the copied row is selected again at that place.
	 */
	public void testCopyRowByRow() throws Exception {
		shareItems();
		becomeUser(_root);
		RowSetTableControl table = sharingTable(RowEditPolicy.SELECTED, "", ADD_CHILD);
		expand(table, _stepA);
		expand(table, _stepB);
		// The row in A, of which the step B displays a further one.
		interaction(() -> select(table, 2));
		interaction(() -> table.copyRow((TLObject) rowData(table).get(2), rowKeys(table).get(2)));
		TLObject copy = table.getRowEdit().editedRow();
		assertNotNull(copy);
		assertTrue("A copy is input.", table.getRowEdit().isDirty());
		TLObject newItem = ((TLObjectOverlay) copy).getBase();
		assertEquals(List.of(_stepA, _substepA1, _itemA, newItem, _stepB, _itemA, newItem), objects(table));
		assertEquals(List.of(3), selectedRows(table));

		interaction(table.getRowEdit()::discardEditedRow);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB, _itemA), objects(table));
		assertEquals(List.of(2), selectedRows(table));

		interaction(() -> table.copyRow((TLObject) rowData(table).get(2), rowKeys(table).get(2)));
		interaction(table.getRowEdit()::saveEditedRow);
		List<?> items = (List<?>) _stepA.tValueByName(ITEMS);
		assertEquals(2, items.size());
		assertEquals(_itemA, items.get(0));
		TLObject stored = (TLObject) items.get(1);
		assertEquals(ITEM_A, stored.tValueByName(NAME));
		assertEquals(List.of(), _stepB.tValueByName(ITEMS));
		assertEquals(List.of(_stepA, _substepA1, _itemA, stored, _stepB, _itemA, stored), objects(table));
		assertEquals(List.of(3), selectedRows(table));
		assertSame(stored, _selected.get());
	}

	/** Runs the given action as a request of the window does. */
	private void interaction(Runnable action) {
		try (Interaction interaction = _reactContext.getWindowRegistry().beginInteraction()) {
			DeliveryScope.enter();
			try {
				action.run();
			} finally {
				DeliveryScope.exit();
			}
		}
	}

	/** Clicks the row with the given index. */
	private static void click(RowSetTableControl table, int index) {
		TableViewControl<TLObject> control = table.getTableControl();
		control.executeClientCommand(TableViewControl.CMD_SELECT, Map.of(
			SelectRowArguments.ROW_ID, control.rowIdAt(index),
			SelectRowArguments.CTRL_KEY, Boolean.FALSE,
			SelectRowArguments.SHIFT_KEY, Boolean.FALSE));
	}

	/** The {@link #CHILDREN}, with the substeps of the predecessor of a step in addition. */
	private static String childrenWithSharedSubsteps() {
		return CHILDREN.replace("`" + qualified(STEP) + "#" + SUBSTEPS + "`)",
			"`" + qualified(STEP) + "#" + SUBSTEPS + "`), $node.get(`" + qualified(STEP) + "#" + PREDECESSOR
				+ "`).get(`" + qualified(STEP) + "#" + SUBSTEPS + "`)");
	}

	/** Moves the substep of the step A below the step B, in the edited state. */
	private void moveSubstep(RowSetTableControl table) {
		DeliveryScope.enter();
		try {
			table.session().findRow(_stepA).tUpdateByName(SUBSTEPS, List.of());
			table.session().findRow(_stepB).tUpdateByName(SUBSTEPS, List.of(_substepA1));
		} finally {
			DeliveryScope.exit();
		}
	}

	/**
	 * A child is added and a row is copied where the user acts: the new row is selected at that
	 * place, a copy is inserted into the parent of exactly the copied row, and a saved row stays
	 * selected at its place.
	 */
	public void testNewRowsAtTheActedPlace() throws Exception {
		shareItems();
		TLObject itemC;
		TLObject stepC;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			// The step C is displayed at the top level and below the step B, both show its items.
			stepC = newNamed(STEP, STEP_C);
			itemC = newNamed(ITEM, "item of C");
			stepC.tUpdateByName(ITEMS, List.of(itemC));
			_stepB.tUpdateByName(SUBSTEPS, List.of(stepC));
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table = sharingTable(RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);
		expand(table, _stepB);
		assertEquals(List.of(_stepA, _substepA1, _itemA, _stepB, stepC, _itemA), objects(table));

		// The copy of the item below B is a child of B.
		TLObject copy = table.copyRow((TLObject) rowData(table).get(5), rowKeys(table).get(5));
		assertNotNull(copy);
		TLObject newItem = ((TLObjectOverlay) copy).getBase();
		assertEquals(List.of(newItem), items(table, _stepB));
		assertEquals(List.of(_itemA), items(table, _stepA));

		// The copy of the item below A is a child of A, displayed below A and B, selected below A.
		TLObject copyInA = table.copyRow((TLObject) rowData(table).get(2), rowKeys(table).get(2));
		TLObject newInA = ((TLObjectOverlay) copyInA).getBase();
		assertEquals(List.of(_itemA, newInA), items(table, _stepA));
		assertEquals(List.of(_stepA, _substepA1, _itemA, newInA, _stepB, stepC, newItem, _itemA, newInA),
			objects(table));
		assertEquals(List.of(3), selectedRows(table));

		// The same copied from the row below the predecessor: selected where it was selected.
		select(table, 8);
		Object key = rowKeys(table).get(8);
		copy.tUpdateByName(NAME, "copy");
		copyInA.tUpdateByName(NAME, "copy in A");
		form.executeSave();
		TLObject stored = (TLObject) ((List<?>) _stepA.tValueByName(ITEMS)).get(1);
		assertFalse(stored.tTransient());
		assertEquals(stored, objects(table).get(8));
		assertEquals("The saved row keeps its key.", key, rowKeys(table).get(8));
		assertEquals(List.of(8), selectedRows(table));
		assertSame(stored, _selected.get());
	}

	/**
	 * A child added to an object displayed at two places is selected below the selected one.
	 */
	public void testChildAddedAtSelectedPlace() throws Exception {
		TLObject stepC;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			stepC = newNamed(STEP, STEP_C);
			_stepA.tUpdateByName(SUBSTEPS, List.of(stepC));
			_stepB.tUpdateByName(PREDECESSOR, _stepA);
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = newForm();
		RowSetTableControl table =
			tableWithChildren(childrenWithSharedSubsteps(), RowEditPolicy.ALL, "", ADD_CHILD);
		assertTrue(form.enterEditMode());
		expand(table, _stepA);
		expand(table, _stepB);
		assertEquals(List.of(_stepA, stepC, _itemA, _stepB, stepC), objects(table));

		select(table, 4);
		TLObject added = table.addRowOfType(type(ITEM));
		TLObject newItem = ((TLObjectOverlay) added).getBase();
		assertEquals("Only the selected row is opened.", List.of(_stepA, stepC, _itemA, _stepB, stepC, newItem),
			objects(table));
		assertEquals(List.of(5), selectedRows(table));
	}

	/** Lets the {@link #sharingTable} display the items of the step A below the step B as well. */
	private void shareItems() {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_stepB.tUpdateByName(PREDECESSOR, _stepA);
			tx.commit();
		}
	}

	/**
	 * A row-editing tree table displaying below a step its own items and those of its predecessor.
	 */
	private RowSetTableControl sharingTable(RowEditPolicy policy, String attributes, String content)
			throws Exception {
		String items = "$node.get(`" + qualified(STEP) + "#" + ITEMS + "`)";
		return tableWithChildren(CHILDREN.replace(items,
			items + ", $node.get(`" + qualified(STEP) + "#" + PREDECESSOR + "`).get(`" + qualified(STEP) + "#" + ITEMS
				+ "`)"),
			policy, attributes, content);
	}

	private RowSetTableControl tableWithChildren(String children, RowEditPolicy policy, String attributes,
			String content) throws Exception {
		assertFalse(children.equals(CHILDREN));
		String xml = "<" + TREE_TABLE + COLLAPSED + " row-edit='" + policy.name() + "'" + attributes + " selection='"
			+ SELECTED + "' selection-mode='multi' inputs='" + PROJECT_CHANNEL + "' root='$" + PROJECT_CHANNEL + "'"
			+ " types='" + qualified(STEP) + "," + qualified(ITEM) + "'>"
			+ "<children>" + children + "</children>" + content
			+ "<columns><column attribute='" + NAME + "'/></columns></" + TREE_TABLE + ">";
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTreeTableRowEdit.class);
		TreeTableElement element =
			(TreeTableElement) context.getInstance((PolymorphicConfiguration<?>) parseXml(xml));
		context.checkErrors();
		return (RowSetTableControl) element.createControl(_context);
	}

	/** The name cell of the given displayed row as the client receives it. */
	private static Map<?, ?> nameCell(RowSetTableControl table, int index) {
		try {
			Map<?, ?> state = (Map<?, ?>) JSON.fromString(table.getTableControl().stateAsJSON());
			Map<?, ?> row = (Map<?, ?>) ((List<?>) state.get("rows")).get(index);
			return (Map<?, ?>) ((Map<?, ?>) row.get("cells")).get(NAME);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control.", ex);
		}
	}

	/** The state of the input in the given cell, which stands in a {@link ReactFormFieldChromeControl}. */
	private static Map<?, ?> inputState(Map<?, ?> cell) {
		Map<?, ?> state = (Map<?, ?>) cell.get(ChildControl.STATE__PROP);
		return state.get("field") instanceof Map<?, ?> field ? inputState(field) : state;
	}

	private static List<?> items(RowSetTableControl table, TLObject step) {
		return ((List<?>) table.session().findRow(step).tValueByName(ITEMS)).stream()
			.map(TLObjectOverlay::originalObject).toList();
	}

	/** The stored or new objects of the displayed rows. */
	private static List<Object> objects(RowSetTableControl table) {
		List<Object> result = new ArrayList<>();
		for (Object row : rowData(table)) {
			result.add(TLObjectOverlay.originalObject(row));
		}
		return result;
	}

	/** Selects the row with the given index as a user does. */
	private static void select(RowSetTableControl table, int index) {
		table.getTableControl().selectRow(rowKeys(table).get(index));
	}

	private static List<Integer> selectedRows(RowSetTableControl table) {
		Set<Object> selected = table.getTableControl().getSelectedKeys();
		List<Object> keys = rowKeys(table);
		List<Integer> result = new ArrayList<>();
		for (int n = 0; n < keys.size(); n++) {
			if (selected.contains(keys.get(n))) {
				result.add(n);
			}
		}
		assertEquals("Each selected key is the one of a displayed row.", selected.size(), result.size());
		return result;
	}

	private TLObject addStep(String name) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject step = newNamed(STEP, name);
			List<Object> steps = new ArrayList<>((List<?>) _project.tValueByName(STEPS));
			steps.add(step);
			_project.tUpdateByName(STEPS, steps);
			tx.commit();
			return step;
		}
	}

	/**
	 * Whether the cell of the given row in the given column offers an input.
	 */
	private boolean isEdited(RowSetTableControl table, TLObject row, String column) {
		Map<?, ?> state = cellState(table, row, column);
		return Boolean.TRUE.equals(state.get(EDITABLE));
	}

	/**
	 * The state of the input of the given cell as the client receives it.
	 *
	 * <p>
	 * An edited cell stands in a {@link ReactFormFieldChromeControl}, the state is the one of its
	 * {@link ReactFormFieldChromeControl#getField() input}.
	 * </p>
	 */
	private Map<?, ?> cellState(RowSetTableControl table, TLObject row, String column) {
		CellContent cell = cell(table, row, column);
		assertTrue("Not shown through a control: " + cell,
			cell instanceof CellContent.Raw raw && raw.payload() instanceof CellControlFactory);
		ReactControl control = ((CellControlFactory) ((CellContent.Raw) cell).payload()).create(_reactContext);
		if (control instanceof ReactFormFieldChromeControl chrome) {
			control = chrome.getField();
		}
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control.", ex);
		}
	}

	/**
	 * The content of the given cell.
	 */
	private static CellContent cell(RowSetTableControl table, TLObject row, String column) {
		TableView<TLObject> view = table.getTableControl().getView();
		for (Row<TLObject> displayed : view.rows(0, view.rowCount())) {
			if (displayed.data() == row) {
				return view.cell(displayed, column);
			}
		}
		throw new AssertionError("No row " + row);
	}

	private static void assertBuffersOf(List<TLObject> expected, List<Object> rows) {
		assertEquals(expected.size(), rows.size());
		for (int n = 0; n < rows.size(); n++) {
			Object row = rows.get(n);
			assertTrue("Not a buffer: " + row, row instanceof TLObjectOverlay);
			assertSame(expected.get(n), ((TLObjectOverlay) row).getBase());
		}
	}

	/** The only element of the given list. */
	private static TLObject single(List<?> list) {
		assertEquals(1, list.size());
		return (TLObject) list.get(0);
	}

	private static void expand(RowSetTableControl table, TLObject object) {
		setExpanded(table, object, true);
	}

	private static void collapse(RowSetTableControl table, TLObject object) {
		setExpanded(table, object, false);
	}

	private static void setExpanded(RowSetTableControl table, TLObject object, boolean expanded) {
		int index = rowKeys(table).indexOf(object);
		assertTrue("No row displayed for " + object, index >= 0);
		TableViewControl<TLObject> control = table.getTableControl();
		control.executeCommand(TableViewControl.CMD_EXPAND,
			Map.of(ExpandArguments.ROW_ID, control.rowIdAt(index), ExpandArguments.EXPANDED,
				Boolean.valueOf(expanded)));
	}

	/** The keys of the displayed rows, in display order. */
	private static List<Object> rowKeys(RowSetTableControl table) {
		List<Object> result = new ArrayList<>();
		for (Row<TLObject> row : rows(table)) {
			result.add(row.key());
		}
		return result;
	}

	/** The row objects of the displayed rows, in display order. */
	private static List<Object> rowData(RowSetTableControl table) {
		List<Object> result = new ArrayList<>();
		for (Row<TLObject> row : rows(table)) {
			result.add(row.data());
		}
		return result;
	}

	private static List<Row<TLObject>> rows(RowSetTableControl table) {
		TableView<TLObject> view = table.getTableControl().getView();
		return view.rows(0, view.rowCount());
	}

	private FormControl newForm() {
		return newForm(_project);
	}

	private FormControl newForm(TLObject object) {
		FormControl form = new FormControl(_reactContext, object, "no model", NoTokenHandling.INSTANCE);
		_context.setFormModel(form);
		return form;
	}

	/**
	 * The control of a row-editing tree table over the project, with the name and the note as
	 * columns, in the form of the {@link #_context}.
	 */
	private RowSetTableControl editableTable(FormControl form, RowEditPolicy policy) throws Exception {
		return editableTable(form, policy, "", "");
	}

	/**
	 * The control of a row-editing tree table as {@link #editableTable(FormControl, RowEditPolicy)},
	 * with further attributes and content.
	 */
	private RowSetTableControl editableTable(FormControl form, RowEditPolicy policy, String attributes,
			String content) throws Exception {
		assertSame(form, _context.getFormModel());
		return (RowSetTableControl) treeTable(policy, attributes, content, true).createControl(_context);
	}

	/**
	 * A row-editing tree table over the project.
	 *
	 * @param content
	 *        Further content in front of the columns.
	 * @param selection
	 *        Whether the selection is bound to the {@link #SELECTED} channel.
	 */
	private static TreeTableElement treeTable(RowEditPolicy policy, String content, boolean selection)
			throws ConfigurationException {
		return treeTable(policy, "", content, selection);
	}

	/**
	 * A row-editing tree table over the project with further attributes.
	 */
	private static TreeTableElement treeTable(RowEditPolicy policy, String attributes, String content,
			boolean selection) throws ConfigurationException {
		return treeTable(policy, attributes, content, selection, PROJECT_CHANNEL);
	}

	/**
	 * A row-editing tree table over the project reading the given comma-separated input channels.
	 */
	private static TreeTableElement treeTable(RowEditPolicy policy, String attributes, String content,
			boolean selection, String inputs) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTreeTableRowEdit.class);
		String start = TREE_TABLE + " row-edit='" + policy.name() + "'" + attributes
			+ (selection ? " selection='" + SELECTED + "'" : "");
		TreeTableElement result =
			(TreeTableElement) context.getInstance((PolymorphicConfiguration<?>) parse(start, content, inputs));
		context.checkErrors();
		return result;
	}

	private static List<String> errors(String start, String content) throws ConfigurationException {
		BufferingProtocol log = new BufferingProtocol();
		new DefaultInstantiationContext(log).getInstance((PolymorphicConfiguration<?>) parse(start, content));
		return log.getErrors();
	}

	private static void assertContains(String expected, List<String> errors) {
		for (String error : errors) {
			if (error.contains(expected)) {
				return;
			}
		}
		fail("Expected '" + expected + "' to be named in one of: " + errors);
	}

	/**
	 * Parses a tree table over the project.
	 *
	 * @param start
	 *        The tag name followed by further attributes.
	 * @param content
	 *        Further content in front of the columns.
	 */
	private static ConfigurationItem parse(String start, String content) throws ConfigurationException {
		return parse(start, content, PROJECT_CHANNEL);
	}

	private static ConfigurationItem parse(String start, String content, String inputs)
			throws ConfigurationException {
		String xml = "<" + start + COLLAPSED + " inputs='" + inputs + "' root='$" + PROJECT_CHANNEL + "'"
			+ " types='" + qualified(STEP) + "," + qualified(ITEM) + "'>"
			+ "<children>" + CHILDREN + "</children>"
			+ content
			+ "<columns><column attribute='" + NAME + "'/><column attribute='" + NOTE + "'/></columns>"
			+ "</" + TREE_TABLE + ">";
		return parseXml(xml);
	}

	/**
	 * Parses the given {@code <tree-table>} configuration.
	 */
	private static ConfigurationItem parseXml(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTreeTableRowEdit.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(TREE_TABLE,
			TypedConfiguration.getConfigurationDescriptor(TreeTableElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		ConfigurationItem result = reader.read();
		context.checkErrors();
		return result;
	}

	private static String label(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	/**
	 * The test suite, starting the theme and resources the table needs for its icons, the services
	 * building its columns and their cells, the labels of the rows and the scripting computing the
	 * tree.
	 */
	public static Test suite() {
		return suiteWith(TestTreeTableRowEdit.class, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, ColumnProviderService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
