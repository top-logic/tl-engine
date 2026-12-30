/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import static test.com.top_logic.layout.view.security.TestDeleteVetoDisabled.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.model.CommittedModelChanges.ScopedReactContext;
import test.com.top_logic.layout.view.security.TestDeleteVetoDisabled.ProbeConstraint;

import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.persistency.TLDeleteConstraints;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Row;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that the commands of the rows of a table consider the {@link TLDeleteConstraints} of the
 * model: the button deleting a row at once is disabled and tells the reason, a row command deleting
 * its row follows each change its constraints depend on, and a form with a removed row is not saved.
 *
 * @see TestDeleteVetoDisabled The test model.
 */
public class TestDeleteVetoRows extends AbstractModelAccessTest {

	private static final String FOLDER = TEST_MODULE + "Folder";

	private static final String DOCUMENTS = "documents";

	/** Channel holding the object of the form. */
	private static final String FOLDER_CHANNEL = "folder";

	private static final String NAME_COLUMN = "<columns><column attribute='" + NAME + "'/></columns>";

	private static final String DELETE_COMMAND =
		"<row-commands><command class='" + GenericViewCommand.class.getName() + "'><delete-object/></command></row-commands>";

	private GlobalModelEventForwarder _scope;

	private DefaultViewContext _context;

	private final List<ReactControl> _controls = new ArrayList<>();

	private TLObject _document;

	private TLObject _lockedDocument;

	private TLObject _citation;

	/** Citation created by a test, {@code null} for none. */
	private TLObject _createdCitation;

	private TLObject _folder;

	@Override
	protected Person initialUser() {
		// Bypasses the rights: the tests are about the constraints.
		return _root;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_document = newObject(DOCUMENT, "document");
		_lockedDocument = newObject(DOCUMENT, "lockedDocument");
		_citation = newObject(CITATION, "citation");
		_folder = newObject(FOLDER, "folder");
		update(_lockedDocument, LOCKED, true);
		_scope = CommittedModelChanges.modelScope();
		_context = new DefaultViewContext(new ScopedReactContext(_scope));
		DefaultViewChannel folder = new DefaultViewChannel(FOLDER_CHANNEL);
		folder.set(_folder);
		_context.registerChannel(FOLDER_CHANNEL, folder);
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls.clear();
		ProbeConstraint.CHECKED.clear();
		for (TLObject document : List.of(_document, _lockedDocument)) {
			if (document.tValid()) {
				update(document, LOCKED, false);
			}
		}
		if (_createdCitation != null) {
			delete(_createdCitation);
			_createdCitation = null;
		}
		delete(_citation, _document, _lockedDocument, _folder);
		super.tearDown();
	}

	/**
	 * A table deleting its rows at once disables the button of a row that must not be deleted. The
	 * tooltip is the reason, and the row is not deleted when requested nevertheless.
	 */
	public void testRowDeletedAtOnce() throws Exception {
		RowSetTableControl table = display(editedTable());

		assertEnabled(table, _document);
		assertDisabled(LOCKED_REASON, table, _lockedDocument);
		assertTrue(table.isRemovable(table.session().findRow(_document)));

		TLObject lockedRow = table.session().findRow(_lockedDocument);
		assertFalse(table.isRemovable(lockedRow));
		assertRefused(LOCKED_REASON, () -> table.removeRow(lockedRow));
		assertRefused(LOCKED_REASON, () -> table.getRowEdit().delete(List.of(lockedRow)));
		assertTrue(_lockedDocument.tValid());
	}

	/**
	 * The button of a row deleted at once follows the objects its constraint reads.
	 */
	public void testRowDeletedAtOnceFollowsChanges() throws Exception {
		checkFollowsChanges(display(editedTable()), RowSetTableControl.COLUMN_DELETE);
	}

	/**
	 * A row that is refused after its button was displayed is refused by the press as well.
	 */
	public void testStaleButton() throws Exception {
		RowSetTableControl table = display(editedTable());
		TLObject row = table.session().findRow(_document);
		update(_document, LOCKED, true);

		assertRefused(LOCKED_REASON, () -> table.removeRow(row));
		assertTrue(_document.tValid());
	}

	/**
	 * What is entered in the row does not decide: a deletion discards it.
	 */
	public void testEnteredValueDoesNotDecide() throws Exception {
		RowSetTableControl table = display(editedTable());
		TLObject row = table.session().findRow(_lockedDocument);
		interaction(() -> row.tUpdateByName(LOCKED, false));
		assertDisabled(LOCKED_REASON, table, _lockedDocument);
	}

	/**
	 * The command removing the selected rows is disabled with the reason of the row refusing it, which
	 * is named among several rows. Without a selection, that is the reason.
	 */
	public void testRemoveSelectedRows() throws Exception {
		RowSetTableControl table = display(editedTable());
		CommandModel command = table.getRemoveSelectedRowsCommand();
		assertFalse(command.isExecutable());
		assertEquals(Resources.getInstance().getString(ExecutableState.NO_EXEC_NO_MODEL.getI18NReasonKey()),
			command.getTooltip());

		TLObject lockedRow = table.session().findRow(_lockedDocument);
		interaction(() -> table.getTableControl().selectRows(List.of(lockedRow)));
		assertFalse(command.isExecutable());
		assertEquals("A single row is not named.", text(LOCKED_REASON), command.getTooltip());

		interaction(() -> table.getTableControl().selectRows(
			List.of(table.session().findRow(_document), table.session().findRow(_lockedDocument))));
		assertFalse(command.isExecutable());
		assertEquals("lockedDocument: " + text(LOCKED_REASON), command.getTooltip());
		try {
			interaction(() -> table.getRowEdit().delete(List.of(table.session().findRow(_document), lockedRow)));
			fail("Expected the deletion to be refused.");
		} catch (TopLogicException ex) {
			assertEquals("lockedDocument: " + text(LOCKED_REASON),
				Resources.getInstance().getString(ex.getErrorKey()));
		}

		update(_lockedDocument, LOCKED, false);
		interaction(_scope::synthesizeModelEvents);
		assertTrue(command.isExecutable());
	}

	/**
	 * A row command deleting its row follows the objects the constraint reads in a table displaying
	 * its rows only.
	 */
	public void testRowCommandFollowsChanges() throws Exception {
		TableViewControl<?> table = display("<table rows='all(`" + DOCUMENT + "`)' types='" + DOCUMENT + "'>"
			+ NAME_COLUMN + DELETE_COMMAND + "</table>");
		checkFollowsChanges(table, commandColumn(table));
	}

	/**
	 * The same in a tree table.
	 */
	public void testTreeRowCommandFollowsChanges() throws Exception {
		TableViewControl<?> table = display("<tree-table types='" + DOCUMENT + "' root='\"root\"'"
			+ " children='if($node == \"root\", all(`" + DOCUMENT + "`), [])'>"
			+ NAME_COLUMN + DELETE_COMMAND + "</tree-table>");
		checkFollowsChanges(table, commandColumn(table));
	}

	/**
	 * The same in a table editing its rows.
	 */
	public void testEditedRowCommandFollowsChanges() throws Exception {
		RowSetTableControl table = display(editedTable(DELETE_COMMAND));
		checkFollowsChanges(table, commandColumn(table.getTableControl()));
	}

	/**
	 * After a change, a row command decides for the rows that have cells only, and once for each.
	 */
	public void testOnlyDisplayedRowsAreDecided() throws Exception {
		List<TLObject> all = new ArrayList<>();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (int n = 0; n < 500; n++) {
				all.add(newInTransaction(BROKEN, "broken" + n));
			}
			tx.commit();
		}
		try {
			// The creation is no change after the display.
			interaction(_scope::synthesizeModelEvents);
			TableViewControl<?> table = display("<table rows='all(`" + BROKEN + "`)' types='" + BROKEN + "'>"
				+ NAME_COLUMN + DELETE_COMMAND + "</table>");
			int displayed = table.rowsWithCells().size();
			assertTrue("Displayed: " + displayed, 0 < displayed && displayed < all.size());

			ProbeConstraint.CHECKED.clear();
			update(_citation, CITED_DOCUMENT, "other");
			update(_citation, CITED_DOCUMENT, "another");
			interaction(_scope::synthesizeModelEvents);
			assertEquals(displayed, new HashSet<>(ProbeConstraint.CHECKED).size());
			assertEquals("Decided once.", displayed, ProbeConstraint.CHECKED.size());

			table.detach();
			ProbeConstraint.CHECKED.clear();
			update(_citation, CITED_DOCUMENT, "document");
			interaction(_scope::synthesizeModelEvents);
			assertEquals("A table not displayed decides nothing.", List.of(), ProbeConstraint.CHECKED);
		} finally {
			delete(all.toArray(TLObject[]::new));
		}
	}

	/**
	 * A row removed in a form is checked when the form is saved. The refusal gives the reason, and the
	 * form keeps what was entered.
	 */
	public void testRemovedInForm() throws Exception {
		update(_folder, DOCUMENTS, List.of(_document, _lockedDocument));
		FormControl form = new FormControl(_context, _folder, "no model", NoTokenHandling.INSTANCE);
		_controls.add(form);
		_context.setFormModel(form);
		RowSetTableControl table = display("<table inputs='" + FOLDER_CHANNEL + "' rows='$" + FOLDER_CHANNEL
			+ ".get(`" + FOLDER + "#" + DOCUMENTS + "`)' row-edit='ALL' on-remove='DELETE'>" + NAME_COLUMN
			+ "</table>");
		assertTrue(form.enterEditMode());
		TLObject lockedRow = table.session().findRow(_lockedDocument);
		assertTrue("Checked on saving.", table.isRemovable(lockedRow));

		interaction(() -> {
			form.getOverlay().tUpdateByName(NAME, "changed");
			table.session().findRow(_document).tUpdateByName(NAME, "changedDocument");
			table.removeRow(lockedRow);
		});
		assertRefused(LOCKED_REASON, form::executeSave);

		assertTrue(_lockedDocument.tValid());
		assertEquals("Nothing is stored.", "folder", _folder.tValueByName(NAME));
		assertTrue(form.isEditMode());
		assertTrue(form.isDirty());
		assertEquals("changed", form.getOverlay().tValueByName(NAME));
		assertEquals("changedDocument", table.session().findRow(_document).tValueByName(NAME));
		assertEquals("The row stays removed.", 1, table.session().currentRows().size());

		update(_lockedDocument, LOCKED, false);
		interaction(form::executeSave);
		assertFalse("The form is saved once nothing forbids the deletion.", _lockedDocument.tValid());
		assertEquals("changed", _folder.tValueByName(NAME));
		assertEquals("changedDocument", _document.tValueByName(NAME));
	}

	private void checkFollowsChanges(ReactControl table, String column) throws Exception {
		assertDisplayed(null, table, column, _document);
		assertDisplayed(LOCKED_REASON, table, column, _lockedDocument);

		update(_citation, CITED_DOCUMENT, "document");
		interaction(_scope::synthesizeModelEvents);
		assertEquals("A citation names the document.", Boolean.TRUE,
			button(table, column, _document).get(ButtonState.DISABLED__PROP));

		update(_citation, CITED_DOCUMENT, null);
		interaction(_scope::synthesizeModelEvents);
		assertDisplayed(null, table, column, _document);

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_createdCitation = newInTransaction(CITATION, "created");
			_createdCitation.tUpdateByName(CITED_DOCUMENT, "document");
			tx.commit();
		}
		interaction(_scope::synthesizeModelEvents);
		assertEquals("A citation was created.", Boolean.TRUE,
			button(table, column, _document).get(ButtonState.DISABLED__PROP));

		delete(_createdCitation);
		interaction(_scope::synthesizeModelEvents);
		assertDisplayed(null, table, column, _document);

		update(_lockedDocument, LOCKED, false);
		interaction(_scope::synthesizeModelEvents);
		assertDisplayed(null, table, column, _lockedDocument);
	}

	private void assertEnabled(RowSetTableControl table, TLObject row) throws Exception {
		assertDisplayed(null, table, RowSetTableControl.COLUMN_DELETE, row);
	}

	private void assertDisabled(String reason, RowSetTableControl table, TLObject row) throws Exception {
		assertDisplayed(reason, table, RowSetTableControl.COLUMN_DELETE, row);
	}

	/** Checks the displayed button, {@code null} as reason stands for an enabled one. */
	private static void assertDisplayed(String reason, ReactControl table, String column, TLObject row)
			throws Exception {
		Map<?, ?> button = button(table, column, row);
		boolean disabled = Boolean.TRUE.equals(button.get(ButtonState.DISABLED__PROP));
		assertEquals("Got: " + button, reason != null, disabled);
		if (reason != null) {
			assertEquals(text(reason), button.get(ButtonState.TOOLTIP__PROP));
		}
	}

	/** The state of the button the client displays for the given row. */
	private static Map<?, ?> button(ReactControl control, String column, TLObject object) throws Exception {
		TableViewControl<?> table =
			control instanceof RowSetTableControl edited ? edited.getTableControl() : (TableViewControl<?>) control;
		Map<?, ?> state = (Map<?, ?>) JSON.fromString(table.stateAsJSON());
		List<?> rows = (List<?>) state.get("rows");
		int index = 0;
		for (Row<?> row : table.getView().rows(0, table.getView().rowCount())) {
			if (row.data() instanceof TLObject data && data.tId().equals(object.tId())) {
				Map<?, ?> cells = (Map<?, ?>) ((Map<?, ?>) rows.get(index)).get("cells");
				return (Map<?, ?>) ((Map<?, ?>) cells.get(column)).get("state");
			}
			index++;
		}
		throw new AssertionError("Not displayed: " + object);
	}

	private static String commandColumn(TableViewControl<?> table) {
		for (ColumnView column : table.getView().columns()) {
			if (column.pinnedEnd() && !column.name().equals(RowSetTableControl.COLUMN_DELETE)) {
				return column.name();
			}
		}
		throw new AssertionError("No row command.");
	}

	private static String editedTable() {
		return editedTable("");
	}

	private static String editedTable(String content) {
		return "<table rows='all(`" + DOCUMENT + "`)' types='" + DOCUMENT
			+ "' row-edit='ALL' on-remove='DELETE' selection-mode='multi'>" + NAME_COLUMN + content + "</table>";
	}

	@SuppressWarnings("unchecked")
	private <C extends ReactControl> C display(String table) throws ConfigurationException {
		ViewElement.Config config = ViewLoader.parseConfig(
			List.of(CharacterContents.newContent("<view>" + table + "</view>", "TestDeleteVetoRows.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestDeleteVetoRows.class);
		UIElement element = (UIElement) instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		ReactControl[] result = new ReactControl[1];
		interaction(() -> {
			ReactControl control = (ReactControl) element.createControl(_context);
			_controls.add(control);
			control.attach();
			result[0] = control;
		});
		return (C) result[0];
	}

	private static void interaction(Runnable action) {
		DeliveryScope.enter();
		try {
			action.run();
		} finally {
			DeliveryScope.exit();
		}
	}

	private static TLObject newInTransaction(String type, String name) {
		TLClass tlType = (TLClass) TLModelUtil.findType(type);
		TLObject result = DynamicModelService.getFactoryFor(tlType.getModule().getName()).createObject(tlType);
		result.tUpdateByName(NAME, name);
		return result;
	}

	private static void delete(TLObject... objects) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (TLObject object : objects) {
				if (object.tValid()) {
					object.tDelete();
				}
			}
			tx.commit();
		}
	}

	private static String text(String reason) {
		return Resources.getInstance().getString(ResKey.internalCreate(reason));
	}

	private static void assertRefused(String reason, Runnable action) {
		try {
			interaction(action);
		} catch (RuntimeException ex) {
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (cause instanceof TopLogicException refusal) {
					assertEquals(reason, refusal.getErrorKey().getKey());
					return;
				}
			}
			throw ex;
		}
		fail("Expected the deletion to be refused.");
	}

	/**
	 * The test suite, starting the services building the columns of a table and their cells.
	 */
	public static Test suite() {
		return suiteWith(TestDeleteVetoRows.class, LockService.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
