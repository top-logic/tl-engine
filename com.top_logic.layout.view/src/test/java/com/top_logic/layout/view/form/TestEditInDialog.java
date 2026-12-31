/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RecordingErrorSink;
import test.com.top_logic.layout.view.form.TestFormLocking;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.token.Token;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.state.WindowState;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests editing an object in a dialog, on top of the edit the dialog is opened from: the object is
 * locked, its changes go to the outer edit, and the values computed in the dialog follow what is
 * entered there.
 *
 * @see OuterEdit
 */
public class TestEditInDialog extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewEditInDialog";

	private static final String ORDER = "Order";

	private static final String POSITION = "Position";

	/** The {@link #POSITION positions} of an order, its composition. */
	private static final String POSITIONS = "positions";

	/** The {@link #TOTAL} an order must not exceed, checked at the {@link #PRICE}. */
	private static final String LIMIT = "limit";

	/** Computed from the {@link #AMOUNT} of the {@link #POSITIONS} of an order. */
	private static final String TOTAL = "total";

	private static final String QUANTITY = "quantity";

	private static final String PRICE = "price";

	/** Computed: {@link #QUANTITY} times {@link #PRICE}. */
	private static final String AMOUNT = "amount";

	/** Computed from the {@link #AMOUNT}. */
	private static final String DOUBLED = "doubled";

	/** Computed: the {@link #TOTAL} of the {@link #ORDER_REF} of a position. */
	private static final String ORDER_TOTAL = "orderTotal";

	/** The plain reference of a position to its order. */
	private static final String ORDER_REF = "order";

	private static final String INPUT = "input";

	private static final String EDITED_POSITION = "editedPosition";

	private static final String EDIT_MODE = "editMode";

	private static final String CLICK = "click";

	private static final String OPEN_DIALOG = "<open-dialog bind-input-to='position' dialog-view='"
		+ "test/edit-in-dialog/edit-position.view.xml'/>";

	private static final String COLUMNS = "<columns><column attribute='name'/></columns>";

	private static final String ROW_COMMANDS = "<row-commands><command class='" + GenericViewCommand.class.getName()
		+ "'>" + OPEN_DIALOG + "</command></row-commands>";

	private static final String POSITIONS_TABLE = "<attribute-table attribute='positions'>"
		+ COLUMNS
		+ "<detail-dialog layout='test/edit-in-dialog/position.view.xml' input-channel='position'"
		+ " edit-mode-channel='editMode'/></attribute-table>";

	private final Deque<Dialog> _dialogs = new ArrayDeque<>();

	private final List<ReactControl> _controls = new ArrayList<>();

	private RecordingErrorSink _messages;

	private ViewContext _context;

	private TLObject _order;

	private TLObject _first;

	private TLObject _second;

	private Lock _foreignLock;

	private record Dialog(ReactControl content, DialogResultHandler<Void> handler) {
		// Pure data.
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction()) {
			_order = create(ORDER, null, "order");
			_order.tUpdateByName(LIMIT, Double.valueOf(100));
			_first = position("first", 2, 10);
			_second = position("second", 1, 5);
			_order.tUpdateByName(POSITIONS, List.of(_first, _second));
			tx.commit();
		}
		SSEUpdateQueue queue = new SSEUpdateQueue();
		queue.setDialogManager(new Dialogs());
		_messages = new RecordingErrorSink();
		_context = new DefaultViewContext(new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")))
			.withErrorSink(_messages);
		DefaultViewChannel input = new DefaultViewChannel(INPUT);
		input.set(_order);
		_context.registerChannel(INPUT, input);
	}

	private TLObject position(String name, double quantity, double price) {
		TLObject result = create(POSITION, _order, name);
		result.tUpdateByName(ORDER_REF, _order);
		result.tUpdateByName(QUANTITY, Double.valueOf(quantity));
		result.tUpdateByName(PRICE, Double.valueOf(price));
		return result;
	}

	private TLObject create(String type, TLObject container, String name) {
		TLClass modelType = (TLClass) TLModelUtil.findType(model(), MODULE_NAME + ":" + type);
		TLObject result = DynamicModelService.getFactoryFor(MODULE_NAME).createObject(modelType, container);
		result.tUpdateByName(NAME, name);
		return result;
	}

	@Override
	protected void tearDown() throws Exception {
		if (_foreignLock != null) {
			_foreignLock.unlock();
			_foreignLock = null;
		}
		while (!_dialogs.isEmpty()) {
			_dialogs.pop().content().cleanupTree();
		}
		_controls.forEach(ReactControl::cleanupTree);
		_controls.clear();
		_context = null;
		super.tearDown();
	}

	/** The tests are about the edit, not about the access rights. */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	// -- The locks and the storage --

	/** The dialog of a stored row opens for edit, and its changes are stored with the outer form. */
	public void testDetailDialog() throws Exception {
		checkConfirmed(displayForm(POSITIONS_TABLE), () -> openDetail(0));
	}

	/** The same for a dialog opened by a row command. */
	public void testRowCommand() throws Exception {
		checkConfirmed(displayForm(rowsTable()), () -> openByRowCommand(0));
	}

	private void checkConfirmed(FormControl outer, DialogOpener opener) throws Exception {
		assertTrue(outer.enterEditMode());
		TestFormLocking.assertNotLocked(_first);

		FormControl dialog = opener.open();
		assertEquals(List.of(), _messages.shown());
		assertTrue(dialog.isEditMode());
		TestFormLocking.assertLocked(_first);
		TestFormLocking.assertNotLocked(_second);

		enter(dialog, NAME, "changed");
		assertEquals("first", row(0).tValueByName(NAME));
		interaction(dialog::executeSave);
		closeDialog();

		assertEquals("changed", row(0).tValueByName(NAME));
		assertEquals("Nothing is stored before the outer form.", "first", _first.tValueByName(NAME));
		assertTrue(outer.isDirty());
		TestFormLocking.assertLocked(_first);
		TestFormLocking.assertLocked(_order);

		interaction(outer::executeSave);
		assertEquals("changed", _first.tValueByName(NAME));
		TestFormLocking.assertNotLocked(_first);
		TestFormLocking.assertNotLocked(_order);
	}

	/** The detail dialog has the configured size, and that of its window where none is configured. */
	public void testDetailDialogSize() throws Exception {
		checkDetailDialogSize("", "480px", "320px");
		checkDetailDialogSize(" width='700'", "700px", "320px");
		checkDetailDialogSize(" height='250'", "480px", "250px");
		checkDetailDialogSize(" width='700' height='250'", "700px", "250px");
	}

	private void checkDetailDialogSize(String size, String width, String height) throws Exception {
		displayForm("<attribute-table attribute='positions'>" + COLUMNS + "<detail-dialog"
			+ " layout='test/edit-in-dialog/position-window.view.xml' input-channel='position'" + size
			+ "/></attribute-table>");
		openDetail(0);
		Map<String, Object> window =
			single(_dialogs.peek().content(), ReactWindowControl.class).scriptingScalarState();
		assertEquals(width, window.get(WindowState.WIDTH__PROP));
		assertEquals(height, window.get(WindowState.HEIGHT__PROP));
		closeDialog();
		_controls.forEach(ReactControl::cleanupTree);
		_controls.clear();
	}

	/** Cancelling the dialog releases what the dialog has locked, and nothing else. */
	public void testDialogCancelled() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		FormControl dialog = openDetail(0);
		enter(dialog, NAME, "changed");

		interaction(dialog::executeCancel);
		closeDialog();
		assertEquals("first", row(0).tValueByName(NAME));
		assertFalse(outer.isDirty());
		TestFormLocking.assertNotLocked(_first);
		TestFormLocking.assertLocked(_order);

		interaction(outer::executeCancel);
		TestFormLocking.assertNotLocked(_order);
	}

	/** Closing the dialog without a command is a cancellation. */
	public void testDialogClosed() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		enter(openDetail(0), NAME, "changed");

		closeDialog();
		assertEquals("first", row(0).tValueByName(NAME));
		TestFormLocking.assertNotLocked(_first);
		TestFormLocking.assertLocked(_order);
	}

	/** A row whose dialog was confirmed stays locked when it is opened again and cancelled. */
	public void testConfirmedThenCancelled() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		FormControl dialog = openDetail(0);
		enter(dialog, NAME, "changed");
		interaction(dialog::executeSave);
		closeDialog();

		dialog = openDetail(0);
		assertTrue(dialog.isEditMode());
		enter(dialog, NAME, "again");
		interaction(dialog::executeCancel);
		closeDialog();
		assertEquals("changed", row(0).tValueByName(NAME));
		TestFormLocking.assertLocked(_first);

		interaction(outer::executeCancel);
		assertEquals("first", _first.tValueByName(NAME));
		TestFormLocking.assertNotLocked(_first);
		TestFormLocking.assertNotLocked(_order);
	}

	/** A row someone else edits is displayed only, with the reason; the outer form stays as it is. */
	public void testLockedBySomeoneElse() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		_foreignLock = LockService.getInstance().createLock(Token.DEFAULT_OPERATION, _first);
		_foreignLock.lock();

		FormControl dialog = openDetail(0);
		assertFalse(dialog.isEditMode());
		assertEquals(List.of(TestFormLocking.shownReadOnly(_first)), _messages.shown());
		assertTrue(outer.isEditMode());
		closeDialog();
		TestFormLocking.assertLocked(_order);

		_foreignLock.unlock();
		_foreignLock = null;
		TestFormLocking.assertNotLocked(_first);
		assertTrue("Editable once the lock is gone.", openDetail(0).isEditMode());
	}

	/** A row created in the outer form needs no lock. */
	public void testCreatedRow() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		interaction(() -> table().addRow());
		int created = table().session().currentRows().size() - 1;
		assertEquals(2, created);

		FormControl dialog = openDetail(created);
		assertTrue(dialog.isEditMode());
		enter(dialog, NAME, "created");
		interaction(dialog::executeSave);
		closeDialog();
		assertEquals("created", row(created).tValueByName(NAME));
		interaction(outer::executeSave);
		assertEquals(3, ((List<?>) _order.tValueByName(POSITIONS)).size());
	}

	/** The object of the form is edited in a dialog without a conflict with the form's own lock. */
	public void testObjectOfForm() throws Exception {
		DefaultViewChannel input = (DefaultViewChannel) _context.resolveChannel(
			new com.top_logic.layout.view.channel.ChannelRef(INPUT));
		input.set(_first);
		FormControl outer = displayForm("<field attribute='name'/><button><action class='"
			+ GenericViewCommand.class.getName() + "'><read-form-object><with-result>" + OPEN_DIALOG
			+ "</with-result></read-form-object></action></button>");
		assertTrue(outer.enterEditMode());
		TestFormLocking.assertLocked(_first);

		FormControl dialog = openByButton(outer);
		assertEquals(List.of(), _messages.shown());
		assertTrue(dialog.isEditMode());
		enter(dialog, NAME, "changed");
		interaction(dialog::executeSave);
		closeDialog();
		assertEquals("changed", outer.getOverlay().tValueByName(NAME));
		assertEquals("first", _first.tValueByName(NAME));
		TestFormLocking.assertLocked(_first);

		interaction(openByButton(outer)::executeCancel);
		closeDialog();
		TestFormLocking.assertLocked(_first);

		interaction(outer::executeSave);
		assertEquals("changed", _first.tValueByName(NAME));
		TestFormLocking.assertNotLocked(_first);
	}

	/** A row of a table editing its rows without a form is edited in a dialog as well. */
	public void testTableWithoutForm() throws Exception {
		checkTableWithoutForm("ALL", rowsTable());
	}

	/** The same for a table storing each row by itself. */
	public void testTableRowByRow() throws Exception {
		checkTableWithoutForm("SELECTED", rowsTable().replace("row-edit='ALL'", "row-edit='SELECTED'"));
	}

	private void checkTableWithoutForm(String policy, String xml) throws Exception {
		_controls.add(display(xml));
		FormControl dialog = openByRowCommand(0);
		assertEquals(policy, List.of(), _messages.shown());
		assertTrue(dialog.isEditMode());
		TestFormLocking.assertLocked(_first);
		enter(dialog, NAME, "changed");
		interaction(dialog::executeCancel);
		closeDialog();
		assertEquals("first", _first.tValueByName(NAME));
		TestFormLocking.assertNotLocked(_first);

		dialog = openByRowCommand(0);
		enter(dialog, NAME, "changed");
		interaction(dialog::executeSave);
		closeDialog();
		assertEquals("changed", row(0).tValueByName(NAME));
		assertEquals("first", _first.tValueByName(NAME));
		TestFormLocking.assertLocked(_first);

		interaction(table().getRowEdit()::saveEditedRow);
		assertEquals("changed", _first.tValueByName(NAME));
		TestFormLocking.assertNotLocked(_first);
	}

	/** Rows read anew because of a change of someone else do not end the edit in a dialog. */
	public void testRowsOutdatedBelowDialog() throws Exception {
		_controls.add(display(rowsTable().replace("row-edit='ALL'", "row-edit='SELECTED'")));
		FormControl dialog = openByRowCommand(0);
		enter(dialog, NAME, "changed");
		interaction(() -> table().getRowEdit().rowsOutdated());
		interaction(() -> table().getRowEdit().restartIfPending());

		assertTrue(dialog.isEditMode());
		assertEquals(List.of(), _messages.shown());
		interaction(dialog::executeSave);
		closeDialog();
		assertEquals("changed", row(0).tValueByName(NAME));
		interaction(table().getRowEdit()::saveEditedRow);
		assertEquals("changed", _first.tValueByName(NAME));
	}

	/** The rows of a tree table are edited in a dialog like those of a flat one. */
	public void testTreeTable() throws Exception {
		_controls.add(display("<tree-table inputs='input' root='\"root\"' types='" + MODULE_NAME + ":" + POSITION
			+ "' row-edit='ALL' children='if($node == \"root\", all(`" + MODULE_NAME + ":" + POSITION
			+ "`).filter(position -> $position.get(`" + MODULE_NAME + ":" + POSITION + "#order`) == $input), [])'>"
			+ COLUMNS + ROW_COMMANDS + "</tree-table>"));
		FormControl dialog = openByRowCommand(0);
		assertEquals(List.of(), _messages.shown());
		assertTrue(dialog.isEditMode());
		TestFormLocking.assertLocked(_first);
		enter(dialog, NAME, "changed");
		interaction(dialog::executeSave);
		closeDialog();
		assertEquals("changed", table().session().findRow(_first).tValueByName(NAME));
		assertEquals("first", _first.tValueByName(NAME));
	}

	/** A dialog opened from a dialog edits on top of that, over three levels. */
	public void testDialogInDialog() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		FormControl dialog = openDetail(0);
		enter(dialog, QUANTITY, Double.valueOf(3));

		FormControl inner = openByButton(dialog);
		assertTrue(inner.isEditMode());
		assertEquals(Double.valueOf(60), shown(inner, DOUBLED));
		enter(inner, PRICE, Double.valueOf(20));
		assertEquals(Double.valueOf(120), shown(inner, DOUBLED));
		assertEquals(Double.valueOf(65), shown(inner, ORDER_TOTAL));
		assertEquals(Double.valueOf(60), shown(dialog, DOUBLED));
		interaction(inner::executeCancel);
		closeDialog();
		TestFormLocking.assertLocked(_first);

		inner = openByButton(dialog);
		enter(inner, PRICE, Double.valueOf(20));
		interaction(inner::executeSave);
		closeDialog();
		assertEquals(Double.valueOf(120), shown(dialog, DOUBLED));
		assertEquals(Double.valueOf(65), shown(dialog, ORDER_TOTAL));
		assertEquals(Double.valueOf(10), row(0).tValueByName(PRICE));

		interaction(dialog::executeCancel);
		closeDialog();
		assertEquals(Double.valueOf(10), row(0).tValueByName(PRICE));
		TestFormLocking.assertNotLocked(_first);
	}

	/** When the outer edit ends below an open dialog, the dialog ends as well and tells it. */
	public void testOuterEditEnds() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		FormControl dialog = openDetail(0);
		enter(dialog, NAME, "changed");

		interaction(outer::executeCancel);
		assertFalse(dialog.isEditMode());
		assertEquals(1, _messages.shown().size());
		assertTrue(_messages.shown().get(0), _messages.shown().get(0).contains(
			com.top_logic.util.Resources.getInstance().getString(I18NConstants.INPUT_LOST_EDIT_ENDED)));
		TestFormLocking.assertNotLocked(_first);
		TestFormLocking.assertNotLocked(_order);
	}

	// -- Unsaved input elsewhere that depends on the edit mode --

	/**
	 * Editing in the dialog asks first: nothing is locked and the outer edit knows nothing of the dialog
	 * until the user has answered.
	 */
	public void testEditAsks() throws Exception {
		VetoFixture window = new VetoFixture();
		FormControl outer = displayOuter(window);
		FormControl dialog = displayOnTop(outer);

		for (int n = 0; n < 2; n++) {
			interaction(() -> dialog.executeCommand(FormControl.CMD_EDIT, Map.of()));
			assertTrue("The user is asked.", window.dialogs.isOpen());
			assertFalse(dialog.isEditMode());
			assertNull(dialog.editLevel());
			TestFormLocking.assertNotLocked(_first);
			interaction(window.dialogs::cancel);
			assertFalse(dialog.isEditMode());
			TestFormLocking.assertNotLocked(_first);
		}

		interaction(() -> dialog.executeCommand(FormControl.CMD_EDIT, Map.of()));
		interaction(window.dialogs::discard);
		assertEquals(3, window.dialogs.opened());
		assertEditedOnTop(dialog);

		enter(dialog, NAME, "changed");
		interaction(dialog::executeSave);
		assertEquals("Nothing is stored before the outer form.", "first", _first.tValueByName(NAME));
		TestFormLocking.assertLocked(_first);
		interaction(outer::executeSave);
		assertEquals("changed", _first.tValueByName(NAME));
		TestFormLocking.assertNotLocked(_first);
		TestFormLocking.assertNotLocked(_order);
	}

	/**
	 * The outer edit can end between the question and the answer: the row the dialog displays is no
	 * longer a part of any edit, so the dialog tells why it cannot be edited and holds nothing.
	 */
	public void testOuterEditEndsBeforeAnswer() throws Exception {
		VetoFixture window = new VetoFixture();
		FormControl outer = displayOuter(window);
		FormControl dialog = displayOnTop(outer);
		interaction(() -> dialog.executeCommand(FormControl.CMD_EDIT, Map.of()));
		interaction(outer::executeCancel);

		try {
			interaction(window.dialogs::discard);
			fail("There is nothing to edit the row in.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_OUTER_EDIT_ENDED, ex.getErrorKey());
		}
		assertFalse(dialog.isEditMode());
		assertEquals(Boolean.FALSE, editMode().get());
		TestFormLocking.assertNotLocked(_first);
		TestFormLocking.assertNotLocked(_order);
	}

	/**
	 * The end of the outer edit cannot be refused: it ends the edit in the dialog completely, and the
	 * edit-mode channel follows with the answer of the user.
	 */
	public void testOuterEditEndsWhileAsking() throws Exception {
		VetoFixture window = new VetoFixture();
		FormControl outer = displayOuter(window);
		FormControl dialog = displayOnTop(outer);
		window.form.executeDiscard();
		interaction(() -> dialog.executeCommand(FormControl.CMD_EDIT, Map.of()));
		assertEditedOnTop(dialog);
		window.form.edit();

		interaction(outer::executeCancel);
		assertFalse(outer.isEditMode());
		assertFalse(dialog.isEditMode());
		assertNull(dialog.editLevel());
		TestFormLocking.assertNotLocked(_first);
		TestFormLocking.assertNotLocked(_order);

		assertTrue("The user is asked about the other input.", window.dialogs.isOpen());
		interaction(window.dialogs::discard);
		assertEquals(Boolean.FALSE, editMode().get());
	}

	/**
	 * Refused at the write of the edit-mode channel, the dialog goes on editing on top of the outer edit,
	 * whose end still ends it.
	 */
	public void testLeavingRefusedAtTheWrite() throws Exception {
		VetoFixture window = new VetoFixture();
		FormControl outer = displayOuter(window);
		FormControl dialog = displayOnTop(outer);
		window.form.executeDiscard();
		boolean[] refusing = { true };
		editMode().addVetoListener(new ViewChannel.VetoListener() {
			@Override
			public List<com.top_logic.layout.view.form.StateHandler> checkVeto(ViewChannel sender, Object oldValue,
					Object newValue) {
				if (refusing[0]) {
					throw new VetoFixture.Refused();
				}
				return List.of();
			}

			@Override
			public List<com.top_logic.layout.view.form.StateHandler> checkDirty(ViewChannel sender) {
				return List.of();
			}
		});

		assertRefused(() -> dialog.executeCommand(FormControl.CMD_EDIT, Map.of()));
		assertFalse(dialog.isEditMode());
		TestFormLocking.assertNotLocked(_first);

		refusing[0] = false;
		interaction(() -> dialog.executeCommand(FormControl.CMD_EDIT, Map.of()));
		refusing[0] = true;
		assertRefused(dialog::executeCancel);
		assertEditedOnTop(dialog);

		refusing[0] = false;
		interaction(outer::executeCancel);
		assertFalse("Still a part of the outer edit.", dialog.isEditMode());
		TestFormLocking.assertNotLocked(_first);
		TestFormLocking.assertNotLocked(_order);
	}

	private void assertRefused(Runnable action) {
		try {
			interaction(action);
		} catch (VetoFixture.Refused ex) {
			return;
		}
		fail("The refusal is the failure of the command.");
	}

	private void assertEditedOnTop(FormControl dialog) {
		assertTrue(dialog.isEditMode());
		assertNotNull("Edits on top of the outer edit.", dialog.editLevel());
		assertEquals(Boolean.TRUE, editMode().get());
		TestFormLocking.assertLocked(_first);
		TestFormLocking.assertLocked(_order);
	}

	/** An edited form in the given window, whose unsaved input depends on the {@link #EDIT_MODE}. */
	private FormControl displayOuter(VetoFixture window) throws Exception {
		_context = window.context.withErrorSink(_messages);
		DefaultViewChannel input = new DefaultViewChannel(INPUT);
		input.set(_order);
		_context.registerChannel(INPUT, input);
		DefaultViewChannel position = new DefaultViewChannel(EDITED_POSITION);
		_context.registerChannel(EDITED_POSITION, position);
		_context.registerChannel(EDIT_MODE, window.channel(EDIT_MODE, Boolean.FALSE));
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		position.set(row(0));
		return outer;
	}

	/** A form editing the row of the {@link #_first first position} on top of the given one, as in a dialog. */
	private FormControl displayOnTop(FormControl outer) throws Exception {
		_context = _context.withScope(OuterEdit.class, OuterEdit.ofForm(outer));
		ReactControl result = display("<form input='" + EDITED_POSITION + "' editMode='" + EDIT_MODE
			+ "'><field attribute='name'/></form>");
		_controls.add(result);
		return single(result, FormControl.class);
	}

	private ViewChannel editMode() {
		return _context.resolveChannel(new com.top_logic.layout.view.channel.ChannelRef(EDIT_MODE));
	}

	// -- Computed values and checks --

	/** Computed values follow the input of the dialog, also those computed from other objects. */
	public void testComputedValues() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		interaction(() -> {
			row(0).tUpdateByName(QUANTITY, Double.valueOf(3));
			row(1).tUpdateByName(PRICE, Double.valueOf(7));
		});

		FormControl dialog = openDetail(0);
		assertEquals(Double.valueOf(30), shown(dialog, AMOUNT));
		assertEquals(Double.valueOf(60), shown(dialog, DOUBLED));
		assertEquals("With the input of the outer form.", Double.valueOf(37), shown(dialog, ORDER_TOTAL));

		enter(dialog, PRICE, Double.valueOf(20));
		assertEquals(Double.valueOf(60), shown(dialog, AMOUNT));
		assertEquals(Double.valueOf(120), shown(dialog, DOUBLED));
		assertEquals("Over the order and back.", Double.valueOf(67), shown(dialog, ORDER_TOTAL));
		assertEquals("The outer form does not know the input yet.", Double.valueOf(30),
			row(0).tValueByName(AMOUNT));

		interaction(dialog::executeSave);
		closeDialog();
		assertEquals(Double.valueOf(60), row(0).tValueByName(AMOUNT));
	}

	/** A constraint of the dialog checks the input of the dialog together with the outer one. */
	public void testConstraint() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		interaction(() -> row(1).tUpdateByName(PRICE, Double.valueOf(50)));
		FormControl dialog = openDetail(0);
		assertFalse(field(dialog, PRICE).hasError());

		// 2 * 20 + 50
		enter(dialog, PRICE, Double.valueOf(20));
		assertFalse(field(dialog, PRICE).hasError());

		// 2 * 30 + 50
		enter(dialog, PRICE, Double.valueOf(30));
		assertTrue(field(dialog, PRICE).hasError());

		// 1 * 30 + 50
		enter(dialog, QUANTITY, Double.valueOf(1));
		assertFalse(field(dialog, PRICE).hasError());
	}

	/** A mandatory value is missing in the dialog as soon as it is cleared there. */
	public void testMandatory() throws Exception {
		FormControl outer = displayForm(POSITIONS_TABLE);
		assertTrue(outer.enterEditMode());
		FormControl dialog = openDetail(0);
		enter(dialog, NAME, null);
		assertTrue(field(dialog, NAME).hasError());
		assertFalse(dialog.getValidationModel().isValid());
		enter(dialog, NAME, "changed");
		assertFalse(field(dialog, NAME).hasError());
		assertTrue(dialog.getValidationModel().isValid());
	}

	// -- Helpers --

	private interface DialogOpener {
		FormControl open() throws Exception;
	}

	private String rowsTable() {
		return "<table inputs='input' rows='$input.get(`" + MODULE_NAME + ":" + ORDER + "#" + POSITIONS
			+ "`)' types='" + MODULE_NAME + ":" + POSITION + "' row-edit='ALL' on-remove='DELETE'>" + COLUMNS
			+ ROW_COMMANDS + "</table>";
	}

	private FormControl displayForm(String content) throws ConfigurationException {
		ReactControl result = display("<form input='input'>" + content + "</form>");
		_controls.add(result);
		return single(result, FormControl.class);
	}

	private ReactControl display(String xml) throws ConfigurationException {
		ViewElement.Config config = ViewLoader.parseConfig(
			List.of(CharacterContents.newContent("<view>" + xml + "</view>", "TestEditInDialog.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestEditInDialog.class);
		UIElement element = (UIElement) instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		ReactControl result = (ReactControl) element.createControl(_context);
		interaction(result::attach);
		return result;
	}

	private RowSetTableControl table() {
		return single(_controls.get(0), RowSetTableControl.class);
	}

	private TLObject row(int index) {
		return table().session().currentRows().get(index);
	}

	private FormControl openDetail(int index) {
		return open(cellButton(index, RowSetTableControl.COLUMN_DETAIL));
	}

	private FormControl openByRowCommand(int index) {
		for (ColumnView column : table().getTableControl().getView().columns()) {
			if (column.pinnedEnd() && !column.name().equals(RowSetTableControl.COLUMN_DELETE)) {
				return open(cellButton(index, column.name()));
			}
		}
		throw new AssertionError("No row command.");
	}

	private FormControl openByButton(FormControl outer) {
		return open(single(outer, ReactButtonControl.class));
	}

	private ReactButtonControl cellButton(int index, String column) {
		TableView<TLObject> view = table().getTableControl().getView();
		Row<TLObject> row = view.rows(0, view.rowCount()).get(index);
		CellContent.Raw cell = (CellContent.Raw) view.cell(row, column);
		ReactControl result = ((CellControlFactory) cell.payload()).create(_context);
		_controls.add(result);
		return single(result, ReactButtonControl.class);
	}

	private FormControl open(ReactButtonControl button) {
		int open = _dialogs.size();
		interaction(() -> button.executeCommand(CLICK, Map.of()));
		assertEquals("The dialog is open.", open + 1, _dialogs.size());
		return single(_dialogs.peek().content(), FormControl.class);
	}

	private void closeDialog() {
		interaction(() -> {
			Dialog dialog = _dialogs.pop();
			dialog.content().cleanupTree();
			dialog.handler().onResult(DialogResult.cancelled());
		});
	}

	private void enter(FormControl form, String attribute, Object value) {
		AttributeFieldModel field = field(form, attribute);
		interaction(() -> field.setValue(value));
	}

	private Object shown(FormControl form, String attribute) {
		return field(form, attribute).getValue();
	}

	private static AttributeFieldModel field(FormControl form, String attribute) {
		List<ReactFormFieldControl> fields = new ArrayList<>();
		collect(form, ReactFormFieldControl.class, fields);
		for (ReactFormFieldControl field : fields) {
			if (field.getFieldModel() instanceof AttributeFieldModel model
				&& model.getPart().getName().equals(attribute)
				&& TLFormObjectBase.editedObject(model.getObject()) == TLFormObjectBase.editedObject(form.getCurrentObject())) {
				return model;
			}
		}
		throw new AssertionError("No field for " + attribute);
	}

	private static <T> T single(ReactControl root, Class<T> type) {
		List<T> result = new ArrayList<>();
		collect(root, type, result);
		assertEquals(1, result.size());
		return result.get(0);
	}

	private static <T> void collect(ReactControl control, Class<T> type, List<T> result) {
		if (type.isInstance(control)) {
			result.add(type.cast(control));
			return;
		}
		for (ReactControl child : control.visibleChildren()) {
			collect(child, type, result);
		}
	}

	/** Performs an action as a request of the client does. */
	private static void interaction(Runnable action) {
		DeliveryScope.enter();
		try {
			action.run();
		} finally {
			DeliveryScope.exit();
		}
	}

	private final class Dialogs implements DialogManager {

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
				DialogResultHandler<Void> handler) {
			_dialogs.push(new Dialog(child, handler));
			child.attach();
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			throw new UnsupportedOperationException();
		}
	}

	/** The suite with the services building the fields and locking the edited objects. */
	public static Test suite() {
		return suiteWith(TestEditInDialog.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE);
	}

}
