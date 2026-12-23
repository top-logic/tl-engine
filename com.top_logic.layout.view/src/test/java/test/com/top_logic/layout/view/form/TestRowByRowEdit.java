/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import static com.top_logic.model.security.I18NConstants.DELETE_PERMISSION_DENIED__OBJECT;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.token.LockInfo;
import com.top_logic.base.locking.token.Token;
import com.top_logic.base.locking.token.TokenService;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.CommitRowArguments;
import com.top_logic.layout.react.control.table.DiscardRowArguments;
import com.top_logic.layout.react.control.table.SelectRowArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.AbstractTableElement;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeStructureConfig;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.CompositionRowModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.RowByRowEdit;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.CellContent;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;
import com.top_logic.table.SelectionMode;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests a row-editing table without a form, which edits its rows itself, each row as an edit of its
 * own (see {@link RowByRowEdit}), with two windows displaying the same rows.
 */
@SuppressWarnings("javadoc")
public class TestRowByRowEdit extends AbstractModelAccessTest {

	private static final String TABLE = "table";

	private static final String TREE_TABLE = "tree-table";

	/** The channel holding the project whose steps a tree table shows. */
	private static final String PROJECT_CHANNEL = "project";

	/** The channel holding the step whose items a table shows. */
	private static final String STEP_CHANNEL = "step";

	/** The channel holding the selection of a {@link #selectionTable(String)}. */
	private static final String SELECTION_CHANNEL = "selected";

	/** Channel a table publishes its displayed rows on. */
	private static final String DISPLAYED_CHANNEL = "displayed";

	/** The message configured for the {@link #messageTable()}. */
	private static final ResKey1 MESSAGE =
		com.top_logic.layout.form.component.I18NConstants.PERFORMED__OPERATION;

	/** The command a button is pressed with. */
	private static final String CLICK = "click";

	/** Name of the type of the {@link #REPORTS} of a project, which no role may delete. */
	private static final String REPORT = "Report";

	/** Name of the project composition of {@link #REPORT}s. */
	private static final String REPORTS = "reports";

	/** The error of an input the control of a field rejects. */
	private static final ResKey REJECTED =
		com.top_logic.layout.react.I18NConstants.ERROR_COMMAND_FAILED;

	private TLObject _step;

	private TLObject _x;

	private TLObject _y;

	private TLObject _z;

	private final List<ReactControl> _controls = new ArrayList<>();

	@Override
	protected Person initialUser() {
		// Bypasses the model access rights: the tests are about the edit and the locks.
		return _root;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_step = named(STEP, "step");
			_x = named(ITEM, "x");
			_y = named(ITEM, "y");
			_z = named(ITEM, "z");
			_step.tUpdateByName(ITEMS, List.of(_x, _y, _z));
			_project.tUpdateByName(STEPS, List.of(_step));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls.clear();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (TLObject object : allItems()) {
				if (object.tValid() && object.tContainer() == null) {
					// A row created by a test, which no container deletes.
					object.tDelete();
				}
			}
			tx.commit();
		}
		super.tearDown();
	}

	/**
	 * The first input in a row locks its object; selecting a row alone locks nothing.
	 */
	public void testFirstInputLocks() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));

		w1.click(_x);
		TestFormLocking.assertNotLocked(_x);

		w1.type(_x, "x1");
		TestFormLocking.assertLocked(_x);
		assertEquals("Not saved yet.", "x", name(_x));
	}

	/**
	 * A row someone else edits is shown read-only to a user entering it, who is told who holds the
	 * lock; the other rows are edited independently, and both rows are saved on their own.
	 */
	public void testTwoUsersEditDifferentRows() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		Window w2 = new Window(itemTable("SELECTED"));

		w1.click(_x);
		w1.type(_x, "x1");

		w2.click(_x);
		assertTrue("Locked by the other window.", w2.isReadOnly(_x));
		assertEquals(List.of(TestFormLocking.lockConflictInfo(
			com.top_logic.layout.view.I18NConstants.FORM_SHOWN_READ_ONLY, _x)), w2._messages.shown());

		w2.click(_y);
		assertFalse(w2.isReadOnly(_y));
		w2.type(_y, "y2");
		TestFormLocking.assertLocked(_y);

		// Leaving the row saves it.
		w1.click(_z);
		assertEquals("x1", name(_x));
		TestFormLocking.assertNotLocked(_x);

		// Enter saves the row.
		w2.commit(_y);
		assertEquals("y2", name(_y));
		TestFormLocking.assertNotLocked(_y);
	}

	/**
	 * A user who entered a row before someone else locked it and types afterwards has the input
	 * discarded: the row shows the stored value, is read-only, and the user is told who holds the
	 * lock.
	 */
	public void testInputAfterForeignLockIsDiscarded() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		Window w2 = new Window(itemTable("SELECTED"));

		w2.click(_x);
		assertFalse(w2.isReadOnly(_x));

		w1.click(_x);
		w1.type(_x, "x1");

		w2.type(_x, "x2");
		assertEquals(List.of(TestFormLocking.lockConflictInfo(
			com.top_logic.layout.view.I18NConstants.CELL_VALUE_NOT_SAVED, _x)), w2._messages.shown());
		assertTrue(w2.isReadOnly(_x));
		assertEquals("The input is discarded.", "x", w2.row(_x).tValueByName(NAME));
		assertFalse(w2.edit().isDirty());

		w1.commit(_x);
		assertEquals("x1", name(_x));
	}

	/**
	 * An input against a foreign lock is reported once, also when it writes several values into the
	 * row.
	 */
	public void testRefusedInputReportedOnce() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		Window w2 = new Window(itemTable("SELECTED"));

		w2.click(_x);
		w1.click(_x);
		w1.type(_x, "x1");

		FieldModel cell = w2.nameCell(w2.row(_x));
		w2.interaction(() -> {
			cell.setValue("x2");
			cell.setValue("x3");
		});
		assertEquals(List.of(TestFormLocking.lockConflictInfo(
			com.top_logic.layout.view.I18NConstants.CELL_VALUE_NOT_SAVED, _x)), w2._messages.shown());
	}

	/**
	 * Saving and discarding a row the user stays in keeps the focus on the editor of the row, once
	 * the rows are shown again.
	 */
	public void testFocusStaysInRow() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));

		w1.click(_y);
		w1.type(_y, "y1");
		w1.commit(_y);
		assertFocus(w1, _y, NAME);

		w1.type(_y, "y2");
		w1.discard(_y);
		assertFocus(w1, _y, NAME);

		w1.type(_y, "y3");
		w1.interaction(() -> w1._table.getSaveRowCommand().executeCommand(w1._context));
		assertFocus(w1, _y, null);

		w1.type(_y, "y4");
		w1.interaction(() -> w1._table.getDiscardRowCommand().executeCommand(w1._context));
		assertFocus(w1, _y, null);
	}

	/**
	 * A row saved by selecting another row passes the focus to the row selected.
	 */
	public void testFocusGoesToSelectedRow() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));

		w1.click(_x);
		w1.type(_x, "x1");
		w1.click(_z);
		assertFocus(w1, _z, null);
	}

	/**
	 * A new row takes the focus, so that typing enters its first value.
	 */
	public void testFocusOnAddedRow() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));

		TLObject added = w1.add();
		Map<?, ?> request = focusRequest(w1);
		assertEquals(Long.valueOf(w1.rowIndex(added)), toLong(request.get("index")));
		assertEquals(Boolean.TRUE, request.get("editor"));
		assertNull(request.get("col"));
	}

	/**
	 * A row saved by the table carries the message configured for the table, filled with the label
	 * the row has before the change.
	 */
	public void testConfiguredCommitMessage() throws Exception {
		Window w1 = new Window(messageTable());

		w1.click(_x);
		w1.type(_x, "x1");
		w1.commit(_x);

		assertEquals("x1", name(_x));
		assertLastMessage(MESSAGE.fill("x"));
	}

	/**
	 * Without a configured message, saving a row names the updated row.
	 */
	public void testDefaultCommitMessage() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));

		w1.click(_x);
		w1.type(_x, "x1");
		w1.commit(_x);

		assertEquals("x1", name(_x));
		assertLastMessage(com.top_logic.layout.form.component.I18NConstants.UPDATED__MODEL.fill("x"));
	}

	/**
	 * The message of saving a new row names it by the entered values.
	 */
	public void testCommitMessageOfNewRow() throws Exception {
		Window w1 = new Window(messageTable());

		TLObject added = w1.add();
		w1.type(added, "added");
		w1.commit(added);

		assertTrue(allItems().stream().anyMatch(item -> "added".equals(name(item))));
		assertLastMessage(MESSAGE.fill("added"));
	}

	/**
	 * Deleting a row is no storing of a row: it keeps the message telling the number of rows.
	 */
	public void testCommitMessageOfDeletion() throws Exception {
		Window w1 = new Window(messageTable());

		w1.interaction(() -> w1.edit().deleteNow(List.of(w1.row(_x))));

		assertFalse(_x.tValid());
		assertLastMessage(com.top_logic.layout.view.I18NConstants.TABLE_ROWS_DELETED__ROWS.fill(1));
	}

	private static void assertLastMessage(ResKey expected) {
		HistoryManager history = kb().getHistoryManager();
		Resources resources = Resources.getInstance(Locale.ENGLISH);
		assertEquals(resources.getString(expected),
			resources.getString(history.getRevision(history.getLastRevision()).getLog()));
	}

	private static void assertFocus(Window window, TLObject stored, String column) throws Exception {
		Map<?, ?> request = focusRequest(window);
		assertNotNull("No focus requested.", request);
		assertEquals(Long.valueOf(window.rowIndex(window.row(stored))), toLong(request.get("index")));
		assertEquals("The row shows its editors.", Boolean.TRUE, request.get("editor"));
		assertEquals(column, request.get("col"));
		assertEquals("The cursor is on the row.", Long.valueOf(window.rowIndex(window.row(stored))),
			toLong(state(window).get("cursorIndex")));
	}

	private static Map<?, ?> focusRequest(Window window) throws Exception {
		return (Map<?, ?>) state(window).get("focusRequest");
	}

	private static Map<?, ?> state(Window window) throws Exception {
		return (Map<?, ?>) JSON.fromString(window._table.getTableControl().stateAsJSON());
	}

	private static Long toLong(Object number) {
		return number == null ? null : Long.valueOf(((Number) number).longValue());
	}

	/**
	 * A row is not saved once an approval rule refuses to modify its object: neither by the command
	 * nor by leaving the row. The row keeps its changes.
	 */
	public void testSaveVetoed() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		w1.click(_x);
		w1.type(_x, "x1");

		// The window has not learned about the change yet.
		rename(_step, LOCKED_STEP);
		TLObject row = w1.row(_x);
		assertVetoed(STEP_IS_LOCKED, () -> w1._table.getSaveRowCommand().executeCommand(w1._context));
		assertVetoed(STEP_IS_LOCKED, () -> w1.edit().leave(row));
		assertEquals("x", name(_x));
		assertTrue(w1.edit().isDirty());
		TestFormLocking.assertLocked(_x);

		rename(_step, "step");
		w1.commit(_x);
		assertEquals("x1", name(_x));
	}

	/**
	 * When an approval rule begins to refuse the modification of the edited row, the row shows the
	 * stored value read-only, its lock is released, and the user is told once what was discarded and
	 * why.
	 */
	public void testInputFollowsVeto() throws Exception {
		Window w1 = displayed(itemTable("SELECTED"));
		w1.click(_x);
		w1.type(_x, "x1");
		assertTrue(w1.isNameEdited(_x));

		rename(_step, LOCKED_STEP);
		w1.interaction(() -> {
			// Learns about the change.
		});
		assertEquals("x", w1.row(_x).tValueByName(NAME));
		assertFalse(w1.isNameEdited(_x));
		assertFalse(w1.edit().isDirty());
		assertFalse(w1._table.getSaveRowCommand().isExecutable());
		assertFalse(w1._table.getDiscardRowCommand().isExecutable());
		TestFormLocking.assertNotLocked(_x);
		assertDiscarded(w1, "x", STEP_IS_LOCKED);

		w1.click(_y);
		assertEquals("x", name(_x));
		assertEquals("Told once.", 1, w1._messages.shown().size());

		rename(_step, "step");
		w1.interaction(() -> {
			// Learns about the change.
		});
		assertTrue("Edited again.", w1.isNameEdited(_y));
		w1.click(_x);
		w1.type(_x, "x2");
		w1.commit(_x);
		assertEquals("x2", name(_x));
		assertEquals(1, w1._messages.shown().size());
	}

	/**
	 * A text rejected in a cell is an input that is discarded like a value.
	 */
	public void testRejectedInputFollowsVeto() throws Exception {
		Window w1 = displayed(itemTable("SELECTED"));
		w1.click(_x);
		w1.reject(_x);
		assertTrue(w1.edit().isDirty());

		rename(_step, LOCKED_STEP);
		w1.interaction(() -> {
			// Learns about the change.
		});
		assertFalse(w1.edit().isDirty());
		TestFormLocking.assertNotLocked(_x);
		assertDiscarded(w1, "x", STEP_IS_LOCKED);
	}

	/**
	 * Without an input, the row becomes read-only without a message.
	 */
	public void testNoMessageWithoutInput() throws Exception {
		Window w1 = displayed(itemTable("SELECTED"));
		w1.click(_x);
		assertTrue(w1.isNameEdited(_x));

		rename(_step, LOCKED_STEP);
		w1.interaction(() -> {
			// Learns about the change.
		});
		assertFalse(w1.isNameEdited(_x));
		assertEquals(List.of(), w1._messages.shown());
	}

	/**
	 * A row saved with a value that makes an approval rule refuse further changes is saved, and
	 * nothing is reported as discarded.
	 */
	public void testSaveFreezingRow() throws Exception {
		Window w1 = displayed(
			table("all(`" + qualified(PROJECT) + "`)", qualified(PROJECT), "SELECTED", "<column attribute='" + NAME + "'/>"));
		w1.click(_project);
		w1.type(_project, FROZEN);
		w1.commit(_project);
		assertEquals(FROZEN, name(_project));
		w1.interaction(() -> {
			// Learns about its own change.
		});
		assertEquals(List.of(), w1._messages.shown());
		assertFalse(w1.isNameEdited(_project));
	}

	/**
	 * The disabled command deleting the selected rows gives the reason of the refusal.
	 */
	public void testReasonOfRefusedDeletion() throws Exception {
		Window w1 = displayed(itemTable("SELECTED"));
		w1._table.setSelectionMode(SelectionMode.MULTI);
		CommandModel command = w1._table.getRemoveSelectedRowsCommand();
		assertFalse(command.isExecutable());
		assertNull("Nothing selected.", command.getTooltip());

		w1.click(_x);
		assertTrue(command.isExecutable());
		assertNull(command.getTooltip());

		rename(_step, LOCKED_STEP);
		w1.interaction(() -> {
			// Learns about the change.
		});
		assertTrue(command.isVisible());
		assertFalse(command.isExecutable());
		assertEquals(STEP_IS_LOCKED, command.getTooltip());
	}

	private Window displayed(AbstractTableElement<?> element) {
		Window result = new Window(element);
		result._table.attach();
		return result;
	}

	private static void assertDiscarded(Window window, String... parts) {
		assertEquals(window._messages.shown().toString(), 1, window._messages.shown().size());
		String message = window._messages.shown().get(0);
		String title = RecordingErrorSink.text(Fragments.message(com.top_logic.layout.view.I18NConstants.INPUT_DISCARDED));
		assertTrue(message, message.startsWith("warning: " + title));
		for (String part : parts) {
			assertTrue(message, message.contains(part));
		}
	}

	/**
	 * A row whose mandatory value is missing cannot be left and keeps its lock.
	 */
	public void testInvalidRowIsNotLeft() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));

		w1.click(_x);
		w1.type(_x, null);
		try {
			w1.click(_y);
			fail("A row with errors must not be left.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertTrue(w1.edit().isDirty());
		TestFormLocking.assertLocked(_x);
		assertEquals("x", name(_x));
	}

	/**
	 * An input that was rejected is an input in the row like a value: the row is locked and cannot
	 * be left or saved, until the input is corrected or discarded.
	 */
	public void testRejectedInputIsNotLeft() throws Exception {
		Window w1 = new Window(itemTable("ALL"));

		w1.click(_x);
		w1.reject(_x);
		TestFormLocking.assertLocked(_x);
		assertTrue(w1.edit().isDirty());
		for (Runnable leave : List.<Runnable> of(() -> w1.click(_y), () -> w1.commit(_x))) {
			try {
				leave.run();
				fail("A row with a rejected input must not be left.");
			} catch (TopLogicException ex) {
				// Expected.
			}
			TestFormLocking.assertLocked(_x);
			assertNotNull(((AbstractFieldModel) w1.nameCell(w1.row(_x))).getInputError());
		}

		w1.discard(_x);
		TestFormLocking.assertNotLocked(_x);
		assertFalse(w1.edit().isDirty());
		assertNull(((AbstractFieldModel) w1.nameCell(w1.row(_x))).getInputError());
	}

	/**
	 * The input of a cell names the objects it holds by the name entered for them in another row,
	 * also without a form.
	 */
	public void testLabelsFollowOtherRow() throws Exception {
		TLObject category;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			category = named(CATEGORY, "crimson");
			_project.tUpdateByName(CATEGORIES, Set.of(category));
			tx.commit();
		}
		String types = qualified(PROJECT) + "," + qualified(CATEGORY);
		Window w1 = new Window(table("all(`" + qualified(PROJECT) + "`).union(all(`" + qualified(CATEGORY) + "`))",
			types, "ALL", "<column attribute='" + NAME + "'/><column attribute='" + CATEGORIES + "'/>"));
		ReactControl categories = w1.cellControl(_project, CATEGORIES);
		categories.attach();
		assertTrue(categories.stateAsJSON().contains("crimson"));

		w1.type(category, "azure");
		assertTrue(categories.stateAsJSON(), categories.stateAsJSON().contains("azure"));
		assertFalse(categories.stateAsJSON().contains("crimson"));
		w1.discard(category);
	}

	/**
	 * Escape discards the changes of the row and releases the lock.
	 */
	public void testEscapeDiscards() throws Exception {
		Window w1 = new Window(itemTable("ALL"));

		w1.click(_x);
		w1.type(_x, "x1");
		w1.discard(_x);

		assertEquals("x", name(_x));
		TestFormLocking.assertNotLocked(_x);
		assertFalse(w1.edit().isDirty());
		assertEquals("The row shows the stored value.", "x", w1.row(_x).tValueByName(NAME));
	}

	/**
	 * The command discarding the row discards its changes and releases the lock; the command
	 * saving the row saves it.
	 */
	public void testRowCommands() throws Exception {
		Window w1 = new Window(itemTable("ALL"));
		assertFalse(w1._table.getSaveRowCommand().isExecutable());

		w1.click(_x);
		w1.type(_x, "x1");
		assertTrue(w1._table.getSaveRowCommand().isExecutable());
		assertTrue(w1._table.getDiscardRowCommand().isExecutable());
		w1.interaction(() -> w1._table.getDiscardRowCommand().executeCommand(w1._context));
		assertEquals("x", name(_x));
		TestFormLocking.assertNotLocked(_x);

		w1.click(_x);
		w1.type(_x, "x2");
		w1.interaction(() -> w1._table.getSaveRowCommand().executeCommand(w1._context));
		assertEquals("x2", name(_x));
		TestFormLocking.assertNotLocked(_x);
	}

	/**
	 * Leaving the row saves it in a transaction of its own, which is committed at once.
	 */
	public void testLeavingSavesInOwnTransaction() throws Exception {
		Window w1 = new Window(itemTable("ALL"));
		long before = HistoryUtils.getLastRevision().getCommitNumber();

		w1.click(_x);
		w1.type(_x, "x1");
		assertEquals("Nothing is stored while typing.", before, HistoryUtils.getLastRevision().getCommitNumber());
		w1.click(_y);

		assertEquals("x1", name(_x));
		assertEquals("One commit for the row.", before + 1, HistoryUtils.getLastRevision().getCommitNumber());
		TestFormLocking.assertNotLocked(_x);
	}

	/**
	 * Deleting a row asks first, then deletes the row at once and holds no lock afterwards.
	 */
	public void testDeleteAfterConfirmation() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));

		w1.interaction(() -> w1._table.removeRow(w1.row(_x)));
		assertTrue("Nothing is deleted before the user confirms.", _x.tValid());
		assertEquals(1, w1._dialogs._open.size());

		// The second button of the question confirms.
		w1.interaction(() -> dialogActions(w1._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));
		assertFalse(_x.tValid());
		assertTrue(locksOf(_x).isEmpty());
		assertNull(w1._table.session().findRow(_x));
	}

	/**
	 * A row someone else edits is not deleted.
	 */
	public void testDeleteOfLockedRowIsRefused() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		Window w2 = new Window(itemTable("SELECTED"));

		w1.click(_x);
		w1.type(_x, "x1");
		w2.interaction(() -> w2._table.removeRow(w2.row(_x)));
		try {
			w2.interaction(() -> dialogActions(w2._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));
			fail("A locked row must not be deleted.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertTrue(_x.tValid());
	}

	/**
	 * A row the user may write but not delete has no delete button, and its delete is refused
	 * before anything changes.
	 */
	public void testDeleteWithoutDeleteRightIsRefused() throws Exception {
		TLObject report = newPart(_project, REPORTS, REPORT);
		becomeUser(_responsible);
		Window w1 = new Window(table("all(`" + qualified(REPORT) + "`)", qualified(REPORT), "SELECTED",
			"<column attribute='" + NAME + "'/>"));
		TLObject row = w1.row(report);
		assertFalse("A row the user may not delete has no delete button.", w1._table.isRemovable(row));

		w1.click(report);
		w1.type(report, "edited");
		w1.interaction(() -> w1._table.removeRow(row));
		assertRefused(DELETE_PERMISSION_DENIED__OBJECT,
			() -> w1.interaction(() -> dialogActions(w1._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of())));
		assertTrue(report.tValid());
		assertEquals(List.of(report), _project.tValueByName(REPORTS));
		assertSame("The edited row stays as it is.", row, w1.edit().editedRow());
	}

	/**
	 * A user holding the Delete right on a row deletes it.
	 */
	public void testDeleteWithDeleteRight() throws Exception {
		becomeUser(_responsible);
		Window w1 = new Window(table("all(`" + qualified(TASK) + "`)", qualified(TASK), "SELECTED",
			"<column attribute='" + NAME + "'/>"));
		TLObject row = w1.row(_task);
		assertTrue(w1._table.isRemovable(row));

		w1.interaction(() -> w1._table.removeRow(row));
		w1.interaction(() -> dialogActions(w1._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));
		assertFalse(_task.tValid());
	}

	/**
	 * A new row is created only when it is saved; discarding it creates nothing.
	 */
	public void testNewRowCreatedOnSave() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		int count = allItems().size();

		TLObject added = w1.add();
		assertTrue(w1.edit().isDirty());
		w1.type(added, "new");
		assertEquals("Not created before the save.", count, allItems().size());

		w1.commit(added);
		assertEquals(count + 1, allItems().size());
		assertNotNull(w1.rowNamed("new"));

		TLObject discarded = w1.add();
		w1.type(discarded, "discarded");
		w1.discard(discarded);
		assertEquals(count + 1, allItems().size());
		assertNull(w1.rowNamed("discarded"));
	}

	/**
	 * A table with a create type copies a row like it adds one: the edited row is saved first,
	 * the copy holds its values and is stored when it is saved itself.
	 */
	public void testCopyRow() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		int count = allItems().size();
		assertTrue(w1._table.offersRowCopy());
		assertNotNull("The copy is offered in a column of its own.",
			w1._table.getTableControl().getView().column(RowSetTableControl.COLUMN_COPY));

		w1.click(_x);
		w1.type(_x, "x1");
		TLObject[] copy = new TLObject[1];
		w1.interaction(() -> copy[0] = w1._table.copyRow(w1.row(_x)));
		assertNotNull(copy[0]);
		assertEquals("Leaving the edited row saved it.", "x1", name(_x));
		assertEquals("x1", copy[0].tValueByName(NAME));
		assertSame("The copy is the edited row.", copy[0], w1.edit().editedRow());
		assertEquals("Not created before the save.", count, allItems().size());

		w1.type(copy[0], "x1 copy");
		w1.commit(copy[0]);
		assertEquals(count + 1, allItems().size());
		assertEquals("x1", name(_x));
	}

	/**
	 * The parts of a composition of a row are edited in a dialog and saved with the row.
	 */
	public void testCompositionCellSavedWithRow() throws Exception {
		Window w1 = new Window(table("all(`" + qualified(STEP) + "`)", qualified(STEP), "SELECTED",
			"<column attribute='" + NAME + "'/><column attribute='" + ITEMS + "'/>"));

		w1.click(_step);
		ReactControl cell = w1.cellControl(_step, ITEMS);
		w1.interaction(() -> buttons(cell).get(0).executeCommand(CLICK, Map.of()));
		assertEquals("The dialog of the parts is open.", 1, w1._dialogs._open.size());
		RowSetEditSession parts = single(descendants(w1._dialogs._open.peek(), RowSetTableControl.class)).session();
		w1.interaction(() -> parts.addRow(row -> row.tUpdateByName(NAME, "part")));
		// OK of the dialog.
		w1.interaction(() -> dialogActions(w1._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));

		assertTrue("The row holds the changed parts.", w1.edit().isDirty());
		TestFormLocking.assertLocked(_step);
		assertEquals(3, ((List<?>) _step.tValueByName(ITEMS)).size());

		w1.commit(_step);
		List<?> stored = (List<?>) _step.tValueByName(ITEMS);
		assertEquals(4, stored.size());
		assertEquals("part", ((TLObject) stored.get(3)).tValueByName(NAME));
		TestFormLocking.assertNotLocked(_step);
	}

	/**
	 * The rows follow a change of an input, once no row holds unsaved changes.
	 */
	public void testRowsFollowInput() throws Exception {
		TLObject other;
		TLObject w;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			other = named(STEP, "other");
			w = named(ITEM, "w");
			other.tUpdateByName(ITEMS, List.of(w));
			_project.tUpdateByName(STEPS, List.of(_step, other));
			tx.commit();
		}
		DefaultViewChannel step = new DefaultViewChannel(STEP_CHANNEL);
		step.set(_step);
		Window w1 = new Window(table("$" + STEP_CHANNEL + ".get(`" + qualified(STEP) + "#" + ITEMS + "`)",
			qualified(ITEM), "SELECTED", "<column attribute='" + NAME + "'/>", STEP_CHANNEL), step);
		w1._table.attach();
		assertEquals(3, w1._table.session().currentRows().size());

		w1.click(_x);
		w1.type(_x, "x1");
		w1.interaction(() -> step.set(other));
		assertNotNull("The edited rows stay while a row holds unsaved changes.", w1._table.session().findRow(_x));

		w1.commit(_x);
		assertEquals("x1", name(_x));
		assertEquals(1, w1._table.session().currentRows().size());
		assertNotNull(w1._table.session().findRow(w));
	}

	/**
	 * A row created in another window is shown, once no row holds unsaved changes.
	 */
	public void testRowsFollowModel() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		w1._table.attach();
		Window w2 = new Window(itemTable("SELECTED"));

		TLObject added = w2.add();
		w2.type(added, "created");
		w2.commit(added);
		assertNotNull(w2.rowNamed("created"));
		w1.interaction(() -> {
			// The next interaction of the window delivers the change.
		});
		assertNotNull("The rows follow the model.", w1.rowNamed("created"));

		w1.click(_x);
		w1.type(_x, "x1");
		TLObject second = w2.add();
		w2.type(second, "second");
		w2.commit(second);
		w1.interaction(() -> {
			// The next interaction of the window delivers the change.
		});
		assertNull("The rows stay while a row holds unsaved changes.", w1.rowNamed("second"));

		w1.commit(_x);
		assertNotNull(w1.rowNamed("second"));
	}

	/**
	 * A tree table without a form edits its rows one by one as well.
	 */
	public void testTreeTable() throws Exception {
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_project);
		Window w1 = new Window(treeTable(), project);
		Window w2 = new Window(treeTable(), project);

		w1.click(_x);
		w1.type(_x, "x1");
		TestFormLocking.assertLocked(_x);

		w2.click(_x);
		assertTrue(w2.isReadOnly(_x));

		w1.commit(_x);
		assertEquals("x1", name(_x));
		TestFormLocking.assertNotLocked(_x);
		assertNotNull("The tree is shown again after the save.", w1.row(_x));
	}

	/**
	 * A displayed tree table reads its rows anew once after a row was saved, and once when it is
	 * displayed again and catches up with what changed meanwhile.
	 */
	public void testDisplayedTreeTable() throws Exception {
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_project);
		Window w1 = new Window(treeTable(), project);
		w1._table.attach();

		w1.click(_x);
		w1.type(_x, "x1");
		w1.commit(_x);
		assertEquals("x1", name(_x));
		assertNotNull("The tree is shown again after the save.", w1.row(_x));
		w1.nextRequest();

		w1.interaction(() -> w1._table.detach());
		delete(_y);
		w1.interaction(() -> w1._table.attach());
		assertNull("Deleted while the table was not displayed.", w1._table.session().findRow(_y));
		assertNotNull(w1.row(_z));

		w1.click(_z);
		w1.type(_z, "z1");
		w1.commit(_z);
		assertEquals("The table follows the edit again.", "z1", name(_z));
		delete(_x);
		w1.nextRequest();
		assertNull("The table follows the model.", w1._table.session().findRow(_x));
	}

	/**
	 * The selection channel holds the stored object of the selected row: when it is selected, while
	 * it holds unsaved changes, and after they were saved or discarded.
	 */
	public void testSelectionHoldsStoredObject() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(selectionTable("single"), selection);

		w1.click(_x);
		assertSame(_x, selection.get());

		w1.type(_x, "x1");
		assertSame(_x, selection.get());
		w1.commit(_x);
		assertSame("Saved.", _x, selection.get());
		assertEquals("x1", name((TLObject) selection.get()));

		w1.type(_x, "x2");
		w1.discard(_x);
		assertSame("Discarded.", _x, selection.get());
		assertEquals("x1", name((TLObject) selection.get()));
		assertSelected(w1, w1.row(_x));

		w1.type(_x, "x3");
		w1.click(_y);
		assertSame("Left.", _y, selection.get());
		assertEquals("x3", name(_x));
	}

	/**
	 * A new row is selected in the table only, until it is saved: then the channel holds its stored
	 * object.
	 */
	public void testNewRowOnChannelOnceSaved() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(selectionTable("single"), selection);

		w1.click(_x);
		TLObject added = w1.add();
		assertNull("Not stored yet.", selection.get());
		assertSelected(w1, added);

		w1.type(added, "added");
		assertNull(selection.get());
		assertSelected(w1, added);

		w1.commit(added);
		TLObject stored = storedItem("added");
		assertSame(stored, selection.get());
		assertSelected(w1, w1.row(stored));
	}

	/**
	 * A new row added while the channel is empty stays selected as well, and leaves nothing on the
	 * channel when it is discarded.
	 */
	public void testDiscardedNewRowLeavesNoSelection() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(selectionTable("single"), selection);

		TLObject added = w1.add();
		assertNull(selection.get());
		assertSelected(w1, added);

		w1.type(added, "added");
		w1.discard(added);
		assertNull(selection.get());
		assertSelected(w1);
	}

	/**
	 * Of several selected rows, the channel names the stored ones; the new row joins them when it
	 * is saved.
	 */
	public void testNewRowAmongSeveral() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(selectionTable("multi"), selection);
		TableViewControl<TLObject> control = w1._table.getTableControl();

		TLObject added = w1.add();
		w1.interaction(() -> control.selectRows(List.of(w1.row(_x), added)));
		assertSame("One stored object is no set.", _x, selection.get());
		assertSelected(w1, w1.row(_x), added);

		w1.interaction(() -> control.selectRows(List.of(w1.row(_x), w1.row(_y), added)));
		assertStored(selection.get(), _x, _y);
		assertSelected(w1, w1.row(_x), w1.row(_y), added);

		w1.type(added, "added");
		w1.commit(added);
		TLObject stored = storedItem("added");
		assertStored(selection.get(), _x, _y, stored);
		assertSelected(w1, w1.row(_x), w1.row(_y), w1.row(stored));
	}

	/**
	 * A stored object another writer puts on the channel selects its row, and so does a buffer of
	 * it; clearing the channel clears the selection.
	 */
	public void testChannelSelectsRow() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(selectionTable("single"), selection);

		w1.interaction(() -> selection.set(_y));
		assertSelected(w1, w1.row(_y));
		assertSame(_y, selection.get());

		w1.interaction(() -> selection.set(null));
		assertSelected(w1);

		w1.interaction(() -> selection.set(new TLObjectOverlay(_z)));
		assertSelected(w1, w1.row(_z));
	}

	/**
	 * Clearing the channel while a new row is selected along with a stored one clears the whole
	 * selection.
	 */
	public void testClearedChannelDropsStoredAndNewRow() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(selectionTable("multi"), selection);
		TLObject added = w1.add();
		w1.interaction(() -> w1._table.getTableControl().selectRows(List.of(w1.row(_x), added)));

		w1.interaction(() -> selection.set(null));
		assertSelected(w1);
	}

	/**
	 * The displayed rows are on their channel as the stored objects; a new row joins them when it is
	 * saved, not before.
	 */
	public void testDisplayedRows() throws Exception {
		DefaultViewChannel displayed = new DefaultViewChannel(DISPLAYED_CHANNEL);
		Window w1 = new Window(table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), "SELECTED",
			"<column attribute='" + NAME + "'/>", null, null, " displayed-rows='" + DISPLAYED_CHANNEL + "'"),
			displayed);
		assertDisplayed(displayed, _x, _y, _z);

		w1.click(_x);
		w1.type(_x, "x1");
		w1.commit(_x);
		assertDisplayed(displayed, _x, _y, _z);

		TLObject added = w1.add();
		assertTrue(w1.rowIndex(added) >= 0);
		assertDisplayed(displayed, _x, _y, _z);
		w1.type(added, "added");
		assertDisplayed(displayed, _x, _y, _z);

		w1.commit(added);
		assertDisplayed(displayed, _x, _y, _z, storedItem("added"));
	}

	/**
	 * Deleting a row takes it out of the displayed rows, and out of the selection when it was
	 * selected.
	 */
	public void testDeletedRowLeavesChannels() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		DefaultViewChannel displayed = new DefaultViewChannel(DISPLAYED_CHANNEL);
		Window w1 = new Window(table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), "SELECTED",
			"<column attribute='" + NAME + "'/>", null, null,
			" selection='" + SELECTION_CHANNEL + "' displayed-rows='" + DISPLAYED_CHANNEL + "'"),
			selection, displayed);
		w1.click(_y);

		w1.interaction(() -> w1._table.removeRow(w1.row(_x)));
		w1.interaction(() -> dialogActions(w1._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));
		assertSame("Another row was deleted.", _y, selection.get());
		assertDisplayed(displayed, _y, _z);

		w1.interaction(() -> w1._table.removeRow(w1.row(_y)));
		w1.interaction(() -> dialogActions(w1._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));
		assertNull(selection.get());
		assertSelected(w1);
		assertDisplayed(displayed, _z);
	}

	/**
	 * A command deleting a selected object leaves the rest of the selection; one that clears the
	 * channel as well leaves nothing selected.
	 */
	public void testObjectDeletedByCommand() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(selectionTable("multi"), selection);
		w1._table.attach();
		selection.attach(w1._scope);
		try {
			w1.interaction(() -> w1._table.getTableControl()
				.selectRows(List.of(w1.row(_x), w1.row(_y), w1.row(_z))));

			w1.interaction(() -> delete(_x));
			w1.nextRequest();
			assertStored(selection.get(), _y, _z);
			assertSelected(w1, w1.row(_y), w1.row(_z));

			w1.interaction(() -> {
				delete(_y);
				selection.set(null);
			});
			w1.nextRequest();
			assertNull(selection.get());
			assertSelected(w1);
		} finally {
			selection.detach();
		}
	}

	/**
	 * In a tree, the node above a deleted object takes over the selection, unless the command
	 * deleting the object clears the channel as well.
	 */
	public void testTreeObjectDeletedByCommand() throws Exception {
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_project);
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(treeTable(" selection='" + SELECTION_CHANNEL + "'"), project, selection);
		w1._table.attach();
		selection.attach(w1._scope);
		try {
			w1.click(_x);
			assertSame(_x, selection.get());
			w1.interaction(() -> delete(_x));
			w1.nextRequest();
			assertSame("The step takes over the selection.", _step, selection.get());

			w1.click(_y);
			assertSame(_y, selection.get());
			w1.interaction(() -> {
				delete(_y);
				selection.set(null);
			});
			w1.nextRequest();
			assertNull(selection.get());
			assertSelected(w1);
		} finally {
			selection.detach();
		}
	}

	/**
	 * Asserts that the given channel holds a list of exactly the given objects, these instances, in
	 * any order: the order of the rows is that of the query.
	 */
	private static void assertDisplayed(DefaultViewChannel channel, TLObject... objects) {
		List<?> displayed = (List<?>) channel.get();
		assertEquals(objects.length, displayed.size());
		assertInstances(Set.copyOf(displayed), objects);
	}

	/** The stored item with the given name. */
	private static TLObject storedItem(String name) {
		return allItems().stream().filter(item -> name.equals(name(item))).findFirst().orElseThrow();
	}

	/** Asserts that exactly the given row objects are selected: these instances. */
	private static void assertSelected(Window window, TLObject... rows) {
		assertInstances(window._table.getTableControl().getSelectedKeys(), rows);
	}

	/** Asserts that the given channel value is a set of exactly the given objects: these instances. */
	private static void assertStored(Object value, TLObject... objects) {
		assertTrue("Not a set: " + value, value instanceof Set<?>);
		assertInstances((Set<?>) value, objects);
	}

	private static void assertInstances(Set<?> actual, TLObject... expected) {
		assertEquals(expected.length, actual.size());
		for (TLObject object : expected) {
			assertTrue("Missing: " + object, actual.stream().anyMatch(element -> element == object));
		}
	}

	/**
	 * A tree table without a form over the steps and items of the project, opened to the items.
	 */
	private static TreeTableElement treeTable() throws ConfigurationException {
		return treeTable("");
	}

	/** A {@link #treeTable()} with the given further XML attributes. */
	private static TreeTableElement treeTable(String attributes) throws ConfigurationException {
		String xml = "<" + TREE_TABLE + " " + TreeStructureConfig.INITIAL_EXPANSION_DEPTH + "='2'"
			+ " inputs='" + PROJECT_CHANNEL + "' root='$" + PROJECT_CHANNEL + "'"
			+ " types='" + qualified(STEP) + "," + qualified(ITEM) + "' row-edit='SELECTED'" + attributes + ">"
			+ "<children>if($node.instanceOf(`" + qualified(PROJECT) + "`), $node.get(`" + qualified(PROJECT) + "#"
			+ STEPS + "`), if($node.instanceOf(`" + qualified(STEP) + "`), $node.get(`" + qualified(STEP) + "#"
			+ ITEMS + "`), []))</children>"
			+ "<columns><column attribute='" + NAME + "'/></columns>"
			+ "</" + TREE_TABLE + ">";
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestRowByRowEdit.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(TREE_TABLE,
			TypedConfiguration.getConfigurationDescriptor(TreeTableElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		TreeTableElement element = (TreeTableElement) context.getInstance((TreeTableElement.Config) reader.read());
		context.checkErrors();
		return element;
	}

	private List<LockInfo> locksOf(TLObject object) {
		List<LockInfo> result = new ArrayList<>();
		for (LockInfo info : TokenService.getInstance().getAllLocks()) {
			for (Token token : info.getTokens()) {
				if (object.equals(token.getObject())) {
					result.add(info);
				}
			}
		}
		return result;
	}

	private static String name(TLObject object) {
		return (String) object.tValueByName(NAME);
	}

	private static TLObject named(String type, String name) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(type));
		result.tUpdateByName(NAME, name);
		return result;
	}

	private static List<TLObject> allItems() {
		return MetaElementUtil.getAllInstancesOf(type(ITEM), TLObject.class);
	}

	/**
	 * A table without a form over all items, editing their names, creating and deleting items.
	 */
	private TableElement itemTable(String policy) throws ConfigurationException {
		return table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), policy,
			"<column attribute='" + NAME + "'/>");
	}

	/** An {@link #itemTable(String)} with a selection channel. */
	private static TableElement selectionTable(String selectionMode) throws ConfigurationException {
		return table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), "SELECTED",
			"<column attribute='" + NAME + "'/>", null, null,
			" selection='" + SELECTION_CHANNEL + "' selection-mode='" + selectionMode + "'");
	}

	private static TableElement table(String rows, String type, String policy, String columns)
			throws ConfigurationException {
		return table(rows, type, policy, columns, null);
	}

	/** An {@link #itemTable(String)} with a commit message of its own. */
	private static TableElement messageTable() throws ConfigurationException {
		return table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), "SELECTED",
			"<column attribute='" + NAME + "'/>", null, MESSAGE);
	}

	private static TableElement table(String rows, String type, String policy, String columns, String input)
			throws ConfigurationException {
		return table(rows, type, policy, columns, input, null);
	}

	private static TableElement table(String rows, String type, String policy, String columns, String input,
			ResKey1 commitMessage) throws ConfigurationException {
		return table(rows, type, policy, columns, input, commitMessage, "");
	}

	private static TableElement table(String rows, String type, String policy, String columns, String input,
			ResKey1 commitMessage, String attributes) throws ConfigurationException {
		String xml = "<table" + attributes
			+ (commitMessage == null ? ""
				: " " + WithCommitMessage.COMMIT_MESSAGE + "='" + commitMessage.getKey() + "'")
			+ (input == null ? "" : " inputs='" + input + "'") + " rows='" + rows + "'"
			+ " types='" + type + "' observed-types='" + type + "' row-edit='" + policy + "'"
			+ (type.contains(",") ? "" : " create-type='" + type + "'") + " on-remove='DELETE'>"
			+ "<columns>" + columns + "</columns></table>";
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestRowByRowEdit.class);
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(TABLE, descriptor));
		reader.setSource(CharacterContents.newContent(xml));
		TableElement.Config config = (TableElement.Config) reader.read();
		TableElement element = (TableElement) context.getInstance(config);
		context.checkErrors();
		return element;
	}

	/**
	 * A window displaying a table, with its own locks and messages.
	 */
	private final class Window {

		final RecordingErrorSink _messages = new RecordingErrorSink();

		final RecordingDialogManager _dialogs = new RecordingDialogManager();

		/** Delivers the changes committed to the knowledge base to this window. */
		final GlobalModelEventForwarder _scope = GlobalModelEventForwarder.createForWindow();

		final ViewContext _context;

		final RowSetTableControl _table;

		Window(AbstractTableElement<?> element, DefaultViewChannel... channels) {
			SSEUpdateQueue queue = new SSEUpdateQueue();
			queue.setDialogManager(_dialogs);
			ReactContext react = new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")) {
				@Override
				public ModelScope getModelScope() {
					return _scope;
				}
			};
			_context = new DefaultViewContext(react).withErrorSink(_messages);
			for (DefaultViewChannel channel : channels) {
				_context.registerChannel(channel.getName(), channel);
			}
			_table = (RowSetTableControl) element.createControl(_context);
			_controls.add(_table);
		}

		RowByRowEdit edit() {
			return _table.getRowEdit();
		}

		void interaction(Runnable action) {
			DeliveryScope.enter();
			try {
				// As at the beginning of each request of the window.
				_scope.synthesizeModelEvents();
				action.run();
			} finally {
				DeliveryScope.exit();
			}
		}

		/** Begins another request, which delivers the changes the one before committed. */
		void nextRequest() {
			interaction(() -> {
				// Nothing but the delivery.
			});
		}

		/** The row of the table editing the given stored object. */
		TLObject row(TLObject stored) {
			TLObject result = _table.session().findRow(stored);
			assertNotNull("No row of " + stored, result);
			return result;
		}

		TLObject rowNamed(String name) {
			for (TLObject row : _table.session().currentRows()) {
				if (name.equals(row.tValueByName(NAME))) {
					return row;
				}
			}
			return null;
		}

		boolean isReadOnly(TLObject stored) {
			return edit().isReadOnly(row(stored));
		}

		/** Selects the row of the given stored object as the user's click does. */
		void click(TLObject stored) {
			select(row(stored));
		}

		void select(TLObject rowObject) {
			TableViewControl<TLObject> control = _table.getTableControl();
			String rowId = rowId(rowObject);
			interaction(() -> control.executeClientCommand(TableViewControl.CMD_SELECT, Map.of(
				SelectRowArguments.ROW_ID, rowId,
				SelectRowArguments.CTRL_KEY, Boolean.FALSE,
				SelectRowArguments.SHIFT_KEY, Boolean.FALSE)));
		}

		/** Enters the given name in the name cell of the given row (a stored object or a new row). */
		void type(TLObject rowOrStored, Object value) {
			TLObject rowObject = rowOf(rowOrStored);
			FieldModel cell = nameCell(rowObject);
			interaction(() -> cell.setValue(value));
		}

		/** Enters something in the name cell of the given row that its input does not accept. */
		void reject(TLObject rowOrStored) {
			AbstractFieldModel cell = (AbstractFieldModel) nameCell(rowOf(rowOrStored));
			interaction(() -> cell.setError(REJECTED));
		}

		/** Presses Enter in an editor of the given row. */
		void commit(TLObject rowOrStored) {
			TableViewControl<TLObject> control = _table.getTableControl();
			String rowId = rowId(rowOf(rowOrStored));
			interaction(() -> control.executeClientCommand(TableViewControl.CMD_COMMIT_ROW,
				Map.of(CommitRowArguments.ROW_ID, rowId, CommitRowArguments.COLUMN, NAME)));
		}

		/** Presses Escape in an editor of the given row. */
		void discard(TLObject rowOrStored) {
			TableViewControl<TLObject> control = _table.getTableControl();
			String rowId = rowId(rowOf(rowOrStored));
			interaction(() -> control.executeClientCommand(TableViewControl.CMD_DISCARD_ROW,
				Map.of(DiscardRowArguments.ROW_ID, rowId, DiscardRowArguments.COLUMN, NAME)));
		}

		TLObject add() {
			TLObject[] result = new TLObject[1];
			interaction(() -> result[0] = _table.addRow());
			assertNotNull(result[0]);
			return result[0];
		}

		private TLObject rowOf(TLObject rowOrStored) {
			if (rowOrStored instanceof TLObjectOverlay || rowOrStored.tTransient()) {
				return rowOrStored;
			}
			return row(rowOrStored);
		}

		int rowIndex(TLObject rowObject) {
			TableView<TLObject> view = _table.getTableControl().getView();
			List<Row<TLObject>> rows = view.rows(0, view.rowCount());
			for (int n = 0; n < rows.size(); n++) {
				if (rows.get(n).data() == rowObject) {
					return n;
				}
			}
			throw new AssertionError("No row " + rowObject);
		}

		private String rowId(TLObject rowObject) {
			TableViewControl<TLObject> control = _table.getTableControl();
			TableView<TLObject> view = control.getView();
			List<Row<TLObject>> rows = view.rows(0, view.rowCount());
			for (int n = 0; n < rows.size(); n++) {
				if (rows.get(n).data() == rowObject) {
					return control.rowIdAt(n);
				}
			}
			throw new AssertionError("No row " + rowObject);
		}

		/** The model of the name cell of the given row, built as displaying the cell builds it. */
		FieldModel nameCell(TLObject rowObject) {
			cellControl(rowObject, NAME);
			CompositionRowModel rowModel = _table.session().findRowModel(rowObject);
			BoundFieldModel result = rowModel.getColumnModel(NAME);
			assertNotNull("The name cell is not edited: " + rowObject, result);
			return result;
		}

		/** Whether the name cell of the given row shows an editor. */
		boolean isNameEdited(TLObject stored) {
			TLObject rowObject = row(stored);
			cellControl(rowObject, NAME);
			return _table.session().findRowModel(rowObject).getColumnModel(NAME) != null;
		}

		/** The control of the given cell, built as displaying the cell builds it. */
		ReactControl cellControl(TLObject rowOrStored, String column) {
			TLObject rowObject = rowOf(rowOrStored);
			TableView<TLObject> view = _table.getTableControl().getView();
			for (Row<TLObject> row : view.rows(0, view.rowCount())) {
				if (row.data() == rowObject) {
					CellContent cell = view.cell(row, column);
					if (cell instanceof CellContent.Raw raw && raw.payload() instanceof CellControlFactory factory) {
						ReactControl result = factory.create(_context);
						_controls.add(result);
						return result;
					}
					return null;
				}
			}
			throw new AssertionError("No row " + rowObject);
		}
	}

	/**
	 * The buttons of the given dialog itself, without the ones of a table it displays.
	 */
	private static List<ReactButtonControl> dialogActions(ReactControl dialog) {
		List<ReactButtonControl> result = new ArrayList<>();
		collectActions(dialog, result);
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

	private static List<ReactButtonControl> buttons(ReactControl root) {
		return descendants(root, ReactButtonControl.class);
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

	private static <T> T single(List<T> list) {
		assertEquals(1, list.size());
		return list.get(0);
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
	 * The test suite, starting the services building the columns of a table and their cells.
	 */
	public static Test suite() {
		return suiteWith(TestRowByRowEdit.class, LockService.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}