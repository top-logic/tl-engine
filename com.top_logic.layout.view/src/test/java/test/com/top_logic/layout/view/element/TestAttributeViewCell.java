/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.TestFormLocking;
import test.com.top_logic.layout.view.form.RecordingErrorSink;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.base.locking.token.Token;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.AttributeViewEditing;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.element.LockHandlerOptions;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.form.DialogCellModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.QueryRowSetBinding;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLAttributeView;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.form.ViewOnlyFormModel;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests an attribute with a {@link TLAttributeView} in a table cell, see {@link AttributeViewEditing}, and
 * the view of an attribute that is displayed only while the form is edited, see
 * {@link ViewOnlyFormModel}.
 *
 * <p>
 * The test model is the one of {@link TestAttributeView}, with a <code>Holder</code> holding
 * <code>Owner</code>s in its composition <code>owners</code>. An <code>Owner</code> has, besides
 * the attributes described there, the attribute <code>fixed</code> that is read-only by its
 * visibility and names the view <code>test/attribute-view/fixed.view.xml</code> (a field for
 * <code>fixed</code> and one for <code>name</code>), the composition <code>plainParts</code>
 * without annotation, and the reference <code>contact</code> to an <code>Other</code>, whose view
 * <code>test/attribute-view/contact.view.xml</code> shows the field <code>note</code> of the referenced
 * object. The view <code>test/attribute-view/column.view.xml</code> (a field for <code>name</code> and
 * one for <code>plain</code>) is named by table columns over their own annotations. The attribute
 * <code>tracked</code> names the view <code>test/attribute-view/self.view.xml</code>, binding the
 * owner to its channel <code>self</code>. The views of the attributes <code>settings</code> and
 * <code>itself</code> show the fields of a computed object: of the contact, and of the owner itself.
 * </p>
 */
public class TestAttributeViewCell extends AbstractModelAccessTest {

	private static final String ATTRIBUTE_VIEW_MODULE = "TestViewAttributeView";

	private static final String HOLDER = "Holder";

	private static final String OWNER = "Owner";

	private static final String PART = "Part";

	private static final String OWNERS = "owners";

	private static final String NOTE = "note";

	private static final String FIXED = "fixed";

	private static final String PARTS = "parts";

	private static final String PLAIN_PARTS = "plainParts";

	private static final String OTHER = "Other";

	private static final String CONTACT = "contact";

	private static final String SETTINGS = "settings";

	private static final String ITSELF = "itself";

	private static final String SUB_PARTS = "subParts";

	private static final String PLAIN = "plain";

	private static final String REMARK = "remark";

	/** The command a button is pressed with. */
	private static final String CLICK = "click";

	private static final String FORM = "form";

	private static final String INPUT = "item";

	private static final String OWNERS_TABLE = "<form input='" + INPUT + "'><attribute-table attribute='" + OWNERS
		+ "'><columns><column attribute='" + NAME + "'/><column attribute='" + NOTE + "'/><column attribute='"
		+ FIXED + "'/><column attribute='" + PARTS + "'/><column attribute='" + PLAIN_PARTS
		+ "'/><column attribute='" + CONTACT + "'/><column attribute='" + SETTINGS + "'/><column attribute='" + ITSELF
		+ "'/></columns></attribute-table></form>";

	/** The view the columns of {@link #COLUMN_VIEW_TABLE} name among their own annotations. */
	private static final String COLUMN_VIEW = "test/attribute-view/column.view.xml";

	/**
	 * A table of the owners whose columns <code>plain</code> (an attribute without attribute view) and
	 * <code>note</code> (an attribute with an attribute view of its own) name the {@link #COLUMN_VIEW}
	 * among their annotations, and whose column <code>remark</code> declares no annotations.
	 */
	private static final String COLUMN_VIEW_TABLE = "<form input='" + INPUT + "'><attribute-table attribute='"
		+ OWNERS + "'><columns>" + columnWithView(PLAIN) + columnWithView(NOTE) + "<column attribute='" + REMARK
		+ "'/></columns></attribute-table></form>";

	private static final String TRACKED = "tracked";

	/** The channel the view {@link #SELF_VIEW} declares. */
	private static final String SELF = "self";

	/** A view declaring the channel {@link #SELF}. */
	private static final String SELF_VIEW = "test/attribute-view/self.view.xml";

	/**
	 * A table of the owners with the column <code>tracked</code>, whose attribute view binds the
	 * owner to the channel {@link #SELF}, and the column <code>plain</code> naming a view with a self
	 * channel of its own among its annotations.
	 */
	private static final String SELF_TABLE = "<form input='" + INPUT + "'><attribute-table attribute='" + OWNERS
		+ "'><columns><column attribute='" + NAME + "'/><column attribute='" + TRACKED + "'/><column attribute='"
		+ PLAIN + "'><annotations><attribute-view view='" + SELF_VIEW + "' self-channel='" + SELF
		+ "'/></annotations></column></columns></attribute-table></form>";

	private RecordingDialogManager _dialogs;

	private RecordingErrorSink _messages;

	private DefaultViewChannel _input;

	private ViewContext _context;

	private List<ReactControl> _controls;

	private TLObject _holder;

	private TLObject _owner;

	private TLObject _contact;

	private TLObject _part;

	private TLObject _plainPart;

	private TLObject _subPart;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SSEUpdateQueue queue = new SSEUpdateQueue();
		_dialogs = new RecordingDialogManager();
		queue.setDialogManager(_dialogs);
		_input = new DefaultViewChannel(INPUT);
		_messages = new RecordingErrorSink();
		_context = new DefaultViewContext(new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")))
			.withErrorSink(_messages);
		_context.registerChannel(INPUT, _input);
		_controls = new ArrayList<>();

		_holder = newObject(attributeViewType(HOLDER), "holder");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_owner = DynamicModelService.getFactoryFor(ATTRIBUTE_VIEW_MODULE).createObject(ownerType());
			_owner.tUpdateByName(NAME, "owner");
			_owner.tUpdateByName(NOTE, "old note");
			_owner.tUpdateByName(FIXED, "fixed value");
			_part = newPart("part");
			_owner.tUpdateByName(PARTS, List.of(_part));
			_subPart = newPart("sub part");
			_plainPart = newPart("plain part");
			_plainPart.tUpdateByName(SUB_PARTS, List.of(_subPart));
			_owner.tUpdateByName(PLAIN_PARTS, List.of(_plainPart));
			_contact = DynamicModelService.getFactoryFor(ATTRIBUTE_VIEW_MODULE)
				.createObject((TLClass) TLModelUtil.findType(model(), attributeViewType(OTHER)));
			_contact.tUpdateByName(NAME, "contact");
			_contact.tUpdateByName(NOTE, "contact note");
			_owner.tUpdateByName(CONTACT, _contact);
			_holder.tUpdateByName(OWNERS, List.of(_owner));
			tx.commit();
		}
	}

	private static TLObject newPart(String name) {
		TLObject result = DynamicModelService.getFactoryFor(ATTRIBUTE_VIEW_MODULE)
			.createObject((TLClass) TLModelUtil.findType(model(), attributeViewType(PART)));
		result.tUpdateByName(NAME, name);
		return result;
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls = null;
		_context = null;
		_input = null;
		_dialogs = null;
		_messages = null;
		super.tearDown();
	}

	/**
	 * The tests are about the editing in the dialog, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/**
	 * The cell of an attribute with an attribute view shows a preview of the value and opens the view in
	 * a dialog, whose form edits the row; the attribute itself is shown by its input without label
	 * there. A cell of an attribute without attribute view is edited in the cell as always.
	 */
	public void testCellOpensView() throws Exception {
		RowSetTableControl table = editOwners();
		TLObject row = single(table.session().currentRows());

		ReactCompactFieldControl cell = cell(table, row, NOTE);
		assertNotNull("The cell of the attribute with attribute view is a compact field.", cell);
		assertTrue(cell.getFieldModel() instanceof DialogCellModel);
		assertTrue(cell.getFieldModel().isEditable());
		assertEquals("old note", cell.getPreviewText());
		assertNull("An attribute without attribute view is edited in its cell.", cell(table, row, NAME));

		open(cell);
		FormControl dialogForm = dialogForm();
		assertTrue("The view edits the row.", dialogForm.isEditMode());
		assertEquals("The dialog shows the view.", List.of(NOTE, NAME), List.copyOf(fields(dialogForm).keySet()));
		assertEquals("Cancel and OK.", 2, dialogActions().size());
		press(dialogActions().get(0));
	}

	/**
	 * OK writes the values entered in the view into the buffer of the row; the form stores them
	 * with the row.
	 */
	public void testOkWritesRowOfForm() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		TLObject row = single(table.session().currentRows());
		ReactCompactFieldControl cell = cell(table, row, NOTE);

		open(cell);
		Map<String, ReactFormFieldChromeControl> fields = fields(dialogForm());
		setValue(fields.get(NOTE), "new note");
		setValue(fields.get(NAME), "renamed");
		assertEquals("Nothing reaches the row before OK.", "old note", row.tValueByName(NOTE));
		press(dialogActions().get(1));

		assertTrue(_dialogs._open.isEmpty());
		assertEquals("new note", row.tValueByName(NOTE));
		assertEquals("renamed", row.tValueByName(NAME));
		assertEquals("new note", cell.getPreviewText());
		assertEquals("Nothing is stored before the form is saved.", "old note", _owner.tValueByName(NOTE));
		assertTrue(form.isDirty());

		form.executeSave();
		assertEquals("new note", _owner.tValueByName(NOTE));
		assertEquals("renamed", _owner.tValueByName(NAME));
	}

	/**
	 * Cancel leaves the row as it was.
	 */
	public void testCancelLeavesRow() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		TLObject row = single(table.session().currentRows());
		ReactCompactFieldControl cell = cell(table, row, NOTE);

		open(cell);
		setValue(fields(dialogForm()).get(NOTE), "new note");
		press(dialogActions().get(0));

		assertTrue(_dialogs._open.isEmpty());
		assertEquals("old note", row.tValueByName(NOTE));
		assertEquals("old note", cell.getPreviewText());
		assertFalse(form.isDirty());
	}

	/**
	 * A composition table in the view edits the parts of the row: OK is refused while a part is not
	 * valid, and writes the parts into the row once it is; the form stores them with the row.
	 */
	public void testPartsOfStoredRow() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		TLObject row = single(table.session().currentRows());
		ReactCompactFieldControl cell = cell(table, row, PARTS);
		assertEquals("part", cell.getPreviewText());

		open(cell);
		RowSetTableControl parts = find(dialogForm(), RowSetTableControl.class);
		assertNotNull("The view shows the table of the parts.", parts);
		TLObject added = parts.addRow();
		try {
			press(dialogActions().get(1));
			fail("A part without its mandatory name must refuse OK.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertEquals("The dialog stays open.", 1, _dialogs._open.size());
		assertEquals("Nothing reached the row.", 1, ((List<?>) row.tValueByName(PARTS)).size());

		added.tUpdateByName(NAME, "added");
		press(dialogActions().get(1));
		assertTrue(_dialogs._open.isEmpty());
		assertEquals("part, added", cell.getPreviewText());
		assertEquals("Nothing is stored before the form is saved.", 1, ((List<?>) _owner.tValueByName(PARTS)).size());

		form.executeSave();
		List<?> stored = (List<?>) _owner.tValueByName(PARTS);
		assertEquals(2, stored.size());
		TLObject created = (TLObject) stored.get(1);
		assertFalse(created.tTransient());
		assertEquals("added", created.tValueByName(NAME));
	}

	/**
	 * The view edits the parts of a new row as well, which become persistent with the row.
	 */
	public void testPartsOfNewRow() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		TLObject row = table.addRow();
		row.tUpdateByName(NAME, "new owner");

		open(cell(table, row, PARTS));
		find(dialogForm(), RowSetTableControl.class).addRow().tUpdateByName(NAME, "new part");
		press(dialogActions().get(1));
		assertTrue(_dialogs._open.isEmpty());

		form.executeSave();
		List<?> owners = (List<?>) _holder.tValueByName(OWNERS);
		assertEquals(2, owners.size());
		TLObject created = (TLObject) owners.get(1);
		assertFalse(created.tTransient());
		TLObject part = (TLObject) single((List<?>) created.tValueByName(PARTS));
		assertFalse(part.tTransient());
		assertEquals("new part", part.tValueByName(NAME));
	}

	/**
	 * A part of a copied row changed in the view keeps the change: the view shows it when opened
	 * again, and the form stores it with the copy, while the part of the source keeps its value.
	 */
	public void testPartOfCopiedRow() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		TLObject copy = table.copyRow(single(table.session().currentRows()));
		assertNotNull(copy);

		renameFirstPart(table, copy, "changed");

		assertEquals("Opened again, the view shows the change.", List.of("changed"), partNames(table, copy));
		form.executeSave();
		List<?> owners = (List<?>) _holder.tValueByName(OWNERS);
		assertEquals(2, owners.size());
		assertEquals("part", ((TLObject) single((List<?>) _owner.tValueByName(PARTS))).tValueByName(NAME));
		TLObject copiedPart = (TLObject) single((List<?>) ((TLObject) owners.get(1)).tValueByName(PARTS));
		assertEquals("changed", copiedPart.tValueByName(NAME));
	}

	/**
	 * A part added to a new row and changed when the view is opened again keeps the change.
	 */
	public void testPartOfNewRowChangedAgain() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		TLObject row = table.addRow();
		row.tUpdateByName(NAME, "new owner");
		open(cell(table, row, PARTS));
		find(dialogForm(), RowSetTableControl.class).addRow().tUpdateByName(NAME, "new part");
		press(dialogActions().get(1));

		renameFirstPart(table, row, "changed");

		assertEquals(List.of("changed"), partNames(table, row));
		form.executeSave();
		TLObject created = (TLObject) ((List<?>) _holder.tValueByName(OWNERS)).get(1);
		assertEquals("changed", ((TLObject) single((List<?>) created.tValueByName(PARTS))).tValueByName(NAME));
	}

	/** Renames the first part of the given row in the view of its parts, confirmed with OK. */
	private void renameFirstPart(RowSetTableControl table, TLObject row, String name) {
		open(cell(table, row, PARTS));
		find(dialogForm(), RowSetTableControl.class).session().currentRows().get(0).tUpdateByName(NAME, name);
		press(dialogActions().get(1));
		assertTrue(_dialogs._open.isEmpty());
	}

	/** The names of the parts of the given row as the view of its parts shows them, closed with Cancel. */
	private List<Object> partNames(RowSetTableControl table, TLObject row) {
		open(cell(table, row, PARTS));
		List<Object> result = new ArrayList<>();
		for (TLObject part : find(dialogForm(), RowSetTableControl.class).session().currentRows()) {
			result.add(part.tValueByName(NAME));
		}
		press(dialogActions().get(0));
		return result;
	}

	/**
	 * In a table editing its rows one by one, OK makes the row the edited one, which the table
	 * saves.
	 */
	public void testOkWritesRowOfRowByRowTable() {
		RowSetTableControl table = rowByRowTable();
		TLObject row = single(table.session().currentRows());
		assertNull("No row is edited yet.", table.getRowEdit().editedRow());

		open(cell(table, row, NOTE));
		setValue(fields(dialogForm()).get(NOTE), "new note");
		press(dialogActions().get(1));

		assertSame("OK starts the edit of the row.", row, table.getRowEdit().editedRow());
		assertEquals("old note", _owner.tValueByName(NOTE));

		table.getRowEdit().saveEditedRow();
		assertEquals("new note", _owner.tValueByName(NOTE));
	}

	/**
	 * The fields of a referenced object in the view edit that object with the row: OK writes the
	 * changes into the edit of the row, a second dialog shows them, and the form stores them with
	 * the row.
	 */
	public void testReferencedObjectOfFormRow() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		TLObject row = single(table.session().currentRows());
		ReactCompactFieldControl cell = cell(table, row, CONTACT);

		open(cell);
		setValue(fields(dialogForm()).get(NOTE), "new contact note");
		press(dialogActions().get(1));
		assertTrue(_dialogs._open.isEmpty());
		assertTrue("The change of the referenced object is a change of the form.", form.isDirty());
		assertEquals("Nothing is stored before the form is saved.", "contact note", _contact.tValueByName(NOTE));

		open(cell);
		assertEquals("The dialog shows the edited object.", "new contact note",
			fieldModel(fields(dialogForm()).get(NOTE)).getValue());
		press(dialogActions().get(0));

		form.executeSave();
		assertEquals("new contact note", _contact.tValueByName(NOTE));
	}

	/**
	 * Cancel drops the changes of a referenced object: nothing reaches the row or the object.
	 */
	public void testReferencedObjectCancelled() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		TLObject row = single(table.session().currentRows());
		ReactCompactFieldControl cell = cell(table, row, CONTACT);

		open(cell);
		setValue(fields(dialogForm()).get(NOTE), "new contact note");
		press(dialogActions().get(0));
		assertTrue(_dialogs._open.isEmpty());
		assertFalse(form.isDirty());

		open(cell);
		assertEquals("contact note", fieldModel(fields(dialogForm()).get(NOTE)).getValue());
		press(dialogActions().get(0));

		form.executeSave();
		assertEquals("contact note", _contact.tValueByName(NOTE));
	}

	/**
	 * In a table editing its rows one by one, a change of a referenced object made in the dialog
	 * starts the edit of the row and is saved with the row; discarding the row drops it.
	 */
	public void testReferencedObjectOfRowByRowTable() {
		RowSetTableControl table = rowByRowTable();
		TLObject row = single(table.session().currentRows());

		open(cell(table, row, CONTACT));
		setValue(fields(dialogForm()).get(NOTE), "discarded note");
		press(dialogActions().get(1));
		assertRowEdited(table, row);
		table.getDiscardRowCommand().executeCommand(_context);
		assertNotEdited(table);
		assertEquals("contact note", _contact.tValueByName(NOTE));

		row = single(table.session().currentRows());
		open(cell(table, row, CONTACT));
		assertEquals("The discarded change is gone.", "contact note",
			fieldModel(fields(dialogForm()).get(NOTE)).getValue());
		setValue(fields(dialogForm()).get(NOTE), "new contact note");
		press(dialogActions().get(1));
		assertRowEdited(table, row);
		assertEquals("contact note", _contact.tValueByName(NOTE));

		table.getSaveRowCommand().executeCommand(_context);
		assertNotEdited(table);
		assertEquals("new contact note", _contact.tValueByName(NOTE));
	}

	/**
	 * The object a reference of a row points to, edited in the dialog of the row, is deleted
	 * elsewhere: the row is saved without it, and the user is told once that input is lost.
	 */
	public void testReferencedObjectOfFormRowDeleted() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		TLObject row = single(table.session().currentRows());
		open(cell(table, row, CONTACT));
		setValue(fields(dialogForm()).get(NOTE), "new contact note");
		press(dialogActions().get(1));
		row.tUpdateByName(NAME, "renamed");

		delete(_contact);
		form.executeSave();
		assertFalse(form.isEditMode());
		assertEquals("renamed", _owner.tValueByName(NAME));
		assertEquals(List.of(inputLost()), _messages.shown());
	}

	/**
	 * The same for a table saving its rows one by one, also when the row holds no other change.
	 */
	public void testReferencedObjectOfRowByRowTableDeleted() {
		for (boolean renamed : new boolean[] { false, true }) {
			TLObject contact = newObject(attributeViewType(OTHER), "contact");
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				_owner.tUpdateByName(CONTACT, contact);
				tx.commit();
			}
			_messages.shown().clear();
			RowSetTableControl table = rowByRowTable();
			TLObject row = single(table.session().currentRows());
			open(cell(table, row, CONTACT));
			setValue(fields(dialogForm()).get(NOTE), "new contact note");
			press(dialogActions().get(1));
			assertRowEdited(table, row);
			if (renamed) {
				row.tUpdateByName(NAME, "renamed");
			}

			delete(contact);
			table.getRowEdit().saveEditedRow();
			assertFalse(table.getRowEdit().isDirty());
			assertEquals(renamed ? "renamed" : "owner", _owner.tValueByName(NAME));
			assertEquals(List.of(inputLost()), _messages.shown());
		}
	}

	/**
	 * A computed object edited in the dialog of a row is locked by the form from the opening of the
	 * dialog until the edit of the form ends, also after the dialog was cancelled.
	 */
	public void testComputedObjectOfFormRowLocked() throws Exception {
		for (int action : new int[] { 0, 1 }) {
			RowSetTableControl table = editOwners();
			FormControl form = (FormControl) _controls.get(_controls.size() - 1);
			TLObject row = single(table.session().currentRows());
			TestFormLocking.assertNotLocked(_contact);

			ReactCompactFieldControl cell = cell(table, row, SETTINGS);
			open(cell);
			TestFormLocking.assertLocked(_contact);
			String note = "entered " + action;
			setValue(fields(dialogForm()).get(NOTE), note);
			press(dialogActions().get(action));
			assertTrue(_dialogs._open.isEmpty());
			TestFormLocking.assertLocked(_contact);

			// Once more, with the lock held already.
			open(cell);
			assertTrue(fieldModel(fields(dialogForm()).get(NOTE)).isEditable());
			press(dialogActions().get(0));
			TestFormLocking.assertLocked(_contact);

			form.executeSave();
			TestFormLocking.assertNotLocked(_contact);
			TestFormLocking.assertNotLocked(_holder);
			assertEquals(action == 1 ? note : "contact note", _contact.tValueByName(NOTE));
		}
		assertEquals(List.of(), _messages.shown());
	}

	/**
	 * Someone else has locked the computed object: the dialog opens and edits the row, the fields of
	 * the object are read-only, and the user is told.
	 */
	public void testComputedObjectOfFormRowLockedByOther() throws Exception {
		RowSetTableControl table = editOwners();
		FormControl form = (FormControl) _controls.get(0);
		assertComputedObjectLockedByOther(table);
		form.executeSave();
		assertEquals("renamed", _owner.tValueByName(NAME));
		assertEquals("contact note", _contact.tValueByName(NOTE));
	}

	/** The same in a table saving its rows one by one. */
	public void testComputedObjectOfRowByRowTableLockedByOther() {
		RowSetTableControl table = rowByRowTable();
		assertComputedObjectLockedByOther(table);
		table.getSaveRowCommand().executeCommand(_context);
		assertNotEdited(table);
		assertEquals("renamed", _owner.tValueByName(NAME));
	}

	private void assertComputedObjectLockedByOther(RowSetTableControl table) {
		Lock foreign = LockService.getInstance().createLock(Token.DEFAULT_OPERATION, _contact);
		foreign.lock();
		open(cell(table, single(table.session().currentRows()), SETTINGS));
		Map<String, ReactFormFieldChromeControl> fields = fields(dialogForm());
		assertTrue(dialogForm().isEditMode());
		assertFalse(fieldModel(fields.get(NOTE)).isEditable());
		assertEquals(List.of(TestFormLocking.namedReadOnly(_contact)), _messages.shown());
		setValue(fields.get(NAME), "renamed");
		press(dialogActions().get(1));
		assertTrue(_dialogs._open.isEmpty());
		foreign.unlock();
		TestFormLocking.assertNotLocked(_contact);
	}

	/**
	 * In a table saving its rows one by one, the computed object is locked with the row: until the
	 * dialog is closed without a change, or the row is saved or discarded.
	 */
	public void testComputedObjectOfRowByRowTableLocked() {
		RowSetTableControl table = rowByRowTable();
		TLObject row = single(table.session().currentRows());
		open(cell(table, row, SETTINGS));
		TestFormLocking.assertLocked(_contact);
		press(dialogActions().get(0));
		TestFormLocking.assertNotLocked(_contact);
		assertNotEdited(table);

		for (boolean save : new boolean[] { false, true }) {
			row = single(table.session().currentRows());
			open(cell(table, row, SETTINGS));
			setValue(fields(dialogForm()).get(NOTE), "new contact note");
			press(dialogActions().get(1));
			assertRowEdited(table, row);
			TestFormLocking.assertLocked(_contact);

			// A dialog closed without a change does not end the edit of the row.
			open(cell(table, row, SETTINGS));
			press(dialogActions().get(0));
			assertRowEdited(table, row);
			TestFormLocking.assertLocked(_contact);

			(save ? table.getSaveRowCommand() : table.getDiscardRowCommand()).executeCommand(_context);
			assertNotEdited(table);
			TestFormLocking.assertNotLocked(_contact);
			assertEquals(save ? "new contact note" : "contact note", _contact.tValueByName(NOTE));
		}
		assertEquals(List.of(), _messages.shown());
	}

	/** The computed object is the one of the row: the locks of the row do not stand in their own way. */
	public void testComputedObjectIsRow() throws Exception {
		RowSetTableControl table = rowByRowTable();
		table.getRowEdit().observeLocks();
		TLObject row = single(table.session().currentRows());
		open(cell(table, row, ITSELF));
		TestFormLocking.assertLocked(_owner);
		setValue(fields(dialogForm()).get(PLAIN), "entered");
		press(dialogActions().get(1));
		assertRowEdited(table, row);
		table.getSaveRowCommand().executeCommand(_context);
		assertNotEdited(table);
		assertEquals("entered", _owner.tValueByName(PLAIN));

		RowSetTableControl formTable = editOwners();
		open(cell(formTable, single(formTable.session().currentRows()), ITSELF));
		TestFormLocking.assertLocked(_owner);
		assertTrue(fieldModel(fields(dialogForm()).get(PLAIN)).isEditable());
		press(dialogActions().get(0));
		assertEquals(List.of(), _messages.shown());
	}

	private static String inputLost() {
		return "info: " + Resources.getInstance()
			.getString(com.top_logic.layout.view.I18NConstants.INPUT_LOST_OBJECT_DELETED);
	}

	/**
	 * In a table editing its rows one by one, a dialog that changes only an attribute of an
	 * existing part - the row holds the same parts - starts the edit of the row: saving the row
	 * stores the part.
	 */
	public void testPartOnlyChangeOfRowByRowTableSaved() {
		RowSetTableControl table = rowByRowTable();
		TLObject row = single(table.session().currentRows());

		open(cell(table, row, PARTS));
		renameSingleRow(find(dialogForm(), RowSetTableControl.class), "renamed part");
		press(dialogActions().get(1));
		assertRowEdited(table, row);
		assertEquals("part", _part.tValueByName(NAME));

		table.getSaveRowCommand().executeCommand(_context);
		assertNotEdited(table);
		assertEquals("renamed part", _part.tValueByName(NAME));
	}

	/**
	 * Discarding the row drops the change of the part a dialog made.
	 */
	public void testPartOnlyChangeOfRowByRowTableDiscarded() {
		RowSetTableControl table = rowByRowTable();
		TLObject row = single(table.session().currentRows());

		open(cell(table, row, PARTS));
		renameSingleRow(find(dialogForm(), RowSetTableControl.class), "renamed part");
		press(dialogActions().get(1));
		assertRowEdited(table, row);

		table.getDiscardRowCommand().executeCommand(_context);
		assertNotEdited(table);
		assertEquals("part", _part.tValueByName(NAME));
		assertEquals("part", cell(table, single(table.session().currentRows()), PARTS).getPreviewText());
	}

	/**
	 * The dialog of a composition without attribute view, changing only an attribute of an existing
	 * part, starts the edit of the row as well; saving stores the part, discarding drops the
	 * change.
	 */
	public void testPartOnlyChangeOfRowByRowTableInCompositionDialog() {
		RowSetTableControl table = rowByRowTable();
		TLObject row = single(table.session().currentRows());

		open(cell(table, row, PLAIN_PARTS));
		renameSingleRow(compositionDialogTable(), "discarded");
		press(dialogActions().get(1));
		assertRowEdited(table, row);
		table.getDiscardRowCommand().executeCommand(_context);
		assertNotEdited(table);
		assertEquals("plain part", _plainPart.tValueByName(NAME));

		row = single(table.session().currentRows());
		open(cell(table, row, PLAIN_PARTS));
		renameSingleRow(compositionDialogTable(), "renamed plain part");
		press(dialogActions().get(1));
		assertRowEdited(table, row);
		table.getSaveRowCommand().executeCommand(_context);
		assertNotEdited(table);
		assertEquals("renamed plain part", _plainPart.tValueByName(NAME));
	}

	/**
	 * A change made only within a part of a part, in the dialog of a part opened from the dialog of
	 * the row, starts the edit of the row and is stored with it.
	 */
	public void testPartOfPartOnlyChangeOfRowByRowTable() {
		RowSetTableControl table = rowByRowTable();
		TLObject row = single(table.session().currentRows());

		open(cell(table, row, PLAIN_PARTS));
		RowSetTableControl plainParts = compositionDialogTable();
		open(cell(plainParts, single(plainParts.session().currentRows()), SUB_PARTS));
		renameSingleRow(compositionDialogTable(), "renamed sub part");
		press(dialogActions().get(1));
		assertEquals("The dialog of the row stays open.", 1, _dialogs._open.size());
		press(dialogActions().get(1));
		assertRowEdited(table, row);

		table.getSaveRowCommand().executeCommand(_context);
		assertNotEdited(table);
		assertEquals("renamed sub part", _subPart.tValueByName(NAME));
	}

	/**
	 * A table of the owners editing its rows one by one, locking a row with the lock handler a
	 * table has by default.
	 */
	private RowSetTableControl rowByRowTable() {
		RowSetBinding binding = new QueryRowSetBinding(() -> List.of(_owner), ownerType(), List.of(),
			RowSetBinding.RemoveMode.NONE);
		LockHandler lockHandler =
			LockHandlerOptions.createLockHandler(TypedConfiguration.newConfigItem(TableElement.Config.class));
		RowSetTableControl table = RowSetTableControl.forTable(_context, lockHandler, binding, List.of(),
			RowEditPolicy.ALL);
		table.init();
		_controls.add(table);
		return table;
	}

	/**
	 * Asserts that the given row is the edited row of the given table: it holds unsaved changes,
	 * the commands saving and discarding it can be executed, and its object is locked.
	 */
	private void assertRowEdited(RowSetTableControl table, TLObject row) {
		assertTrue("The dialog is closed.", _dialogs._open.isEmpty());
		assertSame("OK starts the edit of the row.", row, table.getRowEdit().editedRow());
		assertTrue(table.getRowEdit().isDirty());
		assertTrue(table.getSaveRowCommand().isExecutable());
		assertTrue(table.getDiscardRowCommand().isExecutable());
		TestFormLocking.assertLocked(_owner);
	}

	private void assertNotEdited(RowSetTableControl table) {
		assertNull(table.getRowEdit().editedRow());
		assertFalse(table.getSaveRowCommand().isExecutable());
		TestFormLocking.assertNotLocked(_owner);
	}

	/**
	 * The table of the parts in the top dialog of a composition without attribute view.
	 */
	private RowSetTableControl compositionDialogTable() {
		RowSetTableControl result = find(_dialogs._open.peek(), RowSetTableControl.class);
		assertNotNull("The dialog shows the table of the parts.", result);
		return result;
	}

	/**
	 * Enters a new name into the only row of the given table, as its cell does.
	 */
	private static void renameSingleRow(RowSetTableControl table, String name) {
		single(table.session().currentRows()).tUpdateByName(NAME, name);
	}

	/**
	 * The self channel of the view in the dialog of a cell holds the object of the row, not its
	 * buffer.
	 */
	public void testSelfChannelOfStoredRow() throws Exception {
		RowSetTableControl table = editTable(SELF_TABLE);
		TLObject row = single(table.session().currentRows());

		open(cell(table, row, TRACKED));
		ViewChannel self = TestAttributeView.embeddedChannel(dialogForm(), SELF);
		assertSame("The channel holds the object of the row.", _owner, self.get());
		assertFalse("The view cannot write the object of the row.", self.isWritable());
		press(dialogActions().get(0));
	}

	/**
	 * For a new row, the self channel of the view in the dialog of a cell holds the new object
	 * that is not stored yet.
	 */
	public void testSelfChannelOfNewRow() throws Exception {
		RowSetTableControl table = editTable(SELF_TABLE);
		TLObject row = table.addRow();

		open(cell(table, row, TRACKED));
		Object draft = TestAttributeView.embeddedChannel(dialogForm(), SELF).get();
		assertTrue("The channel holds the new object.", draft instanceof TLObject);
		assertFalse("Not the buffer of the row.", draft instanceof TLObjectOverlay);
		assertTrue("The new object is not stored yet.", ((TLObject) draft).tTransient());
		assertSame(TLFormObjectBase.editedObject(row), draft);
		press(dialogActions().get(0));
	}

	/**
	 * The view of a cell of a copied row edits the copy as it is typed, and its self channel holds
	 * the new object of the copy, as for an added row: a name typed after copying is seen by the
	 * form of the view, not by the channel, which holds the object of the row, not its buffer.
	 */
	public void testSelfChannelOfCopiedRow() throws Exception {
		RowSetTableControl table = editTable(SELF_TABLE);
		TLObject copy = table.copyRow(single(table.session().currentRows()));
		copy.tUpdateByName(NAME, "typed");

		open(cell(table, copy, TRACKED));
		assertEquals("The form of the view edits the copy as typed.", "typed",
			dialogForm().getOverlay().tValueByName(NAME));
		Object draft = TestAttributeView.embeddedChannel(dialogForm(), SELF).get();
		assertFalse("Not the buffer of the row.", draft instanceof TLObjectOverlay);
		assertTrue("The new object is not stored yet.", ((TLObject) draft).tTransient());
		assertSame(TLFormObjectBase.editedObject(copy), draft);
		press(dialogActions().get(0));

		TLObject added = table.addRow();
		added.tUpdateByName(NAME, "typed");
		open(cell(table, added, TRACKED));
		assertEquals("typed", dialogForm().getOverlay().tValueByName(NAME));
		assertNull("The new object of an added row does not see the typed name either.",
			((TLObject) TestAttributeView.embeddedChannel(dialogForm(), SELF).get()).tValueByName(NAME));
		press(dialogActions().get(0));
	}

	/**
	 * The attribute view among the annotations of a column binds the self channel it names.
	 */
	public void testSelfChannelOfColumnAttributeView() throws Exception {
		RowSetTableControl table = editTable(SELF_TABLE);
		TLObject row = single(table.session().currentRows());

		open(cell(table, row, PLAIN));
		assertSame("The channel of the column's view holds the object of the row.", _owner,
			TestAttributeView.embeddedChannel(dialogForm(), SELF).get());
		press(dialogActions().get(0));
	}

	/**
	 * A composition without attribute view is edited in the table of its parts, as before.
	 */
	public void testCompositionWithoutAttributeView() throws Exception {
		RowSetTableControl table = editOwners();
		TLObject row = single(table.session().currentRows());

		open(cell(table, row, PLAIN_PARTS));
		assertNull("No view, no form in the dialog.", find(_dialogs._open.peek(), FormControl.class));
		assertNotNull("The table of the parts.", find(_dialogs._open.peek(), RowSetTableControl.class));
		press(dialogActions().get(0));
	}

	/**
	 * An <code>&lt;attribute-view&gt;</code> among the annotations of a column decides the view the
	 * cells of an edited row open: over an attribute without attribute view, and over one with a field
	 * view of its own. A column without annotations opens the view of its attribute.
	 */
	public void testColumnAttributeViewOfEditedRow() throws Exception {
		RowSetTableControl table = editTable(COLUMN_VIEW_TABLE);
		TLObject row = single(table.session().currentRows());

		ReactCompactFieldControl plain = cell(table, row, PLAIN);
		assertNotNull("The column makes the cell of an attribute without attribute view open a view.", plain);
		assertTrue(plain.getFieldModel().isEditable());
		open(plain);
		assertTrue(dialogForm().isEditMode());
		assertEditable(dialogForm(), true, NAME, PLAIN);
		press(dialogActions().get(0));

		open(cell(table, row, NOTE));
		assertEquals("The view of the column takes precedence over the one of the attribute.", List.of(NAME, PLAIN),
			List.copyOf(fields(dialogForm()).keySet()));
		press(dialogActions().get(0));

		open(cell(table, row, REMARK));
		assertEquals("Without annotations of its own, the column opens the view of its attribute.",
			List.of(REMARK), List.copyOf(fields(dialogForm()).keySet()));
		press(dialogActions().get(0));
	}

	/**
	 * An <code>&lt;attribute-view&gt;</code> among the annotations of a column decides the view the
	 * cells of a table displaying its rows open, as in an edited row.
	 */
	public void testColumnAttributeViewOfDisplayedRow() throws Exception {
		_input.set(_holder);
		RowSetTableControl table = find(display(COLUMN_VIEW_TABLE), RowSetTableControl.class);

		ReactCompactFieldControl plain = cell(table, _owner, PLAIN);
		assertNotNull("The column makes the cell of an attribute without attribute view open a view.", plain);
		assertFalse(plain.getFieldModel().isEditable());
		open(plain);
		assertColumnViewDisplayed();

		open(cell(table, _owner, NOTE));
		assertColumnViewDisplayed();

		open(cell(table, _owner, REMARK));
		assertEquals("Without annotations of its own, the column opens the view of its attribute.",
			List.of(REMARK), List.copyOf(fields(dialogForm()).keySet()));
		press(dialogActions().get(0));
	}

	/**
	 * Asserts that the top dialog displays the {@link #COLUMN_VIEW} without editing it, and closes
	 * it.
	 */
	private void assertColumnViewDisplayed() {
		assertFalse("The view displays the row only.", dialogForm().isEditMode());
		assertEditable(dialogForm(), false, NAME, PLAIN);
		press(dialogActions().get(0));
		assertTrue(_dialogs._open.isEmpty());
	}

	private static String columnWithView(String attribute) {
		return "<column attribute='" + attribute + "'><annotations><attribute-view view='" + COLUMN_VIEW
			+ "'/></annotations></column>";
	}

	/**
	 * A cell of an attribute with attribute view that cannot be changed on the row opens the view
	 * displaying the row only.
	 */
	public void testReadOnlyCellOfEditedRow() throws Exception {
		RowSetTableControl table = editOwners();
		TLObject row = single(table.session().currentRows());

		ReactCompactFieldControl cell = cell(table, row, FIXED);
		assertNotNull(cell);
		assertFalse(cell.getFieldModel().isEditable());

		open(cell);
		assertViewMode(dialogForm(), FIXED);
	}

	/**
	 * A table displaying an object shows the value of an attribute with an attribute view by a preview
	 * and a button opening the view, which displays the object only. Without the object owning the
	 * value, the value is displayed as any other.
	 */
	public void testDisplayCell() {
		ColumnType type = ColumnType.of(ownerType().getPartOrFail(NOTE));
		ReactCompactFieldControl cell = displayCell(type, _owner);
		assertNotNull(cell);
		assertFalse(cell.getFieldModel().isEditable());
		assertEquals("old note", cell.getPreviewText());

		open(cell);
		assertViewMode(dialogForm(), NOTE);

		assertNull("Without its owner, the value is displayed only.", displayCell(type, null));
	}

	/**
	 * A field with <code>readonly</code> shows the view displaying the values only, while the form
	 * is edited; without it, the view edits the values.
	 */
	public void testReadOnlyFieldShowsViewOnly() throws Exception {
		_input.set(_owner);
		FormControl readOnly = display(field(NOTE, " readonly='true'"));
		readOnly.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertTrue(readOnly.isEditMode());
		assertEditable(readOnly, false, NOTE, NAME);
		readOnly.executeCommand(FormControl.CMD_CANCEL, Map.of());

		FormControl editable = display(field(NOTE, ""));
		editable.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertEditable(editable, true, NOTE, NAME);
		editable.executeCommand(FormControl.CMD_CANCEL, Map.of());
	}

	/**
	 * An attribute that is read-only by its visibility shows its view displaying the values only,
	 * while the form is edited.
	 */
	public void testReadOnlyAttributeShowsViewOnly() throws Exception {
		_input.set(_owner);
		FormControl form = display(field(FIXED, ""));
		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertTrue(form.isEditMode());
		assertEditable(form, false, FIXED, NAME);
		form.executeCommand(FormControl.CMD_CANCEL, Map.of());
	}

	/**
	 * A composition table in a view displayed only shows the rows without editing them.
	 */
	public void testReadOnlyCompositionView() throws Exception {
		_input.set(_owner);
		FormControl form = display(field(PARTS, " readonly='true'"));
		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertTrue(form.isEditMode());

		RowSetTableControl parts = find(form, RowSetTableControl.class);
		assertNotNull(parts);
		assertNull("The rows are displayed, not edited.", parts.session());
		form.executeCommand(FormControl.CMD_CANCEL, Map.of());
	}

	private void assertViewMode(FormControl dialogForm, String attribute) {
		assertFalse("The view displays the row only.", dialogForm.isEditMode());
		assertEditable(dialogForm, false, attribute, NAME);
		assertEquals("A read-only dialog only offers to close it.", 1, dialogActions().size());
		press(dialogActions().get(0));
		assertTrue(_dialogs._open.isEmpty());
	}

	private static void assertEditable(ReactControl control, boolean editable, String... attributes) {
		Map<String, ReactFormFieldChromeControl> fields = fields(control);
		assertEquals(List.of(attributes), List.copyOf(fields.keySet()));
		for (String attribute : attributes) {
			assertEquals("Editable: " + attribute, editable, fieldModel(fields.get(attribute)).isEditable());
		}
	}

	/**
	 * Displays the form of the holder with the table of its owners and enters edit mode.
	 */
	private RowSetTableControl editOwners() throws ConfigurationException {
		return editTable(OWNERS_TABLE);
	}

	/**
	 * Displays the form of the holder given as view source and enters edit mode.
	 */
	private RowSetTableControl editTable(String xml) throws ConfigurationException {
		_input.set(_holder);
		FormControl form = display(xml);
		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertTrue(form.isEditMode());
		return find(form, RowSetTableControl.class);
	}

	/**
	 * The compact field of the cell of the given column of the given row, as displaying the cell
	 * builds it; {@code null} if the cell is no compact field.
	 */
	private ReactCompactFieldControl cell(RowSetTableControl table, TLObject rowObject, String column) {
		TableView<TLObject> view = table.getTableControl().getView();
		for (Row<TLObject> row : view.rows(0, view.rowCount())) {
			if (row.key() == rowObject) {
				return compactField(view.cell(row, column));
			}
		}
		throw new AssertionError("No row " + rowObject);
	}

	private ReactCompactFieldControl displayCell(ColumnType type, TLObject owner) {
		Object value = _owner.tValue(type.part());
		return compactField(ColumnProviderService.displayContent(type, owner, value));
	}

	private ReactCompactFieldControl compactField(CellContent content) {
		if (!(content instanceof CellContent.Raw raw) || !(raw.payload() instanceof CellControlFactory factory)) {
			return null;
		}
		ReactControl control = factory.create(_context);
		_controls.add(control);
		return find(control, ReactCompactFieldControl.class);
	}

	/**
	 * The form shown in the top dialog.
	 */
	private FormControl dialogForm() {
		assertFalse("A dialog is open", _dialogs._open.isEmpty());
		FormControl result = find(_dialogs._open.peek(), FormControl.class);
		assertNotNull("The dialog shows the view in a form.", result);
		return result;
	}

	private static void open(ReactCompactFieldControl cell) {
		assertNotNull(cell);
		press(find(cell, ReactButtonControl.class));
	}

	private static void press(ReactButtonControl button) {
		button.executeCommand(CLICK, Map.of());
	}

	/**
	 * The buttons of the top dialog itself, without the ones of its content.
	 */
	private List<ReactButtonControl> dialogActions() {
		assertFalse("A dialog is open", _dialogs._open.isEmpty());
		List<ReactButtonControl> result = new ArrayList<>();
		collectActions(_dialogs._open.peek(), result);
		return result;
	}

	private static void collectActions(ReactControl control, List<ReactButtonControl> result) {
		if (control instanceof FormControl || control instanceof RowSetTableControl
			|| control instanceof TableViewControl) {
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

	private static String field(String attribute, String moreAttributes) {
		return "<form input='" + INPUT + "'><field attribute='" + attribute + "'" + moreAttributes + "/></form>";
	}

	private FormControl display(String xml) throws ConfigurationException {
		FormControl result = (FormControl) formElement(xml).createControl(_context);
		_controls.add(result);
		result.attach();
		return result;
	}

	/**
	 * The fields shown inside the given control by the names of their attributes.
	 */
	private static Map<String, ReactFormFieldChromeControl> fields(ReactControl control) {
		Map<String, ReactFormFieldChromeControl> result = new LinkedHashMap<>();
		collectFields(control, result);
		return result;
	}

	private static void collectFields(ReactControl control, Map<String, ReactFormFieldChromeControl> result) {
		if (control instanceof ReactFormFieldChromeControl field) {
			if (field.isVisible()) {
				result.put(field.scriptingName(), field);
			}
			return;
		}
		for (ReactControl child : control.displayedChildren()) {
			collectFields(child, result);
		}
	}

	private static AbstractFieldModel fieldModel(ReactFormFieldChromeControl field) {
		assertNotNull("Field exists.", field);
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getField()).getFieldModel();
	}

	/**
	 * Enters the given value into the input of the given field, as the user does.
	 */
	private static void setValue(ReactFormFieldChromeControl field, Object value) {
		fieldModel(field).setValue(value);
	}

	private static <T extends ReactControl> T find(ReactControl control, Class<T> type) {
		if (type.isInstance(control)) {
			return type.cast(control);
		}
		for (ReactControl child : control.displayedChildren()) {
			T result = find(child, type);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static <T> T single(List<T> list) {
		assertEquals(1, list.size());
		return list.get(0);
	}

	private static FormElement formElement(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestAttributeViewCell.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(FORM, TypedConfiguration.getConfigurationDescriptor(FormElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FormElement.Config config = (FormElement.Config) reader.read();
		context.checkErrors();
		FormElement result = (FormElement) context.getInstance(config);
		context.checkErrors();
		return result;
	}

	private static TLClass ownerType() {
		return (TLClass) TLModelUtil.findType(model(), attributeViewType(OWNER));
	}

	private static String attributeViewType(String name) {
		return ATTRIBUTE_VIEW_MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name;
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
	 * The test suite, starting the services building the fields, the cells and the dialogs.
	 */
	public static Test suite() {
		return suiteWith(TestAttributeViewCell.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
