/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.channel.ChannelVetoException;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.model.ChannelObjects;
import com.top_logic.layout.view.model.TableSelectionBinding;
import com.top_logic.table.Column;
import com.top_logic.table.Selection;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableViewState;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;

/**
 * Tests for {@link TableSelectionBinding}.
 *
 * <p>
 * Tables over disjoint row sets share one selection channel, which is what the binding has to get
 * right: each table displays the value where it has a row for it, and no table clears a value
 * another one put there. A table selecting any number of rows displays a set of keys as the
 * selection of those rows; one selecting a single row cannot display such a value at all.
 * </p>
 */
public class TestTableSelectionBinding extends TestCase {

	/** The name of the single column, showing the row object itself. */
	private static final String COLUMN_VALUE = "value";

	/** A row of the first table. */
	private static final String A1 = "a1";

	/** A row of the first table. */
	private static final String A2 = "a2";

	/** A row of the second table. */
	private static final String B1 = "b1";

	/** An object no table has a row for. */
	private static final String ELSEWHERE = "elsewhere";

	/** A row that appears in the first table only after a refresh. */
	private static final String CREATED = "created";

	/** A row of the table selecting any number of rows. */
	private static final String M1 = "m1";

	/** A row of the table selecting any number of rows. */
	private static final String M2 = "m2";

	/** Represents every row but {@link #M2} on the channel. */
	private static final ChannelObjects WITHOUT_M2 = new ChannelObjects() {
		@Override
		public Object toChannel(Object key) {
			return M2.equals(key) ? null : key;
		}

		@Override
		public Object fromChannel(Object channelObject) {
			return channelObject;
		}
	};

	private ReactContext _context;

	private DroppingViewChannel _channel;

	private ListRowSource<String> _rowsA;

	private ListRowSource<String> _rowsB;

	private TableViewControl<String> _tableA;

	private TableViewControl<String> _tableB;

	private TableSelectionBinding _bindingA;

	private TableSelectionBinding _bindingB;

	private ListRowSource<String> _rowsM;

	private TableViewControl<String> _tableM;

	private TableSelectionBinding _bindingM;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_channel = new DroppingViewChannel("selection");

		_rowsA = rows(A1, A2);
		_tableA = table(_rowsA);
		_bindingA = new TableSelectionBinding(_tableA, _channel);

		_rowsB = rows(B1);
		_tableB = table(_rowsB);
		_bindingB = new TableSelectionBinding(_tableB, _channel);
	}

	/**
	 * Tests that a value written to the channel from outside is displayed by the table having a row
	 * for it, and by no other.
	 */
	public void testChannelValueSelectsTheRowThatHasIt() {
		_channel.set(A2);

		assertEquals(Set.of(A2), _tableA.getSelectedKeys());
		assertEquals("A table without such a row shows no selection.", Set.of(), _tableB.getSelectedKeys());
		assertEquals("The value is the selection, whoever displays it.", A2, _channel.get());
	}

	/**
	 * Tests that a selection made in one table becomes the channel value, and that the other table
	 * gives up its selection for it.
	 */
	public void testSelectionInOneTableReplacesTheValue() {
		_channel.set(A1);

		_tableB.selectRow(B1);

		assertEquals(B1, _channel.get());
		assertEquals(Set.of(B1), _tableB.getSelectedKeys());
		assertEquals("The row selected elsewhere is not the selection any more.",
			Set.of(), _tableA.getSelectedKeys());
	}

	/**
	 * Tests that a value no table has a row for stays on the channel - it is the selection of
	 * whoever wrote it, and the tables only fail to display it.
	 */
	public void testValueOfNoTableIsKept() {
		_channel.set(ELSEWHERE);

		assertEquals(ELSEWHERE, _channel.get());
		assertEquals(Set.of(), _tableA.getSelectedKeys());
		assertEquals(Set.of(), _tableB.getSelectedKeys());
	}

	/**
	 * Tests that a value whose row appears only with a refresh is displayed as soon as it does - the
	 * object a create command wrote to the channel before the rows caught up with it.
	 */
	public void testValueIsDisplayedWhenItsRowAppears() {
		_channel.set(CREATED);
		assertEquals("Not among the rows yet.", Set.of(), _tableA.getSelectedKeys());

		refreshA(A1, A2, CREATED);

		assertEquals(Set.of(CREATED), _tableA.getSelectedKeys());
		assertEquals(CREATED, _channel.get());
	}

	/**
	 * Tests that only the table that displayed the vanished row clears the channel: the other one
	 * refreshes without ever having had a row for the value, and leaves it alone.
	 */
	public void testVanishedDisplayedRowClearsTheValue() {
		_channel.set(A1);
		assertEquals(Set.of(A1), _tableA.getSelectedKeys());

		refreshB(B1);

		assertEquals("A table that never displayed the value has nothing to report about it.",
			A1, _channel.get());

		refreshA(A2);

		assertNull("The displayed row is gone, so nothing is selected any more.", _channel.get());
		assertEquals(Set.of(), _tableA.getSelectedKeys());
	}

	/**
	 * Tests that a row the filter hides keeps the channel value through a refresh that keeps its
	 * object: the filter changes what the table displays, not its data.
	 */
	public void testFilteredRowKeepsTheValue() {
		_channel.set(A1);
		_tableA.search(A2);

		refreshA(A1, A2);

		assertEquals(Set.of(A1), _tableA.getSelectedKeys());
		assertEquals(A1, _channel.get());

		refreshA(A2);

		assertNull("The filtered row's object is gone from the data.", _channel.get());
		assertEquals(Set.of(), _tableA.getSelectedKeys());
	}

	/**
	 * Tests that a channel value naming a row the filter hides becomes the table's selection, and
	 * that the value is given up once the row's object is gone from the data.
	 */
	public void testValueOfFilteredRowIsSelected() {
		_tableA.search(A2);

		_channel.set(A1);

		assertEquals(Set.of(A1), _tableA.getSelectedKeys());
		assertEquals(A1, _channel.get());

		refreshA(A2);

		assertNull("The selected row's object is gone from the data.", _channel.get());
		assertEquals(Set.of(), _tableA.getSelectedKeys());
	}

	/**
	 * Tests that giving up the selection in the table clears the channel.
	 */
	public void testDeselectionClearsTheValue() {
		_channel.set(A1);

		_tableA.selectRow(null);

		assertNull(_channel.get());
	}

	/**
	 * Tests that a set of row keys is displayed as the selection of all those rows by a table
	 * selecting any number of them, and that the table's echo does not rewrite the value.
	 */
	public void testSetSelectsEveryRowThatHasIt() {
		setUpMultiTable(M1, M2);

		_channel.set(Set.of(M1, M2));

		assertEquals(Set.of(M1, M2), _tableM.getSelectedKeys());
		assertEquals("The value is the selection, and the table only displays it.",
			Set.of(M1, M2), _channel.get());
	}

	/**
	 * Tests that a set naming a row the table does not have selects the rows it does have, and
	 * leaves the value alone - the missing row is somebody else's to display.
	 */
	public void testSetWithForeignKeySelectsTheRowsThatArePresent() {
		setUpMultiTable(M1, M2);

		Set<String> value = Set.of(M1, ELSEWHERE);
		_channel.set(value);

		assertEquals(Set.of(M1), _tableM.getSelectedKeys());
		assertEquals("A key no table has a row for is nobody's to drop.", value, _channel.get());
	}

	/**
	 * Tests how a selection made in a table selecting any number of rows reaches the channel: as
	 * the set while there are several, as the object while there is one, as nothing while there is
	 * none.
	 */
	public void testSelectionOfSeveralRowsIsWrittenAsASet() {
		setUpMultiTable(M1, M2);

		_tableM.selectRows(Set.of(M1, M2));
		assertEquals(Set.of(M1, M2), _channel.get());

		_tableM.selectRow(M2);
		assertEquals("One selected row is the object, whatever the table's mode.", M2, _channel.get());

		_tableM.selectRow(null);
		assertNull(_channel.get());
	}

	/**
	 * Tests that a table selecting one row at a time cannot display a set - not even one naming its
	 * own rows - and does not take it from the table that can.
	 */
	public void testTableSelectingOneRowIgnoresASet() {
		setUpMultiTable(M1, M2);

		Set<String> value = Set.of(A1, A2);
		_channel.set(value);

		assertEquals("A table selecting one row at a time has no way of showing several.",
			Set.of(), _tableA.getSelectedKeys());
		assertEquals("The value belongs to whoever wrote it.", value, _channel.get());
	}

	/**
	 * Tests that a refresh that takes some of the displayed selected rows away rewrites the value
	 * to what is left of the selection, and clears it once nothing is left.
	 */
	public void testVanishedRowsLeaveTheSurvivingSelection() {
		setUpMultiTable(M1, M2);
		_tableM.selectRows(Set.of(M1, M2));

		refreshM(M1);

		assertEquals("One row of the selection is left, so it is the selection.", M1, _channel.get());
		assertEquals(Set.of(M1), _tableM.getSelectedKeys());

		refreshM();

		assertNull("Nothing of the selection is left.", _channel.get());
		assertEquals(Set.of(), _tableM.getSelectedKeys());
	}

	/**
	 * Tests that the channel announcing the deletion of the selected row's object - dropping it to
	 * <code>null</code>, as an attached channel does - leaves the table's selection alone until the
	 * refresh removing the row, which writes what survives.
	 */
	public void testAnnouncedDeletionIsAnsweredByTheRefresh() {
		DeletableItem kept = new DeletableItem("kept");
		DeletableItem deleted = new DeletableItem("deleted");
		ListRowSource<Object> rows = objectRows(kept, deleted);
		TableViewControl<Object> table = objectTable(rows);
		TableSelectionBinding binding = new TableSelectionBinding(table, _channel);
		try {
			_channel.set(deleted);
			assertEquals(Set.of(deleted), table.getSelectedKeys());

			deleted.markDeleted();
			_channel.drop(null);

			assertEquals("The announced deletion asks for no selection.", Set.of(deleted),
				table.getSelectedKeys());

			rows.setElements(new ArrayList<>(List.of(kept)));
			table.refreshData();
			binding.rowsRefreshed();

			assertEquals("The deleted row is gone from the selection.", Set.of(), table.getSelectedKeys());
			assertNull("Nothing of the selection is left.", _channel.get());
		} finally {
			binding.dispose();
		}
	}

	/**
	 * Tests that a command deleting the object of a selected row and clearing the channel
	 * afterwards leaves nothing selected, while the channel dropping the deleted object on its own
	 * leaves the rest of the selection - also a row the channel does not name.
	 */
	public void testClearedAfterDeletionWithUnpublishedRow() {
		assertEquals("The drop only announces the deletion.", 1, selectedAfterDeletion(false));
		assertEquals("The written value asks for no selection.", 0, selectedAfterDeletion(true));
	}

	/**
	 * Selects a row together with one that has no representation on the channel, deletes the object
	 * of the former and refreshes the table.
	 *
	 * @param cleared
	 *        Whether the channel is cleared by a writer, instead of dropping the deleted object on
	 *        its own.
	 * @return The number of rows selected in the end.
	 */
	private int selectedAfterDeletion(boolean cleared) {
		DeletableItem deleted = new DeletableItem("deleted");
		DeletableItem added = new DeletableItem("added");
		ListRowSource<Object> rows = objectRows(deleted, added);
		TableViewControl<Object> table = objectTable(rows, SelectionMode.MULTI);
		TableSelectionBinding binding = new TableSelectionBinding(table, _channel, new ChannelObjects() {
			@Override
			public Object toChannel(Object key) {
				return key == added ? null : key;
			}

			@Override
			public Object fromChannel(Object channelObject) {
				return channelObject;
			}
		});
		try {
			table.selectRows(Set.of(deleted, added));
			assertEquals(deleted, _channel.get());

			deleted.markDeleted();
			if (cleared) {
				_channel.set(null);
				assertEquals(Set.of(), table.getSelectedKeys());
			} else {
				_channel.drop(null);
				assertEquals(Set.of(deleted, added), table.getSelectedKeys());
			}

			rows.setElements(new ArrayList<>(List.of(added)));
			table.refreshData();
			binding.rowsRefreshed();

			assertNull(_channel.get());
			return table.getSelectedKeys().size();
		} finally {
			binding.dispose();
		}
	}

	/**
	 * Tests that another writer clearing the channel while the selected row's object is still
	 * valid clears the table's selection.
	 */
	public void testClearedChannelClearsTheSelection() {
		_channel.set(A1);

		_channel.set(null);

		assertEquals("A value naming nothing is no selection.", Set.of(), _tableA.getSelectedKeys());
	}

	/**
	 * Tests that a disposed binding leaves its table alone.
	 */
	public void testDisposedBindingDoesNotDisplayAnything() {
		_bindingA.dispose();

		_channel.set(A1);

		assertEquals(Set.of(), _tableA.getSelectedKeys());
		assertEquals("The remaining binding still works.", A1, _channel.get());
		assertEquals(Set.of(), _tableB.getSelectedKeys());
	}

	/**
	 * Tests that the unsaved changes blocking the channel write also block the selection in the
	 * table: the refused change leaves table and channel on the row they showed, and the
	 * continuation of the veto makes both follow once the changes are discarded.
	 */
	public void testRefusedSelectionKeepsTableAndValueOnTheOldRow() {
		_channel.set(A1);
		StubHandler handler = vetoWhileDirty(_channel);

		ChannelVetoException caught = null;
		try {
			_tableA.selectRow(A2);
			fail("Expected ChannelVetoException");
		} catch (ChannelVetoException ex) {
			caught = ex;
		}

		assertEquals("The unsaved changes that refused the selection are reported.",
			List.<StateHandler> of(handler), caught.getDirtyHandlers());
		assertEquals("The table shows the row it showed before.", Set.of(A1), _tableA.getSelectedKeys());
		assertEquals("The value is the one the table shows.", A1, _channel.get());

		handler.executeDiscard();
		caught.getContinuation().run();

		assertEquals("The discarded changes let the value through.", A2, _channel.get());
		assertEquals("The table follows the value it could not write before.",
			Set.of(A2), _tableA.getSelectedKeys());
	}

	/**
	 * Tests that a refused selection that is never retried - the user cancels the dialog the veto
	 * opens - leaves table and channel on the same row.
	 */
	public void testCancelledSelectionLeavesTableAndValueConsistent() {
		_channel.set(A1);
		StubHandler handler = vetoWhileDirty(_channel);

		try {
			_tableA.selectRow(A2);
			fail("Expected ChannelVetoException");
		} catch (ChannelVetoException ex) {
			// The user cancels: nothing of the change runs.
		}

		assertTrue("Nothing was discarded.", handler.isDirty());
		assertEquals(Set.of(A1), _tableA.getSelectedKeys());
		assertEquals(A1, _channel.get());
	}

	/**
	 * Tests that a row without representation on the channel stays selected although the channel
	 * does not name it: when it is selected, when the channel is empty already, after a refresh, and
	 * in a table bound anew.
	 */
	public void testUnpublishedRowStaysSelected() {
		setUpMultiTable(M1, M2);
		_bindingM.dispose();
		_bindingM = new TableSelectionBinding(_tableM, _channel, WITHOUT_M2);

		_tableM.selectRow(M2);
		assertNull(_channel.get());
		assertEquals("Nothing was on the channel before.", Set.of(M2), _tableM.getSelectedKeys());

		_tableM.selectRow(M1);
		assertEquals(M1, _channel.get());
		_tableM.selectRow(M2);
		assertNull(_channel.get());
		assertEquals("The echo of the own write asks for nothing.", Set.of(M2), _tableM.getSelectedKeys());

		refreshM(M1, M2);
		assertEquals(Set.of(M2), _tableM.getSelectedKeys());

		_bindingM.dispose();
		_bindingM = new TableSelectionBinding(_tableM, _channel, WITHOUT_M2);
		assertEquals(Set.of(M2), _tableM.getSelectedKeys());

		_tableM.selectRows(Set.of(M1, M2));
		assertEquals(M1, _channel.get());
		assertEquals(Set.of(M1, M2), _tableM.getSelectedKeys());

		_channel.set(null);
		assertEquals("Another writer cleared the selection.", Set.of(), _tableM.getSelectedKeys());
	}

	/**
	 * Tests that a refused write also keeps a row without representation on the channel from being
	 * selected.
	 */
	public void testRefusedSelectionOfUnpublishedRow() {
		setUpMultiTable(M1, M2);
		_bindingM.dispose();
		_bindingM = new TableSelectionBinding(_tableM, _channel, WITHOUT_M2);
		_tableM.selectRow(M1);
		vetoWhileDirty(_channel);

		try {
			_tableM.selectRow(M2);
			fail("Expected ChannelVetoException");
		} catch (ChannelVetoException ex) {
			// Expected.
		}
		assertEquals(M1, _channel.get());
		assertEquals(Set.of(M1), _tableM.getSelectedKeys());
	}

	/**
	 * Tests that a single object whose row cannot be selected is taken off the channel, while one
	 * whose row can be selected stays.
	 */
	public void testLockedSingleValueIsCleared() {
		_tableA.setSelectable(row -> !A1.equals(row));
		List<Object> told = new ArrayList<>();
		_channel.addListener((sender, oldValue, newValue) -> told.add(newValue));

		_channel.set(A1);
		assertNull(_channel.get());
		assertEquals(Set.of(), _tableA.getSelectedKeys());
		assertNull("A listener is told about the reduced value last.", told.get(told.size() - 1));
		assertEquals("Each value is announced once.", 2, told.size());

		_channel.set(A2);
		assertEquals(A2, _channel.get());
		assertEquals(Set.of(A2), _tableA.getSelectedKeys());
	}

	/**
	 * Tests that a set loses exactly the locked objects and keeps the ones the table has no row for.
	 */
	public void testLockedValueIsTakenOutOfASet() {
		setUpMultiTable(M1, M2);
		_tableM.setSelectable(row -> !M1.equals(row));

		_channel.set(Set.of(M1, M2, ELSEWHERE));
		assertEquals(Set.of(M2, ELSEWHERE), _channel.get());
		assertEquals(Set.of(M2), _tableM.getSelectedKeys());

		_channel.set(Set.of(M1, ELSEWHERE));
		assertEquals("A single remaining object stands for itself.", ELSEWHERE, _channel.get());
		assertEquals(Set.of(), _tableM.getSelectedKeys());
	}

	/**
	 * Tests that a table selecting a single row takes the locked objects out of a set it cannot
	 * display.
	 */
	public void testLockedValueIsTakenOutOfASetByATableSelectingOneRow() {
		_tableA.setSelectable(row -> !A1.equals(row));

		_channel.set(Set.of(A1, B1, ELSEWHERE));
		assertEquals(Set.of(B1, ELSEWHERE), _channel.get());
		assertEquals(Set.of(), _tableA.getSelectedKeys());

		_channel.set(Set.of(A1, B1));
		assertEquals(B1, _channel.get());
		assertEquals("What is left is displayed.", Set.of(B1), _tableB.getSelectedKeys());
	}

	/**
	 * Tests that several tables refusing different objects of one channel come to rest, each having
	 * taken out its own.
	 */
	public void testTwoTablesReduceOneChannel() {
		setUpMultiTable(M1, M2, A1);
		_tableA.setSelectable(row -> !A1.equals(row));
		_tableM.setSelectable(row -> !M1.equals(row));

		_channel.set(Set.of(A1, M1, M2));
		assertEquals("A row locked in one table is off the shared selection.", M2, _channel.get());
		assertEquals(Set.of(M2), _tableM.getSelectedKeys());

		_channel.set(A1);
		assertNull(_channel.get());
		assertEquals(Set.of(), _tableM.getSelectedKeys());
	}

	/**
	 * Tests that a selected row becoming locked leaves selection and channel, while the other
	 * selected rows and foreign objects stay, and that it can be selected again once it is unlocked.
	 */
	public void testRowBecomingLockedLeavesTheChannel() {
		Set<String> locked = new HashSet<>();
		setUpMultiTable(M1, M2);
		_tableM.setSelectable(row -> !locked.contains(row));
		_channel.set(Set.of(M1, M2, ELSEWHERE));
		assertEquals(Set.of(M1, M2, ELSEWHERE), _channel.get());

		// A change of an input, leaving the rows as they are.
		locked.add(M1);
		_tableM.repaintRows();
		_bindingM.rowsRefreshed();
		assertEquals(Set.of(M2, ELSEWHERE), _channel.get());
		assertEquals(Set.of(M2), _tableM.getSelectedKeys());

		// A change of the data.
		locked.add(M2);
		refreshM(M1, M2);
		assertEquals(ELSEWHERE, _channel.get());
		assertEquals(Set.of(), _tableM.getSelectedKeys());

		locked.clear();
		refreshM(M1, M2);
		assertEquals(ELSEWHERE, _channel.get());
		_tableM.selectRow(M1);
		assertEquals(M1, _channel.get());
	}

	/**
	 * Tests that a channel refusing to give up a locked object for unsaved changes keeps it, that the
	 * table does not show it, and that a later refresh takes it off.
	 */
	public void testVetoKeepsLockedValue() {
		Set<String> locked = new HashSet<>();
		_tableA.setSelectable(row -> !locked.contains(row));
		_channel.set(A1);
		StubHandler handler = vetoWhileDirty(_channel);

		locked.add(A1);
		refreshA(A1, A2);
		assertEquals(A1, _channel.get());
		assertEquals(Set.of(), _tableA.getSelectedKeys());

		handler.executeDiscard();
		refreshA(A1, A2);
		assertNull(_channel.get());
	}

	/**
	 * Tests that a channel that cannot be written keeps a locked object, which the table does not
	 * show.
	 */
	public void testReadOnlyChannelKeepsLockedValue() {
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(_channel), values -> values[0]);
		setUpMultiTable(M1, M2);
		TableViewControl<String> table = table(rows(M1, M2), SelectionMode.MULTI);
		table.setSelectable(row -> !M1.equals(row));
		TableSelectionBinding binding = new TableSelectionBinding(table, derived);
		try {
			_channel.set(Set.of(M1, M2));
			assertEquals(Set.of(M1, M2), derived.get());
			assertEquals(Set.of(M2), table.getSelectedKeys());
			assertEquals(Set.of(M1, M2), _tableM.getSelectedKeys());
		} finally {
			binding.dispose();
		}
	}

	/**
	 * Registers a veto listener on the given channel answering with a dirty stub handler.
	 */
	private static StubHandler vetoWhileDirty(ViewChannel channel) {
		StubHandler handler = new StubHandler();
		channel.addVetoListener((sender, oldValue, newValue) -> handler.isDirty()
			? List.<StateHandler> of(handler) : List.<StateHandler> of());
		return handler;
	}

	/**
	 * A {@link StateHandler} stub standing for a form with unsaved changes.
	 */
	private static class StubHandler implements StateHandler {

		private boolean _dirty = true;

		@Override
		public boolean isDirty() {
			return _dirty;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			_dirty = false;
		}

		@Override
		public void executeDiscard() {
			_dirty = false;
		}

		@Override
		public String getDescription() {
			return "detailForm";
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_bindingA.dispose();
		_bindingB.dispose();
		if (_bindingM != null) {
			_bindingM.dispose();
		}
		super.tearDown();
	}

	/** Refreshes the first table's rows to the given elements, as its owner does. */
	private void refreshA(String... elements) {
		refresh(_rowsA, _tableA, _bindingA, elements);
	}

	/** Refreshes the second table's rows to the given elements, as its owner does. */
	private void refreshB(String... elements) {
		refresh(_rowsB, _tableB, _bindingB, elements);
	}

	private static void refresh(ListRowSource<String> rows, TableViewControl<String> table,
			TableSelectionBinding binding, String... elements) {
		rows.setElements(new ArrayList<>(List.of(elements)));
		table.refreshData();
		binding.rowsRefreshed();
	}

	/** A row source over the given elements, each being its own row key. */
	private static ListRowSource<String> rows(String... elements) {
		return new ListRowSource<>(new ArrayList<>(List.of(elements)), columns());
	}

	/** The single column showing the row object itself. */
	private static List<Column<String, ?>> columns() {
		return List.<Column<String, ?>> of(DefaultColumn.<String, String> builder(COLUMN_VALUE, row -> row).build());
	}

	/** A table over the given rows, selecting one row at a time. */
	private TableViewControl<String> table(ListRowSource<String> rows) {
		return table(rows, SelectionMode.SINGLE);
	}

	/** A table over the given rows, selecting rows in the given mode. */
	private TableViewControl<String> table(ListRowSource<String> rows, SelectionMode mode) {
		List<Column<String, ?>> columns = columns();
		TableViewState state = DefaultTableView.initialState(columns, SortSpec.NONE, Set.of());
		state.setSelection(Selection.none(mode));
		return new TableViewControl<>(_context, new DefaultTableView<>(columns, rows, state), false);
	}

	/**
	 * Adds a table selecting any number of rows over the given elements to the shared channel.
	 */
	private void setUpMultiTable(String... elements) {
		_rowsM = rows(elements);
		_tableM = table(_rowsM, SelectionMode.MULTI);
		_bindingM = new TableSelectionBinding(_tableM, _channel);
	}

	/** Refreshes the rows of the table selecting any number of rows, as its owner does. */
	private void refreshM(String... elements) {
		refresh(_rowsM, _tableM, _bindingM, elements);
	}

	/** A row source over the given objects, each being its own row key. */
	private static ListRowSource<Object> objectRows(Object... elements) {
		return new ListRowSource<>(new ArrayList<>(List.of(elements)), objectColumns());
	}

	/** The single column showing the row object itself. */
	private static List<Column<Object, ?>> objectColumns() {
		return List.<Column<Object, ?>> of(DefaultColumn.<Object, Object> builder(COLUMN_VALUE, row -> row).build());
	}

	/** A table over the given object rows, selecting one row at a time. */
	private TableViewControl<Object> objectTable(ListRowSource<Object> rows) {
		return objectTable(rows, SelectionMode.SINGLE);
	}

	/** A table over the given object rows, selecting rows in the given mode. */
	private TableViewControl<Object> objectTable(ListRowSource<Object> rows, SelectionMode mode) {
		List<Column<Object, ?>> columns = objectColumns();
		TableViewState state = DefaultTableView.initialState(columns, SortSpec.NONE, Set.of());
		state.setSelection(Selection.none(mode));
		return new TableViewControl<>(_context, new DefaultTableView<>(columns, rows, state), false);
	}

	/** Suite requiring the resources the table builds its column headers from. */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTableSelectionBinding.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
