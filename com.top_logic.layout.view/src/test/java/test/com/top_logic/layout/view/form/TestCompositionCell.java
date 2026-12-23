/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.DialogCellModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.config.annotation.MainProperties;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.table.CellContent;
import com.top_logic.table.ColumnOption;
import com.top_logic.table.ColumnView;
import com.top_logic.table.TableView;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the cell of a composition of a row edited in a table: a one-line preview of the parts with
 * a button opening the table of the parts in a dialog, which edits the parts on a level of its own
 * - nested as deep as the compositions are.
 */
public class TestCompositionCell extends AbstractModelAccessTest {

	/** The command a button is pressed with. */
	private static final String CLICK = "click";

	private static final String OLD_ITEM = "old item";

	private static final String NEW_ITEM = "new item";

	private static final String RENAMED = "renamed";

	private static final String SUBSTEP = "substep";

	private static final String NEW_SUBSTEP = "new substep";

	/** Name of a type deciding for itself whose objects no role deletes. */
	private static final String REPORT = "Report";

	/** Name of the {@link #TASK} composition of {@link #REPORT}s. */
	private static final String REPORTS = "reports";

	/** Name of the {@link #TASK} composition of {@link #TASK}s. */
	private static final String SUBTASKS = "subtasks";

	/** Name of the {@link #STEP} attribute naming the mode of {@link #REMARK_ATTR}. */
	private static final String STATE = "state";

	/** Name of the {@link #STEP} attribute whose dynamic visibility is its {@link #STATE}. */
	private static final String REMARK_ATTR = "remark";

	private RecordingDialogManager _dialogs;

	private ReactContext _context;

	private TLObject _step;

	private TLObject _oldItem;

	private TLObject _substep;

	private FormControl _form;

	private PartsControl _steps;

	private TLObject _stepRow;

	/** The cell of {@link #REMARK_ATTR} of the {@link #_stepRow}, see {@link #editSteps()}. */
	private BoundFieldModel _remark;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SSEUpdateQueue queue = new SSEUpdateQueue();
		_dialogs = new RecordingDialogManager();
		queue.setDialogManager(_dialogs);
		_context = new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test"));

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_step = named(STEP, "step");
			_oldItem = named(ITEM, OLD_ITEM);
			_step.tUpdateByName(ITEMS, List.of(_oldItem));
			_step.tUpdateByName(LOCKED_ITEMS, List.of(named(ITEM, OLD_ITEM)));
			_substep = named(STEP, SUBSTEP);
			_step.tUpdateByName(SUBSTEPS, List.of(_substep));
			_project.tUpdateByName(STEPS, List.of(_step));
			tx.commit();
		}

		TLContextManager.inPersonContext(_responsible, () -> {
			_form = new FormControl(_context, _project, "no model", NoTokenHandling.INSTANCE);
			_steps = new PartsControl(_form, STEPS);
			_steps.init();
			assertTrue(_form.enterEditMode());
			_stepRow = single(_steps.session().currentRows());
		});
	}

	@Override
	protected Person initialUser() {
		return _responsible;
	}

	private static TLObject named(String type, String name) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(type));
		result.tUpdateByName(NAME, name);
		return result;
	}

	/**
	 * The composition cell of an edited row shows the labels of the parts and a button opening
	 * their table in a dialog.
	 */
	public void testEditableCompositionCell() {
		ReactCompactFieldControl cell = cell(ITEMS);

		assertTrue(cell.getFieldModel() instanceof DialogCellModel);
		assertTrue(cell.getFieldModel().isEditable());
		assertEquals(OLD_ITEM, cell.getPreviewText());

		open(cell);
		assertEquals(1, _dialogs._open.size());
		assertEquals(OLD_ITEM, single(rowsOfTopDialog().currentRows()).tValueByName(NAME));
		assertEquals(2, dialogActions().size());
	}

	/**
	 * Cancel drops the dialog's changes: an added part and a changed part leave the row as it was.
	 */
	public void testCancelDropsChanges() {
		ReactCompactFieldControl cell = cell(ITEMS);

		open(cell);
		RowSetEditSession parts = rowsOfTopDialog();
		assertNotNull(parts.addRow(row -> row.tUpdateByName(NAME, NEW_ITEM)));
		parts.currentRows().get(0).tUpdateByName(NAME, RENAMED);

		press(dialogActions().get(0));

		assertTrue(_dialogs._open.isEmpty());
		assertEquals(List.of(_oldItem), _stepRow.tValueByName(ITEMS));
		assertEquals(OLD_ITEM, _oldItem.tValueByName(NAME));
		assertEquals(OLD_ITEM, cell.getPreviewText());
		assertFalse(_form.isDirty());
	}

	/**
	 * OK writes the parts into the row; the form stores them with the row.
	 */
	public void testOkKeepsPartsUntilSave() {
		ReactCompactFieldControl cell = cell(ITEMS);

		open(cell);
		RowSetEditSession parts = rowsOfTopDialog();
		assertNotNull(parts.addRow(row -> row.tUpdateByName(NAME, NEW_ITEM)));
		parts.currentRows().get(0).tUpdateByName(NAME, RENAMED);
		press(dialogActions().get(1));

		assertTrue(_dialogs._open.isEmpty());
		assertEquals(2, ((List<?>) _stepRow.tValueByName(ITEMS)).size());
		assertEquals(RENAMED + ", " + NEW_ITEM, cell.getPreviewText());
		assertEquals("Nothing is stored before the form is saved.", List.of(_oldItem), _step.tValueByName(ITEMS));
		assertEquals(OLD_ITEM, _oldItem.tValueByName(NAME));
		assertTrue(_form.isDirty());

		_form.executeSave();

		List<?> saved = (List<?>) _step.tValueByName(ITEMS);
		assertEquals(2, saved.size());
		assertSame(_oldItem, saved.get(0));
		assertEquals(RENAMED, _oldItem.tValueByName(NAME));
		TLObject created = (TLObject) saved.get(1);
		assertFalse(created.tTransient());
		assertEquals(NEW_ITEM, created.tValueByName(NAME));
	}

	/**
	 * The confirmed dialog of a cell is an edit of this cell, the cancelled one is not. Another
	 * cell of the row, which takes over a value stored in the meantime when the dialog is
	 * confirmed, is not touched by it.
	 */
	public void testOkRevealsEditedCellOnly() {
		ReactCompactFieldControl cell = cell(ITEMS);
		BoundFieldModel items = (BoundFieldModel) cell.getFieldModel();
		BoundFieldModel name = cellModel(_steps.session(), _stepRow, STEP, NAME);

		open(cell);
		press(dialogActions().get(0));
		assertFalse(items.isRevealed());

		open(cell);
		assertNotNull(rowsOfTopDialog().addRow(row -> row.tUpdateByName(NAME, NEW_ITEM)));
		List<Object> shown = recordChanges(name);
		store(_step, NAME, RENAMED);
		press(dialogActions().get(1));

		assertTrue("The confirmed value is an edit.", items.isRevealed());
		assertEquals("The other cell shows the stored value.", List.of(RENAMED), shown);
		assertFalse("...which the user did not enter.", name.isRevealed());
	}

	/**
	 * A mandatory cell takes over an empty stored value without reporting it. The attempt to save
	 * reports it.
	 */
	public void testStoredEmptyValueIsNotReportedBeforeSave() {
		FormControl form = editSteps();
		BoundFieldModel remark = _remark;
		List<Object> shown = recordChanges(remark);

		store(_step, REMARK_ATTR, null);
		// As after closing a dialog over the row.
		_steps.session().findRowModel(_stepRow).refreshColumnModels();

		assertEquals("The cell shows the stored value.", Collections.singletonList(null), shown);
		assertNull(remark.getValue());
		assertFalse("The user did not touch the cell.", remark.isRevealed());
		assertFalse(remark.hasError());

		cellModel(_steps.session(), _stepRow, STEP, NAME).setValue(RENAMED);
		assertFalse("Editing another cell does not touch this one.", remark.hasError());
		try {
			form.executeSave();
			fail("A missing mandatory value refuses the save.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertTrue("The attempt to save reports the missing value.", remark.hasError());
	}

	/** A mandatory cell the user empties reports the missing value at once. */
	public void testCellEmptiedByUserIsReported() {
		editSteps();

		_remark.setValue(null);

		assertTrue(_remark.hasError());
	}

	/**
	 * Edits the steps in a new form, the {@link #_remark} of the step holding a value and being
	 * mandatory by its mode: the form requires it, while a transaction may store an empty one.
	 */
	private FormControl editSteps() {
		store(_step, STATE, "mandatory");
		store(_step, REMARK_ATTR, "noted");
		FormControl form = new FormControl(_context, _project, "no model", NoTokenHandling.INSTANCE);
		_steps = new PartsControl(form, STEPS);
		_steps.init();
		assertTrue(form.enterEditMode());
		_stepRow = single(_steps.session().currentRows());
		_remark = cellModel(_steps.session(), _stepRow, STEP, REMARK_ATTR);
		return form;
	}

	/** Stores a value in a transaction of its own. */
	private void store(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	/** The values the given field reports from now on. */
	private static List<Object> recordChanges(BoundFieldModel field) {
		List<Object> result = new ArrayList<>();
		field.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				result.add(newValue);
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Not recorded.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Not recorded.
			}
		});
		return result;
	}

	/**
	 * A change made only within a part makes the form dirty and is stored with it.
	 */
	public void testChangeWithinPartIsSaved() {
		ReactCompactFieldControl cell = cell(ITEMS);

		open(cell);
		rowsOfTopDialog().currentRows().get(0).tUpdateByName(NAME, RENAMED);
		press(dialogActions().get(1));
		assertTrue(_form.isDirty());

		_form.executeSave();
		assertEquals(RENAMED, _oldItem.tValueByName(NAME));
	}

	/**
	 * OK keeps the dialog open while a part is not valid, and names what is wrong.
	 */
	public void testOkRefusedForInvalidPart() {
		ReactCompactFieldControl cell = cell(ITEMS);

		open(cell);
		TLObject added = rowsOfTopDialog().addRow(null);
		assertNotNull(added);
		try {
			press(dialogActions().get(1));
			fail("A part without its mandatory name must refuse OK.");
		} catch (TopLogicException ex) {
			List<ResKey> messages = CommandErrors.messages(ex);
			assertEquals(com.top_logic.layout.view.command.I18NConstants.ERROR_EDIT_HAS_VALIDATION_ERRORS,
				messages.get(0));
			assertEquals(2, messages.size());
			Resources resources = Resources.getInstance();
			String prefix = resources.getString(com.top_logic.layout.view.command.I18NConstants.FORM_ROW__POSITION.fill(2))
				+ ", " + resources.getString(TLModelNamingConvention.getTypePartLabelKey(added.tType().getPartOrFail(NAME))) + ": ";
			String detail = resources.getString(messages.get(1));
			assertTrue("The part is named by its position and the column: " + detail, detail.startsWith(prefix));
		}
		assertEquals("A part without its mandatory name keeps the dialog open.", 1, _dialogs._open.size());

		added.tUpdateByName(NAME, NEW_ITEM);
		press(dialogActions().get(1));
		assertTrue(_dialogs._open.isEmpty());
	}

	/**
	 * The parts of a composition the user may not write are displayed read-only, in a dialog that
	 * only offers to close it.
	 */
	public void testReadOnlyComposition() {
		ReactCompactFieldControl cell = cell(LOCKED_ITEMS);
		assertFalse(cell.getFieldModel().isEditable());

		open(cell);
		assertEquals(1, dialogActions().size());
		assertNull(rowsOfTopDialog().addRow(null));

		press(dialogActions().get(0));
		assertTrue(_dialogs._open.isEmpty());
		assertFalse(_form.isDirty());
	}

	/**
	 * The dialogs close when the form leaves edit mode.
	 */
	public void testLeavingEditModeClosesDialogs() {
		open(cell(SUBSTEPS));
		open(nestedCell());
		assertEquals(2, _dialogs._open.size());

		_form.executeCancel();

		assertTrue(_dialogs._open.isEmpty());
	}

	/**
	 * A composition of a part is edited in a nested dialog: its changes reach the outer dialog on
	 * OK, the row only when the outer dialog is confirmed as well, and the database only on save.
	 */
	public void testNestedDialogsConfirmed() {
		open(cell(SUBSTEPS));
		RowSetEditSession substeps = rowsOfTopDialog();
		TLObject substepBuffer = single(substeps.currentRows());

		open(nestedCell());
		assertNotNull(rowsOfTopDialog().addRow(row -> row.tUpdateByName(NAME, NEW_SUBSTEP)));
		press(dialogActions().get(1));

		assertEquals(1, _dialogs._open.size());
		assertEquals(1, ((List<?>) substepBuffer.tValueByName(SUBSTEPS)).size());
		assertEquals(List.of(), _substep.tValueByName(SUBSTEPS));

		press(dialogActions().get(1));
		assertTrue(_dialogs._open.isEmpty());
		assertTrue(_form.isDirty());
		assertEquals(List.of(), _substep.tValueByName(SUBSTEPS));

		_form.executeSave();

		assertEquals(List.of(_substep), _step.tValueByName(SUBSTEPS));
		TLObject created = singleObject(_substep.tValueByName(SUBSTEPS));
		assertFalse(created.tTransient());
		assertEquals(NEW_SUBSTEP, created.tValueByName(NAME));
	}

	/**
	 * Cancelling the outer dialog drops what a nested dialog confirmed.
	 */
	public void testOuterCancelDropsNestedOk() {
		open(cell(SUBSTEPS));
		open(nestedCell());
		assertNotNull(rowsOfTopDialog().addRow(row -> row.tUpdateByName(NAME, NEW_SUBSTEP)));
		press(dialogActions().get(1));

		press(dialogActions().get(0));

		assertTrue(_dialogs._open.isEmpty());
		assertEquals(List.of(_substep), _stepRow.tValueByName(SUBSTEPS));
		assertFalse(_form.isDirty());
		_form.executeSave();
		assertEquals(List.of(), _substep.tValueByName(SUBSTEPS));
	}

	/**
	 * Cancelling a nested dialog leaves the outer dialog's part as it was; confirming the outer
	 * dialog then changes nothing.
	 */
	public void testNestedCancelThenOuterOk() {
		ReactCompactFieldControl cell = cell(SUBSTEPS);
		open(cell);
		open(nestedCell());
		assertNotNull(rowsOfTopDialog().addRow(row -> row.tUpdateByName(NAME, NEW_SUBSTEP)));
		press(dialogActions().get(0));

		press(dialogActions().get(1));

		assertTrue(_dialogs._open.isEmpty());
		assertEquals("An unchanged part stands for itself.", List.of(_substep), _stepRow.tValueByName(SUBSTEPS));
		assertFalse(_form.isDirty());
	}

	/**
	 * A part confirmed in a first dialog and removed in a second, cancelled one is still there.
	 */
	public void testRemoveThenCancelKeepsPart() {
		ReactCompactFieldControl cell = cell(ITEMS);

		open(cell);
		rowsOfTopDialog().currentRows().get(0).tUpdateByName(NAME, RENAMED);
		press(dialogActions().get(1));

		open(cell);
		RowSetEditSession parts = rowsOfTopDialog();
		parts.removeRow(parts.currentRows().get(0));
		assertTrue(parts.currentRows().isEmpty());
		press(dialogActions().get(0));

		TLObject item = singleObject(_stepRow.tValueByName(ITEMS));
		assertEquals(RENAMED, item.tValueByName(NAME));

		_form.executeSave();
		assertTrue(_oldItem.tValid());
		assertEquals(RENAMED, _oldItem.tValueByName(NAME));
	}

	/**
	 * A part removed in a dialog and confirmed is deleted by the save, which therefore needs the
	 * right to delete the part.
	 */
	public void testRemoveInDialogNeedsDeleteRight() {
		TLObject report = newPart(_task, REPORTS, REPORT);
		RowSetEditSession tasks = tasks();

		open(cell(tasks, single(tasks.currentRows()), TASK, REPORTS));
		RowSetEditSession reports = rowsOfTopDialog();
		reports.removeRow(single(reports.currentRows()));
		press(dialogActions().get(1));

		assertRefused(com.top_logic.model.security.I18NConstants.DELETE_PERMISSION_DENIED__OBJECT,
			_form::executeSave);
		assertTrue(report.tValid());
		assertEquals(List.of(report), _task.tValueByName(REPORTS));
	}

	/**
	 * A part removed in a nested dialog and confirmed in both dialogs is deleted by the save, which
	 * therefore needs the right to delete the part: the buffer of the part's container, which the
	 * outer dialog leaves to the form, is checked although it is no row.
	 */
	public void testRemoveInNestedDialogNeedsDeleteRight() {
		TLObject subtask = newPart(_task, SUBTASKS, TASK);
		TLObject report = newPart(subtask, REPORTS, REPORT);
		RowSetEditSession tasks = tasks();

		open(cell(tasks, single(tasks.currentRows()), TASK, SUBTASKS));
		RowSetEditSession subtasks = rowsOfTopDialog();
		open(cell(subtasks, single(subtasks.currentRows()), TASK, REPORTS));
		RowSetEditSession reports = rowsOfTopDialog();
		reports.removeRow(single(reports.currentRows()));
		press(dialogActions().get(1));
		press(dialogActions().get(1));
		assertTrue(_dialogs._open.isEmpty());

		assertRefused(com.top_logic.model.security.I18NConstants.DELETE_PERMISSION_DENIED__OBJECT,
			_form::executeSave);
		assertTrue(report.tValid());
		assertEquals(List.of(report), subtask.tValueByName(REPORTS));
	}

	/**
	 * The session of the tasks of the project, edited in the form.
	 */
	private RowSetEditSession tasks() {
		PartsControl tasks = new PartsControl(_form, TASKS);
		tasks.init();
		return tasks.session();
	}

	/**
	 * A composition displayed in a table in view mode shows the labels of its parts with a button
	 * opening a read-only table of the parts, whose composition cells open nested read-only
	 * dialogs; an empty composition offers no button.
	 */
	public void testDisplayCellOfComposition() {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_substep.tUpdateByName(SUBSTEPS, List.of(named(STEP, NEW_SUBSTEP)));
			tx.commit();
		}

		ReactCompactFieldControl cell = displayCell(_step);
		assertFalse(cell.getFieldModel().isEditable());
		assertEquals(SUBSTEP, cell.getPreviewText());

		open(cell);
		assertEquals(1, _dialogs._open.size());
		assertEquals("A read-only dialog only offers to close it.", 1, dialogActions().size());
		assertTrue(descendants(_dialogs._open.peek(), RowSetTableControl.class).isEmpty());
		assertEquals(1, descendants(_dialogs._open.peek(), TableViewControl.class).size());

		// The cell of the substeps of the substep in the dialog's table.
		ReactCompactFieldControl nested = descendants(_dialogs._open.peek(), ReactCompactFieldControl.class)
			.stream()
			.filter(c -> NEW_SUBSTEP.equals(c.getPreviewText()))
			.findFirst()
			.orElseThrow(() -> new AssertionError("The dialog's table shows the substeps of the substep."));
		open(nested);
		assertEquals(2, _dialogs._open.size());
		assertEquals(1, dialogActions().size());

		press(dialogActions().get(0));
		press(dialogActions().get(0));
		assertTrue(_dialogs._open.isEmpty());

		assertTrue(cell.isOpenerShown());
		ReactCompactFieldControl empty = displayCell(singleObject(_substep.tValueByName(SUBSTEPS)));
		assertEquals("", empty.getPreviewText());
		assertFalse("An empty composition offers nothing to view.", empty.isOpenerShown());
	}

	/**
	 * The table in the dialog of a composition cell offers the attributes of the parts beyond the
	 * main columns in its column selection, in the dialog editing the parts and in the read-only one.
	 */
	public void testDialogOffersFurtherColumns() {
		checkDialogColumns(type(STEP));
	}

	/**
	 * The main properties the composition names are the columns of the table in the dialog of its
	 * cell, in the dialog editing the parts and in the read-only one.
	 */
	public void testDialogShowsMainPropertiesOfComposition() {
		checkDialogColumns(type(STEP).getPartOrFail(SUBSTEPS));
	}

	/**
	 * Checks the columns of both dialogs while the given type or composition names {@link #NAME} as
	 * its only main property.
	 */
	private void checkDialogColumns(TLModelPart annotated) {
		MainProperties mainProperties = TypedConfiguration.newConfigItem(MainProperties.class);
		mainProperties.update(mainProperties.descriptor().getProperty(MainProperties.PROPERTIES), List.of(NAME));
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			annotated.setAnnotation(mainProperties);
			tx.commit();
		}
		try {
			open(cell(SUBSTEPS));
			assertOffersFurtherColumns(
				single(descendants(_dialogs._open.peek(), RowSetTableControl.class)).getTableControl().getView());
			press(dialogActions().get(0));

			open(displayCell(_step));
			assertOffersFurtherColumns(
				single(descendants(_dialogs._open.peek(), TableViewControl.class)).getView());
			press(dialogActions().get(0));
		} finally {
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				annotated.removeAnnotation(MainProperties.class);
				tx.commit();
			}
		}
	}

	private static void assertOffersFurtherColumns(TableView<?> view) {
		List<String> shown = view.columns().stream().map(ColumnView::name)
			.filter(name -> !RowSetTableControl.COLUMN_COPY.equals(name)
				&& !RowSetTableControl.COLUMN_DELETE.equals(name))
			.toList();
		assertEquals("The main columns are shown.", List.of(NAME), shown);
		List<String> options = view.columnOptions().stream().map(ColumnOption::name).toList();
		assertTrue("The other attributes are offered: " + options, options.contains(STATE));
		assertFalse("All steps are of one type.", options.contains(TLObject.T_TYPE_ATTR));
	}

	/**
	 * Creates the display cell of the substeps of the given step, as a table in view mode creates
	 * it.
	 */
	private ReactCompactFieldControl displayCell(TLObject step) {
		ColumnType type = ColumnType.of(type(STEP).getPartOrFail(SUBSTEPS));
		CellContent content = ColumnProviderService.displayContent(type, step.tValueByName(SUBSTEPS));
		ReactControl control = ((CellControlFactory) ((CellContent.Raw) content).payload()).create(_context);
		assertTrue(control instanceof ReactCompactFieldControl);
		return (ReactCompactFieldControl) control;
	}

	/**
	 * Creates the cell of the given composition of the edited step, as the table of the steps
	 * creates it.
	 */
	private ReactCompactFieldControl cell(String composition) {
		return cell(_steps.session(), _stepRow, composition);
	}

	/**
	 * Creates the cell of the substeps of the substep shown in the top dialog.
	 */
	private ReactCompactFieldControl nestedCell() {
		RowSetEditSession substeps = rowsOfTopDialog();
		return cell(substeps, single(substeps.currentRows()), SUBSTEPS);
	}

	private ReactCompactFieldControl cell(RowSetEditSession session, TLObject row, String composition) {
		return cell(session, row, STEP, composition);
	}

	/**
	 * Creates the cell of the given composition of the given row of the given type, as the table of
	 * the rows creates it.
	 */
	private ReactCompactFieldControl cell(RowSetEditSession session, TLObject row, String rowType,
			String composition) {
		ColumnSetup column = column(rowType, composition);
		BoundFieldModel model = session.cellModel(row, column);
		assertNotNull(model);
		ReactControl control = column.editing().createControl(_context, row, model);
		assertTrue(control instanceof ReactCompactFieldControl);
		return (ReactCompactFieldControl) control;
	}

	/**
	 * The field of the cell of the given attribute of the given row.
	 */
	private BoundFieldModel cellModel(RowSetEditSession session, TLObject row, String rowType, String attribute) {
		BoundFieldModel result = session.cellModel(row, column(rowType, attribute));
		assertNotNull(result);
		return result;
	}

	private ColumnSetup column(String rowType, String attribute) {
		// Whether the column is offered at all is decided for the type, which is not under test.
		becomeUser(_root);
		try {
			return single(AttributeColumn.derived(type(rowType).getPartOrFail(attribute))
				.resolve(new ColumnResolution(type(rowType), null)));
		} finally {
			becomeUser(_responsible);
		}
	}

	/**
	 * The session of the parts displayed in the top dialog.
	 */
	private RowSetEditSession rowsOfTopDialog() {
		assertFalse("A dialog is open", _dialogs._open.isEmpty());
		return single(descendants(_dialogs._open.peek(), RowSetTableControl.class)).session();
	}

	private void open(ReactCompactFieldControl cell) {
		press(descendants(cell, ReactButtonControl.class).get(0));
	}

	private static void press(ReactButtonControl button) {
		button.executeCommand(CLICK, Map.of());
	}

	/**
	 * The buttons of the top dialog itself, without the ones of the table it displays.
	 */
	private List<ReactButtonControl> dialogActions() {
		assertFalse("A dialog is open", _dialogs._open.isEmpty());
		List<ReactButtonControl> result = new ArrayList<>();
		collectActions(_dialogs._open.peek(), result);
		return result;
	}

	private static void collectActions(ReactControl control, List<ReactButtonControl> result) {
		if (control instanceof RowSetTableControl || control instanceof TableViewControl) {
			return;
		}
		if (control instanceof ReactButtonControl button) {
			result.add(button);
			return;
		}
		for (ReactControl child : control.displayedChildren()) {
			collectActions(child, result);
		}
	}

	private static <T> List<T> descendants(ReactControl root, Class<T> type) {
		List<T> result = new ArrayList<>();
		collect(root, type, result);
		return result;
	}

	private static <T> void collect(ReactControl control, Class<T> type, List<T> result) {
		if (type.isInstance(control)) {
			result.add(type.cast(control));
			return;
		}
		for (ReactControl child : control.displayedChildren()) {
			collect(child, type, result);
		}
	}

	private static TLObject singleObject(Object value) {
		return (TLObject) single((List<?>) value);
	}

	private static <T> T single(List<T> list) {
		assertEquals(1, list.size());
		return list.get(0);
	}

	/**
	 * {@link RowSetProbe} over a composition of the form object, without a
	 * presentation.
	 */
	private static class PartsControl extends RowSetProbe {

		PartsControl(FormControl form, String composition) {
			super(form.getReactContext(), form, composition);
		}
	}

	/**
	 * A {@link DialogManager} holding a stack of open dialogs.
	 */
	private static final class RecordingDialogManager implements DialogManager {

		final Deque<ReactControl> _open = new ArrayDeque<>();

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
				DialogResultHandler<Void> handler) {
			_open.push(child);
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			_open.pop();
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			// Not used.
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			throw new UnsupportedOperationException("Nothing leaves the page in these tests.");
		}
	}

	/**
	 * The test suite, starting the theme and resources the dialog needs for its buttons and the
	 * label providers the preview needs.
	 */
	public static Test suite() {
		return suiteWith(TestCompositionCell.class, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
