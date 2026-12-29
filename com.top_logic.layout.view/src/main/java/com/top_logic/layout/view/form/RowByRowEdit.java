/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.base.locking.token.LockInfo;
import com.top_logic.base.locking.token.TokenService;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.button.SimpleCommandModel;
import com.top_logic.layout.react.control.overlay.ConfirmDialogControl;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.model.TLObject;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * The edit of the rows of a table without a form, row by row: each row is an edit of its own,
 * locked with the first input, saved when it is left, and discarded on request.
 *
 * <p>
 * The rows are edited in a {@link RowSetEditSession} of an owner without a form, see
 * {@link RowSetOwner#ofTable(Runnable, Runnable, Runnable, RightsRecheck)}. At most one row holds unsaved
 * changes, the
 * {@link #editedRow() edited row}:
 * </p>
 * <ul>
 * <li><b>Entering a row</b> ({@link #enter(TLObject)}) only asks whether someone else holds a lock
 * standing in the way of editing it. Then the row is {@link #isReadOnly(TLObject) read-only}, and
 * the user is told who holds the lock.</li>
 * <li><b>The first input</b> in a row ({@link #onRowValueChanged(TLObject)}) locks its object
 * through the {@link LockHandler} of the table. When someone else has locked it meanwhile, the
 * input is discarded, the row becomes read-only, and the user is told who holds the lock. A
 * further input renews the lock.</li>
 * <li><b>Leaving the row</b> ({@link #leave(TLObject)}) or {@link #saveEditedRow() saving} it
 * stores it in a transaction of its own after checking it; a row with errors is not left. The
 * lock is released afterwards.</li>
 * <li><b>Discarding</b> ({@link #discardEditedRow()}) drops the changes of the row and releases
 * its lock.</li>
 * <li><b>A commit taking the right</b> to write the row, or making an approval rule refuse it, drops
 * its changes and tells the user, see {@link #rights()}. The lock is released.</li>
 * <li><b>Deleting</b> rows ({@link #delete(Collection)}) asks the user, then checks the user's
 * right to delete them, locks and deletes them at once in a transaction of their own.</li>
 * <li><b>A row whose object is deleted elsewhere</b>, by another user or by a script, holds
 * nothing left to save, so its input is no longer an {@link #isDirty() unsaved change}. When the
 * rows are to be read anew, or the user goes on in the {@link #editedRow() edited row} or leaves
 * it, its input is discarded, its lock is released, and the user is told once that the input is
 * lost.</li>
 * </ul>
 *
 * <p>
 * After a row was saved, discarded or deleted, here or elsewhere, the {@link Display} reads the rows
 * anew, once the interaction has completed and no row holds unsaved changes.
 * </p>
 *
 * <p>
 * The edit takes part in the {@link DirtyChannel} of its scope like a form: a container asking to
 * leave the table while a row holds unsaved changes asks the user first, see {@link StateHandler}.
 * </p>
 */
public class RowByRowEdit implements StateHandler {

	/** Name of the {@link #getSaveCommand() command saving the edited row}. */
	public static final String COMMAND_SAVE_ROW = "tableSaveRow";

	/** Name of the {@link #getDiscardCommand() command discarding the edited row}. */
	public static final String COMMAND_DISCARD_ROW = "tableDiscardRow";

	/**
	 * What a {@link RowByRowEdit} needs from the table displaying the rows.
	 */
	public interface Display {

		/**
		 * The session the rows are edited in, {@code null} while none runs.
		 */
		RowSetEditSession session();

		/**
		 * Builds the cells of the given rows again, after their {@link RowByRowEdit#isReadOnly(TLObject)
		 * read-only state} changed.
		 */
		void rowsChanged(Collection<TLObject> rows);

		/**
		 * Reads the rows anew in a new session, keeping the selection.
		 *
		 * @param focus
		 *        Where the keyboard focus goes afterwards, {@code null} to leave it where it is.
		 */
		void restart(Focus focus);

		/**
		 * The name of the table in a question to the user.
		 */
		String description();
	}

	/**
	 * Where the keyboard focus goes after the rows were read anew on behalf of the user: to the row
	 * of the given stored object, or to the selected row.
	 *
	 * @param row
	 *        The stored object of the row taking the focus, {@code null} for the selected row.
	 * @param column
	 *        The column whose editor takes the focus, {@code null} for the first editor of the row.
	 */
	public record Focus(TLObject row, String column) {

		/** The focus on the first editor of the selected row. */
		public static final Focus SELECTION = new Focus(null, null);
	}

	private final ReactContext _context;

	private final LockHandler _lockHandler;

	private Display _display;

	/** The row holding unsaved changes, {@code null} for none. */
	private TLObject _editedRow;

	/**
	 * The stored objects of the rows someone else holds a lock on, shown read-only; kept by the
	 * stored object, so that a new session shows them read-only as well. Also the object of a row
	 * whose input was given up, until the rows are read anew.
	 */
	private final Set<TLObject> _readOnly = new HashSet<>();

	/** Whether the rows are read anew once the interaction has completed. */
	private boolean _restartScheduled;

	/** Whether the rows are read anew once no row holds unsaved changes. */
	private boolean _restartPending;

	/**
	 * Where the focus goes when the rows are read anew, {@code null} to leave it where it is.
	 */
	private Focus _focus;

	private DirtyChannel _dirtyChannel;

	/** See {@link #setCommitMessage(WithCommitMessage)}. */
	private WithCommitMessage _commitMessage;

	/** See {@link #rights()}. */
	private final RightsRecheck _rights;

	private final SimpleCommandModel _saveCommand;

	private final SimpleCommandModel _discardCommand;

	/**
	 * Creates a {@link RowByRowEdit}.
	 *
	 * @param context
	 *        The context the user is told about lock conflicts and discarded input in, and asked
	 *        before a deletion.
	 * @param lockHandler
	 *        Locks the object of the edited row and of deleted rows. Owned by this edit alone.
	 */
	public RowByRowEdit(ReactContext context, LockHandler lockHandler) {
		_context = context;
		_lockHandler = lockHandler;
		_rights = new RightsRecheck(context);
		Resources resources = Resources.getInstance();
		_saveCommand = SimpleCommandModel.create(COMMAND_SAVE_ROW,
			resources.getString(I18NConstants.TABLE_SAVE_ROW), ctx -> saveEditedRow(null))
			.setImage(Icons.FORM_SAVE)
			.setPlacement(CommandPlacement.TOOLBAR)
			.setExecutable(this::isRowEdited);
		_discardCommand = SimpleCommandModel.create(COMMAND_DISCARD_ROW,
			resources.getString(I18NConstants.TABLE_DISCARD_ROW), ctx -> discardEditedRow(null))
			.setImage(Icons.FORM_CANCEL)
			.setPlacement(CommandPlacement.TOOLBAR)
			.setExecutable(this::isRowEdited);
	}

	/**
	 * Connects this edit to the table displaying the rows.
	 */
	public void setDisplay(Display display) {
		_display = display;
	}

	/**
	 * Sets the {@link DirtyChannel} of the scope the table is displayed in, which this edit tells
	 * whether a row holds unsaved changes.
	 */
	public void setDirtyChannel(DirtyChannel dirtyChannel) {
		_dirtyChannel = dirtyChannel;
	}

	/**
	 * Sets the message annotated to the change when a row is {@link #saveEditedRow() saved}.
	 *
	 * @param commitMessage
	 *        The configuration of the message, {@code null} for the default message naming the
	 *        saved row.
	 *
	 * @see RowSetEditSession#saveRow(TLObject, WithCommitMessage)
	 */
	public void setCommitMessage(WithCommitMessage commitMessage) {
		_commitMessage = commitMessage;
	}

	/**
	 * The command saving the {@link #editedRow() edited row}, executable while a row holds unsaved
	 * changes.
	 */
	public CommandModel getSaveCommand() {
		return _saveCommand;
	}

	/**
	 * The command discarding the changes of the {@link #editedRow() edited row}, executable while a
	 * row holds unsaved changes.
	 */
	public CommandModel getDiscardCommand() {
		return _discardCommand;
	}

	/**
	 * The row holding unsaved changes, {@code null} for none.
	 */
	public TLObject editedRow() {
		return _editedRow;
	}

	/**
	 * Whether the given row is shown read-only because someone else holds a lock on its object.
	 */
	public boolean isReadOnly(TLObject row) {
		return _readOnly.contains(baseObject(row));
	}

	/**
	 * The user entered the given row: checks whether someone else holds a lock standing in the way
	 * of editing it, and shows it read-only if so.
	 *
	 * <p>
	 * Nothing is locked: the row is locked with the first input, see
	 * {@link #onRowValueChanged(TLObject)}.
	 * </p>
	 */
	public void enter(TLObject row) {
		if (row == _editedRow) {
			return;
		}
		TLObject stored = storedObject(row);
		if (stored == null) {
			return;
		}
		if (!stored.tValid()) {
			// The row is still displayed, but there is nothing to edit.
			scheduleRestart();
			return;
		}
		Lock lock = _lockHandler.createLock(stored);
		LockInfo conflict = TokenService.getInstance().getConflictingLock(lock.getTokens());
		boolean wasReadOnly = _readOnly.contains(stored);
		if (conflict != null) {
			_readOnly.add(stored);
			if (!wasReadOnly) {
				ViewMessages.lockConflict(_context, I18NConstants.FORM_SHOWN_READ_ONLY,
					TokenService.getInstance().createLockConflictError(conflict));
			}
		} else {
			_readOnly.remove(stored);
		}
		if (wasReadOnly != (conflict != null) && _display != null) {
			_display.rowsChanged(List.of(row));
		}
	}

	/**
	 * A value of the given row was entered, be it one that was rejected: in its cell, or by the
	 * commit of a dialog editing the parts of the row.
	 *
	 * <p>
	 * The first input locks the object of the row; a further one renews the lock. When the lock
	 * cannot be acquired, the input is discarded, and the row becomes read-only. The
	 * same happens when the object of the row was deleted.
	 * </p>
	 */
	public void onRowValueChanged(TLObject row) {
		if (isReadOnly(row)) {
			// The input of the row was refused already, its values are discarded with the rows read
			// anew: a further value written by the same input - another cell, a value computed from
			// the entered one - is no input of its own.
			return;
		}
		if (row != _editedRow && _editedRow != null) {
			// Another row holds unsaved changes, which the user left without the table noticing.
			saveEditedRow();
		}
		TLObject stored = storedObject(row);
		if (!row.tValid()) {
			inputLost(row);
			return;
		}
		try {
			if (stored != null) {
				if (row == _editedRow) {
					renewLock(stored);
				} else {
					_lockHandler.acquireLock(stored);
				}
			}
		} catch (TopLogicException ex) {
			_lockHandler.releaseLock();
			_editedRow = null;
			if (stored != null) {
				_readOnly.add(stored);
			}
			ViewMessages.lockConflict(_context, I18NConstants.CELL_VALUE_NOT_SAVED, ex);
			scheduleRestart();
			dirtyChanged();
			return;
		}
		if (_editedRow != row) {
			_editedRow = row;
			dirtyChanged();
		}
	}

	/**
	 * A value of a row was written or a check of it ran: the commands of the edited row are
	 * checked again.
	 *
	 * @see RowSetOwner#ofTable(Runnable, Runnable, Runnable, RightsRecheck)
	 */
	public void rowStateChanged() {
		_saveCommand.fireStateChanged();
		_discardCommand.fireStateChanged();
	}

	/**
	 * The checks of the rights the edit of the rows depends on. The table runs them after each commit
	 * while it is displayed.
	 *
	 * @see #rightsChecked()
	 */
	public RightsRecheck rights() {
		return _rights;
	}

	/**
	 * The rights on the rows were checked after a commit: a row whose unsaved changes were all
	 * dropped is no longer the {@link #editedRow() edited row}, and its lock is released.
	 *
	 * <p>
	 * A row whose object was deleted by the commit has not lost a right: it stays the edited row until
	 * the user is told that its input is lost.
	 * </p>
	 *
	 * @see RowSetEditSession.Listener#onRightsChecked(RowSetEditSession)
	 */
	public void rightsChecked() {
		if (_editedRow == null || _display.session().isRowDirty(_editedRow)) {
			return;
		}
		_editedRow = null;
		_lockHandler.releaseLock();
		dirtyChanged();
	}

	/**
	 * The rows computed from the model and the inputs may differ from the edited ones: they are
	 * read anew once the interaction has completed and no row holds unsaved changes.
	 *
	 * <p>
	 * When the object of the {@link #editedRow() edited row} is gone, its input is lost at once, so
	 * that the {@link DirtyChannel} asks nobody about it.
	 * </p>
	 */
	public void rowsOutdated() {
		dropDeletedRow();
		scheduleRestart();
	}

	/**
	 * A new row was added, which holds unsaved changes until it is saved.
	 */
	public void added(TLObject row) {
		_editedRow = row;
		dirtyChanged();
	}

	/**
	 * Makes sure that the held lock of the given object is still valid, acquiring it again where it
	 * expired.
	 */
	private void renewLock(TLObject stored) {
		if (!_lockHandler.hasLock()) {
			_lockHandler.acquireLock(stored);
			return;
		}
		try {
			_lockHandler.updateLock();
		} catch (TopLogicException ex) {
			// Expired: taken again, unless someone else holds it now.
			_lockHandler.releaseLock();
			_lockHandler.acquireLock(stored);
		}
	}

	/**
	 * The user leaves the given row: saves it, if it holds unsaved changes.
	 *
	 * @throws TopLogicException
	 *         If the row cannot be saved, see {@link #saveEditedRow()}; the row is not left then.
	 */
	public void leave(TLObject row) {
		if (row == _editedRow) {
			saveEditedRow();
			// The user went on to another row, which takes the focus.
			_focus = Focus.SELECTION;
		}
	}

	/**
	 * Saves the {@link #editedRow() edited row} in a transaction of its own and releases its lock.
	 *
	 * <p>
	 * A row whose object was deleted is not saved, its input is lost.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the row has errors, or the user may not write its changes, or an approval rule
	 *         refuses them. The row keeps its changes and its lock.
	 *
	 * @see RowSetEditSession#saveRow(TLObject, WithCommitMessage)
	 */
	public void saveEditedRow() {
		dropDeletedRow();
		TLObject row = _editedRow;
		if (row == null) {
			return;
		}
		TLObject stored = storedObject(row);
		if (stored != null) {
			renewLock(stored);
		}
		_display.session().saveRow(row, _commitMessage);
		_editedRow = null;
		_focus = null;
		_lockHandler.releaseLock();
		dirtyChanged();
		scheduleRestart();
	}

	/**
	 * Saves the {@link #editedRow() edited row} as {@link #saveEditedRow()} does, on behalf of a
	 * user staying in the row: the row keeps the focus once the rows are read anew.
	 *
	 * @param column
	 *        The column whose editor keeps the focus, {@code null} for the first editor of the row.
	 */
	public void saveEditedRow(String column) {
		TLObject row = _editedRow;
		if (row == null) {
			return;
		}
		TLObject stored = storedObject(row);
		saveEditedRow();
		TLObject saved = stored != null ? stored : _display.session().savedObject(row);
		_focus = new Focus(saved, column);
	}

	/**
	 * Discards the changes of the {@link #editedRow() edited row} as {@link #discardEditedRow()}
	 * does, on behalf of a user staying in the row: the row keeps the focus once the rows are read
	 * anew. A new row is dropped, so the selected row takes the focus.
	 *
	 * @param column
	 *        The column whose editor keeps the focus, {@code null} for the first editor of the row.
	 */
	public void discardEditedRow(String column) {
		TLObject row = _editedRow;
		if (row == null) {
			return;
		}
		TLObject stored = storedObject(row);
		discardEditedRow();
		_focus = stored != null ? new Focus(stored, column) : Focus.SELECTION;
	}

	/**
	 * Discards the changes of the {@link #editedRow() edited row} and releases its lock. A new row
	 * is dropped.
	 */
	public void discardEditedRow() {
		if (_editedRow == null) {
			return;
		}
		_editedRow = null;
		_focus = null;
		_lockHandler.releaseLock();
		dirtyChanged();
		scheduleRestart();
	}

	/**
	 * Whether there is an {@link #editedRow() edited row}: also one whose object was deleted, so that
	 * saving it tells the user that the input is lost.
	 */
	private boolean isRowEdited() {
		return _editedRow != null;
	}

	/**
	 * Whether the object of the {@link #editedRow() edited row}, or the one a new row is to be created
	 * in, was deleted, so that the input in the row cannot be saved any more.
	 */
	private boolean isEditedRowDeleted() {
		return _editedRow != null && !_editedRow.tValid();
	}

	/**
	 * Gives up the {@link #editedRow() edited row}, if its object was deleted.
	 */
	private void dropDeletedRow() {
		if (isEditedRowDeleted()) {
			inputLost(_editedRow);
		}
	}

	/**
	 * Tells the user that input entered along with a row is lost - in the dialog of a cell, or in an
	 * object edited with the row -, because its object was deleted. When it is the object of the
	 * {@link #editedRow() edited row}, the whole row is given up.
	 */
	void inputLost() {
		if (isEditedRowDeleted()) {
			dropDeletedRow();
		} else {
			scheduleRestart();
			reportInputLost();
		}
	}

	private void reportInputLost() {
		ViewMessages.info(_context, I18NConstants.INPUT_LOST_OBJECT_DELETED);
	}

	/**
	 * Drops the input in the given row, whose object was deleted, and tells the user.
	 */
	private void inputLost(TLObject deletedRow) {
		// Further values written by the same input are no input of their own.
		_readOnly.add(baseObject(deletedRow));
		if (_editedRow != null) {
			discardEditedRow();
		} else {
			scheduleRestart();
		}
		reportInputLost();
	}

	/**
	 * Asks the user whether to delete the given rows, and deletes them at once if so.
	 *
	 * <p>
	 * The rows are locked and deleted in a transaction of their own; the locks are released
	 * afterwards. A new row among them is dropped. The edited row is saved first, unless it is
	 * deleted.
	 * </p>
	 *
	 * @param rows
	 *        The row objects (the overlays they are edited in) to delete.
	 */
	public void delete(Collection<? extends TLObject> rows) {
		if (rows.isEmpty()) {
			return;
		}
		List<TLObject> toDelete = new ArrayList<>(rows);
		DialogManager dialogs = _context.getDialogManager();
		if (dialogs == null) {
			// No dialog possible (e.g. headless).
			deleteNow(toDelete);
			return;
		}
		List<String> labels = new ArrayList<>();
		for (TLObject row : toDelete) {
			labels.add(MetaLabelProvider.INSTANCE.getLabel(row));
		}
		Resources resources = Resources.getInstance();
		ConfirmDialogControl.openDialog(_context, dialogs,
			resources.getString(com.top_logic.layout.view.command.I18NConstants.CONFIRM_TITLE),
			resources.getString(I18NConstants.TABLE_DELETE_ROWS__ROWS.fill(StringServices.join(labels, ", "))),
			null, null, () -> deleteNow(toDelete), null, ButtonTone.DANGER);
	}

	/**
	 * Whether the current user may delete the stored object of the given row.
	 *
	 * <p>
	 * A new row, whose object is not created yet, may be deleted: it is dropped.
	 * </p>
	 *
	 * @see StoreRights#mayDelete(TLObject)
	 */
	public boolean mayDelete(Object row) {
		return deleteRefusal(row) == null;
	}

	/**
	 * Why the current user {@link #mayDelete(Object) may not delete} the stored object of the given
	 * row, {@code null} if the user may.
	 */
	public ResKey deleteRefusal(Object row) {
		if (!(row instanceof TLObject rowObject)) {
			return null;
		}
		TLObject object = storedObject(rowObject);
		return object == null || !object.tValid() ? null : StoreRights.deleteRefusal(object);
	}

	/**
	 * Deletes the given rows without asking, see {@link #delete(Collection)}.
	 *
	 * <p>
	 * Before anything changes, it is checked that the user may delete the stored object of each
	 * row, see {@link StoreRights#checkDelete(TLObject)}: if one is refused, no row is deleted.
	 * </p>
	 */
	public void deleteNow(List<? extends TLObject> rows) {
		for (TLObject row : rows) {
			TLObject object = storedObject(row);
			if (object != null && object.tValid()) {
				StoreRights.checkDelete(object);
			}
		}
		if (_editedRow != null) {
			if (rows.contains(_editedRow)) {
				discardEditedRow();
			} else {
				saveEditedRow();
			}
		}
		List<TLObject> stored = new ArrayList<>();
		for (TLObject row : rows) {
			TLObject object = storedObject(row);
			if (object != null && object.tValid()) {
				stored.add(object);
			}
		}
		List<Lock> locks = new ArrayList<>();
		try {
			for (TLObject object : stored) {
				Lock lock = _lockHandler.createLock(object);
				lock.lock();
				locks.add(lock);
			}
			// The rows leave the edit before their objects are gone.
			_display.session().removeRows(rows);
			if (!stored.isEmpty()) {
				Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(
					I18NConstants.TABLE_ROWS_DELETED__ROWS.fill(stored.size()));
				try {
					for (TLObject object : stored) {
						if (object.tValid()) {
							object.tDelete();
						}
					}
					tx.commit();
				} finally {
					tx.rollback();
				}
			}
		} finally {
			for (Lock lock : locks) {
				lock.unlock();
			}
			// Shows the rows as they are stored, also those not deleted after a refusal.
			scheduleRestart();
		}
	}

	/**
	 * Reads the rows anew once the interaction has completed and no row holds unsaved changes.
	 */
	private void scheduleRestart() {
		_restartPending = true;
		if (_restartScheduled) {
			return;
		}
		_restartScheduled = true;
		DeliveryScope.afterInteraction(() -> {
			_restartScheduled = false;
			restartIfPending();
		});
	}

	/**
	 * Reads the rows anew if this was asked for and no row holds unsaved changes.
	 */
	private void restartIfPending() {
		if (!_restartPending || _display == null || _display.session() == null) {
			return;
		}
		dropDeletedRow();
		if (_editedRow != null || !_restartPending) {
			return;
		}
		_restartPending = false;
		_readOnly.removeIf(object -> !object.tValid() || object.tTransient());
		Focus focus = _focus;
		_focus = null;
		_display.restart(focus);
	}

	private void dirtyChanged() {
		boolean dirty = isDirty();
		if (_dirtyChannel != null) {
			_dirtyChannel.updateState(this, dirty);
		}
		_saveCommand.fireStateChanged();
		_discardCommand.fireStateChanged();
		if (!dirty && _restartPending) {
			// Not before the interaction completed: the table may be notifying a change right now.
			scheduleRestart();
		}
	}

	/**
	 * Releases the held lock and withdraws from the {@link DirtyChannel}, when the table is
	 * disposed.
	 */
	public void dispose() {
		_editedRow = null;
		_lockHandler.releaseLock();
		if (_dirtyChannel != null) {
			_dirtyChannel.removeHandler(this);
		}
	}

	// -- StateHandler --

	/**
	 * Whether a row holds changes that can still be saved: the input in a row whose object was
	 * deleted cannot be kept.
	 */
	@Override
	public boolean isDirty() {
		return _editedRow != null && !isEditedRowDeleted();
	}

	@Override
	public boolean hasErrors() {
		RowSetEditSession session = _display == null ? null : _display.session();
		if (!isDirty() || session == null) {
			return false;
		}
		CompositionRowModel rowModel = session.findRowModel(_editedRow);
		if (rowModel == null) {
			return false;
		}
		for (BoundFieldModel cell : rowModel.getColumnModels().values()) {
			if (cell.hasError()) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void executeSave() {
		saveEditedRow();
	}

	@Override
	public void executeDiscard() {
		discardEditedRow();
	}

	@Override
	public String getDescription() {
		return _display == null ? "" : _display.description();
	}

	/**
	 * The stored object the given row edits, {@code null} for a new row.
	 */
	private static TLObject storedObject(TLObject row) {
		TLObject base = baseObject(row);
		return base == null || base.tTransient() ? null : base;
	}

	/**
	 * The object the given row edits: the stored one, or the new object of a new row.
	 */
	private static TLObject baseObject(TLObject row) {
		return row instanceof TLObjectOverlay overlay ? overlay.getBase() : row;
	}

}
