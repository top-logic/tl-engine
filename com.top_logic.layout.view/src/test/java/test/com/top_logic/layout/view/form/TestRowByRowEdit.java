/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import static com.top_logic.model.security.I18NConstants.DELETE_PERMISSION_DENIED__OBJECT;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.layout.view.ViewMessages;
import com.top_logic.base.locking.Lock;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.base.locking.token.LockInfo;
import com.top_logic.base.locking.token.Token;
import com.top_logic.base.locking.token.TokenService;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.thread.ThreadContextManager;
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
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.CommitRowArguments;
import com.top_logic.layout.react.control.table.DiscardRowArguments;
import com.top_logic.layout.react.control.table.SelectRowArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.element.AbstractTableElement;
import com.top_logic.layout.view.element.AdaptiveDetailElement;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeStructureConfig;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.CompositionRowModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowByRowEdit;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.ObjectFieldsControl;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.element.model.copy.CopyOperation;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.CellContent;
import com.top_logic.table.Row;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.TableView;
import com.top_logic.tool.execution.ExecutableState;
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

	/** The channel holding the rows of a {@link #channelWindow(String)}. */
	private static final String ROWS_CHANNEL = "rows";

	/** The channel the cells of a {@link #channelWindow(String)} read. */
	private static final String CELL_CHANNEL = "cells";

	/** The channel holding the search term of a {@link #channelWindow(String)}. */
	private static final String TERM_CHANNEL = "term";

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

	/** Name of the type whose {@link #NAME} is unique among all its instances. */
	private static final String TAG = "Tag";

	private static final String SPEC = "Spec";

	/** Name of the {@link #PROJECT} reference to deliverables, no composition. */
	private static final String REVIEWED_DELIVERABLES = "reviewedDeliverables";

	/** Name of the {@link #STEP} composition holding a single {@link #ITEM}. */
	private static final String MAIN_ITEM = "mainItem";

	private static final String NOTE = "note";

	/** Name of an attribute of a {@link #STEP} only a super-user may write. */
	private static final String SECRET = "secret";

	/** Lets an insert function write the {@link #NOTE} of the parent. */
	private static final String WRITE_NOTE = "$parent.set(`" + qualified(STEP) + "#" + NOTE + "`, 'noted')";

	/** The error of an input the control of a field rejects. */
	private static final ResKey REJECTED =
		com.top_logic.layout.react.I18NConstants.ERROR_COMMAND_FAILED;

	private TLObject _step;

	private TLObject _x;

	private TLObject _y;

	private TLObject _z;

	private TLObject _a;

	private TLObject _b;

	private TLObject _c;

	private AssertNoErrorLogListener _log;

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
		_a = newTag("a");
		_b = newTag("b");
		_c = newTag("c");
		// What fails after an interaction is logged only.
		_log = new AssertNoErrorLogListener(false);
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		try {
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
		} finally {
			super.tearDown();
		}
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
		assertEquals("Nothing selected.",
			Resources.getInstance().getString(ExecutableState.NO_EXEC_NO_MODEL.getI18NReasonKey()),
			command.getTooltip());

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

		w1.interaction(() -> w1._table.getTableControl().selectRows(List.of(w1.row(_x), w1.row(_y))));
		assertTrue("Among several rows, the refused one is named: " + command.getTooltip(),
			command.getTooltip().endsWith(": " + STEP_IS_LOCKED));

		w1._table.setRowEditable(row -> false);
		assertFalse(command.isExecutable());
		assertTrue("A row the table does not let the user edit: " + command.getTooltip(), command.getTooltip()
			.endsWith(": " + Resources.getInstance()
				.getString(com.top_logic.layout.view.I18NConstants.ERROR_ROW_NOT_EDITABLE)));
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
		// Locked while the user is asked.
		w2.interaction(() -> w2._table.removeRow(w2.row(_x)));
		w1.type(_x, "x1");
		try {
			w2.interaction(() -> dialogActions(w2._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));
			fail("A locked row must not be deleted.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertTrue(_x.tValid());

		// Locked before: refused without a question.
		w2._dialogs._open.clear();
		try {
			w2.interaction(() -> w2._table.removeRow(w2.row(_x)));
			fail("A locked row must not be deleted.");
		} catch (TopLogicException ex) {
			assertEquals(TestFormLocking.lockConflict(_x).getErrorKey(), ex.getErrorKey());
		}
		assertTrue(w2._dialogs._open.isEmpty());

		w1.interaction(() -> w1._table.removeRow(w1.row(_x)));
		assertEquals("The own lock on the edited row does not matter.", 1, w1._dialogs._open.size());
	}

	/** Of several rows to delete, the refusal names the one someone else edits. */
	public void testDeleteOfSeveralRowsNamesLockedOne() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		Window w2 = new Window(itemTable("SELECTED"));

		w1.click(_y);
		w2.interaction(() -> w2._table.removeRows(List.of(w2.row(_x), w2.row(_y))));
		w1.type(_y, "y1");
		// Locked while the user is asked, and before.
		for (Runnable delete : List.<Runnable> of(
			() -> dialogActions(w2._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()),
			() -> w2._table.removeRows(List.of(w2.row(_x), w2.row(_y))))) {
			try {
				w2.interaction(delete::run);
				fail("A locked row must not be deleted.");
			} catch (TopLogicException ex) {
				assertEquals(ViewMessages.namingObject(TestFormLocking.lockConflict(_y), _y).getErrorKey(),
					ex.getErrorKey());
			}
			assertTrue(_x.tValid());
			TestFormLocking.assertNotLocked(_x);
		}
	}

	/**
	 * The lock of an object changed with a new row expires, and someone else locks the object: saving
	 * the row is refused with a message naming the object, and the row stays.
	 */
	public void testExpiredLockOfChangedObjectNamed() throws Exception {
		Window w1 = new Window(tableInitializingContainer(NOTE), stepChannel(_step));
		TLObject added = w1.add();
		TestFormLocking.assertLocked(_step);
		TokenService tokens = TokenService.getInstance();
		tokens.release(tokens.getConflictingLock(
			LockService.getInstance().createLock(Token.DEFAULT_OPERATION, _step).getTokens()).getTokens());
		Lock foreign = LockService.getInstance().createLock(Token.DEFAULT_OPERATION, _step);
		foreign.lock();
		try {
			w1.interaction(() -> w1.edit().saveEditedRow());
			fail("Someone else has locked the container.");
		} catch (TopLogicException ex) {
			assertEquals(ViewMessages.namingObject(TestFormLocking.lockConflict(_step), _step).getErrorKey(),
				ex.getErrorKey());
		}
		assertSame(added, w1.edit().editedRow());
		foreign.unlock();
		w1.commit(added);
		assertEquals(4, names(_step, ITEMS).size());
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
		assertFalse("Nothing entered yet.", w1.edit().isDirty());
		w1.type(added, "new");
		assertTrue(w1.edit().isDirty());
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
	 * A row deleted elsewhere is not copied, neither before nor after an input was made in it, and
	 * the other rows still are.
	 */
	public void testCopyDeletedRow() throws Exception {
		for (boolean inForm : new boolean[] { false, true }) {
			for (boolean changed : new boolean[] { false, true }) {
				String message = (inForm ? "in a form" : "row by row") + (changed ? ", changed" : "");
				TLObject deleted = newTag("deleted");
				TLObject kept = newTag("kept");
				TableElement table = tagTable(inForm ? "ALL" : "SELECTED");
				Window w1 = inForm ? new Window(_project, context -> (RowSetTableControl) table.createControl(context))
					: new Window(table);
				if (inForm) {
					assertTrue(w1._form.enterEditMode());
				}
				w1.click(deleted);
				if (changed) {
					w1.type(deleted, "changed");
				}
				TLObject row = w1.row(deleted);
				TLObject keptRow = w1.row(kept);
				delete(deleted);

				TLObject[] copy = new TLObject[1];
				w1.interaction(() -> copy[0] = w1._table.copyRow(row));
				assertNull(message, copy[0]);

				w1.interaction(() -> copy[0] = w1._table.copyRow(keptRow));
				assertNotNull(message, copy[0]);
				assertEquals(message, "kept", name(copy[0]));
				// The name of a tag is unique.
				w1.type(copy[0], "copy");
				if (inForm) {
					w1.interaction(w1._form::executeSave);
					assertFalse(message, w1._form.isEditMode());
				} else {
					w1.commit(copy[0]);
				}
				_log.assertNoErrorLogged(message);
				assertEquals(message, changed ? List.of(inputLost()) : List.of(), w1._messages.shown());
				for (TLObject tag : MetaElementUtil.getAllInstancesOf(type(TAG), TLObject.class)) {
					if (Set.of("kept", "copy").contains(name(tag))) {
						delete(tag);
					}
				}
			}
		}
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
	 * Confirming the dialog of a row deleted elsewhere loses the parts changed in it, which is told
	 * once, also when the row was edited before.
	 */
	public void testCompositionCellOfDeletedRow() throws Exception {
		for (boolean edited : new boolean[] { false, true }) {
			TLObject step = newObject(qualified(STEP), "step");
			Window w1 = new Window(table("all(`" + qualified(STEP) + "`)", qualified(STEP), "SELECTED",
				"<column attribute='" + NAME + "'/><column attribute='" + ITEMS + "'/>"));
			w1.click(step);
			if (edited) {
				w1.type(step, "edited");
			}
			ReactControl cell = w1.cellControl(step, ITEMS);
			w1.interaction(() -> buttons(cell).get(0).executeCommand(CLICK, Map.of()));
			RowSetEditSession parts =
				single(descendants(w1._dialogs._open.peek(), RowSetTableControl.class)).session();
			w1.interaction(() -> parts.addRow(row -> row.tUpdateByName(NAME, "part")));
			delete(step);
			w1.interaction(() -> dialogActions(w1._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));
			w1.nextRequest();
			assertInputLost(w1, step);
		}
	}

	/**
	 * A table in a form keeps a row deleted elsewhere with its input until the form is saved, or
	 * its own object is deleted. The user is told once.
	 */
	public void testRowInFormDeleted() throws Exception {
		for (boolean formObjectDeleted : new boolean[] { false, true }) {
			for (boolean together : new boolean[] { false, true }) {
				TLObject holder = newObject("TestViewObjectFields:Holder", "holder");
				TLObject detail = newObject("TestViewObjectFields:Detail", "detail");
				TLObject step = newObject(qualified(STEP), "step");
				try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
					holder.tUpdateByName("detail", detail);
					tx.commit();
				}
				TableElement table = table("all(`" + qualified(STEP) + "`)", qualified(STEP), "ALL",
					"<column attribute='" + NAME + "'/>");
				Window w1 = new Window(holder, context -> (RowSetTableControl) table.createControl(context));
				w1._form.setModelScope(w1._scope);
				ObjectFieldsControl fields =
					new ObjectFieldsControl(w1._context, w1._form, "detail", false, w1._scope);
				_controls.add(fields);
				w1._form.attach();
				w1._table.attach();
				fields.attach();
				assertTrue(w1._form.enterEditMode());
				w1.type(step, "lost");
				w1._form.getOverlay().tUpdateByName(NAME, "changed");
				fields.getCurrentObject().tUpdateByName(NAME, "changed");

				if (!together) {
					delete(step);
					w1.nextRequest();
					assertTrue(w1._form.isEditMode());
					assertEquals("Told when the form is saved.", List.of(), w1._messages.shown());
				}
				if (formObjectDeleted) {
					try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
						if (together) {
							step.tDelete();
						}
						detail.tDelete();
						holder.tDelete();
						tx.commit();
					}
					w1.nextRequest();
					assertEquals(List.of(inputLost()), w1._messages.shown());
				} else if (together) {
					delete(step);
				}
				w1.interaction(w1._form::executeSave);
				w1.nextRequest();
				assertFalse(w1._form.isEditMode());
				assertEquals(List.of(inputLost()), w1._messages.shown());
				if (!formObjectDeleted) {
					assertEquals("changed", name(holder));
					assertEquals("changed", name(detail));
				}
				_log.assertNoErrorLogged("Form with rows and referenced object.");
			}
		}
	}

	/** What the user does in the dialog of the parts of a row before a part is deleted elsewhere. */
	private enum PartInput {
		/** The deleted part is changed, nothing else. */
		DELETED_PART,

		/** Another part is changed, the deleted one is not. */
		OTHER_PART,

		/** The deleted part and another one are changed. */
		BOTH_PARTS;
	}

	/**
	 * A part changed in a confirmed dialog and deleted elsewhere takes no part in the save of the
	 * row; the other changes of the row are saved, and the user is told once when input is lost.
	 */
	public void testPartOfRowDeleted() throws Exception {
		for (boolean inForm : new boolean[] { false, true }) {
			for (PartInput input : PartInput.values()) {
				String message = input + (inForm ? " in a form" : " row by row");
				TLObject step = newObject(qualified(STEP), "step");
				TLObject deleted = newObject(qualified(ITEM), "deleted");
				TLObject kept = newObject(qualified(ITEM), "kept");
				try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
					step.tUpdateByName(ITEMS, List.of(deleted, kept));
					tx.commit();
				}
				TableElement table = table("all(`" + qualified(STEP) + "`)", qualified(STEP),
					inForm ? "ALL" : "SELECTED",
					"<column attribute='" + NAME + "'/><column attribute='" + ITEMS + "'/>");
				Window w1 = inForm ? new Window(_project, context -> (RowSetTableControl) table.createControl(context))
					: new Window(table);
				if (inForm) {
					assertTrue(w1._form.enterEditMode());
				}
				w1.click(step);
				ReactControl cell = w1.cellControl(step, ITEMS);
				w1.interaction(() -> buttons(cell).get(0).executeCommand(CLICK, Map.of()));
				RowSetEditSession parts =
					single(descendants(w1._dialogs._open.peek(), RowSetTableControl.class)).session();
				w1.interaction(() -> {
					if (input != PartInput.OTHER_PART) {
						parts.findRow(deleted).tUpdateByName(NAME, "deleted1");
					}
					if (input != PartInput.DELETED_PART) {
						parts.findRow(kept).tUpdateByName(NAME, "kept1");
					}
				});
				w1.interaction(() -> dialogActions(w1._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));
				w1.type(step, "step1");

				delete(deleted);
				if (inForm) {
					w1.interaction(w1._form::executeSave);
					assertFalse(message, w1._form.isEditMode());
				} else {
					w1.commit(step);
					assertFalse(message, w1.edit().isDirty());
				}

				_log.assertNoErrorLogged(message);
				assertEquals(message, "step1", name(step));
				assertEquals(message, List.of(kept), step.tValueByName(ITEMS));
				assertEquals(message, input == PartInput.DELETED_PART ? "kept" : "kept1", name(kept));
				assertEquals(message, input == PartInput.OTHER_PART ? List.of() : List.of(inputLost()),
					w1._messages.shown());
			}
		}
	}

	/**
	 * A new row of a table with a container is stored at the end of the reference of the container, and
	 * is a row of the table afterwards. Until it is saved, and when it is discarded, the container
	 * stays unchanged.
	 */
	public void testRowCreatedInContainer() throws Exception {
		DefaultViewChannel step = stepChannel(_step);
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), step);

		TLObject discarded = w1.add();
		assertSame("The new row knows its container.", _step, TLFormObjectBase.editedObject(discarded.tContainer()));
		w1.type(discarded, "discarded");
		w1.discard(discarded);
		assertEquals(List.of(_x, _y, _z), _step.tValueByName(ITEMS));
		assertNull(w1.rowNamed("discarded"));

		TLObject added = w1.add();
		w1.type(added, "added");
		assertEquals("Not stored before the save.", List.of(_x, _y, _z), _step.tValueByName(ITEMS));
		w1.commit(added);

		assertEquals(List.of("x", "y", "z", "added"), names(_step, ITEMS));
		assertSame(_step, storedItem("added").tContainer());
		assertNotNull("The saved row stays in the table.", w1.rowNamed("added"));
		assertEquals("Created once.", 4, allItems().size());
	}

	/**
	 * A copy of a row goes into the reference a new row goes into, directly after its source where the
	 * table shows it, also when others have changed the reference since; a new row goes to the end.
	 */
	public void testRowCopiedInContainer() throws Exception {
		for (String reference : List.of(ITEMS, FOCUS_ITEMS)) {
			set(_step, reference, List.of(_x, _y, _z));
			Window w1 = new Window(containerTable(STEP, reference, ITEM), stepChannel(_step));

			TLObject copy = w1.copy(_x);
			assertEquals(1, w1.rowIndex(copy));
			w1.type(copy, "x copy");
			insert(_step, reference, 1, "other");
			w1.commit(copy);
			assertEquals(List.of("x", "x copy", "other", "y", "z"), names(_step, reference));
			assertNotNull(w1.rowNamed("x copy"));

			TLObject last = w1.copy(_z);
			w1.type(last, "z copy");
			insert(_step, reference, 5, "back");
			w1.commit(last);
			assertEquals(List.of("x", "x copy", "other", "y", "z", "z copy", "back"), names(_step, reference));

			TLObject added = w1.add();
			w1.type(added, "added");
			insert(_step, reference, 7, "end");
			w1.commit(added);
			assertEquals(List.of("x", "x copy", "other", "y", "z", "z copy", "back", "end", "added"),
				names(_step, reference));
		}
		_log.assertNoErrorLogged("");
	}

	/**
	 * A copy whose source is deleted before the save is stored after the nearest object before it that
	 * is left.
	 */
	public void testCopyInContainerOfDeletedRow() throws Exception {
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), stepChannel(_step));
		TLObject copy = w1.copy(_z);
		w1.type(copy, "z copy");
		insert(_step, ITEMS, 3, "back");
		delete(_z);
		w1.commit(copy);
		assertEquals(List.of("x", "y", "z copy", "back"), names(_step, ITEMS));
	}

	/**
	 * A copy of a row that the reference does not hold has no place beside it: it is shown and stored at
	 * the end.
	 */
	public void testCopyOfRowOutsideContainer() throws Exception {
		TLObject outside = newObject(qualified(ITEM), "outside");
		Window w1 = new Window(table("concat($" + STEP_CHANNEL + ".get(" + step(ITEMS) + "), all(`" + qualified(ITEM)
			+ "`).filter(i -> $i.get(`" + qualified(ITEM) + "#" + NAME + "`) == &quot;outside&quot;))", qualified(ITEM),
			"SELECTED", "<column attribute='" + NAME + "'/>", STEP_CHANNEL, null,
			container(STEP_CHANNEL, STEP, ITEMS)), stepChannel(_step));
		TLObject copy = w1.copy(outside);
		assertEquals(4, w1.rowIndex(copy));
		w1.type(copy, "copy");
		w1.commit(copy);
		assertEquals(List.of("x", "y", "z", "copy"), names(_step, ITEMS));
	}

	/**
	 * With a form, copies are stored in the order the table shows them, whether the form edits the
	 * container or another object: directly after their source, also a second copy of the same row and a
	 * copy of a copy.
	 */
	public void testRowsCopiedInFormWithContainer() throws Exception {
		for (String reference : List.of(ITEMS, FOCUS_ITEMS)) {
			for (boolean ownObject : new boolean[] { true, false }) {
				String message = reference + ", " + ownObject;
				set(_step, reference, List.of(_x, _y, _z));
				TableElement table = containerTable(STEP, reference, ITEM);
				Window w1 = new Window(ownObject ? _step : _project,
					context -> (RowSetTableControl) table.createControl(context), stepChannel(_step));
				assertTrue(w1._form.enterEditMode());
				TLObject added = w1.add();
				w1.type(added, "added");
				TLObject first = w1.copy(_z);
				w1.type(first, "z1");
				TLObject second = w1.copy(_z);
				w1.type(second, "z2");
				TLObject[] third = new TLObject[1];
				w1.interaction(() -> third[0] = w1._table.copyRow(second));
				w1.type(third[0], "z3");
				TLObject[] fourth = new TLObject[1];
				w1.interaction(() -> fourth[0] = w1._table.copyRow(added));
				w1.type(fourth[0], "added copy");

				List<String> shown = w1._table.session().currentRows().stream().map(row -> name(row)).toList();
				assertEquals(message, List.of("x", "y", "z", "z2", "z3", "z1", "added", "added copy"), shown);
				if (!ownObject) {
					insert(_step, reference, 3, "other");
				}
				w1.interaction(w1._form::executeSave);
				assertEquals(message, ownObject ? shown
					: List.of("x", "y", "z", "z2", "z3", "z1", "other", "added", "added copy"), names(_step, reference));
			}
		}
		_log.assertNoErrorLogged("");
	}

	/** Stores a new item at the given position of the given reference of the step. */
	private void insert(TLObject step, String reference, int index, String name) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			List<Object> values = new ArrayList<>((Collection<?>) step.tValueByName(reference));
			values.add(index, named(ITEM, name));
			step.tUpdateByName(reference, values);
			tx.commit();
		}
	}

	/**
	 * A row can be created also in a reference that is no composition.
	 */
	public void testRowCreatedInPlainReference() throws Exception {
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_project);
		Window w1 = new Window(containerTable(PROJECT_CHANNEL, PROJECT, CATEGORIES, CATEGORY), project);

		TLObject added = w1.add();
		w1.type(added, "added");
		w1.commit(added);
		assertEquals(List.of("added"), names(_project, CATEGORIES));
		delete((TLObject) ((Collection<?>) _project.tValueByName(CATEGORIES)).iterator().next());
	}

	/**
	 * The container a row was added for receives the row: the channel does not change to another one, or
	 * to none, before the row is saved.
	 */
	public void testContainerKeptUntilSave() throws Exception {
		for (boolean cleared : new boolean[] { false, true }) {
			String name = cleared ? "cleared" : "other";
			TLObject other = newObject(qualified(STEP), "other");
			DefaultViewChannel step = stepChannel(_step);
			Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), step);
			w1._table.attach();
			int before = names(_step, ITEMS).size();

			TLObject added = w1.add();
			w1.type(added, name);
			ChannelVetoException veto = w1.vetoed(() -> step.set(cleared ? null : other));
			assertSame("The channel is not changed.", _step, step.get());
			assertSame("The row stays in the edit.", added, w1.edit().editedRow());
			w1.interaction(() -> {
				veto.getDirtyHandlers().forEach(StateHandler::executeSave);
				veto.getContinuation().run();
			});

			assertEquals(before + 1, names(_step, ITEMS).size());
			assertTrue(names(_step, ITEMS).contains(name));
			assertEquals(List.of(), names(other, ITEMS));
			assertEquals("The table shows the rows of the new input.", 0, w1._table.session().currentRows().size());
			_log.assertNoErrorLogged("");
		}
	}

	/**
	 * A row whose container was deleted before the row is saved cannot be saved: it is dropped, and
	 * the user is told that the input is lost.
	 */
	public void testContainerDeletedBeforeSave() throws Exception {
		for (boolean furtherInput : new boolean[] { false, true }) {
			TLObject other = newObject(qualified(STEP), "other");
			int count = allItems().size();
			Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), stepChannel(other));

			TLObject added = w1.add();
			w1.type(added, "lost");
			FieldModel cell = w1.nameCell(added);
			delete(other);
			if (furtherInput) {
				w1.interaction(() -> {
					cell.setValue("lost1");
					cell.setValue("lost2");
				});
			} else {
				w1.interaction(() -> w1.edit().saveEditedRow());
			}

			assertEquals(List.of(inputLost()), w1._messages.shown());
			assertNull(w1.edit().editedRow());
			assertFalse(w1.edit().isDirty());
			assertEquals("Nothing is created.", count, allItems().size());
			assertFalse("Nothing can be added any more.", w1._table.getAddRowCommand().isVisible());
			_log.assertNoErrorLogged("");
		}
	}

	/**
	 * Adding a row is offered only while the channel holds an object that has the reference; it follows
	 * the channel while the table is displayed.
	 */
	public void testNoRowWithoutContainer() throws Exception {
		DefaultViewChannel step = stepChannel(null);
		// The rows do not depend on the container.
		Window w1 = new Window(table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), "SELECTED",
			"<column attribute='" + NAME + "'/>", null, null, container(STEP_CHANNEL, STEP, ITEMS)), step);
		w1._table.attach();
		CommandModel add = w1._table.getAddRowCommand();
		boolean[] announced = new boolean[1];
		add.addStateChangeListener(() -> announced[0] = true);
		assertFalse(add.isVisible());
		assertNull(w1._table.addRow());
		assertFalse(w1._table.offersRowCopy());

		w1.interaction(() -> step.set(_step));
		assertTrue("The button follows the channel.", announced[0]);
		assertTrue(add.isExecutable());
		assertNotNull("The copy is offered as well.",
			w1._table.getTableControl().getView().column(RowSetTableControl.COLUMN_COPY));

		w1.interaction(() -> step.set(_project));
		assertFalse("An object without the reference.", add.isVisible());
		w1.interaction(() -> step.set(null));
		assertFalse(add.isVisible());
	}

	/**
	 * A user who may not create in the container is offered no new row there. The right taken away
	 * after the row was added refuses the save, which then creates nothing.
	 */
	public void testRowInContainerWithoutRight() throws Exception {
		TLObject own = newOwnProject("own");
		becomeUser(_responsible);
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_otherProject);
		Window w1 = new Window(containerTable(PROJECT_CHANNEL, PROJECT, TASKS, TASK), project);
		w1._table.attach();
		assertFalse(w1._table.getAddRowCommand().isVisible());
		assertNull(w1._table.addRow());

		w1.interaction(() -> project.set(own));
		assertTrue("The right in the container decides, not the one to create a top-level object.",
			w1._table.getAddRowCommand().isExecutable());
		TLObject dropped = w1.add();
		w1.type(dropped, "dropped");
		rename(own, COMPLETED);
		w1.nextRequest();
		assertNull("A displayed table drops the row the user may not save any longer.", w1.edit().editedRow());

		// A table that has not noticed the change yet.
		rename(own, "own");
		project.set(own);
		Window w2 = new Window(containerTable(PROJECT_CHANNEL, PROJECT, TASKS, TASK), project);
		TLObject added = w2.add();
		w2.type(added, "added");
		rename(own, COMPLETED);
		assertVetoed("The project is completed.", () -> w2.interaction(() -> w2.edit().saveEditedRow()));
		assertEquals(List.of(), names(own, TASKS));

		rename(own, "own");
		w2.commit(added);
		assertEquals(List.of("added"), names(own, TASKS));
	}

	/**
	 * A single-valued reference receives a row only while it is empty. A value set after the row was
	 * added is not replaced: the save fails as a whole, and the row stays in the edit.
	 */
	public void testRowInSingleValuedReference() throws Exception {
		Window w1 = new Window(containerTable(STEP, MAIN_ITEM, ITEM), stepChannel(_step));
		int count = allItems().size();

		TLObject added = w1.add();
		w1.type(added, "main");
		TLObject other = newPartOf(_step, "other");
		assertRefused(com.top_logic.layout.view.I18NConstants.ERROR_ROW_REFERENCE_HAS_VALUE__REFERENCE_CONTAINER,
			() -> w1.interaction(() -> w1.edit().saveEditedRow()));
		assertSame(other, _step.tValueByName(MAIN_ITEM));
		assertEquals("The object is not created without its entry.", count + 1, allItems().size());
		assertSame(added, w1.edit().editedRow());

		delete(other);
		w1.commit(added);
		assertEquals("main", name((TLObject) _step.tValueByName(MAIN_ITEM)));
		assertFalse("The reference holds a value.", w1._table.getAddRowCommand().isVisible());
		assertNull(w1._table.addRow());
	}

	/**
	 * The object of the row and its entry in the container are stored in the same transaction: a
	 * transaction that is rolled back leaves neither.
	 */
	public void testRowAndEntryInOneTransaction() throws Exception {
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), stepChannel(_step));
		TLObject added = w1.add();
		w1.type(added, "added");
		Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE);
		try {
			w1._table.session().saveRow(added, null);
			assertEquals(List.of("x", "y", "z", "added"), names(_step, ITEMS));
		} finally {
			tx.rollback();
		}
		assertEquals(List.of("x", "y", "z"), names(_step, ITEMS));
		assertEquals(3, allItems().size());

		w1.commit(added);
		assertEquals(List.of("x", "y", "z", "added"), names(_step, ITEMS));
		assertEquals(4, allItems().size());
	}

	/**
	 * In a form, the row is stored with the form in the container: in the object of the form, whose
	 * other changes are saved as well, and in another object. Cancelling the form creates nothing.
	 */
	public void testRowInContainerOfForm() throws Exception {
		for (boolean ownObject : new boolean[] { true, false }) {
			String name = ownObject ? "own" : "other";
			TLObject container = newObject(qualified(STEP), "container");
			TableElement table = containerTable(STEP, ITEMS, ITEM);
			Window w1 = new Window(ownObject ? container : _project,
				context -> (RowSetTableControl) table.createControl(context), stepChannel(container));

			assertTrue(w1._form.enterEditMode());
			w1.type(w1.add(), "cancelled");
			w1.interaction(w1._form::executeCancel);
			assertEquals(name, List.of(), names(container, ITEMS));

			assertTrue(w1._form.enterEditMode());
			TLObject first = w1.add();
			w1.type(first, "first");
			TLObject removed = w1.add();
			w1.type(removed, "removed");
			w1.interaction(() -> w1._table.removeRow(removed));
			w1.type(w1.add(), "second");
			w1._form.getOverlay().tUpdateByName(NAME, name);
			assertEquals("Not stored before the save.", List.of(), names(container, ITEMS));
			w1.interaction(w1._form::executeSave);

			assertFalse(w1._form.isEditMode());
			assertEquals(name, List.of("first", "second"), names(container, ITEMS));
			assertEquals(name, name(ownObject ? container : _project));
			_log.assertNoErrorLogged(name);
		}
	}

	/**
	 * In a form, the only row a single-valued reference takes may replace a row removed in the same
	 * edit.
	 */
	public void testReplaceSingleRowInForm() throws Exception {
		for (boolean ownObject : new boolean[] { true, false }) {
			TLObject container = newObject(qualified(STEP), "container");
			TLObject old = newPartOf(container, "old");
			TableElement table = containerTable(STEP, MAIN_ITEM, ITEM);
			Window w1 = new Window(ownObject ? container : _project,
				context -> (RowSetTableControl) table.createControl(context), stepChannel(container));
			assertTrue(w1._form.enterEditMode());
			assertNull("The reference holds a value.", w1._table.addRow());

			w1.interaction(() -> w1._table.removeRow(w1.row(old)));
			w1.type(w1.add(), "new");
			assertNull("Only one row fits.", w1._table.addRow());
			w1.interaction(w1._form::executeSave);

			assertFalse(old.tValid());
			assertEquals("new", name((TLObject) container.tValueByName(MAIN_ITEM)));
		}
	}

	/**
	 * A new row that the object of the form takes into one of its compositions is created there, and
	 * not in the container the table names.
	 */
	public void testNewRowMovedToFormObject() throws Exception {
		TLObject container = newObject(qualified(STEP), "container");
		TLObject other = newObject(qualified(STEP), "other");
		int count = allItems().size();
		TableElement table = containerTable(STEP, ITEMS, ITEM);
		Window w1 = new Window(other, context -> (RowSetTableControl) table.createControl(context),
			stepChannel(container));
		assertTrue(w1._form.enterEditMode());
		TLObject moved = w1.add();
		w1.type(moved, "moved");
		w1.type(w1.add(), "stays");
		w1.interaction(() -> w1._form.getOverlay().tUpdateByName(MAIN_ITEM, moved));
		w1.interaction(w1._form::executeSave);

		assertFalse(w1._form.isEditMode());
		assertEquals(List.of("moved"), values(other, MAIN_ITEM));
		assertEquals(List.of("stays"), names(container, ITEMS));
		assertEquals(other, ((TLObject) other.tValueByName(MAIN_ITEM)).tContainer());
		assertEquals(count + 2, allItems().size());
	}

	/**
	 * A deleted row makes room for a new one in a single-valued reference also in a save that moves
	 * a part.
	 */
	public void testReplaceSingleRowWithMove() throws Exception {
		TLObject container = newObject(qualified(STEP), "container");
		TLObject other = newObject(qualified(STEP), "other");
		TLObject old = newPartOf(container, "old");
		TLObject moved;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			moved = named(ITEM, "moved");
			other.tUpdateByName(ITEMS, List.of(moved));
			tx.commit();
		}
		TableElement table = containerTable(STEP, MAIN_ITEM, ITEM);
		Window w1 = new Window(other, context -> (RowSetTableControl) table.createControl(context),
			stepChannel(container));
		assertTrue(w1._form.enterEditMode());
		w1.interaction(() -> w1._table.removeRow(w1.row(old)));
		w1.type(w1.add(), "new");
		w1.interaction(() -> {
			w1._form.getOverlay().tUpdateByName(MAIN_ITEM, moved);
			w1._form.getOverlay().tUpdateByName(ITEMS, List.of());
		});
		w1.interaction(w1._form::executeSave);

		assertFalse(old.tValid());
		assertEquals(List.of("new"), values(container, MAIN_ITEM));
		assertSame(moved, other.tValueByName(MAIN_ITEM));
		assertEquals(List.of(), names(other, ITEMS));
	}

	/**
	 * In a form that edits the container, a new row removed before the save leaves the container as
	 * it is stored, and a single-valued reference takes a new row again.
	 */
	public void testRemoveNewRowInContainerOfForm() throws Exception {
		for (String reference : List.of(ITEMS, MAIN_ITEM)) {
			for (boolean ownObject : new boolean[] { true, false }) {
				TLObject container = newObject(qualified(STEP), "container");
				int count = allItems().size();
				TableElement table = containerTable(STEP, reference, ITEM);
				Window w1 = new Window(ownObject ? container : _project,
					context -> (RowSetTableControl) table.createControl(context), stepChannel(container));
				assertTrue(w1._form.enterEditMode());
				TLObject added = w1.add();
				w1.type(added, "removed");
				w1.interaction(() -> w1._table.removeRow(added));

				assertFalse("Nothing is changed any more.", w1._form.isDirty());
				assertTrue("Add is offered again.", w1._table.getAddRowCommand().isExecutable());
				w1._form.getOverlay().tUpdateByName(NAME, "changed");
				w1.interaction(w1._form::executeSave);
				assertEquals(List.of(), values(container, reference));
				assertEquals("Nothing is created.", count, allItems().size());

				assertTrue(w1._form.enterEditMode());
				w1.interaction(() -> w1._table.removeRow(w1.add()));
				w1.type(w1.add(), "second");
				w1.interaction(w1._form::executeSave);
				assertEquals(List.of("second"), values(container, reference));
				assertEquals(count + 1, allItems().size());
			}
		}
	}

	/**
	 * The new rows of a table that is closed while its form goes on being edited are gone with the
	 * table: the form does not create them.
	 */
	public void testTableClosedInFormOfContainer() throws Exception {
		for (String reference : List.of(ITEMS, MAIN_ITEM)) {
			TLObject container = newObject(qualified(STEP), "container");
			int count = allItems().size();
			TableElement table = containerTable(STEP, reference, ITEM);
			Window w1 = new Window(container, context -> (RowSetTableControl) table.createControl(context),
				stepChannel(container));
			assertTrue(w1._form.enterEditMode());
			w1.type(w1.add(), "gone");
			w1.interaction(w1._table::cleanupTree);

			assertFalse(w1._form.isDirty());
			w1._form.getOverlay().tUpdateByName(NAME, "changed");
			w1.interaction(w1._form::executeSave);
			assertEquals("changed", name(container));
			assertEquals(List.of(), values(container, reference));
			assertEquals(count, allItems().size());
		}
	}

	/**
	 * The rows of a table without container in a form over an object that is not stored yet are
	 * stored with the form, as they are in a form over a stored object: new, changed and removed
	 * ones.
	 */
	public void testRowsInFormOfNewObject() throws Exception {
		for (boolean stored : new boolean[] { true, false }) {
			String prefix = stored ? "stored-" : "new-";
			TLObject formObject = stored ? newObject(qualified(STEP), "object")
				: TransientObjectFactory.INSTANCE.createObject(type(STEP), null);
			TLObject changed = newObject(qualified(ITEM), prefix + "old");
			TLObject removed = newObject(qualified(ITEM), prefix + "removed");
			TableElement table = table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), "ALL",
				"<column attribute='" + NAME + "'/>");
			Window w1 = new Window(formObject, context -> (RowSetTableControl) table.createControl(context));
			int count = allItems().size();
			assertTrue(w1._form.enterEditMode());
			w1.type(w1.add(), prefix + "added");
			w1.type(changed, prefix + "changed");
			w1.interaction(() -> w1._table.removeRow(w1.row(removed)));
			w1._form.getOverlay().tUpdateByName(NAME, "form");
			assertEquals("Nothing is stored before the save.", count, allItems().size());
			w1.interaction(w1._form::executeSave);

			assertFalse(w1._form.isEditMode());
			assertEquals("form", name(formObject));
			assertEquals(prefix + "changed", name(changed));
			assertFalse(removed.tValid());
			assertFalse(storedItem(prefix + "added").tTransient());
			assertEquals(count, allItems().size());
			_log.assertNoErrorLogged(prefix);
		}
	}

	/**
	 * In a form over an object that is not stored yet, a new row goes into the stored container the
	 * table names.
	 */
	public void testRowInStoredContainerInFormOfNewObject() throws Exception {
		TLObject draft = TransientObjectFactory.INSTANCE.createObject(type(STEP), null);
		Window w1 = new Window(draft,
			context -> (RowSetTableControl) containerTableUnchecked(STEP, ITEMS, ITEM).createControl(context),
			stepChannel(_step));
		assertTrue(w1._form.enterEditMode());
		w1.type(w1.add(), "added");
		w1._form.getOverlay().tUpdateByName(NAME, "draft");
		w1.interaction(w1._form::executeSave);
		assertEquals(List.of("x", "y", "z", "added"), names(_step, ITEMS));
		assertEquals(List.of(), names(draft, ITEMS));
	}

	/**
	 * The rows stored with a form over a new object belong to the enclosing transaction: when it is
	 * rolled back, nothing is stored and the form holds the input, which the next save stores once.
	 */
	public void testRowsInFormOfNewObjectRolledBack() throws Exception {
		TLObject draft = newStepDraft();
		TableElement table = table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), "ALL",
			"<column attribute='" + NAME + "'/>");
		Window w1 = new Window(draft, context -> (RowSetTableControl) table.createControl(context));
		int count = allItems().size();
		assertTrue(w1._form.enterEditMode());
		w1.type(w1.add(), "added");
		w1.type(_x, "changed");

		Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE);
		try {
			w1._form.executeStoreState();
			assertEquals("changed", name(_x));
		} finally {
			tx.rollback();
		}
		assertEquals(count, allItems().size());
		assertEquals("x", name(_x));
		assertTrue("The input is unsaved.", w1._form.isDirty());

		w1.interaction(w1._form::executeSave);
		assertFalse(w1._form.isEditMode());
		assertEquals("changed", name(_x));
		assertEquals(count + 1, allItems().size());
		assertNotNull(storedItem("added"));
	}

	/**
	 * A row cannot be stored before the object of the form it refers to: the save is refused instead of
	 * creating that object with the row.
	 */
	public void testRowReferringToNewObjectOfForm() throws Exception {
		TLObject draft = newStepDraft();
		TableElement table = table("all(`" + qualified(STEP) + "`)", qualified(STEP), "ALL",
			"<column attribute='" + NAME + "'/>");
		Window w1 = new Window(draft, context -> (RowSetTableControl) table.createControl(context));
		int count = MetaElementUtil.getAllInstancesOf(type(STEP), TLObject.class).size();
		assertTrue(w1._form.enterEditMode());
		TLObject added = w1.add();
		w1.type(added, "added");
		added.tUpdateByName("predecessor", draft);
		assertRefused(com.top_logic.layout.view.I18NConstants.ERROR_ROW_REFERS_TO_NEW_OBJECT__ROW_OBJECT,
			() -> w1.interaction(w1._form::executeSave));
		assertEquals(count, MetaElementUtil.getAllInstancesOf(type(STEP), TLObject.class).size());
		assertTrue(w1._form.isEditMode());

		added.tUpdateByName("predecessor", _step);
		w1.interaction(w1._form::executeSave);
		assertEquals(count + 1, MetaElementUtil.getAllInstancesOf(type(STEP), TLObject.class).size());
	}

	/**
	 * A new row the object of the form refers to is stored with the form, and that object, not stored
	 * yet, refers to the stored row; a rolled back transaction takes both back.
	 */
	public void testNewObjectOfFormReferringToRow() throws Exception {
		TLObject draft = newStepDraft();
		TableElement table = table("all(`" + qualified(STEP) + "`)", qualified(STEP), "ALL",
			"<column attribute='" + NAME + "'/>");
		Window w1 = new Window(draft, context -> (RowSetTableControl) table.createControl(context));
		int count = MetaElementUtil.getAllInstancesOf(type(STEP), TLObject.class).size();
		assertTrue(w1._form.enterEditMode());
		TLObject added = w1.add();
		w1.type(added, "added");
		w1._form.getOverlay().tUpdateByName("predecessor", added);

		Transaction rolledBack = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE);
		try {
			w1._form.executeStoreState();
		} finally {
			rolledBack.rollback();
		}
		assertEquals(count, MetaElementUtil.getAllInstancesOf(type(STEP), TLObject.class).size());
		assertTrue(((TLObject) draft.tValueByName("predecessor")).tTransient());

		w1.interaction(w1._form::executeSave);
		assertFalse(((TLObject) draft.tValueByName("predecessor")).tTransient());
		assertEquals("added", name((TLObject) draft.tValueByName("predecessor")));

		TLObject created;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			// As a <persist-transient> does.
			CopyOperation operation = CopyOperation.initial();
			operation.setTransient(Boolean.FALSE);
			operation.skipTransactionDefaults(true);
			created = (TLObject) operation.copyReference(draft);
			operation.finish();
			tx.commit();
		}
		TLObject predecessor = (TLObject) created.tValueByName("predecessor");
		assertFalse(predecessor.tTransient());
		assertEquals("added", name(predecessor));
		assertEquals("The object of the form and the row.", count + 2,
			MetaElementUtil.getAllInstancesOf(type(STEP), TLObject.class).size());
	}

	/**
	 * In a form over a new object, a user is offered the rows the save lets the user create and
	 * remove.
	 */
	public void testRightsInFormOfNewObject() throws Exception {
		TLObject report = newPart(_project, REPORTS, REPORT);
		becomeUser(_responsible);
		TableElement table = table("all(`" + qualified(REPORT) + "`)", qualified(REPORT), "ALL",
			"<column attribute='" + NAME + "'/>");
		for (TLObject formObject : List.of(_project, newStepDraft())) {
			Window w1 = new Window(formObject, context -> (RowSetTableControl) table.createControl(context));
			assertTrue(w1._form.enterEditMode());
			assertFalse(w1._table.getAddRowCommand().isVisible());
			assertFalse(w1._table.isRemovable(w1.row(report)));
		}
	}

	/**
	 * The script of the table fills a new row before it is displayed. It sees the inputs, and the row
	 * as part of its container.
	 */
	public void testRowInitialized() throws Exception {
		Window w1 = new Window(initializedTable("`" + qualified(ITEM) + "#" + NAME + "`, toString('item ', $"
			+ STEP_CHANNEL + ".get(`" + qualified(STEP) + "#" + ITEMS + "`).size() + 1, ' of ', $row.container().get(`"
			+ qualified(STEP) + "#" + NAME + "`)))"), stepChannel(_step));
		String expected = "item 4 of " + name(_step);

		TLObject added = w1.add();
		assertEquals(expected, added.tValueByName(NAME));
		assertEquals(expected, w1.nameCell(added).getValue());
		assertEquals("Nothing is stored.", 3, names(_step, ITEMS).size());

		w1.commit(added);
		assertEquals(List.of("x", "y", "z", expected), names(_step, ITEMS));
	}

	/**
	 * The values set by the script are no input: a new row with them holds no unsaved changes, as one
	 * without does not, and no changed value.
	 */
	public void testInitialValuesAreNoInput() throws Exception {
		Window plain = new Window(containerTable(STEP, ITEMS, ITEM), stepChannel(_step));
		Window w1 = new Window(initializedTable(NAME_OF_ITEM + ", 'initial')"), stepChannel(_step));
		TLObject plainRow = plain.add();
		TLObject added = w1.add();
		assertEquals("initial", added.tValueByName(NAME));
		assertEquals("No value is changed.", Set.of(), Set.copyOf(((TLObjectOverlay) added).getChangedParts()));
		assertFalse(plain.edit().isDirty());
		assertFalse(w1.edit().isDirty());
		assertEquals(((TLObjectOverlay) plainRow).isDirty(), ((TLObjectOverlay) added).isDirty());

		w1.discard(added);
		assertNull(w1.edit().editedRow());
		assertFalse(w1.edit().isDirty());
		assertTrue(w1._dialogs._open.isEmpty());
		assertEquals(3, allItems().size());
	}

	/**
	 * A script that fails adds no row; the failure reaches the user as the one of any command.
	 */
	public void testFailingInitialization() throws Exception {
		Window w1 = new Window(initializedTable(NAME_OF_ITEM + ", throw('No more rows.'))"), stepChannel(_step));
		int rows = w1._table.session().currentRows().size();
		try {
			w1.add();
			fail("The failure must be reported.");
		} catch (TopLogicException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("No more rows."));
		}
		assertEquals(rows, w1._table.session().currentRows().size());
		assertNull(w1.edit().editedRow());
		assertFalse(w1.edit().isDirty());
		assertEquals(3, allItems().size());
	}

	/**
	 * The script reads with the rights of the user.
	 */
	public void testInitializationWithRightsOfUser() throws Exception {
		TLObject own = newOwnProject("own");
		String attributes = container(PROJECT_CHANNEL, PROJECT, TASKS);
		String rows = "$" + PROJECT_CHANNEL + ".get(`" + qualified(PROJECT) + "#" + TASKS + "`)";
		TableElement table = table(rows, qualified(TASK), "SELECTED",
			"<column attribute='" + NAME + "'/>", PROJECT_CHANNEL + "," + STEP_CHANNEL, null,
			attributes + onCreate("{ $row.set(`" + qualified(TASK) + "#" + NAME + "`, 'initial'); $" + STEP_CHANNEL
				+ ".get(`" + qualified(PROJECT) + "#budget`); }"));
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(own);
		becomeUser(_responsible);
		assertEquals("initial", new Window(table, project, stepChannel(own)).add().tValueByName(NAME));

		Window denied = new Window(table, project, stepChannel(_otherProject));
		try {
			denied.add();
			fail("The budget of the project must not be read.");
		} catch (RuntimeException ex) {
			assertTrue(denied._table.session().currentRows().isEmpty());
		}
	}

	/**
	 * A copied row keeps the values of the row it is copied from.
	 */
	public void testCopyIsNotInitialized() throws Exception {
		Window w1 = new Window(initializedTable(NAME_OF_ITEM + ", 'initial')"), stepChannel(_step));
		TLObject[] copy = new TLObject[1];
		w1.interaction(() -> copy[0] = w1._table.copyRow(w1.row(_x)));
		assertEquals("x", copy[0].tValueByName(NAME));
	}

	/**
	 * Where several types are offered, the script sees the row of the chosen type.
	 */
	public void testInitializationOfChosenType() throws Exception {
		TableElement table = table("$" + PROJECT_CHANNEL + ".get(`" + qualified(PROJECT) + "#deliverables`)",
			qualified("Deliverable"), "SELECTED",
			"<column attribute='" + NAME + "'/>", PROJECT_CHANNEL, null,
			container(PROJECT_CHANNEL, PROJECT, "deliverables") + onCreate("if($row.instanceOf(`" + qualified("Plan")
				+ "`), throw('A plan.'))"));
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_project);
		Window w1 = new Window(table, project);
		assertEquals(Set.of(type("Plan"), type("Spec")), Set.copyOf(w1._table.createTypes()));
		try {
			w1.interaction(() -> w1._table.addRowOfType(type("Plan")));
			fail("The script refuses a plan.");
		} catch (TopLogicException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("A plan."));
		}
		TLObject[] added = new TLObject[1];
		w1.interaction(() -> added[0] = w1._table.addRowOfType(type("Spec")));
		assertSame(type("Spec"), added[0].tType());
	}

	/**
	 * In a form, the script reads the objects as they are edited, so each new row counts the ones added
	 * before.
	 */
	public void testRowsInitializedInForm() throws Exception {
		for (boolean stored : new boolean[] { true, false }) {
			TLObject container = stored ? newObject(qualified(STEP), "container") : newStepDraft();
			TableElement table = initializedTable("`" + qualified(ITEM) + "#" + NAME + "`, toString('item ', $"
				+ STEP_CHANNEL + ".get(`" + qualified(STEP) + "#" + ITEMS + "`).size() + 1))");
			Window w1 = new Window(container, context -> (RowSetTableControl) table.createControl(context),
				stepChannel(container));
			assertTrue(w1._form.enterEditMode());
			w1.add();
			w1.add();
			w1.interaction(w1._form::executeSave);
			assertEquals(List.of("item 1", "item 2"), names(container, ITEMS));
		}
	}

	/** The start of a script setting the name of a new item. */
	private static final String NAME_OF_ITEM = "`" + qualified(ITEM) + "#" + NAME + "`";

	/** A table creating its rows in the items of the step, setting a value of a new row. */
	private static TableElement initializedTable(String nameAndValue) throws ConfigurationException {
		return table("$" + STEP_CHANNEL + ".get(`" + qualified(STEP) + "#" + ITEMS + "`)", qualified(ITEM), "SELECTED",
			"<column attribute='" + NAME + "'/>", STEP_CHANNEL, null,
			container(STEP_CHANNEL, STEP, ITEMS) + onCreate("$row.set(" + nameAndValue));
	}

	/** A table whose script names a new item "initial" and sets the given attribute of its container. */
	private static TableElement tableInitializingContainer(String attribute) throws ConfigurationException {
		return table("$" + STEP_CHANNEL + ".get(" + step(ITEMS) + ")", qualified(ITEM), "SELECTED",
			"<column attribute='" + NAME + "'/>", STEP_CHANNEL, null, container(STEP_CHANNEL, STEP, ITEMS)
				+ onCreate("{ $row.set(" + NAME_OF_ITEM + ", 'initial'); $row.container().set(" + step(attribute)
					+ ", 'noted') }"));
	}

	private static String onCreate(String script) {
		return " on-create=\"" + script + "\"";
	}

	private static TLObject newStepDraft() {
		return TransientObjectFactory.INSTANCE.createObject(type(STEP), null);
	}

	/**
	 * In a form, a container deleted before the save takes the new row with it: the form saves its
	 * other changes and tells that input is lost.
	 */
	public void testContainerDeletedBeforeSaveOfForm() throws Exception {
		TLObject container = newObject(qualified(STEP), "container");
		int count = allItems().size();
		TableElement table = containerTable(STEP, ITEMS, ITEM);
		Window w1 = new Window(_project, context -> (RowSetTableControl) table.createControl(context),
			stepChannel(container));
		assertTrue(w1._form.enterEditMode());
		w1.type(w1.add(), "lost");
		w1._form.getOverlay().tUpdateByName(NAME, "changed");
		delete(container);
		w1.interaction(w1._form::executeSave);

		assertFalse(w1._form.isEditMode());
		assertEquals("changed", name(_project));
		assertEquals(count, allItems().size());
		assertEquals(List.of(inputLost()), w1._messages.shown());
	}

	/**
	 * A row added in a form over an object that is not stored yet is a part of that object.
	 */
	public void testRowInTransientContainer() throws Exception {
		TLObject container = TransientObjectFactory.INSTANCE.createObject(type(STEP), null);
		TableElement table = containerTable(STEP, ITEMS, ITEM);
		Window w1 = new Window(container, context -> (RowSetTableControl) table.createControl(context),
			stepChannel(container));
		assertTrue(w1._form.enterEditMode());
		w1.type(w1.add(), "added");
		w1._form.getOverlay().tUpdateByName(NAME, "container");
		w1.interaction(w1._form::executeSave);
		assertEquals(List.of("added"), names(container, ITEMS));

		// Nothing receives the row of a table saving each row on its own.
		Window w2 = new Window(containerTable(STEP, ITEMS, ITEM), stepChannel(container));
		assertFalse(w2._table.getAddRowCommand().isVisible());
	}

	/**
	 * The configurations that cannot create a row in a container are reported.
	 */
	public void testContainerConfigurationErrors() throws Exception {
		String item = qualified(ITEM);
		String reference = qualified(STEP) + "#" + ITEMS;
		assertConfigError("only with both", item, " create-container='" + STEP_CHANNEL + "'");
		assertConfigError("only with both", item, " create-reference='" + reference + "'");
		// A table over several types has no create type here.
		assertConfigError("creates rows only with a", item + "," + qualified(STEP), createIn(reference));
		assertConfigError("with 'on-create' creates rows only with a", item + "," + qualified(STEP),
			" on-create='$row'");
		assertConfigError("cannot hold", qualified(TASK), createIn(reference));
		assertConfigError("is no reference", item, createIn(qualified(STEP) + "#" + NAME));
		assertConfigError("does not exist", item, createIn(qualified(STEP) + "#missing"));
		assertConfigError("is computed", "TestViewComputedField:Part", createIn("TestViewComputedField:Order#openParts"));
		assertConfigError("is computed", "TestViewObjectFields:Holder", createIn("TestViewObjectFields:Detail#holder"));
	}

	private static void assertConfigError(String expected, String type, String attributes) throws Exception {
		BufferingProtocol protocol = new BufferingProtocol();
		DefaultInstantiationContext context = new DefaultInstantiationContext(protocol);
		context.getInstance(readTable(context,
			tableXml("null", type, "SELECTED", "<column attribute='" + NAME + "'/>", null, null, attributes)));
		assertEquals(protocol.getErrors().toString(), 1, protocol.getErrors().size());
		String error = protocol.getErrors().get(0);
		assertTrue(error, error.contains(expected));
	}

	private static DefaultViewChannel stepChannel(TLObject step) {
		DefaultViewChannel result = new DefaultViewChannel(STEP_CHANNEL);
		result.set(step);
		return result;
	}

	/** A table over the given reference of the step in the channel, creating its rows there. */
	private static TableElement containerTable(String type, String reference, String rowType)
			throws ConfigurationException {
		return containerTable(STEP_CHANNEL, type, reference, rowType);
	}

	private static TableElement containerTableUnchecked(String type, String reference, String rowType) {
		try {
			return containerTable(type, reference, rowType);
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	private static TableElement containerTable(String channel, String type, String reference, String rowType)
			throws ConfigurationException {
		return table("$" + channel + ".get(`" + qualified(type) + "#" + reference + "`)", qualified(rowType),
			"SELECTED", "<column attribute='" + NAME + "'/>", channel, null, container(channel, type, reference));
	}

	private static String containerXml(String channel, String type, String reference, String rowType) {
		return tableXml("$" + channel + ".get(`" + qualified(type) + "#" + reference + "`)", qualified(rowType),
			"SELECTED", "<column attribute='" + NAME + "'/>", channel, null, container(channel, type, reference));
	}

	private static String container(String channel, String type, String reference) {
		return createIn(channel, qualified(type) + "#" + reference);
	}

	private static String createIn(String qualifiedReference) {
		return createIn(STEP_CHANNEL, qualifiedReference);
	}

	private static String createIn(String channel, String qualifiedReference) {
		return " create-container='" + channel + "' create-reference='" + qualifiedReference + "'";
	}

	/** Stores a new item in the {@link #MAIN_ITEM} of the given step. */
	private TLObject newPartOf(TLObject step, String name) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = named(ITEM, name);
			step.tUpdateByName(MAIN_ITEM, result);
			tx.commit();
			return result;
		}
	}

	/** The names of the objects in the given reference, a single-valued one included. */
	private static List<String> values(TLObject object, String reference) {
		return SearchExpression.asList(object.tValueByName(reference)).stream().map(part -> name((TLObject) part))
			.toList();
	}

	private static List<String> names(TLObject object, String reference) {
		return ((Collection<?>) object.tValueByName(reference)).stream().map(part -> name((TLObject) part)).toList();
	}

	/**
	 * The rows follow a change of an input, which is refused while a row holds unsaved changes.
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
		w1.vetoed(() -> step.set(other));
		assertNotNull("The edited rows stay while a row holds unsaved changes.", w1._table.session().findRow(_x));

		w1.commit(_x);
		assertEquals(3, w1._table.session().currentRows().size());
		w1.interaction(() -> step.set(other));
		assertEquals("x1", name(_x));
		assertEquals(1, w1._table.session().currentRows().size());
		assertNotNull(w1._table.session().findRow(w));
	}

	/**
	 * A new row, a changed stored one and one with a rejected input object to a change of the input
	 * the rows depend on. Saved by the question to the user, the row goes where it was added; then the
	 * input changes.
	 */
	public void testInputChangeSavesRow() throws Exception {
		TLObject other = newObject(qualified(STEP), "other");
		DefaultViewChannel step = stepChannel(_step);
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), step);
		w1._table.attach();

		TLObject added = w1.add();
		w1.type(added, "new");
		ChannelVetoException veto = w1.vetoed(() -> step.set(other));
		assertEquals("One question.", List.of(w1.edit()), veto.getDirtyHandlers());
		assertTrue(w1.edit().canSave());
		assertEquals("The question names the row.", "new", w1.edit().getDescription());
		w1.interaction(() -> {
			w1.edit().executeSave();
			veto.getContinuation().run();
		});
		assertEquals(List.of("x", "y", "z", "new"), names(_step, ITEMS));
		assertSame(other, step.get());
		assertEquals("The table shows the other step.", 0, w1._table.session().currentRows().size());

		w1.interaction(() -> step.set(_step));
		w1.click(_x);
		w1.type(_x, "x1");
		ChannelVetoException storedVeto = w1.vetoed(() -> step.set(other));
		w1.interaction(() -> {
			storedVeto.getDirtyHandlers().forEach(StateHandler::executeDiscard);
			storedVeto.getContinuation().run();
		});
		assertEquals("Discarded.", "x", name(_x));
		TestFormLocking.assertNotLocked(_x);
		assertEquals(0, w1._table.session().currentRows().size());

		w1.interaction(() -> step.set(_step));
		w1.click(_y);
		w1.reject(_y);
		w1.vetoed(() -> step.set(other));
		assertSame(_step, step.get());
	}

	/**
	 * A row that cannot be saved keeps the input as it is: the save the user asked for fails, and the
	 * error is shown at the row.
	 */
	public void testInputStaysWhileRowCannotBeSaved() throws Exception {
		TLObject other = newObject(qualified(STEP), "other");
		DefaultViewChannel step = stepChannel(_step);
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), step);
		w1._table.attach();
		TLObject added = w1.add();
		w1.type(added, "new");
		w1.type(added, null);

		w1.vetoed(() -> step.set(other));
		assertTrue("Input.", w1.edit().isDirty());
		w1.interaction(() -> {
			try {
				w1.edit().executeSave();
				fail("The name is mandatory.");
			} catch (TopLogicException ex) {
				assertEquals(
					com.top_logic.layout.view.command.I18NConstants.ERROR_ROW_HAS_VALIDATION_ERRORS.getKey(),
					ex.getErrorKey().getKey());
			}
		});
		assertSame(added, w1.edit().editedRow());
		assertTrue("The reason is shown at the row.", w1.nameCell(added).hasError());
		assertSame(_step, step.get());
	}

	/**
	 * A new row nothing was entered in is dropped with the input, without a question. A copy holds
	 * values the user wants to keep.
	 */
	public void testInputChangeDropsUntouchedRow() throws Exception {
		TLObject other = newObject(qualified(STEP), "other");
		DefaultViewChannel step = stepChannel(_step);
		Window w1 = new Window(initializedTable(NAME_OF_ITEM + ", 'initial')"), step);
		w1._table.attach();

		w1.add();
		w1.interaction(() -> step.set(other));
		assertNull(w1.edit().editedRow());
		assertEquals(0, w1._table.session().currentRows().size());
		assertEquals("Nothing is created.", 3, allItems().size());

		w1.interaction(() -> step.set(_step));
		w1.click(_x);
		w1.interaction(() -> w1._table.copyRow(w1.row(_x)));
		w1.vetoed(() -> step.set(other));
	}

	/**
	 * A tree table objects to a change of its input as well.
	 */
	public void testInputChangeInTree() throws Exception {
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_project);
		Window w1 = new Window(treeTable(), project);
		w1._table.attach();
		w1.click(_x);
		w1.type(_x, "x1");

		ChannelVetoException veto = w1.vetoed(() -> project.set(null));
		assertEquals(List.of(w1.edit()), veto.getDirtyHandlers());
		w1.interaction(() -> {
			w1.edit().executeSave();
			veto.getContinuation().run();
		});
		assertEquals("x1", name(_x));
		assertNull(project.get());
	}

	/**
	 * Rows depending on the selection of the table itself do not ask about the row the selection
	 * leaves: it is saved by selecting another one.
	 */
	public void testSelectionAsInput() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(table(
			"all(`" + qualified(ITEM) + "`).filter(x -> $x != null || $" + SELECTION_CHANNEL + " != null)",
			qualified(ITEM), "SELECTED", "<column attribute='" + NAME + "'/>", SELECTION_CHANNEL, null,
			" selection='" + SELECTION_CHANNEL + "' selection-mode='single'"), selection);
		w1._table.attach();

		w1.click(_x);
		w1.type(_x, "x1");
		w1.click(_y);
		assertEquals("x1", name(_x));
		assertSame(_y, selection.get());

		w1.type(_y, "y1");
		w1.interaction(() -> selection.set(_z));
		assertSelected(w1, w1.row(_z));

		assertNotNull(w1.add());
		assertNotNull("The new row stays.", w1.edit().editedRow());
	}

	/**
	 * Unsaved input in a form and in a table depending on the same channel gives one question about
	 * both.
	 */
	public void testOneQuestionForFormAndTable() throws Exception {
		TLObject other = newObject(qualified(STEP), "other");
		DefaultViewChannel step = stepChannel(_step);
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), step);
		w1._table.attach();
		FormControl form = new FormControl(w1._context, _step, "no model", NoTokenHandling.INSTANCE);
		_controls.add(form);
		form.setInputChannel(step);
		form.enterEditMode();
		w1.interaction(() -> form.getOverlay().tUpdateByName(NAME, "changed"));
		assertTrue(form.isDirty());
		TLObject added = w1.add();
		w1.type(added, "new");

		ChannelVetoException veto = w1.vetoed(() -> step.set(other));
		assertEquals(Set.of(form, w1.edit()), Set.copyOf(veto.getDirtyHandlers()));
		assertEquals(2, veto.getDirtyHandlers().size());
		w1.interaction(() -> {
			veto.getDirtyHandlers().forEach(StateHandler::executeDiscard);
			veto.getContinuation().run();
		});
		assertSame(other, step.get());
	}

	/**
	 * The way back from the detail of a narrow page, and a new choice in the list above it, ask about
	 * the row of a table in the nested detail before anything changes.
	 */
	public void testBackInNarrowLayout() throws Exception {
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_project);
		DefaultViewChannel step = stepChannel(_step);
		ReactControl[] page = new ReactControl[1];
		AdaptiveDetailElement element = nestedDetail();
		Window w1 = new Window(null, context -> {
			context.getDisplayClassModel().setDisplayClass(DisplayClass.COMPACT);
			page[0] = (ReactControl) element.createControl(context);
			_controls.add(page[0]);
			return single(descendants(page[0], RowSetTableControl.class));
		}, project, step);
		page[0].attach();
		TLObject added = w1.add();
		w1.type(added, "new");

		assertEquals("A new choice in the outer list.", List.of(w1.edit()),
			w1.vetoed(() -> project.set(null)).getDirtyHandlers());
		assertSame(_project, project.get());

		w1.interaction(() -> page[0].executeClientCommand("navigate", Map.of("depth", Integer.valueOf(0))));
		assertEquals("One question.", 1, w1._dialogs._open.size());
		assertSame("The project stays.", _project, project.get());
		assertSame(_step, step.get());

		List<ReactButtonControl> actions = dialogActions(w1._dialogs._open.peek());
		assertEquals("Cancel, discard, save.", 3, actions.size());
		w1.interaction(() -> actions.get(2).executeCommand(CLICK, Map.of()));
		assertTrue(names(_step, ITEMS).contains("new"));
		assertNull("The way back is gone.", project.get());
		assertNull(step.get());
	}

	/**
	 * The page of a project, whose detail shows a step, whose detail shows the table of its items.
	 */
	private static AdaptiveDetailElement nestedDetail() throws ConfigurationException {
		String items = containerXml(STEP_CHANNEL, STEP, ITEMS, ITEM);
		String xml = "<adaptive-detail selection='" + PROJECT_CHANNEL + "'><selector/><detail>"
			+ "<adaptive-detail selection='" + STEP_CHANNEL + "' reset-on='" + PROJECT_CHANNEL + "'><selector/>"
			+ "<detail>" + items + "</detail></adaptive-detail></detail></adaptive-detail>";
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestRowByRowEdit.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap("adaptive-detail",
			TypedConfiguration.getConfigurationDescriptor(AdaptiveDetailElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		AdaptiveDetailElement result =
			(AdaptiveDetailElement) context.getInstance((AdaptiveDetailElement.Config) reader.read());
		context.checkErrors();
		return result;
	}

	/**
	 * A row another editor of the same session locks is shown read-only at once, and can be edited
	 * again as soon as the lock is released.
	 */
	public void testRowFollowsLockInSession() throws Exception {
		ReactWindowRegistry session = new ReactWindowRegistry("test");
		Window w1 = new Window(session, itemTable("SELECTED"));
		Window w2 = new Window(session, itemTable("SELECTED"));
		w1._table.attach();
		w2._table.attach();
		w1.click(_x);
		w2.click(_x);
		assertFalse(w1.isReadOnly(_x));

		w2.type(_x, "x2");
		assertTrue("Shown before the user types.", w1.isReadOnly(_x));
		assertFalse("The own lock does not matter.", w2.isReadOnly(_x));
		assertEquals("The user did nothing in this window.", List.of(), w1._messages.shown());

		// The user asks for the reason.
		w1.click(_x);
		assertEquals(List.of(TestFormLocking.lockConflictInfo(
			com.top_logic.layout.view.I18NConstants.FORM_SHOWN_READ_ONLY, _x)), w1._messages.shown());

		w2.discard(_x);
		assertFalse("The lock is free.", w1.isReadOnly(_x));
		assertTrue(w1.isNameEdited(_x));
		w1.type(_x, "x1");
		w1.commit(_x);
		assertEquals("x1", name(_x));
	}

	/**
	 * A row locked while its table is not displayed is checked when the table is displayed again.
	 */
	public void testLockWhileNotDisplayed() throws Exception {
		ReactWindowRegistry session = new ReactWindowRegistry("test");
		Window w1 = new Window(session, itemTable("SELECTED"));
		Window w2 = new Window(session, itemTable("SELECTED"));
		w1._table.attach();
		w1.click(_x);
		w1.interaction(() -> w1._table.detach());
		w2.click(_x);
		w2.type(_x, "x2");
		assertFalse(w1.isReadOnly(_x));
		w1.interaction(() -> w1._table.attach());
		assertTrue(w1.isReadOnly(_x));
	}

	/**
	 * The lock of another session is noticed by a click on the row that is selected already.
	 */
	public void testLockOfOtherSession() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		Window w2 = new Window(itemTable("SELECTED"));
		w1._table.attach();
		w1.click(_x);
		w2.click(_x);
		w2.type(_x, "x2");
		assertFalse("The thread of the other session does not touch this display.", w1.isReadOnly(_x));
		w1.click(_x);
		assertTrue(w1.isReadOnly(_x));
		w2.commit(_x);
		w1.click(_x);
		assertFalse(w1.isReadOnly(_x));
	}

	/**
	 * A user holding the lock is told so, another one who holds it.
	 */
	public void testLockMessageNamesOwner() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		w1.click(_x);
		w1.type(_x, "x1");
		LockInfo lock = single(locksOf(_x));
		TokenService tokens = TokenService.getInstance();
		assertEquals(com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT_OWN,
			tokens.createLockConflictError(lock).getErrorKey());
		becomeUser(_responsible);
		assertFalse(com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT_OWN
			.equals(tokens.createLockConflictError(lock).getErrorKey()));
	}

	/**
	 * After a new row is discarded or deleted, the row selected before is selected again.
	 */
	public void testSelectionRestoredAfterNewRow() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(selectionTable("single"), selection);
		w1._table.attach();
		w1.click(_x);

		TLObject added = w1.add();
		w1.type(added, "added");
		w1.discard(added);
		assertSame(_x, selection.get());
		assertSelected(w1, w1.row(_x));

		TLObject untouched = w1.add();
		w1.interaction(() -> w1.edit().delete(List.of(untouched)));
		assertTrue("Nothing entered, nothing asked.", w1._dialogs._open.isEmpty());
		assertNull(w1.edit().editedRow());
		assertSelected(w1, w1.row(_x));
		assertSame(_x, selection.get());

		// The row saved by adding a further one was selected before.
		TLObject first = w1.add();
		w1.type(first, "first");
		TLObject second = w1.add();
		w1.discard(second);
		assertSame(storedItem("first"), selection.get());
	}

	/**
	 * The question about a deletion names a row without a label.
	 */
	public void testDeleteQuestionForUnnamedRow() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		TLObject added = w1.add();
		w1.type(added, "new");
		w1.type(added, null);
		assertDeleteQuestion(w1, com.top_logic.layout.view.I18NConstants.TABLE_DELETE_NEW_ROW, added);
		w1.discard(added);

		w1.click(_x);
		w1.type(_x, null);
		assertEquals("The stored name.", "x", w1.edit().getDescription());
		assertDeleteQuestion(w1, com.top_logic.layout.view.I18NConstants.TABLE_DELETE_ROW__ROW.fill("x"), w1.row(_x));
		assertDeleteQuestion(w1, com.top_logic.layout.view.I18NConstants.TABLE_DELETE_ROWS__ROWS.fill("x, y"),
			w1.row(_x), w1.row(_y));
	}

	private static void assertDeleteQuestion(Window window, ResKey expected, TLObject... rows) {
		window.interaction(() -> window.edit().delete(List.of(rows)));
		String dialog = window._dialogs._open.pop().stateAsJSON();
		assertTrue(dialog, dialog.contains(Resources.getInstance().getString(expected)));
	}

	/**
	 * A form over an object that is not stored yet does not offer to save its input: the save would
	 * reach the draft only, which is dropped when its dialog is closed. A stored object is saved.
	 */
	public void testDraftIsNotSavedByQuestion() throws Exception {
		for (boolean stored : new boolean[] { false, true }) {
			TLObject object = stored ? newObject(qualified(STEP), "object")
				: TransientObjectFactory.INSTANCE.createObject(type(STEP), null);
			TableElement table = table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), "ALL",
				"<column attribute='" + NAME + "'/>");
			Window w1 = new Window(object, context -> (RowSetTableControl) table.createControl(context));
			assertTrue(w1._form.enterEditMode());
			w1.interaction(() -> w1._form.getOverlay().tUpdateByName(NAME, "entered"));
			w1.type(_x, "x1");
			assertTrue(w1._form.isDirty());

			boolean[] closed = new boolean[1];
			w1.interaction(() -> DirtyConfirmDialogControl.openDialog(w1._context, w1._dialogs, List.of(w1._form),
				() -> closed[0] = true, null));
			List<ReactButtonControl> actions = dialogActions(w1._dialogs._open.peek());
			assertEquals("Cancel, discard" + (stored ? ", save" : ""), stored ? 3 : 2, actions.size());
			w1.interaction(() -> actions.get(actions.size() - 1).executeCommand(CLICK, Map.of()));
			assertTrue(closed[0]);
			assertEquals("A row stored apart from the draft is not stored without it.", stored ? "x1" : "x", name(_x));
			assertEquals(stored ? "entered" : null, object.tValueByName(NAME));
		}
	}

	/**
	 * What a lock acquired in another window changes in the table is built in the language of the window
	 * displaying it.
	 */
	public void testLockUpdateInLanguageOfWindow() throws Exception {
		ReactWindowRegistry session = new ReactWindowRegistry("test");
		TLSubSessionContext german = subSession(Locale.GERMAN);
		TLSubSessionContext english = subSession(Locale.ENGLISH);
		Window w1 = ThreadContextManager.inContext(german, () -> {
			Window window = new Window(session, itemTable("SELECTED"));
			window._table.attach();
			window.click(_x);
			return window;
		});
		ThreadContextManager.inContext(english, () -> {
			Window w2 = new Window(session, itemTable("SELECTED"));
			w2.click(_x);
			w2.type(_x, "x2");
			assertTrue(w1.isReadOnly(_x));
			assertLanguage(w1, Locale.GERMAN, Locale.ENGLISH);
			w2.discard(_x);
			assertFalse(w1.isReadOnly(_x));
			assertLanguage(w1, Locale.GERMAN, Locale.ENGLISH);
			return null;
		});
	}

	private TLSubSessionContext subSession(Locale locale) {
		TLSubSessionContext result = (TLSubSessionContext) ThreadContextManager.getManager().newSubSessionContext();
		result.setPerson(_root);
		result.setCurrentLocale(locale);
		return result;
	}

	private static void assertLanguage(Window window, Locale expected, Locale other) {
		StringBuilder states = new StringBuilder();
		appendStates(window._table.getTableControl(), states);
		ResKey delete = com.top_logic.layout.view.I18NConstants.ATTRIBUTE_TABLE_DELETE;
		assertTrue(states.toString(), states.indexOf(Resources.getInstance(expected).getString(delete)) >= 0);
		assertEquals(states.toString(), -1, states.indexOf(Resources.getInstance(other).getString(delete)));
	}

	private static void appendStates(ReactControl control, StringBuilder result) {
		result.append(control.stateAsJSON());
		for (ReactControl child : control.displayedChildren()) {
			appendStates(child, result);
		}
	}

	/**
	 * A command writing the selection channel saves the row with unsaved input the selection leaves, or
	 * is refused if the row has errors. A selection keeping the row does not save it, and a new row
	 * nothing was entered in is dropped.
	 */
	public void testSelectionWrittenByCommand() throws Exception {
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION_CHANNEL);
		Window w1 = new Window(selectionTable("multi"), selection);
		w1._table.attach();

		w1.click(_x);
		w1.type(_x, "x1");
		w1.clickAlso(_y);
		assertStored(selection.get(), _x, _y);
		w1.interaction(() -> selection.set(_x));
		assertTrue("The edited row stays selected.", w1.edit().isDirty());

		w1.interaction(() -> selection.set(_z));
		assertEquals("Saved like by the user selecting another row.", "x1", name(_x));
		TestFormLocking.assertNotLocked(_x);
		assertSame(_z, selection.get());
		assertSelected(w1, w1.row(_z));

		w1.type(_z, null);
		try {
			w1.interaction(() -> selection.set(_x));
			fail("A row with errors is not left.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertSame("The channel keeps its value.", _z, selection.get());
		assertSelected(w1, w1.row(_z));
		assertTrue(w1.edit().isDirty());
		w1.discard(_z);

		TLObject added = w1.add();
		w1.type(added, "new");
		w1.clickAlso(_y);
		assertTrue("The new row stays selected.", w1.edit().isDirty());
		assertSame(_y, selection.get());
		w1.interaction(() -> selection.set(_x));
		assertFalse(storedItem("new").tTransient());
		assertSame("The saved row does not take the selection back.", _x, selection.get());
		assertSelected(w1, w1.row(_x));

		w1.add();
		w1.interaction(() -> selection.set(_y));
		assertNull("Nothing entered.", w1.edit().editedRow());
		assertSelected(w1, w1.row(_y));
		assertEquals(4, allItems().size());
	}

	/**
	 * A refused save brings the first cell with an error into view.
	 */
	public void testFocusOnError() throws Exception {
		Window w1 = new Window(itemTable("SELECTED"));
		w1.click(_x);
		w1.type(_x, null);
		w1.interaction(() -> {
			try {
				w1.edit().saveOrShowError();
				fail("The name is mandatory.");
			} catch (TopLogicException ex) {
				// Expected.
			}
		});
		assertFocus(w1, _x, NAME);
	}

	/**
	 * The commands of a table that offers neither rows nor new ones are not displayed: neither the one
	 * adding a row nor the ones saving and discarding it.
	 */
	public void testCommandsWithoutContainer() throws Exception {
		DefaultViewChannel step = stepChannel(null);
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), step);
		w1._table.attach();
		List<CommandModel> commands = List.of(w1._table.getAddRowCommand(), w1.edit().getSaveCommand(),
			w1.edit().getDiscardCommand());
		boolean[] announced = new boolean[1];
		w1.edit().getSaveCommand().addStateChangeListener(() -> announced[0] = true);
		for (CommandModel command : commands) {
			assertFalse(command.isVisible());
		}
		w1.interaction(() -> step.set(_step));
		assertTrue("The button follows.", announced[0]);
		for (CommandModel command : commands) {
			assertTrue(command.isVisible());
		}
		assertFalse("No row is edited.", w1.edit().getSaveCommand().isExecutable());
		String reason = Resources.getInstance().getString(com.top_logic.layout.view.I18NConstants.ERROR_NO_ROW_EDITED);
		assertEquals(reason, w1.edit().getSaveCommand().getTooltip());
		assertEquals(reason, w1.edit().getDiscardCommand().getTooltip());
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
		return treeTable("if($node.instanceOf(`" + qualified(PROJECT) + "`), $node.get(`" + qualified(PROJECT) + "#"
			+ STEPS + "`), if($node.instanceOf(`" + qualified(STEP) + "`), $node.get(`" + qualified(STEP) + "#"
			+ ITEMS + "`), []))", ITEM, attributes, "");
	}

	private static TreeTableElement treeTable(String children, String type, String attributes, String content)
			throws ConfigurationException {
		return treeTable(children, type, "SELECTED", attributes, content);
	}

	/**
	 * A tree table editing its rows itself, over a project.
	 *
	 * @param children
	 *        The function computing the children of a node.
	 * @param type
	 *        The type of the rows beside the steps.
	 * @param content
	 *        Further content in front of the columns.
	 */
	private static TreeTableElement treeTable(String children, String type, String policy, String attributes,
			String content) throws ConfigurationException {
		String xml = "<" + TREE_TABLE + " " + TreeStructureConfig.INITIAL_EXPANSION_DEPTH + "='2'"
			+ " inputs='" + PROJECT_CHANNEL + "' root='$" + PROJECT_CHANNEL + "'"
			+ " types='" + qualified(STEP) + "," + qualified(type) + "' row-edit='" + policy + "'" + attributes + ">"
			+ "<children>" + children + "</children>" + content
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

	/**
	 * A child added to a row of a tree, or to the object the tree is built from, is created and entered
	 * at the end of its composition when it is saved; nothing is stored before.
	 */
	public void testTreeChildSaved() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));

		w1.click(_step);
		TLObject item = w1.add();
		assertSame(item, w1.edit().editedRow());
		TestFormLocking.assertNotLocked(_step);
		w1.type(item, "new item");
		assertEquals(List.of("x", "y", "z"), names(_step, ITEMS));
		w1.commit(item);
		assertEquals(List.of("x", "y", "z", "new item"), names(_step, ITEMS));
		TLObject stored = (TLObject) ((List<?>) _step.tValueByName(ITEMS)).get(3);
		assertEquals(_step, stored.tContainer());
		assertEquals(Set.of(stored), w1.selected());
		assertNull(w1.edit().editedRow());

		w1.interaction(() -> w1._table.getTableControl().selectRows(Set.of()));
		TLObject step = w1.add();
		w1.type(step, "new step");
		w1.commit(step);
		assertEquals(List.of("step", "new step"), names(_project, STEPS));
		_log.assertNoErrorLogged("");
	}

	/**
	 * A copy is entered directly after the copied row, also when others have added and deleted children
	 * of the same parent since.
	 */
	public void testTreeCopySavedAtItsPosition() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));

		TLObject first = w1.copy(_x);
		w1.type(first, "x copy");
		w1.commit(first);
		assertEquals(List.of("x", "x copy", "y", "z"), names(_step, ITEMS));

		TLObject second = w1.copy(_y);
		w1.type(second, "y copy");
		newItemIn(_step, 0, "front");
		newItemIn(_step, 5, "back");
		delete(_y);
		w1.commit(second);
		assertEquals("After the nearest one before it.", List.of("front", "x", "x copy", "y copy", "z", "back"),
			names(_step, ITEMS));

		TLObject step = w1.copy(_step);
		w1.type(step, "step copy");
		w1.commit(step);
		assertEquals(List.of("step", "step copy"), names(_project, STEPS));
		assertEquals("The parts are copied.", names(_step, ITEMS),
			names((TLObject) ((List<?>) _project.tValueByName(STEPS)).get(1), ITEMS));
		_log.assertNoErrorLogged("");
	}

	/**
	 * When everything before the copied row is deleted, and the row itself, the copy is entered before
	 * the next one that is left.
	 */
	public void testTreeCopyBeforeTheRemaining() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		TLObject copy = w1.copy(_x);
		w1.type(copy, "x copy");
		delete(_x);
		w1.commit(copy);
		assertEquals(List.of("x copy", "y", "z"), names(_step, ITEMS));
	}

	/**
	 * Two sessions add a child to the same parent: both are stored, in the order they are saved.
	 */
	public void testTreeChildrenOfTwoSessions() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		Window w2 = new Window(childTable(ITEMS), projectChannel(_project));
		w1._table.attach();
		w2._table.attach();
		w1.click(_step);
		w2.click(_step);
		TLObject one = w1.add();
		w1.type(one, "one");
		TLObject two = w2.add();
		w2.type(two, "two");

		w2.commit(two);
		w1.nextRequest();
		assertSame("The row stays edited.", one, w1.edit().editedRow());
		w1.commit(one);
		assertEquals(List.of("x", "y", "z", "two", "one"), names(_step, ITEMS));
		assertEquals(List.of(), w1._messages.shown());
		assertEquals(List.of(), w2._messages.shown());
	}

	/**
	 * A lock someone else holds on the parent neither refuses a new child nor makes the parent
	 * read-only: the child is no input in the parent.
	 */
	public void testTreeChildOfLockedParent() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		w1.click(_step);
		Window w2 = new Window(childTable(ITEMS), projectChannel(_project));
		w2.click(_step);
		w2.type(_step, "renamed");
		TestFormLocking.assertLocked(_step);

		TLObject item = w1.add();
		assertFalse(w1.isReadOnly(_step));
		w1.type(item, "new item");
		w1.commit(item);
		w2.commit(_step);
		assertEquals("renamed", name(_step));
		assertEquals(List.of("x", "y", "z", "new item"), names(_step, ITEMS));
		assertEquals(List.of(), w1._messages.shown());
	}

	/**
	 * When the parent is deleted before the save, the new child cannot be saved any more: nothing is
	 * stored, and the user is told.
	 */
	public void testTreeParentDeletedBeforeSave() throws Exception {
		TLObject other = newStep("other");
		TLObject second = newStep("second");
		int count = allItems().size();
		for (TLObject parent : List.of(other, second)) {
			Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
			if (parent == second) {
				// Displayed, the table notices the deletion itself.
				w1._table.attach();
			}
			w1.click(parent);
			TLObject item = w1.add();
			w1.type(item, "lost");
			delete(parent);
			w1.interaction(() -> w1.edit().saveEditedRow());

			assertEquals(List.of(inputLost()), w1._messages.shown());
			assertNull(w1.edit().editedRow());
			assertEquals("Nothing is created.", count, allItems().size());
		}
		_log.assertNoErrorLogged("");
	}

	/**
	 * A single-valued composition that got a value since the child was added is not overwritten: the
	 * save is refused, and the child stays in the edit.
	 */
	public void testTreeChildInSingleValuedReference() throws Exception {
		Window w1 = new Window(childTable(MAIN_ITEM), projectChannel(_project));
		int count = allItems().size();
		w1.click(_step);
		TLObject added = w1.add();
		w1.type(added, "main");
		TLObject other = newPartOf(_step, "other");
		assertRefused(com.top_logic.layout.view.I18NConstants.ERROR_ROW_REFERENCE_HAS_VALUE__REFERENCE_CONTAINER,
			() -> w1.interaction(() -> w1.edit().saveEditedRow()));
		assertSame(other, _step.tValueByName(MAIN_ITEM));
		assertEquals("The object is not created without its entry.", count + 1, allItems().size());
		assertSame(added, w1.edit().editedRow());
		assertEquals("main", added.tValueByName(NAME));

		delete(other);
		w1.commit(added);
		assertEquals("main", name((TLObject) _step.tValueByName(MAIN_ITEM)));

		w1.click(_step);
		assertRefused(com.top_logic.layout.view.I18NConstants.ERROR_ROW_REFERENCE_HAS_VALUE__REFERENCE_CONTAINER,
			() -> w1.interaction(() -> w1._table.addRow()));
		assertNull("No row is added that could not be saved.", w1.edit().editedRow());
		assertEquals(Set.of(_step), w1.selected());
		w1.type(_step, "step 1");
		w1.commit(_step);
		assertEquals("main", name((TLObject) _step.tValueByName(MAIN_ITEM)));
		assertEquals(count + 1, allItems().size());
	}

	/**
	 * A parent that takes no new child any more refuses the save: nothing is stored, and the child stays
	 * in the edit.
	 */
	public void testTreeChildRefused() throws Exception {
		String projectName = name(_project);
		becomeUser(_root);
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		TLObject added = w1.add();
		w1.type(added, "added");
		rename(_project, COMPLETED);
		assertVetoed("The project is completed.", () -> w1.interaction(() -> w1.edit().saveEditedRow()));
		assertEquals(List.of("step"), names(_project, STEPS));
		assertSame(added, w1.edit().editedRow());
		assertEquals("added", added.tValueByName(NAME));

		rename(_project, projectName);
		w1.commit(added);
		assertEquals(List.of("step", "added"), names(_project, STEPS));
	}

	/**
	 * A new child given up is neither stored nor left in the buffer of its parent, also when the parent
	 * is edited in the same interaction, before the rows are read anew.
	 */
	public void testTreeChildDiscarded() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		int count = allItems().size();
		w1.click(_step);
		TLObject given = w1.add();
		w1.type(given, "given up");
		w1.discard(given);
		assertEquals(List.of(_x, _y, _z), w1.row(_step).tValueByName(ITEMS));
		w1.type(_step, "step 1");
		w1.commit(_step);
		assertEquals(Set.of(_step), w1.selected());
		TLObject next = w1.add();
		w1.type(next, "next");
		w1.commit(next);
		assertEquals(List.of("x", "y", "z", "next"), names(_step, ITEMS));

		w1.click(_step);
		TLObject again = w1.add();
		w1.type(again, "given up");
		FieldModel cell = w1.nameCell(w1.row(_step));
		w1.interaction(() -> {
			w1.edit().discardEditedRow();
			cell.setValue("step 2");
		});
		w1.commit(_step);
		assertEquals("step 2", name(_step));
		assertEquals(List.of("x", "y", "z", "next"), names(_step, ITEMS));
		assertEquals(count + 1, allItems().size());
	}

	/**
	 * A parent edited in the interaction that saves its new child does not write the list it held with
	 * the child: the child is stored once, and a child added by someone else stays.
	 */
	public void testTreeParentEditedAfterChild() throws Exception {
		Window w1 = new Window(childTable(ITEMS, "ALL"), projectChannel(_project));
		int count = allItems().size();
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		newItemIn(_step, 0, "front");
		FieldModel cell = w1.nameCell(w1.row(_step));
		w1.interaction(() -> cell.setValue("step 1"));
		assertEquals(List.of("front", "x", "y", "z", "child"), names(_step, ITEMS));
		assertSame(w1.row(_step), w1.edit().editedRow());

		w1.commit(_step);
		assertEquals("step 1", name(_step));
		assertEquals(List.of("front", "x", "y", "z", "child"), names(_step, ITEMS));
		assertEquals(count + 2, allItems().size());
		_log.assertNoErrorLogged("");
	}

	/**
	 * Adding a child to a new row saves that row first; the child is stored in the object the row was
	 * stored as.
	 */
	public void testTreeChildOfNewRow() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		TLObject step = w1.add();
		w1.type(step, "new step");
		TLObject child = w1.add();
		w1.type(child, "child");
		w1.commit(child);
		assertEquals(List.of("step", "new step"), names(_project, STEPS));
		assertEquals(List.of("child"),
			names((TLObject) ((List<?>) _project.tValueByName(STEPS)).get(1), ITEMS));
		_log.assertNoErrorLogged("");
	}

	/**
	 * A new child moved to another parent before the save is stored there alone; when that parent is
	 * deleted, the input is lost.
	 */
	public void testTreeChildMovedBeforeSave() throws Exception {
		TLObject other = newStep("other");
		for (boolean deleted : new boolean[] { false, true }) {
			int count = allItems().size();
			Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
			w1.click(_step);
			TLObject child = w1.add();
			w1.type(child, "moved");
			w1.interaction(() -> {
				w1.row(_step).tUpdateByName(ITEMS, List.of(_x, _y, _z));
				w1.row(other).tUpdateByName(ITEMS, List.of(child));
			});
			assertSame(child, w1.edit().editedRow());
			if (deleted) {
				delete(other);
				count--;
				w1.interaction(() -> w1.edit().saveEditedRow());
				assertEquals(List.of(inputLost()), w1._messages.shown());
				assertEquals(count, allItems().size());
			} else {
				w1.interaction(() -> w1.edit().saveEditedRow());
				assertEquals(List.of("moved"), names(other, ITEMS));
				assertEquals(count + 1, allItems().size());
			}
			assertEquals(List.of("x", "y", "z"), names(_step, ITEMS));
			assertNull(w1.edit().editedRow());
		}
		_log.assertNoErrorLogged("");
	}

	/**
	 * An insert function writing a reference that is no composition: the child is created on its own
	 * and entered there.
	 */
	public void testTreeChildInPlainReference() throws Exception {
		TLObject reviewed = newObject(qualified(SPEC), "reviewed");
		String reference = "`" + qualified(PROJECT) + "#" + REVIEWED_DELIVERABLES + "`";
		Window w1 = new Window(
			treeTable("if($node.instanceOf(`" + qualified(PROJECT) + "`), $node.get(" + reference + "), [])", SPEC, "",
				"<add-child create-type=\"`" + qualified(SPEC) + "`\" insert=\"$parent.add(" + reference
					+ ", $child)\"/>"),
			projectChannel(_project));
		TLObject added = w1.add();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tAddByName(REVIEWED_DELIVERABLES, reviewed);
			tx.commit();
		}
		w1.commit(added);
		Collection<?> values = (Collection<?>) _project.tValueByName(REVIEWED_DELIVERABLES);
		assertEquals(2, values.size());
		assertTrue(values.contains(reviewed));
		for (Object value : values) {
			assertNull(((TLObject) value).tContainer());
		}
	}

	/**
	 * Every value the insert function writes into the parent beside entering the child is stored with
	 * the child, under the lock of the parent; a value someone else has stored there stays.
	 */
	public void testTreeInsertWritesParent() throws Exception {
		TLObject other = newStep("other");
		Window w1 = new Window(childTableWriting(WRITE_NOTE + "; $parent.set(" + step(PREDECESSOR) + ", $project.get(`"
			+ qualified(PROJECT) + "#" + STEPS + "`).lastElement())"),
			projectChannel(_project));
		w1.click(_step);
		TLObject child = w1.add();
		assertSame("The parent is no edited row.", child, w1.edit().editedRow());
		TestFormLocking.assertLocked(_step);
		assertEquals("noted", w1.row(_step).tValueByName(NOTE));
		w1.type(child, "child");
		assertNull("Stored with the child.", _step.tValueByName(NOTE));
		newItemIn(_step, 0, "front");
		set(_step, SECRET, "changed");

		w1.commit(child);
		assertEquals("noted", _step.tValueByName(NOTE));
		assertEquals(other, _step.tValueByName(PREDECESSOR));
		assertEquals("changed", _step.tValueByName(SECRET));
		assertEquals(List.of("front", "x", "y", "z", "child"), names(_step, ITEMS));
		TestFormLocking.assertNotLocked(_step);
		assertEquals(List.of(), w1._messages.shown());
		_log.assertNoErrorLogged("");
	}

	/**
	 * Discarding the child takes the values written with it back, and releases the lock of the parent.
	 */
	public void testTreeInsertDiscarded() throws Exception {
		Window w1 = new Window(childTableWriting(WRITE_NOTE), projectChannel(_project));
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		FieldModel cell = w1.nameCell(w1.row(_step));
		w1.interaction(() -> {
			w1.edit().discardEditedRow();
			TestFormLocking.assertNotLocked(_step);
			assertNull(w1.row(_step).tValueByName(NOTE));
			// Before the rows are read anew: saving the parent must not write the values.
			cell.setValue("step 1");
		});
		w1.commit(_step);
		assertEquals("step 1", name(_step));
		assertNull(_step.tValueByName(NOTE));
		assertEquals(List.of("x", "y", "z"), names(_step, ITEMS));
		TestFormLocking.assertNotLocked(_step);
	}

	/**
	 * A child whose insert function changes more of the parent than its children is not added while
	 * someone else holds the lock of the parent: the user is told, and nothing of the child is left.
	 */
	public void testTreeInsertIntoLockedParent() throws Exception {
		Window w1 = new Window(childTableWriting(WRITE_NOTE), projectChannel(_project));
		w1.click(_step);
		Window w2 = new Window(childTableWriting(WRITE_NOTE), projectChannel(_project));
		w2.click(_step);
		w2.type(_step, "renamed");

		int rows = w1._table.session().currentRows().size();
		w1.interaction(() -> assertNull(w1._table.addRow()));
		assertLocked(w1, rows);
		w1.interaction(() -> assertNull("The copy of an item is inserted the same way.",
			w1._table.copyRow(w1.row(_x))));
		assertLocked(w1, rows);

		w2.commit(_step);
		w1.nextRequest();
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		w1.commit(child);
		assertEquals("renamed", name(_step));
		assertEquals("noted", _step.tValueByName(NOTE));
		assertEquals(List.of("x", "y", "z", "child"), names(_step, ITEMS));
	}

	private void assertLocked(Window window, int rows) {
		assertEquals(TestFormLocking.namedConflictInfo(com.top_logic.layout.view.I18NConstants.ROW_NOT_ADDED, _step),
			window._messages.shown().get(window._messages.shown().size() - 1));
		assertNull(window.edit().editedRow());
		assertEquals(rows, window._table.session().currentRows().size());
		assertNull(window.row(_step).tValueByName(NOTE));
		assertEquals(List.of(_x, _y, _z), window.row(_step).tValueByName(ITEMS));
		assertEquals(Set.of(_step), window.selected());
	}

	/**
	 * A child whose insert function writes a value of the parent the user may not write is not added. A
	 * right lost later refuses the save, which stores nothing.
	 */
	public void testTreeInsertWithoutRight() throws Exception {
		becomeUser(_responsible);
		Window w1 = new Window(childTableWriting("$parent.set(" + step(SECRET) + ", 'x')"), projectChannel(_project));
		w1.click(_step);
		try {
			w1.interaction(() -> w1._table.addRow());
			fail("The user may not write the value.");
		} catch (TopLogicException expected) {
			// The missing right.
		}
		assertNull(w1.edit().editedRow());
		assertNull(w1.row(_step).tValueByName(SECRET));
		TestFormLocking.assertNotLocked(_step);

		Window w2 = new Window(childTableWriting(WRITE_NOTE), projectChannel(_project));
		w2.click(_step);
		TLObject child = w2.add();
		w2.type(child, "child");
		set(_project, RESPONSIBLE, null);
		try {
			w2.interaction(() -> w2.edit().saveEditedRow());
			fail("The user may not save any more.");
		} catch (TopLogicException expected) {
			assertNull(_step.tValueByName(NOTE));
			assertEquals(List.of("x", "y", "z"), names(_step, ITEMS));
		}
	}

	/**
	 * A new child dropped because a commit takes the right to create it takes the values written with it
	 * along: a later edit of the parent does not store them.
	 */
	public void testTreeInsertDroppedByCommit() throws Exception {
		becomeUser(_responsible);
		Window w1 = new Window(childTable(ITEMS, "ALL", WRITE_NOTE), projectChannel(_project));
		w1._table.attach();
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		TestFormLocking.assertLocked(_step);
		set(_project, RESPONSIBLE, null);
		w1.nextRequest();
		assertNull(w1.edit().editedRow());
		TestFormLocking.assertNotLocked(_step);

		set(_project, RESPONSIBLE, _responsible);
		w1.nextRequest();
		w1.type(_step, "step 1");
		w1.commit(_step);
		assertEquals("step 1", name(_step));
		assertNull(_step.tValueByName(NOTE));
		assertEquals(List.of("x", "y", "z"), names(_step, ITEMS));

		// A right that holds in the parent only.
		TLObject own = newOwnProject("own");
		Window w2 = new Window(projectTable(TASKS, TASK), projectChannel(own));
		w2._table.attach();
		TLObject task = w2.add();
		w2.type(task, "task");
		w2.nextRequest();
		assertSame(task, w2.edit().editedRow());
		rename(own, COMPLETED);
		w2.nextRequest();
		assertNull(w2.edit().editedRow());
		_log.assertNoErrorLogged("");
	}

	/**
	 * A value of the parent that violates a constraint is not stored with the child: the save is
	 * refused, as the save of the parent would be.
	 */
	public void testTreeInsertViolatingConstraint() throws Exception {
		set(_step, "state", "mandatory");
		set(_step, "remark", "remark");
		Window w1 = new Window(childTableWriting("$parent.set(" + step("remark") + ", null)"),
			projectChannel(_project));
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		try {
			w1.interaction(() -> w1.edit().saveEditedRow());
			fail("The remark is mandatory.");
		} catch (TopLogicException expected) {
			assertEquals("remark", _step.tValueByName("remark"));
			assertEquals(List.of("x", "y", "z"), names(_step, ITEMS));
			assertSame(child, w1.edit().editedRow());
		}
	}

	/**
	 * A failing insert function leaves neither a row nor a value.
	 */
	public void testTreeInsertFailing() throws Exception {
		Window w1 = new Window(childTableWriting(WRITE_NOTE + "; throw('failed')"), projectChannel(_project));
		w1.click(_step);
		int rows = w1._table.session().currentRows().size();
		try {
			w1.interaction(() -> w1._table.addRow());
			fail("The insert function fails.");
		} catch (RuntimeException expected) {
			assertEquals(rows, w1._table.session().currentRows().size());
			assertNull(w1.row(_step).tValueByName(NOTE));
			assertEquals(List.of(_x, _y, _z), w1.row(_step).tValueByName(ITEMS));
		}
	}

	/**
	 * An input in the parent replacing a value the insert function has written there is an edit of the
	 * parent, not a part of the child saved before.
	 */
	public void testTreeInsertedValueOverwritten() throws Exception {
		Window w1 = new Window(childTableWriting("$parent.set(" + step(NAME) + ", 'by insert')"), projectChannel(_project));
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		FieldModel cell = w1.nameCell(w1.row(_step));
		w1.interaction(() -> cell.setValue("by user"));
		assertEquals("by insert", name(_step));
		assertEquals(List.of("x", "y", "z", "child"), names(_step, ITEMS));
		assertSame(w1.row(_step), w1.edit().editedRow());
		TestFormLocking.assertLocked(_step);
		w1.commit(_step);
		assertEquals("by user", name(_step));
		assertEquals(List.of("x", "y", "z", "child"), names(_step, ITEMS));
		TestFormLocking.assertNotLocked(_step);
	}

	/**
	 * A new child is offered by the right to create it in the parent: not by the right to create the
	 * type at all, which alone neither offers nor denies it.
	 */
	public void testTreeChildOfferedByPlace() throws Exception {
		TLObject own = newOwnProject("own");
		becomeUser(_responsible);

		Window inParentOnly = new Window(projectTable(TASKS, TASK), projectChannel(own));
		assertTrue(inParentOnly._table.getAddRowCommand().isExecutable());
		TLObject task = inParentOnly.add();
		inParentOnly.type(task, "task");
		inParentOnly.commit(task);
		assertEquals(List.of("task"), names(own, TASKS));
		TLObject copy = inParentOnly.copy((TLObject) ((List<?>) own.tValueByName(TASKS)).get(0));
		inParentOnly.type(copy, "copy");
		inParentOnly.commit(copy);
		assertEquals(List.of("task", "copy"), names(own, TASKS));

		// Creating a step without a container is not restricted.
		Window globallyOnly = new Window(projectTable(STEPS, STEP), projectChannel(_otherProject));
		assertEquals(List.of(), globallyOnly._table.createTypes());
		assertFalse(globallyOnly._table.getAddRowCommand().isExecutable());
		assertNull(globallyOnly._table.addRow());

		Window both = new Window(projectTable(STEPS, STEP), projectChannel(own));
		TLObject step = both.add();
		both.type(step, "step");
		both.commit(step);
		assertEquals(List.of("step"), names(own, STEPS));

		// Offered for the items of the step, but put into a composition the user may not write.
		Window elsewhere = new Window(childTable(LOCKED_ITEMS), projectChannel(_project));
		elsewhere.click(_step);
		int rows = elsewhere._table.session().currentRows().size();
		assertRefused(com.top_logic.element.model.copy.I18NConstants.ERROR_PERSIST_PERMISSION_DENIED__TYPE,
			() -> elsewhere.interaction(() -> elsewhere._table.addRow()));
		assertEquals("Refused before anything is entered.", rows, elsewhere._table.session().currentRows().size());

		Window nowhere = new Window(projectTable("deliverables", "Plan"), projectChannel(own));
		assertEquals(List.of(), nowhere._table.createTypes());
		assertNull(nowhere._table.addRow());
	}

	/** A tree table of the values of a composition of a project, adding objects of the given type. */
	private static TreeTableElement projectTable(String composition, String type) throws ConfigurationException {
		String reference = "`" + qualified(PROJECT) + "#" + composition + "`";
		return treeTable("if($node.instanceOf(`" + qualified(PROJECT) + "`), $node.get(" + reference + "), [])", type,
			"", "<add-child create-type=\"`" + qualified(type) + "`\" insert=\"$parent.add(" + reference
				+ ", $child)\"/>");
	}

	/**
	 * A new child moved to another parent keeps its input when the parent it was added to is deleted,
	 * and is stored where it is.
	 */
	public void testTreeMovedChildSurvivesFormerParent() throws Exception {
		TLObject other = newStep("other");
		for (boolean displayed : new boolean[] { false, true }) {
			TLObject former = newStep("former");
			Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
			if (displayed) {
				w1._table.attach();
			}
			w1.click(former);
			TLObject child = w1.add();
			w1.type(child, "moved");
			w1.interaction(() -> {
				w1.row(former).tUpdateByName(ITEMS, List.of());
				w1.row(other).tUpdateByName(ITEMS, List.of(child));
			});
			assertEquals(other, ((TLObjectOverlay) child.tContainer()).getBase());
			delete(former);
			w1.nextRequest();
			assertSame(child, w1.edit().editedRow());
			assertEquals("moved", child.tValueByName(NAME));

			w1.interaction(() -> w1.edit().saveEditedRow());
			assertEquals(List.of(), w1._messages.shown());
			assertEquals(List.of("moved"), names(other, ITEMS));
			delete((TLObject) ((List<?>) other.tValueByName(ITEMS)).get(0));
		}
		_log.assertNoErrorLogged("");
	}

	/**
	 * A copy of the last child is entered directly after it, also when others have added children at the
	 * end meanwhile; without its source, after the nearest child before it.
	 */
	public void testTreeCopyOfLastChild() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		TLObject copy = w1.copy(_z);
		w1.type(copy, "z copy");
		newItemIn(_step, 3, "back");
		w1.commit(copy);
		assertEquals(List.of("x", "y", "z", "z copy", "back"), names(_step, ITEMS));

		TLObject back = (TLObject) ((List<?>) _step.tValueByName(ITEMS)).get(4);
		TLObject second = w1.copy(back);
		w1.type(second, "back copy");
		newItemIn(_step, 5, "end");
		delete(back);
		w1.commit(second);
		assertEquals(List.of("x", "y", "z", "z copy", "back copy", "end"), names(_step, ITEMS));

		w1.click(_step);
		TLObject added = w1.add();
		w1.type(added, "added");
		newItemIn(_step, 6, "later end");
		w1.commit(added);
		assertEquals("A new child goes to the end.",
			List.of("x", "y", "z", "z copy", "back copy", "end", "later end", "added"), names(_step, ITEMS));
	}

	/**
	 * In an ordered reference that is no composition, a copy is stored directly after its source as well;
	 * where the insert function has put it between others, it stays there.
	 */
	public void testTreeCopyInOrderedReference() throws Exception {
		set(_step, FOCUS_ITEMS, List.of(_x, _y, _z));
		Window w1 = new Window(insertingTable(FOCUS_ITEMS, "$parent.add(" + step(FOCUS_ITEMS) + ", $child)"),
			stepRoot());
		TLObject copy = w1.copy(_x);
		assertEquals(1, w1.rowIndex(copy));
		w1.type(copy, "x copy");
		insert(_step, FOCUS_ITEMS, 1, "other");
		w1.commit(copy);
		assertEquals(List.of("x", "x copy", "other", "y", "z"), names(_step, FOCUS_ITEMS));

		for (String reference : List.of(ITEMS, FOCUS_ITEMS)) {
			set(_step, reference, List.of(_x, _y, _z));
			Window w2 =
				new Window(insertingTable(reference, "$parent.add(" + step(reference) + ", 1, $child)"), stepRoot());
			TLObject second = w2.copy(_z);
			assertEquals(1, w2.rowIndex(second));
			w2.type(second, "second");
			w2.commit(second);
			assertEquals("The function has chosen the place.", List.of("x", "second", "y", "z"),
				names(_step, reference));
		}
		_log.assertNoErrorLogged("");
	}

	/**
	 * An insert function that takes a sibling out and reverses the others: both is stored with the child,
	 * under the lock of the parent, and what others have added stays. A sibling taken out of a
	 * composition is deleted, one of another reference is not.
	 */
	public void testTreeInsertChangesSiblings() throws Exception {
		for (String reference : List.of(ITEMS, FOCUS_ITEMS)) {
			TLObject removed = newObject(qualified(ITEM), "removed");
			set(_step, reference, List.of(removed, _x, _y, _z));
			Window w1 = new Window(insertingTable(reference, CHANGE_SIBLINGS.formatted(step(reference))), stepRoot());
			TLObject child = w1.add();
			assertEquals(0, w1.rowIndex(child));
			TestFormLocking.assertLocked(_step);
			w1.type(child, "child");
			insert(_step, reference, 2, "other");
			assertEquals("Stored with the child.", List.of("removed", "x", "other", "y", "z"), names(_step, reference));

			w1.commit(child);
			assertEquals(List.of("child", "z", "other", "y", "x"), names(_step, reference));
			assertEquals(!reference.equals(ITEMS), removed.tValid());
			TestFormLocking.assertNotLocked(_step);
			assertEquals(List.of(), w1._messages.shown());
			w1.nextRequest();
			assertEquals(5, w1._table.session().currentRows().size());
		}
		_log.assertNoErrorLogged("");
	}

	/** Discarding the child leaves the siblings as they are stored. */
	public void testTreeInsertChangingSiblingsDiscarded() throws Exception {
		Window w1 = new Window(insertingTable(ITEMS, CHANGE_SIBLINGS.formatted(step(ITEMS))), stepRoot());
		TLObject child = w1.add();
		w1.type(child, "child");
		w1.discard(child);
		assertEquals(List.of(_x, _y, _z), _step.tValueByName(ITEMS));
		assertEquals(0, w1.rowIndex(w1.row(_x)));
		assertEquals(2, w1.rowIndex(w1.row(_z)));
		TestFormLocking.assertNotLocked(_step);
	}

	/**
	 * While someone else holds the lock of the parent, a child whose insert function changes its siblings
	 * is not added; one that is merely entered between them is.
	 */
	public void testTreeInsertChangingSiblingsOfLockedParent() throws Exception {
		Window w1 = new Window(insertingTable(ITEMS, CHANGE_SIBLINGS.formatted(step(ITEMS))), stepRoot());
		Window adding = new Window(insertingTable(ITEMS, "$parent.set(" + step(ITEMS) + ", concat($child, $parent.get("
			+ step(ITEMS) + ")))"), stepRoot());
		Window w2 = new Window(childTable(ITEMS), projectChannel(_project));
		w2.click(_step);
		w2.type(_step, "renamed");

		w1.interaction(() -> assertNull(w1._table.addRow()));
		assertEquals(
			List.of(TestFormLocking.namedConflictInfo(com.top_logic.layout.view.I18NConstants.ROW_NOT_ADDED, _step)),
			w1._messages.shown());
		assertEquals(3, w1._table.session().currentRows().size());

		TLObject child = adding.add();
		adding.type(child, "child");
		adding.commit(child);
		assertEquals(List.of("child", "x", "y", "z"), names(_step, ITEMS));
		assertEquals(List.of(), adding._messages.shown());
	}

	/**
	 * A script does not find a sibling the user may not discover: writing the list it has read keeps that
	 * sibling, and is no change of the siblings.
	 */
	public void testTreeInsertBesideHiddenSibling() throws Exception {
		TLObject foreign = newObject(qualified(STEP), "foreign");
		insert(foreign, ITEMS, 0, "hidden");
		TLObject hidden = (TLObject) ((List<?>) foreign.tValueByName(ITEMS)).get(0);
		set(_otherProject, STEPS, List.of(foreign));
		set(_step, FOCUS_ITEMS, List.of(hidden, _x));
		becomeUser(_responsible);
		Window w1 = new Window(insertingTable(FOCUS_ITEMS, "$parent.set(" + step(FOCUS_ITEMS) + ", concat($parent.get("
			+ step(FOCUS_ITEMS) + "), $child))"), stepRoot());
		TLObject child = w1.add();
		TestFormLocking.assertNotLocked(_step);
		w1.type(child, "child");
		w1.commit(child);
		assertEquals(List.of("hidden", "x", "child"), names(_step, FOCUS_ITEMS));
	}

	/**
	 * A sibling of a composition is taken out only by a user who may delete it, as by a form.
	 */
	public void testTreeInsertRemovingSiblingWithoutRight() throws Exception {
		TLObject report = newPart(_project, REPORTS, REPORT);
		becomeUser(_responsible);
		String reports = "`" + qualified(PROJECT) + "#" + REPORTS + "`";
		Window w1 = new Window(treeTable("if($node.instanceOf(`" + qualified(PROJECT) + "`), $node.get(" + reports
			+ "), [])", REPORT, "", "<add-child create-type=\"`" + qualified(REPORT) + "`\" insert=\"$parent.set("
			+ reports + ", [$child])\"/>"), projectChannel(_project));
		assertRefused(DELETE_PERMISSION_DENIED__OBJECT, () -> w1.interaction(() -> w1._table.addRow()));
		assertEquals(1, w1._table.session().currentRows().size());
		assertEquals(List.of(report), _project.tValueByName(REPORTS));
		TestFormLocking.assertNotLocked(_project);
	}

	/**
	 * Siblings an insert function moves into the new child are parts of the child after the save.
	 */
	public void testTreeInsertMovingSiblingsIntoChild() throws Exception {
		TLObject other = newStep("other");
		String steps = "`" + qualified(PROJECT) + "#" + STEPS + "`";
		Window w1 = new Window(treeTable("if($node.instanceOf(`" + qualified(PROJECT) + "`), $node.get(" + steps
			+ "), [])", STEP, "", "<add-child create-type=\"`" + qualified(STEP) + "`\" insert=\"{ siblings = $parent.get("
			+ steps + "); $parent.set(" + steps + ", [$child]); $child.set(" + step(SUBSTEPS)
			+ ", $siblings) }\"/>"), projectChannel(_project));
		TLObject child = w1.add();
		w1.type(child, "group");
		w1.commit(child);
		assertEquals(List.of("group"), names(_project, STEPS));
		TLObject group = (TLObject) ((List<?>) _project.tValueByName(STEPS)).get(0);
		assertEquals(List.of(_step, other), group.tValueByName(SUBSTEPS));
		assertSame(group, _step.tContainer());
		_log.assertNoErrorLogged("");
	}

	/**
	 * What a value listener of the new child changes in the parent after the child was added is stored with
	 * the child, under the lock of the parent: a sibling taken out, a new order, another value. What others
	 * have added since stays, also when the listener writes a second time.
	 */
	public void testTreeListenerChangesParent() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		int steps = names(_project, STEPS).size();
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		TestFormLocking.assertNotLocked(_step);
		insert(_step, ITEMS, 1, "early");
		act(w1, child, "change");
		assertSame("The child stays edited.", child, w1.edit().editedRow());
		TestFormLocking.assertLocked(_step);
		insert(_step, ITEMS, 0, "late");
		act(w1, child, "note");
		assertSame(child, w1.edit().editedRow());
		assertEquals("noted", w1.row(_step).tValueByName(NOTE));
		assertNull("Stored with the child.", _step.tValueByName(NOTE));
		assertEquals(List.of("late", "x", "early", "y", "z"), names(_step, ITEMS));

		w1.commit(child);
		assertEquals(List.of("late", "child", "z", "early", "x"), names(_step, ITEMS));
		assertFalse("Taken out of a composition.", _y.tValid());
		assertEquals("noted", _step.tValueByName(NOTE));
		assertEquals(steps, names(_project, STEPS).size());
		TestFormLocking.assertNotLocked(_step);
		assertNull(w1.edit().editedRow());
		assertEquals(List.of(), w1._messages.shown());
		_log.assertNoErrorLogged("");
	}

	/**
	 * Siblings put back into their stored order are no change of the parent any more: the new child is
	 * entered, and an order others have stored meanwhile stays.
	 */
	public void testTreeListenerRestoresSiblings() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		act(w1, child, "restore");
		w1.interaction(() -> child.tUpdateByName(ACTION, null));
		act(w1, child, "restore");
		set(_step, ITEMS, List.of(_y, _x, _z));
		w1.commit(child);
		assertEquals(List.of("y", "x", "z", "child"), names(_step, ITEMS));
	}

	/** Discarding the child takes back what its value listener has changed in the parent. */
	public void testTreeListenerDiscarded() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		w1.click(_step);
		TLObject child = w1.add();
		act(w1, child, "change");
		act(w1, child, "note");
		FieldModel cell = w1.nameCell(w1.row(_step));
		w1.interaction(() -> {
			w1.edit().discardEditedRow();
			TestFormLocking.assertNotLocked(_step);
			assertNull(w1.row(_step).tValueByName(NOTE));
			assertEquals(List.of(_x, _y, _z), w1.row(_step).tValueByName(ITEMS));
			cell.setValue("step 1");
		});
		w1.commit(_step);
		assertEquals("step 1", name(_step));
		assertNull(_step.tValueByName(NOTE));
		assertEquals(List.of(_x, _y, _z), _step.tValueByName(ITEMS));
		_log.assertNoErrorLogged("");
	}

	/**
	 * While someone else holds the lock of the parent, a change of the parent by a value listener of the
	 * child is taken back and the user is told; the child, its input and its position stay. A listener that
	 * merely moves the child needs no lock.
	 */
	public void testTreeListenerInLockedParent() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		Window w2 = new Window(childTable(ITEMS), projectChannel(_project));
		w2.click(_step);
		w2.type(_step, "renamed");

		String locked = TestFormLocking.namedConflictInfo(
			com.top_logic.layout.view.I18NConstants.CELL_VALUE_NOT_SAVED, _step);
		act(w1, child, "change");
		assertEquals(List.of(locked), w1._messages.shown());
		assertEquals(List.of("x", "y", "z", "child"), names(w1.row(_step), ITEMS));
		act(w1, child, "note");
		assertEquals(List.of(locked, locked), w1._messages.shown());
		assertNull(w1.row(_step).tValueByName(NOTE));
		assertSame(child, w1.edit().editedRow());
		assertEquals("child", child.tValueByName(NAME));
		assertEquals("note", child.tValueByName(ACTION));

		act(w1, child, "first");
		assertEquals(2, w1._messages.shown().size());
		w1.commit(child);
		assertEquals(List.of("child", "x", "y", "z"), names(_step, ITEMS));
		assertNull(_step.tValueByName(NOTE));
		w2.commit(_step);
		assertEquals("renamed", name(_step));
		_log.assertNoErrorLogged("");
	}

	/**
	 * A value listener that writes a value of the parent the user may not write changes nothing there; the
	 * child stays edited, with its input. A value violating a constraint refuses the save.
	 */
	public void testTreeListenerRefused() throws Exception {
		set(_step, "state", "mandatory");
		set(_step, "remark", "remark");
		becomeUser(_responsible);
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		w1.click(_step);
		TLObject child = w1.add();
		try {
			act(w1, child, "secret");
			fail("The user may not write the value.");
		} catch (TopLogicException expected) {
			// The missing right.
		}
		assertNull(w1.row(_step).tValueByName(SECRET));
		TestFormLocking.assertNotLocked(_step);
		assertSame(child, w1.edit().editedRow());
		assertTrue("The input is not lost silently.", w1.edit().isDirty());
		w1.type(child, "child");

		act(w1, child, "no remark");
		try {
			w1.interaction(() -> w1.edit().saveEditedRow());
			fail("The remark is mandatory.");
		} catch (TopLogicException expected) {
			assertEquals("remark", _step.tValueByName("remark"));
			assertEquals(List.of("x", "y", "z"), names(_step, ITEMS));
			assertSame(child, w1.edit().editedRow());
		}
	}

	/**
	 * Code writing the reference that holds the new child changes the siblings like a value listener of the
	 * child does.
	 */
	public void testTreeSiblingsChangedByCode() throws Exception {
		Window w1 = new Window(childTable(ITEMS), projectChannel(_project));
		w1.click(_step);
		TLObject child = w1.add();
		w1.type(child, "child");
		insert(_step, ITEMS, 1, "other");
		w1.interaction(() -> w1.row(_step).tUpdateByName(ITEMS, List.of(_z, child, _x)));
		TestFormLocking.assertLocked(_step);
		assertSame(child, w1.edit().editedRow());
		w1.commit(child);
		assertEquals(List.of("z", "child", "other", "x"), names(_step, ITEMS));
		assertFalse(_y.tValid());

		// Refused by a foreign lock.
		Window w2 = new Window(childTable(ITEMS), projectChannel(_project));
		w2.click(_step);
		w1.click(_step);
		TLObject second = w1.add();
		w1.type(second, "second");
		w2.type(_step, "renamed");
		w1.interaction(() -> w1.row(_step).tUpdateByName(ITEMS, List.of(second)));
		assertEquals(1, w1._messages.shown().size());
		assertEquals(List.of("z", "child", "other", "x", "second"), names(w1.row(_step), ITEMS));
		w1.commit(second);
		assertEquals(List.of("z", "child", "other", "x", "second"), names(_step, ITEMS));
	}

	/**
	 * A value listener of a new top-level child changes the object the tree is built from the same way.
	 */
	public void testTreeListenerChangesRoot() throws Exception {
		Window w1 = new Window(insertingTable(ITEMS, "$parent.add(" + step(ITEMS) + ", $child)"), stepRoot());
		TLObject child = w1.add();
		w1.type(child, "child");
		act(w1, child, "note");
		act(w1, child, "change");
		TestFormLocking.assertLocked(_step);
		w1.commit(child);
		assertEquals("noted", _step.tValueByName(NOTE));
		assertEquals(List.of("child", "z", "x"), names(_step, ITEMS));
		TestFormLocking.assertNotLocked(_step);
	}

	/**
	 * What a value listener of a new or copied row of a flat table writes into the container is stored with
	 * the row, under the lock of the container, not before.
	 */
	public void testListenerChangesContainer() throws Exception {
		for (boolean copied : new boolean[] { false, true }) {
			String message = "copied: " + copied;
			set(_step, NOTE, null);
			set(_step, ITEMS, List.of(_x, _y, _z));
			Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), stepChannel(_step));
			TLObject row = copied ? w1.copy(_x) : w1.add();
			w1.type(row, "row");
			TestFormLocking.assertNotLocked(_step);
			act(w1, row, "note");
			assertNull(message + ", stored with the row.", _step.tValueByName(NOTE));
			assertEquals(message, "noted", row.tContainer().tValueByName(NOTE));
			TestFormLocking.assertLocked(_step);
			assertSame(message, row, w1.edit().editedRow());
			insert(_step, ITEMS, 0, "other");
			set(_step, SECRET, "changed");

			w1.commit(row);
			assertEquals(message, "noted", _step.tValueByName(NOTE));
			assertEquals(message, "changed", _step.tValueByName(SECRET));
			assertEquals(message, copied ? List.of("other", "x", "row", "y", "z") : List.of("other", "x", "y", "z", "row"),
				names(_step, ITEMS));
			TestFormLocking.assertNotLocked(_step);
			assertEquals(message, List.of(), w1._messages.shown());
		}
		_log.assertNoErrorLogged("");
	}

	/** Objects of the container a value listener takes out or reorders are stored as a delta. */
	public void testListenerChangesSiblingsInContainer() throws Exception {
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), stepChannel(_step));
		TLObject row = w1.add();
		w1.type(row, "row");
		act(w1, row, "change");
		assertEquals(List.of(_x, _y, _z), _step.tValueByName(ITEMS));
		insert(_step, ITEMS, 1, "other");
		w1.commit(row);
		assertEquals(List.of("z", "other", "x", "row"), names(_step, ITEMS));
		assertFalse(_y.tValid());
		_log.assertNoErrorLogged("");
	}

	/** Discarding the row takes back what its value listener has written into the container. */
	public void testListenerInContainerDiscarded() throws Exception {
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), stepChannel(_step));
		TLObject discarded = w1.add();
		w1.type(discarded, "discarded");
		act(w1, discarded, "note");
		w1.discard(discarded);
		TestFormLocking.assertNotLocked(_step);
		assertNull(_step.tValueByName(NOTE));

		TLObject next = w1.add();
		assertNull(next.tContainer().tValueByName(NOTE));
		w1.type(next, "next");
		w1.commit(next);
		assertNull(_step.tValueByName(NOTE));
		assertEquals(List.of("x", "y", "z", "next"), names(_step, ITEMS));
	}

	/**
	 * A write into the container is taken back while someone else holds its lock, or without the right to
	 * write; the row stays. A value violating a constraint refuses the save.
	 */
	public void testListenerInContainerRefused() throws Exception {
		set(_step, "state", "mandatory");
		set(_step, "remark", "remark");
		becomeUser(_responsible);
		Window w1 = new Window(containerTable(STEP, ITEMS, ITEM), stepChannel(_step));
		TLObject row = w1.add();
		w1.type(row, "row");
		try {
			act(w1, row, "secret");
			fail("The user may not write the value.");
		} catch (TopLogicException expected) {
			// The missing right.
		}
		assertNull(_step.tValueByName(SECRET));
		assertNull(row.tContainer().tValueByName(SECRET));
		TestFormLocking.assertNotLocked(_step);

		Window w2 = new Window(childTable(ITEMS), projectChannel(_project));
		w2.click(_step);
		w2.type(_step, "renamed");
		act(w1, row, "note");
		assertEquals(List.of(TestFormLocking.namedConflictInfo(
			com.top_logic.layout.view.I18NConstants.CELL_VALUE_NOT_SAVED, _step)), w1._messages.shown());
		assertNull(row.tContainer().tValueByName(NOTE));
		assertSame(row, w1.edit().editedRow());
		w2.commit(_step);

		act(w1, row, "no remark");
		assertEquals("remark", _step.tValueByName("remark"));
		try {
			w1.interaction(() -> w1.edit().saveEditedRow());
			fail("The remark is mandatory.");
		} catch (TopLogicException expected) {
			assertEquals("remark", _step.tValueByName("remark"));
			assertEquals(List.of("x", "y", "z"), names(_step, ITEMS));
			assertSame(row, w1.edit().editedRow());
		}
	}

	/**
	 * What the script filling a new row writes into the container is stored with the row as well. The row
	 * is not added while someone else holds the lock of the container, or without the right to write.
	 */
	public void testInitializationChangesContainer() throws Exception {
		Window w1 = new Window(tableInitializingContainer(NOTE), stepChannel(_step));
		TLObject discarded = w1.add();
		TestFormLocking.assertLocked(_step);
		assertNull(_step.tValueByName(NOTE));
		w1.discard(discarded);
		TestFormLocking.assertNotLocked(_step);
		assertNull(_step.tValueByName(NOTE));

		Window w2 = new Window(childTable(ITEMS), projectChannel(_project));
		w2.click(_step);
		w2.type(_step, "renamed");
		w1.interaction(() -> assertNull(w1._table.addRow()));
		assertEquals(
			List.of(TestFormLocking.namedConflictInfo(com.top_logic.layout.view.I18NConstants.ROW_NOT_ADDED, _step)),
			w1._messages.shown());
		assertEquals(3, w1._table.session().currentRows().size());
		w2.commit(_step);

		TLObject added = w1.add();
		w1.commit(added);
		assertEquals("noted", _step.tValueByName(NOTE));
		assertEquals(List.of("x", "y", "z", "initial"), names(_step, ITEMS));

		becomeUser(_responsible);
		Window denied = new Window(tableInitializingContainer(SECRET), stepChannel(_step));
		try {
			denied.interaction(() -> denied._table.addRow());
			fail("The user may not write the value.");
		} catch (TopLogicException expected) {
			assertEquals(4, denied._table.session().currentRows().size());
			assertNull(_step.tValueByName(SECRET));
			TestFormLocking.assertNotLocked(_step);
		}
	}

	/** In a form that edits the container, a value listener of a new row writes into the form. */
	public void testListenerChangesContainerInForm() throws Exception {
		TableElement table = containerTable(STEP, ITEMS, ITEM);
		Window w1 = new Window(_step, context -> (RowSetTableControl) table.createControl(context), stepChannel(_step));
		assertTrue(w1._form.enterEditMode());
		TLObject row = w1.add();
		w1.type(row, "row");
		act(w1, row, "note");
		assertNull(_step.tValueByName(NOTE));
		assertEquals("noted", w1._form.getOverlay().tValueByName(NOTE));
		w1.interaction(w1._form::executeSave);
		assertEquals("noted", _step.tValueByName(NOTE));
		assertEquals(List.of("x", "y", "z", "row"), names(_step, ITEMS));
	}

	/** Lets the value listener of the given new item do what the given value stands for. */
	private static void act(Window window, TLObject child, String action) {
		window.interaction(() -> child.tUpdateByName(ACTION, action));
	}

	/** Name of an attribute of an {@link #ITEM}, whose value listener changes the container of the item. */
	private static final String ACTION = "action";

	/** Takes the object named "removed" out of the reference and reverses the others, behind the child. */
	private static final String CHANGE_SIBLINGS =
		"$parent.set(%1$s, concat($child, $parent.get(%1$s).filter(i -> $i.get(`" + qualified(ITEM) + "#" + NAME
			+ "`) != 'removed').reverse()))";

	private DefaultViewChannel stepRoot() {
		return projectChannel(_step);
	}

	/** A tree table of the items in the given reference of a step, adding a child by the given script. */
	private static TreeTableElement insertingTable(String reference, String insert) throws ConfigurationException {
		return treeTable("if($node.instanceOf(`" + qualified(STEP) + "`), $node.get(" + step(reference) + "), [])",
			ITEM, "", "<add-child create-type=\"`" + qualified(ITEM) + "`\" insert=\"" + insert + "\"/>");
	}

	private static String step(String attribute) {
		return "`" + qualified(STEP) + "#" + attribute + "`";
	}

	private static TreeTableElement childTable(String reference, String policy) throws ConfigurationException {
		return childTable(reference, policy, "null");
	}

	/**
	 * A {@link #childTable(String)} whose insert function does the given after adding an item to a step.
	 */
	private static TreeTableElement childTableWriting(String script) throws ConfigurationException {
		return childTable(ITEMS, "SELECTED", script);
	}

	private static DefaultViewChannel projectChannel(TLObject project) {
		DefaultViewChannel result = new DefaultViewChannel(PROJECT_CHANNEL);
		result.set(project);
		return result;
	}

	private TLObject newStep(String name) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = named(STEP, name);
			_project.tAddByName(STEPS, result);
			tx.commit();
			return result;
		}
	}

	/** Lets someone else add an item to the given step at the given position. */
	private void newItemIn(TLObject step, int index, String name) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			List<Object> items = new ArrayList<>((List<?>) step.tValueByName(ITEMS));
			items.add(index, named(ITEM, name));
			step.tUpdateByName(ITEMS, items);
			tx.commit();
		}
	}

	/**
	 * A tree table of the steps of a project and their items adding steps to the project, and items to
	 * the given composition of a step.
	 */
	private static TreeTableElement childTable(String reference) throws ConfigurationException {
		return childTable(reference, "SELECTED");
	}

	/**
	 * @param written
	 *        What the insert function does after adding an item to a step.
	 */
	private static TreeTableElement childTable(String reference, String policy, String written)
			throws ConfigurationException {
		String isStep = "$parent.instanceOf(`" + qualified(STEP) + "`)";
		String isProject = "$parent.instanceOf(`" + qualified(PROJECT) + "`)";
		return treeTable("if($node.instanceOf(`" + qualified(PROJECT) + "`), $node.get(`" + qualified(PROJECT) + "#"
			+ STEPS + "`), if($node.instanceOf(`" + qualified(STEP) + "`), concat($node.get(`" + qualified(STEP) + "#"
			+ ITEMS + "`), $node.get(`" + qualified(STEP) + "#" + MAIN_ITEM + "`)), []))", ITEM, policy, "",
			"<add-child create-type=\"if(" + isStep + ", `" + qualified(ITEM) + "`, if(" + isProject + ", `"
				+ qualified(STEP) + "`, null))\" insert=\"if(" + isStep + ", { $parent."
				+ (reference.equals(MAIN_ITEM) ? "set" : "add") + "(`" + qualified(STEP) + "#" + reference
				+ "`, $child); " + written + " }, $parent.add(`" + qualified(PROJECT) + "#" + STEPS
				+ "`, $child))\"/>");
	}

	/**
	 * A row deleted by code running in the window leaves the table, whichever of the selected rows
	 * it is; the other selected row stays selected.
	 */
	public void testSelectedRowDeleted() throws Exception {
		for (boolean firstSurvives : new boolean[] { true, false }) {
			TLObject first = newTag("first");
			TLObject second = newTag("second");
			TLObject survivor = firstSurvives ? first : second;
			TLObject deleted = firstSurvives ? second : first;

			Window w1 = new Window(tagTable());
			w1._table.attach();
			w1.click(first);
			w1.clickAlso(second);
			assertEquals(Set.of(first, second), w1.selected());

			w1.interaction(() -> delete(deleted));
			w1.nextRequest();

			_log.assertNoErrorLogged("Deleting a selected row.");
			assertNull(w1._table.session().findRow(deleted));
			assertNotNull(w1._table.session().findRow(survivor));
			assertEquals(Set.of(survivor), w1.selected());
			assertEquals("Nothing unsaved was lost.", List.of(), w1._messages.shown());

			// The survivor is still edited.
			w1.type(survivor, "edited");
			w1.commit(survivor);
			assertEquals("edited", name(survivor));
			delete(survivor);
		}
	}

	/**
	 * A row deleted in another window leaves the table, the other selected row stays selected.
	 */
	public void testSelectedRowDeletedInOtherWindow() throws Exception {
		for (boolean firstSurvives : new boolean[] { true, false }) {
			TLObject first = newTag("first");
			TLObject second = newTag("second");
			TLObject survivor = firstSurvives ? first : second;
			TLObject deleted = firstSurvives ? second : first;

			Window w1 = new Window(tagTable());
			w1._table.attach();
			Window w2 = new Window(tagTable());
			w1.click(first);
			w1.clickAlso(second);

			w2.interaction(() -> w2.edit().deleteNow(List.of(w2.row(deleted))));
			assertFalse(deleted.tValid());
			w1.nextRequest();

			_log.assertNoErrorLogged("Deleting a row selected in another window.");
			assertNull(w1._table.session().findRow(deleted));
			assertEquals(Set.of(survivor), w1.selected());
			assertEquals(List.of(), w1._messages.shown());
			assertEquals(List.of(), w2._messages.shown());
			delete(survivor);
		}
	}

	/**
	 * The unsaved input of a row deleted elsewhere is lost: the user is told once, nothing is
	 * locked or unsaved any more, and the rows are read anew.
	 */
	public void testEditedRowDeleted() throws Exception {
		Window w1 = new Window(tagTable());
		DirtyChannel dirty = new DirtyChannel();
		w1.edit().setDirtyChannel(dirty);
		w1._table.attach();
		w1.click(_a);
		w1.clickAlso(_b);
		w1.type(_a, "a1");
		assertTrue(w1.edit().isDirty());
		assertEquals(List.of(w1.edit()), dirty.getDirtyHandlers());
		TestFormLocking.assertLocked(_a);

		delete(_a);
		w1.interaction(() -> assertFalse("A container hiding the table does not ask.", dirty.hasDirtyHandlers()));
		w1.nextRequest();

		assertInputLost(w1, _a);
		assertEquals(Set.of(_b), w1.selected());

		// The table goes on.
		w1.type(_b, "b1");
		w1.commit(_b);
		assertEquals("b1", name(_b));
		assertInputLost(w1, _a);
	}

	/**
	 * While a row holds unsaved input, another row is deleted, and a channel only the table's cells,
	 * columns or filters read changes before the channel of its rows: the input stays, and the deleted
	 * row is gone once the input is saved.
	 */
	public void testOtherRowDeletedCellChannelFirst() throws Exception {
		for (String attributes : REDRAWING) {
			TLObject deleted = newTag("deleted");
			Window w1 = channelWindow(attributes);
			w1.click(_a);
			String input = "edited" + attributes.length();
			w1.type(_a, input);

			delete(deleted);
			changeChannels(w1);

			_log.assertNoErrorLogged("Deleting another row: " + attributes);
			assertSame(w1.row(_a), w1.edit().editedRow());
			assertTrue(w1.edit().isDirty());
			assertEquals(input, w1.row(_a).tValueByName(NAME));
			assertEquals(List.of(), w1._messages.shown());

			w1.commit(_a);
			w1.nextRequest();
			_log.assertNoErrorLogged("Saving the row: " + attributes);
			assertEquals(input, name(_a));
			assertNull(w1._table.session().findRow(deleted));
		}
	}

	/**
	 * The object of a row holding unsaved input is deleted, and a channel only the table's cells,
	 * columns or filters read changes before the channel of its rows: the user is told once that the
	 * input is lost, and the row is gone.
	 */
	public void testEditedRowDeletedCellChannelFirst() throws Exception {
		for (String attributes : REDRAWING) {
			TLObject deleted = newTag("deleted");
			Window w1 = channelWindow(attributes);
			w1.click(deleted);
			w1.type(deleted, "edited");

			delete(deleted);
			changeChannels(w1);
			w1.nextRequest();

			assertInputLost(w1, deleted);
			assertNotNull(w1._table.session().findRow(_a));
		}
	}

	/**
	 * The search of a table offering copies of its rows does not find the column of the copy buttons.
	 */
	public void testSearchIgnoresCopyColumn() throws Exception {
		Window w1 = new Window(tagTable());
		TableViewControl<TLObject> table = w1._table.getTableControl();
		assertTrue(table.getView().rowCount() > 0);
		w1.interaction(() -> table.search(TAG));
		assertEquals("No name holds the text.", 0, table.getView().rowCount());
	}

	/** Attributes of a table letting its cells, its filter, or its columns read {@link #TERM_CHANNEL}. */
	private static final List<String> REDRAWING =
		List.of("", " filter-bar='true' search-term='" + TERM_CHANNEL + "'");

	/** A window whose table reads all tags from a channel, and its cells another one. */
	private Window channelWindow(String attributes) throws ConfigurationException {
		FollowingChannel rows = new FollowingChannel(ROWS_CHANNEL);
		rows.follow(tags());
		Window result = new Window(table("$" + ROWS_CHANNEL, qualified(TAG), "SELECTED",
			"<column attribute='" + NAME + "'/><computed-column name='cell' type='tl.core:String' inputs='"
				+ CELL_CHANNEL + "'><value>$row.get(`" + qualified(TAG) + "#" + NAME + "`)</value></computed-column>"
				+ "<computed-column name='optional' type='tl.core:String' inputs='" + CELL_CHANNEL + "'"
				+ " exists-if='$" + CELL_CHANNEL + " == null'><value>$row.get(`" + qualified(TAG) + "#" + NAME
				+ "`)</value></computed-column>",
			ROWS_CHANNEL, null, attributes), rows, new DefaultViewChannel(CELL_CHANNEL),
			new DefaultViewChannel(TERM_CHANNEL));
		result._table.attach();
		return result;
	}

	/** Changes the channels of a {@link #channelWindow(String)}, the one of the rows last. */
	private void changeChannels(Window window) {
		window.deliverAfter(() -> {
			window._context.resolveChannel(new ChannelRef(TERM_CHANNEL)).set("e");
			window._context.resolveChannel(new ChannelRef(CELL_CHANNEL)).set("changed");
			((FollowingChannel) window._context.resolveChannel(new ChannelRef(ROWS_CHANNEL))).follow(tags());
		});
	}

	/** A channel whose value follows the model, so that unsaved input does not keep it from changing. */
	private static final class FollowingChannel extends DefaultViewChannel {

		FollowingChannel(String name) {
			super(name);
		}

		void follow(Object value) {
			replace(value);
		}
	}

	private List<TLObject> tags() {
		return MetaElementUtil.getAllInstancesOf(type(TAG), TLObject.class);
	}

	/**
	 * An edited row deleted elsewhere is not saved, whatever the user does before the table learns
	 * about the deletion: leaves the row, saves it, discards it, types on, or deletes another row.
	 */
	public void testDeletedRowIsNotSaved() throws Exception {
		List<Consumer<Window>> actions = List.of(
			w -> w.click(_b),
			w -> w.commit(w.edit().editedRow()),
			w -> w.interaction(w.edit()::executeSave),
			w -> w.interaction(() -> w._table.getSaveRowCommand().executeCommand(w._context)),
			w -> {
				w.add();
				w.nextRequest();
				w.interaction(w.edit()::executeDiscard);
			},
			w -> w.interaction(() -> w.edit().deleteNow(List.of(w.row(_c)))));
		int n = 0;
		for (Consumer<Window> action : actions) {
			// Not attached: the table does not learn about the deletion.
			TLObject tag = newTag("tag" + n);
			Window w1 = new Window(tagTable());
			w1.click(tag);
			w1.type(tag, "edited");
			delete(tag);

			assertFalse("There is nothing left to save.", w1.edit().isDirty());
			assertFalse(w1.edit().hasErrors());
			action.accept(w1);
			w1.nextRequest();

			_log.assertNoErrorLogged("Action " + n);
			assertEquals("Action " + n, List.of(inputLost()), w1._messages.shown());
			assertNull(w1._table.session().findRow(tag));
			assertTrue(locksOf(tag).isEmpty());
			n++;
		}
	}

	/**
	 * Discarding the input of a row deleted elsewhere drops what the user wanted to drop, there is
	 * nothing to tell.
	 */
	public void testDiscardDeletedRow() throws Exception {
		Window w1 = new Window(tagTable());
		w1.click(_a);
		w1.type(_a, "a1");
		delete(_a);
		w1.interaction(w1.edit()::executeDiscard);

		_log.assertNoErrorLogged("Discarding a deleted row.");
		assertEquals(List.of(), w1._messages.shown());
		assertNull(w1._table.session().findRow(_a));
		assertTrue(locksOf(_a).isEmpty());
	}

	/**
	 * A further input into an edited row deleted elsewhere is lost with the one before, which is
	 * told once.
	 */
	public void testFurtherInputInDeletedRow() throws Exception {
		Window w1 = new Window(tagTable());
		w1.click(_a);
		FieldModel cell = w1.nameCell(w1.row(_a));
		w1.type(_a, "a1");
		delete(_a);

		w1.interaction(() -> {
			cell.setValue("a2");
			((AbstractFieldModel) cell).setError(REJECTED);
			((AbstractFieldModel) cell).setError(null);
			cell.setValue("a3");
		});
		w1.nextRequest();
		assertInputLost(w1, _a);
	}

	/**
	 * The first input into a row deleted elsewhere locks and saves nothing; the user is told that
	 * it is lost.
	 */
	public void testFirstInputInDeletedRow() throws Exception {
		Window w1 = new Window(tagTable());
		w1.click(_a);
		FieldModel cell = w1.nameCell(w1.row(_a));
		delete(_a);

		w1.interaction(() -> {
			cell.setValue("a1");
			cell.setValue("a2");
		});
		assertEquals("Told at once.", List.of(inputLost()), w1._messages.shown());
		w1.nextRequest();
		assertInputLost(w1, _a);
	}

	/**
	 * The first input being rejected in a row deleted elsewhere is lost like an accepted one.
	 */
	public void testFirstInputRejectedInDeletedRow() throws Exception {
		Window w1 = new Window(tagTable());
		w1.click(_a);
		FieldModel cell = w1.nameCell(w1.row(_a));
		delete(_a);

		w1.interaction(() -> ((AbstractFieldModel) cell).setError(REJECTED));
		w1.nextRequest();
		assertInputLost(w1, _a);
	}

	/**
	 * Showing the value a deleted row shows already is no input.
	 */
	public void testSameValueInDeletedRow() throws Exception {
		Window w1 = new Window(tagTable());
		w1.click(_a);
		FieldModel cell = w1.nameCell(w1.row(_a));
		delete(_a);

		w1.interaction(() -> cell.setValue("a"));
		w1.nextRequest();
		assertEquals(List.of(), w1._messages.shown());
		_log.assertNoErrorLogged("Writing the same value.");
	}

	/**
	 * Entering a row deleted elsewhere reads the rows anew, there is nothing to tell.
	 */
	public void testEnterDeletedRow() throws Exception {
		Window w1 = new Window(tagTable());
		w1.click(_a);
		delete(_b);
		w1.click(_b);
		w1.nextRequest();

		_log.assertNoErrorLogged("Entering a deleted row.");
		assertEquals(List.of(), w1._messages.shown());
		assertNull(w1._table.session().findRow(_b));
		assertEquals(Set.of(), w1.selected());
		assertFalse(w1.edit().isDirty());
	}

	/**
	 * Deleting the edited row through the table tells nothing: the user wanted it to be gone.
	 */
	public void testEditedRowDeletedThroughTable() throws Exception {
		Window w1 = new Window(tagTable());
		w1._table.attach();
		w1.click(_a);
		w1.type(_a, "a1");
		w1.interaction(() -> w1.edit().deleteNow(List.of(w1.row(_a))));
		w1.nextRequest();

		_log.assertNoErrorLogged("Deleting the edited row.");
		assertFalse(_a.tValid());
		assertEquals(List.of(), w1._messages.shown());
		assertFalse(w1.edit().isDirty());
		assertNull(w1._table.session().findRow(_a));
	}

	/**
	 * A constraint violated between the remaining rows is still reported and blocks the save after
	 * another row was deleted, one violated by the deleted row alone does not.
	 */
	public void testConstraintBetweenRemainingRows() throws Exception {
		Window w1 = new Window(tagTable());
		w1._table.attach();
		w1.click(_b);
		w1.type(_b, "a");
		assertTrue(w1.edit().hasErrors());

		delete(_c);
		w1.nextRequest();
		for (Runnable save : List.<Runnable> of(() -> w1.commit(_b), () -> w1.click(_a))) {
			try {
				save.run();
				fail("A row violating a constraint must not be saved.");
			} catch (TopLogicException ex) {
				assertEquals(com.top_logic.layout.view.command.I18NConstants.ERROR_ROW_HAS_VALIDATION_ERRORS,
					ex.getErrorKey());
			}
			assertTrue(w1.edit().isDirty());
			assertEquals("b", name(_b));
		}

		delete(_a);
		w1.commit(_b);
		assertEquals("a", name(_b));
		_log.assertNoErrorLogged("Saving after a deletion.");
		assertEquals(List.of(), w1._messages.shown());
	}

	/**
	 * A row deleted by the commit that lets an approval rule refuse to modify it is told about as a
	 * deleted one, once: no rule is asked about it.
	 */
	public void testRowDeletedWithVeto() throws Exception {
		for (boolean inForm : new boolean[] { false, true }) {
			TLObject step = newObject(qualified(STEP), "step");
			TLObject deleted = newObject(qualified(ITEM), "deleted");
			TLObject kept = newObject(qualified(ITEM), "kept");
			set(step, ITEMS, List.of(deleted, kept));
			Window w1 = inForm ? referenceForm(step, ITEMS) : displayed(itemTable("SELECTED"));
			if (inForm) {
				assertTrue(w1._form.enterEditMode());
			} else {
				w1.click(deleted);
			}
			w1.type(deleted, "lost");

			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				step.tUpdateByName(NAME, LOCKED_STEP);
				deleted.tDelete();
				tx.commit();
			}
			w1.nextRequest();
			w1.nextRequest();

			_log.assertNoErrorLogged("In a form: " + inForm);
			assertEquals(List.of(inputLost()), w1._messages.shown());
			assertNull(w1._table.session().findRow(deleted));
			assertNotNull(w1._table.session().findRow(kept));
			if (inForm) {
				w1.interaction(w1._form::executeSave);
				assertFalse(w1._form.isEditMode());
				assertEquals(List.of(inputLost()), w1._messages.shown());
			}
		}
	}

	/**
	 * A row the user removed is deleted by the commit that takes the right to change the rows: the
	 * removal has nothing left to do, so nothing is discarded, and the row does not come back.
	 */
	public void testRemovedRowDeletedWithVeto() throws Exception {
		TLObject deleted = newObject(qualified(STEP), "deleted");
		set(_project, STEPS, List.of(_step, deleted));
		Window w1 = referenceForm(_project, STEPS);
		assertTrue(w1._form.enterEditMode());
		RowSetEditSession session = w1._table.session();
		w1.interaction(() -> session.removeRow(session.findRow(deleted)));

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(NAME, FROZEN);
			deleted.tDelete();
			tx.commit();
		}
		w1.nextRequest();

		_log.assertNoErrorLogged("Removed row deleted.");
		assertEquals(List.of(), w1._messages.shown());
		assertNull(w1._table.session().findRow(deleted));
		assertNotNull(w1._table.session().findRow(_step));
	}

	/**
	 * When the object of a displayed form is deleted with the rows of a table in it, the input in the
	 * rows is told as lost once, and no right is asked for.
	 */
	public void testFormObjectDeletedWithDisplayedRows() throws Exception {
		TLObject step = newObject(qualified(STEP), "step");
		TLObject item = newObject(qualified(ITEM), "item");
		set(step, ITEMS, List.of(item));
		Window w1 = referenceForm(step, ITEMS);
		assertTrue(w1._form.enterEditMode());
		w1.type(item, "changed");
		w1.interaction(() -> w1._table.session().addRow(row -> row.tUpdateByName(NAME, "added")));

		delete(step);
		w1.nextRequest();

		_log.assertNoErrorLogged("Form object deleted.");
		assertFalse(w1._form.isEditMode());
		assertEquals(List.of(inputLost()), w1._messages.shown());
	}

	/**
	 * A row of which only a part was changed in a dialog stays the edited row when something else is
	 * committed. When the part itself is deleted, the user is told that its input is lost.
	 */
	public void testOnlyPartChanged() throws Exception {
		for (boolean partDeleted : new boolean[] { false, true }) {
			String message = "Part deleted: " + partDeleted;
			TLObject step = newObject(qualified(STEP), "step");
			TLObject part = newObject(qualified(ITEM), "part");
			set(step, ITEMS, List.of(part));
			Window w1 = displayed(table("all(`" + qualified(STEP) + "`)", qualified(STEP), "SELECTED",
				"<column attribute='" + NAME + "'/><column attribute='" + ITEMS + "'/>"));
			w1.click(step);
			ReactControl cell = w1.cellControl(step, ITEMS);
			w1.interaction(() -> buttons(cell).get(0).executeCommand(CLICK, Map.of()));
			RowSetEditSession parts =
				single(descendants(w1._dialogs._open.peek(), RowSetTableControl.class)).session();
			w1.interaction(() -> parts.findRow(part).tUpdateByName(NAME, "part1"));
			w1.interaction(() -> dialogActions(w1._dialogs._open.peek()).get(1).executeCommand(CLICK, Map.of()));
			assertTrue(message, w1.edit().isDirty());

			if (partDeleted) {
				delete(part);
			} else {
				rename(_a, "other");
			}
			w1.nextRequest();
			assertTrue(message, w1.edit().isDirty());
			TestFormLocking.assertLocked(step);

			w1.commit(step);
			_log.assertNoErrorLogged(message);
			assertFalse(message, w1.edit().isDirty());
			if (partDeleted) {
				assertEquals(List.of(inputLost()), w1._messages.shown());
			} else {
				assertEquals("part1", name(part));
				assertEquals(List.of(), w1._messages.shown());
			}
		}
	}

	/** What the user does in a row that is deleted elsewhere. */
	private enum RowInput {
		NONE, CHANGED, REJECTED, CHANGED_AFTER_DELETION;
	}

	/**
	 * A form is saved when rows of a table in it were deleted elsewhere: nothing of the deleted rows
	 * is stored, the other rows are. The user is told once per save when input is lost with the rows.
	 */
	public void testFormWithDeletedRow() throws Exception {
		for (RowInput input : RowInput.values()) {
			TLObject deleted1 = newTag("deleted1");
			TLObject deleted2 = newTag("deleted2");
			TLObject kept = newTag("kept");
			TableElement table = tagTable("ALL");
			Window w1 = new Window(_project, context -> (RowSetTableControl) table.createControl(context));
			assertTrue(w1._form.enterEditMode());
			FieldModel cell1 = w1.nameCell(w1.row(deleted1));
			FieldModel cell2 = w1.nameCell(w1.row(deleted2));
			if (input == RowInput.CHANGED) {
				w1.type(deleted1, "changed1");
				w1.type(deleted2, "changed2");
			} else if (input == RowInput.REJECTED) {
				w1.reject(deleted1);
				w1.reject(deleted2);
			}
			delete(deleted1);
			delete(deleted2);
			if (input == RowInput.CHANGED_AFTER_DELETION) {
				w1.interaction(() -> {
					cell1.setValue("changed1");
					cell2.setValue("changed2");
				});
			}
			if (input != RowInput.REJECTED) {
				assertFalse("There is nothing left to save.", w1._form.isDirty());
			}
			w1.type(kept, "kept1");
			assertTrue(w1._form.isDirty());
			w1.interaction(w1._form::executeSave);

			_log.assertNoErrorLogged("Saving the form.");
			assertFalse(w1._form.isEditMode());
			assertEquals("kept1", name(kept));
			assertEquals(input.name(), input == RowInput.NONE ? List.of() : List.of(inputLost()),
				w1._messages.shown());
			delete(kept);
		}
	}

	/**
	 * A form whose only input was made in a deleted row is left with the message, not as if the input
	 * was saved.
	 */
	public void testFormWithInputInDeletedRowOnly() throws Exception {
		TableElement table = tagTable("ALL");
		Window w1 = new Window(_project, context -> (RowSetTableControl) table.createControl(context));
		assertTrue(w1._form.enterEditMode());
		w1.type(_a, "a1");
		delete(_a);
		w1.interaction(w1._form::executeSave);

		_log.assertNoErrorLogged("Saving the form.");
		assertFalse(w1._form.isEditMode());
		assertEquals(List.of(inputLost()), w1._messages.shown());
	}

	/**
	 * When the object of the form is deleted with the rows of a composition table in it, the input in
	 * the rows is lost, which is told once.
	 */
	public void testFormObjectDeletedWithRows() throws Exception {
		for (boolean changed : new boolean[] { false, true }) {
			TLObject step = newObject(qualified(STEP), "step");
			TLObject item = newObject(qualified(ITEM), "item");
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				step.tUpdateByName(ITEMS, List.of(item));
				tx.commit();
			}
			Window w1 = itemsForm(step);
			assertTrue(w1._form.enterEditMode());
			if (changed) {
				w1.type(item, "changed");
			}
			delete(step);
			w1.interaction(w1._form::executeSave);

			_log.assertNoErrorLogged("Saving the form.");
			assertFalse(w1._form.isEditMode());
			assertNull(w1._form.getCurrentObject());
			assertEquals(changed ? List.of(inputLost()) : List.of(), w1._messages.shown());
		}
	}

	/** A window displaying the items of the given step in a form over the step. */
	private Window itemsForm(TLObject step) {
		return new Window(step, context -> {
			RowSetTableControl table = new RowSetTableControl(context, context.getFormModel(),
				new AttributeRowSetBinding(ITEMS), List.of(), RowEditPolicy.ALL);
			table.init();
			return table;
		});
	}

	/**
	 * A form is saved when a part shown in a table over a composition of its object was deleted
	 * elsewhere, unchanged or changed.
	 */
	public void testFormWithDeletedPart() throws Exception {
		TLObject[] parts = { _x, _y };
		for (int n = 0; n < parts.length; n++) {
			TLObject deleted = parts[n];
			boolean changed = n > 0;
			Window w1 = itemsForm(_step);
			assertTrue(w1._form.enterEditMode());
			if (changed) {
				w1.type(deleted, "deleted1");
			}
			delete(deleted);
			w1.type(_z, "z" + n);
			w1.interaction(w1._form::executeSave);

			_log.assertNoErrorLogged("Saving the form.");
			assertFalse(w1._form.isEditMode());
			assertEquals("z" + n, name(_z));
			List<?> stored = (List<?>) _step.tValueByName(ITEMS);
			assertFalse(stored.contains(deleted));
			assertTrue(stored.contains(_z));
			assertEquals(changed ? List.of(inputLost()) : List.of(), w1._messages.shown());
		}
	}

	/** How a window learns about a deletion made elsewhere. */
	private enum Learned {
		/** By the save of the form. */
		ON_SAVE,

		/** By the event of the change, before the form is saved. */
		BY_EVENT;
	}

	/**
	 * A part edited in a table over a composition of the form object is deleted elsewhere: it leaves
	 * the table, and the user is told once that the input is lost, no matter whether the form learns
	 * about the changed composition before it is saved.
	 */
	public void testDeletedPartInFollowingForm() throws Exception {
		for (Learned learned : Learned.values()) {
			for (RowInput input : List.of(RowInput.NONE, RowInput.CHANGED, RowInput.REJECTED)) {
				for (int tables : new int[] { 1, 2 }) {
					String message = learned + ", " + input + ", " + tables + " table(s)";
					TLObject step = newObject(qualified(STEP), "step");
					TLObject deleted = newObject(qualified(ITEM), "deleted");
					TLObject kept = newObject(qualified(ITEM), "kept");
					set(step, ITEMS, List.of(deleted, kept));
					Window w1 = referenceForm(step, ITEMS);
					assertTrue(w1._form.enterEditMode());
					RowSetTableControl other = tables == 1 ? w1._table : referenceTable(w1, ITEMS);
					if (input == RowInput.CHANGED) {
						w1.type(deleted, "changed");
					} else if (input == RowInput.REJECTED) {
						w1.reject(deleted);
					}

					// The composition of the form object changes with the deletion of its part.
					delete(deleted);
					if (learned == Learned.BY_EVENT) {
						w1.nextRequest();
						for (RowSetTableControl table : List.of(w1._table, other)) {
							assertNull(message, table.session().findRow(deleted));
							assertFalse(message, table.session().isDirty());
						}
						assertFalse(message, w1._form.isDirty());
						assertEquals(message, input == RowInput.NONE ? List.of() : List.of(inputLost()),
							w1._messages.shown());
					}
					w1.type(kept, "kept1");
					w1.interaction(w1._form::executeSave);

					_log.assertNoErrorLogged(message);
					assertFalse(message, w1._form.isEditMode());
					assertEquals(message, "kept1", name(kept));
					assertEquals(message, List.of(kept), step.tValueByName(ITEMS));
					assertEquals(message, input == RowInput.NONE ? List.of() : List.of(inputLost()),
						w1._messages.shown());
				}
			}
		}
	}

	/**
	 * Dropping a deleted row in one table of a composition is no change of the user in another table
	 * of it.
	 */
	public void testDeletedPartInTwoTables() throws Exception {
		Window w1 = referenceForm(_step, ITEMS);
		assertTrue(w1._form.enterEditMode());
		RowSetTableControl other = referenceTable(w1, ITEMS);
		w1.type(_x, "changed");
		delete(_x);

		w1.interaction(() -> assertEquals(List.of(), w1._table.session().checkErrors()));

		assertNull(w1._table.session().findRow(_x));
		assertNull(other.session().findRow(_x));
		assertFalse(w1._table.session().isDirty());
		assertFalse(other.session().isDirty());
		assertFalse(w1._form.isDirty());
		assertEquals(List.of(inputLost()), w1._messages.shown());
		_log.assertNoErrorLogged("Two tables.");
	}

	/** What the user does with the table of an ordinary reference before one of its objects is deleted. */
	private enum ReferenceInput {
		/** Nothing. */
		NONE,

		/** Another object is added. */
		OTHER_CHOSEN,

		/** Another object is removed. */
		OTHER_REMOVED,

		/** The object deleted later is removed. */
		DELETED_REMOVED,

		/** The object deleted later is added. */
		DELETED_CHOSEN;
	}

	/**
	 * The table of an ordinary reference drops an object deleted elsewhere like the one of a
	 * composition does: the other changes of the reference are saved.
	 */
	public void testReferencedRowDeleted() throws Exception {
		for (Learned learned : Learned.values()) {
			for (boolean withField : new boolean[] { false, true }) {
				for (ReferenceInput input : ReferenceInput.values()) {
					String message = learned + ", " + input + (withField ? ", with field" : "");
					TLObject deleted = newObject(qualified(CATEGORY), "deleted");
					TLObject kept = newObject(qualified(CATEGORY), "kept");
					TLObject other = newObject(qualified(CATEGORY), "other");
					Set<TLObject> before = switch (input) {
						case NONE, OTHER_CHOSEN, DELETED_REMOVED -> Set.of(deleted, kept);
						case OTHER_REMOVED -> Set.of(deleted, kept, other);
						case DELETED_CHOSEN -> Set.of(kept);
					};
					set(_project, CATEGORIES, before);
					Window w1 = referenceForm(_project, CATEGORIES);
					assertTrue(w1._form.enterEditMode());
					if (withField) {
						AttributeFieldControl field = new AttributeFieldControl(w1._context, w1._form, w1._form,
							CATEGORIES, null, false, null);
						ReactControl chrome = field.createChromeControl();
						chrome.attach();
						_controls.add(chrome);
					}
					RowSetEditSession session = w1._table.session();
					w1.interaction(() -> {
						switch (input) {
							case NONE:
								break;
							case OTHER_CHOSEN:
								session.chooseRows(List.of(other));
								break;
							case OTHER_REMOVED:
								session.removeRow(session.findRow(other));
								break;
							case DELETED_REMOVED:
								session.removeRow(session.findRow(deleted));
								break;
							case DELETED_CHOSEN:
								session.chooseRows(List.of(deleted));
								break;
						}
					});

					delete(deleted);
					if (learned == Learned.BY_EVENT) {
						w1.nextRequest();
					}
					w1.interaction(w1._form::executeSave);

					_log.assertNoErrorLogged(message);
					assertFalse(message, w1._form.isEditMode());
					assertEquals(message, input == ReferenceInput.OTHER_CHOSEN ? Set.of(kept, other) : Set.of(kept),
						Set.copyOf((Collection<?>) _project.tValueByName(CATEGORIES)));
					if (input != ReferenceInput.DELETED_CHOSEN) {
						assertEquals("No input is lost: " + message, List.of(), w1._messages.shown());
					}
					set(_project, CATEGORIES, Set.of());
				}
			}
		}
	}

	private void set(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	/** A window displaying a form over the given object that follows changes, with the table of a reference. */
	private Window referenceForm(TLObject object, String reference) {
		Window result = new Window(object, context -> newReferenceTable(context, reference));
		result._form.setModelScope(result._scope);
		result._form.attach();
		result._table.attach();
		return result;
	}

	private static RowSetTableControl newReferenceTable(ViewContext context, String reference) {
		RowSetTableControl result = new RowSetTableControl(context, context.getFormModel(),
			new AttributeRowSetBinding(reference), List.of(), RowEditPolicy.ALL);
		result.init();
		return result;
	}

	/** A further table of a reference in the form of the given window. */
	private RowSetTableControl referenceTable(Window window, String reference) {
		RowSetTableControl result = newReferenceTable(window._context, reference);
		result.attach();
		_controls.add(result);
		return result;
	}

	/**
	 * In a form editing the selected row, a row deleted elsewhere is left like any other row, and an
	 * input rejected in it does not block the save.
	 */
	public void testLeaveDeletedRowInForm() throws Exception {
		TableElement table = tagTable("SELECTED");
		Window w1 = new Window(_project, context -> (RowSetTableControl) table.createControl(context));
		assertTrue(w1._form.enterEditMode());
		w1.click(_a);
		w1.reject(_a);
		delete(_a);
		w1.click(_b);
		assertEquals(Set.of(_b), w1.selected());
		w1.type(_b, "b1");
		w1.interaction(w1._form::executeSave);

		_log.assertNoErrorLogged("Saving the form.");
		assertFalse(w1._form.isEditMode());
		assertEquals("b1", name(_b));
		assertEquals(List.of(inputLost()), w1._messages.shown());
	}

	/** Asserts that the window told once that the input of the given deleted row is lost. */
	private void assertInputLost(Window window, TLObject deleted) {
		_log.assertNoErrorLogged("Deleting the edited row.");
		assertEquals(List.of(inputLost()), window._messages.shown());
		assertFalse(window.edit().isDirty());
		assertNull(window.edit().editedRow());
		assertTrue(locksOf(deleted).isEmpty());
		assertNull(window._table.session().findRow(deleted));
	}

	private static String inputLost() {
		return "info: " + Resources.getInstance()
			.getString(com.top_logic.layout.view.I18NConstants.INPUT_LOST_OBJECT_DELETED);
	}

	private TLObject newTag(String name) {
		return newObject(qualified(TAG), name);
	}

	/** A table over all tags, several of which can be selected. */
	private static TableElement tagTable() throws ConfigurationException {
		return tagTable("SELECTED");
	}

	private static TableElement tagTable(String policy) throws ConfigurationException {
		return table("all(`" + qualified(TAG) + "`)", qualified(TAG), policy,
			"<column attribute='" + NAME + "'/>", null, null,
			" " + AbstractTableElement.Config.SELECTION_MODE + "='" + SelectionMode.MULTI.getExternalName() + "'");
	}

	/**
	 * A table saving each row on its own lets a new row and a row with unsaved changes be selected
	 * whatever the condition says; saving the row locks it.
	 */
	public void testSelectableUntilSaved() throws Exception {
		DefaultViewChannel channel = new DefaultViewChannel(SELECTION_CHANNEL);
		String locked = "locked";
		for (String policy : List.of("SELECTED", "ALL")) {
			TableElement element = table("all(`" + qualified(ITEM) + "`)", qualified(ITEM), policy,
				"<column attribute='" + NAME + "'/>", null, null, " selection='" + SELECTION_CHANNEL
					+ "' selectable=\"$row.get(`" + qualified(ITEM) + "#" + NAME + "`) != '" + locked + "'\"");
			Window window = new Window(element, channel);
			window._table.attach();
			try {
				TLObject added = window.add();
				window.type(added, locked);
				assertSelected(window, added);
				window.commit(added);
				window.nextRequest();
				TLObject stored = storedItem(locked);
				assertNotNull(stored);
				assertNull(channel.get());
				assertSelected(window);
				window.click(stored);
				assertSelected(window);

				TLObject other = window.add();
				window.type(other, "other");
				window.commit(other);
				window.nextRequest();
				TLObject otherStored = storedItem("other");
				assertSame(otherStored, channel.get());

				window.type(otherStored, locked);
				assertSelected(window, window.row(otherStored));
				window.commit(otherStored);
				window.nextRequest();
				assertNull(channel.get());
				assertSelected(window);
			} finally {
				window._table.detach();
			}
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				for (TLObject item : new ArrayList<>(allItems())) {
					item.tDelete();
				}
				tx.commit();
			}
		}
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
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestRowByRowEdit.class);
		TableElement element = (TableElement) context.getInstance(
			readTable(context, tableXml(rows, type, policy, columns, input, commitMessage, attributes)));
		context.checkErrors();
		return element;
	}

	private static String tableXml(String rows, String type, String policy, String columns, String input,
			ResKey1 commitMessage, String attributes) {
		return "<table" + attributes
			+ (commitMessage == null ? ""
				: " " + WithCommitMessage.COMMIT_MESSAGE + "='" + commitMessage.getKey() + "'")
			+ (input == null ? "" : " inputs='" + input + "'") + " rows='" + rows + "'"
			+ " types='" + type + "' observed-types='" + type + "' row-edit='" + policy + "'"
			+ (type.contains(",") ? "" : " create-type='" + type + "'") + " on-remove='DELETE'>"
			+ "<columns>" + columns + "</columns></table>";
	}

	private static TableElement.Config readTable(DefaultInstantiationContext context, String xml)
			throws ConfigurationException {
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(TABLE, descriptor));
		reader.setSource(CharacterContents.newContent(xml));
		return (TableElement.Config) reader.read();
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

		/** The form the table is displayed in, {@code null} for a table editing its rows itself. */
		final FormControl _form;

		final RowSetTableControl _table;

		Window(AbstractTableElement<?> element, DefaultViewChannel... channels) {
			this(new ReactWindowRegistry("test"), element, channels);
		}

		/** A window of the given session. */
		Window(ReactWindowRegistry session, AbstractTableElement<?> element, DefaultViewChannel... channels) {
			this(session, null, context -> (RowSetTableControl) element.createControl(context), channels);
		}

		/** A window displaying a table in a form over the given object, unless that is {@code null}. */
		Window(TLObject formObject, Function<ViewContext, RowSetTableControl> tableFactory,
				DefaultViewChannel... channels) {
			this(new ReactWindowRegistry("test"), formObject, tableFactory, channels);
		}

		private Window(ReactWindowRegistry session, TLObject formObject,
				Function<ViewContext, RowSetTableControl> tableFactory, DefaultViewChannel... channels) {
			SSEUpdateQueue queue = new SSEUpdateQueue();
			queue.setDialogManager(_dialogs);
			ReactContext react = new DefaultReactContext("", "test", queue, session) {
				@Override
				public ModelScope getModelScope() {
					return _scope;
				}
			};
			_context = new DefaultViewContext(react).withErrorSink(_messages);
			for (DefaultViewChannel channel : channels) {
				_context.registerChannel(channel.getName(), channel);
			}
			if (formObject == null) {
				_form = null;
			} else {
				_form = new FormControl(_context, formObject, "no model", NoTokenHandling.INSTANCE);
				_context.setFormModel(_form);
				_controls.add(_form);
			}
			_table = tableFactory.apply(_context);
			_controls.add(_table);
		}

		RowByRowEdit edit() {
			return _table.getRowEdit();
		}

		/** Runs an action that is refused because of unsaved input. */
		ChannelVetoException vetoed(Runnable action) {
			ChannelVetoException[] result = new ChannelVetoException[1];
			interaction(() -> {
				try {
					action.run();
				} catch (ChannelVetoException ex) {
					result[0] = ex;
				}
			});
			assertNotNull("The unsaved input is not asked about.", result[0]);
			return result[0];
		}

		void interaction(Runnable action) {
			try (Interaction interaction = _context.getWindowRegistry().beginInteraction()) {
				interactionOpened(action);
			}
		}

		/** Performs an interaction that runs the action before the committed changes are delivered. */
		void deliverAfter(Runnable action) {
			try (Interaction interaction = _context.getWindowRegistry().beginInteraction()) {
				DeliveryScope.enter();
				try {
					action.run();
					_scope.synthesizeModelEvents();
				} finally {
					DeliveryScope.exit();
				}
			}
		}

		private void interactionOpened(Runnable action) {
			DeliveryScope.enter();
			try {
				// As at the beginning of each request of the window.
				_scope.synthesizeModelEvents();
				action.run();
			} finally {
				DeliveryScope.exit();
			}
		}

		/** The stored objects of the selected rows. */
		Set<TLObject> selected() {
			TableView<TLObject> view = _table.getTableControl().getView();
			Set<Object> keys = _table.getTableControl().getSelectedKeys();
			Set<TLObject> result = new HashSet<>();
			for (Row<TLObject> row : view.rows(0, view.rowCount())) {
				if (keys.contains(row.key())) {
					result.add(((TLObjectOverlay) row.data()).getBase());
				}
			}
			assertEquals("Only displayed rows are selected.", keys.size(), result.size());
			return result;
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
			select(row(stored), false);
		}

		/** Selects the row of the given stored object in addition, as a click with Ctrl does. */
		void clickAlso(TLObject stored) {
			select(row(stored), true);
		}

		private void select(TLObject rowObject, boolean add) {
			TableViewControl<TLObject> control = _table.getTableControl();
			String rowId = rowId(rowObject);
			interaction(() -> control.executeClientCommand(TableViewControl.CMD_SELECT, Map.of(
				SelectRowArguments.ROW_ID, rowId,
				SelectRowArguments.CTRL_KEY, Boolean.valueOf(add),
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

		/** Copies the row of the given stored object as its copy button does. */
		TLObject copy(TLObject stored) {
			TLObject rowObject = row(stored);
			TableView<TLObject> view = _table.getTableControl().getView();
			Object key = view.rows(0, view.rowCount()).get(rowIndex(rowObject)).key();
			TLObject[] result = new TLObject[1];
			interaction(() -> result[0] = _table.copyRow(rowObject, key));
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