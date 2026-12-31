/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.base.locking.token.LockInfo;
import com.top_logic.base.locking.token.TokenService;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.overlay.ConfirmDialogControl;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.ViewChannel.VetoListener;
import com.top_logic.layout.view.command.DeleteVetoCheck;
import com.top_logic.model.TLObject;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * The edit of the rows of a table without a form, row by row: each row is an edit of its own,
 * locked with the first input, saved when it is left, and discarded on request.
 *
 * <p>
 * The rows are edited in a {@link RowSetEditSession} of an owner without a form, see
 * {@link RowSetOwner#ofTable(Runnable, Runnable, Runnable, RightsRecheck, EditLocks)}. At most one row holds unsaved
 * changes, the
 * {@link #editedRow() edited row}:
 * </p>
 * <ul>
 * <li><b>Entering a row</b> ({@link #enter(TLObject)}) only asks whether someone else holds a lock
 * standing in the way of editing it. Then the row is {@link #isReadOnly(TLObject) read-only}, and
 * the user is told who holds the lock. The entered row follows the locks other editors of the same
 * session acquire and release, see {@link #observeLocks()}.</li>
 * <li><b>The first input</b> in a row ({@link #onRowValueChanged(TLObject)}) locks its object
 * through the {@link LockHandler} of the table. When someone else has locked it meanwhile, the
 * input is discarded, the row becomes read-only, and the user is told who holds the lock. A
 * further input renews the lock. An object edited in a dialog of the row together with it is
 * locked when the dialog opens. It stays locked until the row is saved or discarded, or until the
 * dialog is closed without having changed the row.</li>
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
 * leave the table while a row holds unsaved changes asks the user first, see {@link StateHandler}. So
 * does the write of a channel the rows depend on, see {@link #addInput(ViewChannel)}. A new row the
 * user has entered nothing in holds no unsaved changes: it is dropped without asking.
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
		 * The row objects of the selected rows.
		 */
		Collection<TLObject> selectedRows();

		/**
		 * Whether the table offers anything to edit: it has a row, or a new one can be added.
		 */
		boolean offersEditing();

		/**
		 * The user keeps nothing of the given new row: when the rows are read anew, the rows selected
		 * before it was added are selected again.
		 */
		void newRowDropped(TLObject row);

		/**
		 * Moves the keyboard focus to the first cell of the given row showing an error.
		 */
		void focusError(TLObject row);

		/**
		 * The name of the table in a question to the user, where it has no
		 * {@link RowByRowEdit#setTitle(ResKey) title}. May be {@code null}.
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

	/**
	 * The locks of the {@link #_editedRow}: of its object, of the objects changed with it, and of those
	 * edited in its dialogs, which are locked when the dialog opens.
	 */
	private final EditLocks _locks;

	private Display _display;

	/**
	 * The holders of the locks of the stored objects the {@link #_editedRow}, a new row, changes when it
	 * is saved, see {@link #lockChangedWith(TLObject)}.
	 */
	private final Map<TLObject, Object> _changedWithNewRow = new LinkedHashMap<>();

	/** The row holding unsaved changes, {@code null} for none. */
	private TLObject _editedRow;

	/** Whether the {@link #_editedRow} is a new row the user has entered nothing in. */
	private boolean _untouched;

	/** See {@link #addInput(ViewChannel)}. */
	private final Set<ViewChannel> _inputs = new LinkedHashSet<>();

	/** Ends the observation of the channels. */
	private final List<Registration> _inputRegistrations = new ArrayList<>();

	private Registration _lockObservation = Registration.NONE;

	/**
	 * The sub-session of the window displaying the table, while it {@link #observeLocks() observes
	 * the locks}; {@code null} without one.
	 */
	private SubSessionContext _window;

	/** Whether the locks of the entered rows are checked once the interaction has completed. */
	private boolean _lockCheckScheduled;

	/** See {@link #setTitle(ResKey)}. */
	private ResKey _title;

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

	private final DeleteVetoCheck _deleteVeto = new DeleteVetoCheck();

	/** See {@link #rights()}. */
	private final RightsRecheck _rights;

	private final RowSetCommandModel _saveCommand;

	private final RowSetCommandModel _discardCommand;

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
		_locks = new EditLocks(() -> lockHandler);
		_locks.setDialogsClosed(this::dialogsClosed);
		_rights = new RightsRecheck(context);
		Resources resources = Resources.getInstance();
		_saveCommand = new RowSetCommandModel(COMMAND_SAVE_ROW, resources.getString(I18NConstants.TABLE_SAVE_ROW),
			Icons.FORM_SAVE, this::editedRowState, ctx -> saveEditedRow(null));
		_discardCommand =
			new RowSetCommandModel(COMMAND_DISCARD_ROW, resources.getString(I18NConstants.TABLE_DISCARD_ROW),
				Icons.FORM_CANCEL, this::editedRowState, ctx -> discardEditedRow(null));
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
	 * Sets the title of the window or panel displaying the table, used in its
	 * {@link #getDescription() description}.
	 *
	 * @param title
	 *        The title, {@code null} for a table displayed without one.
	 */
	public void setTitle(ResKey title) {
		_title = title;
	}

	/**
	 * Names a channel the rows depend on: one they are computed from, or one deciding where a new row
	 * is created.
	 *
	 * <p>
	 * While a row holds unsaved changes, this edit objects to a write of the channel, as a form does
	 * for its input: the user is asked to save or discard the row first. A new row the user has
	 * entered nothing in is dropped when the channel changes.
	 * </p>
	 *
	 * @param input
	 *        The channel, observed until this edit is {@link #dispose() disposed}. A channel named
	 *        already is not observed twice.
	 */
	public void addInput(ViewChannel input) {
		if (!_inputs.add(input)) {
			return;
		}
		addVeto(input, this::askToLeave);
		_inputRegistrations.add(input.addListener((sender, oldValue, newValue) -> dropUntouched()));
	}

	/**
	 * Names the channel holding the selected rows.
	 *
	 * <p>
	 * Another writer of the channel - a command, say - that takes the selection off the row holding
	 * unsaved changes acts like the user selecting another row: the row is saved before the channel
	 * changes. If it cannot be saved, the write fails with the reason and the channel keeps its value.
	 * </p>
	 *
	 * @param selection
	 *        The channel, observed until this edit is {@link #dispose() disposed}.
	 * @param keepsRow
	 *        Whether a value about to be written leaves the {@link #editedRow() edited row} selected,
	 *        or is written by the table itself, which has saved the row before.
	 */
	public void setSelection(ViewChannel selection, Predicate<Object> keepsRow) {
		addVeto(selection, newValue -> {
			if (isDirty() && !keepsRow.test(newValue)) {
				leave(_editedRow);
			}
			return List.of();
		});
	}

	/**
	 * Drops the {@link #editedRow() edited row}, if it is a new one the user has entered nothing in.
	 */
	public void dropUntouched() {
		if (_untouched) {
			discardEditedRow();
		}
	}

	private List<StateHandler> askToLeave(Object newValue) {
		return isDirty() ? List.of(this) : List.of();
	}

	/**
	 * Observes the writes of the given channel.
	 *
	 * @param check
	 *        Computes the edits objecting to the value about to be written.
	 */
	private void addVeto(ViewChannel channel, Function<Object, List<StateHandler>> check) {
		VetoListener veto = new VetoListener() {
			@Override
			public List<StateHandler> checkVeto(ViewChannel sender, Object oldValue, Object newValue) {
				return check.apply(newValue);
			}

			@Override
			public List<StateHandler> checkDirty(ViewChannel sender) {
				return askToLeave(null);
			}
		};
		channel.addVetoListener(veto);
		_inputRegistrations.add(Registration.onDispose(() -> channel.removeVetoListener(veto)));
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
	 * The command saving the {@link #editedRow() edited row}, executable while there is one. It is
	 * displayed while the table {@link Display#offersEditing() offers anything to edit}.
	 */
	public CommandModel getSaveCommand() {
		return _saveCommand;
	}

	/**
	 * The command discarding the changes of the {@link #editedRow() edited row}, executable while
	 * there is one. It is displayed while the table {@link Display#offersEditing() offers anything to
	 * edit}.
	 */
	public CommandModel getDiscardCommand() {
		return _discardCommand;
	}

	/**
	 * The row holding unsaved changes, or the new row the user has entered nothing in yet,
	 * {@code null} for none.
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
	 * of editing it. If so, the row is shown read-only, and the user is told who holds the lock.
	 *
	 * <p>
	 * Nothing is locked: the row is locked with the first input, see
	 * {@link #onRowValueChanged(TLObject)}.
	 * </p>
	 */
	public void enter(TLObject row) {
		checkLock(row, true);
	}

	/**
	 * Lets the row of the given object follow the lock someone else holds on it or has released.
	 *
	 * @param tell
	 *        Whether the user is told who holds the lock.
	 */
	private void checkLock(TLObject row, boolean tell) {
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
		// A dialog of the row may have locked its object or one locked together with it.
		LockInfo conflict = TokenService.getInstance().getConflictingLock(_locks.missingTokens(stored));
		boolean wasReadOnly = _readOnly.contains(stored);
		if (conflict != null) {
			_readOnly.add(stored);
			if (tell) {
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
	 * Lets the rows the user has entered follow the locks other editors in the windows of this
	 * session acquire and release - a form on the same object, say -, until {@link #ignoreLocks()}.
	 *
	 * <p>
	 * The lock of another session is noticed when the user enters the row or makes an input in it.
	 * </p>
	 */
	public void observeLocks() {
		if (_lockObservation.isActive() || !TokenService.Module.INSTANCE.isActive()) {
			return;
		}
		SubSessionContext subSession = ThreadContextManager.getSubSession();
		_window = subSession == null ? null : subSession.getOrigin();
		_lockObservation = TokenService.getInstance().addLockListener(this::locksChanged);
		// What changed while nothing was observed.
		scheduleLockCheck();
	}

	/**
	 * Ends {@link #observeLocks()}.
	 */
	public void ignoreLocks() {
		_lockObservation.dispose();
		_lockObservation = Registration.NONE;
		_window = null;
	}

	private void locksChanged() {
		ReactWindowRegistry windows = _context.getWindowRegistry();
		if (windows == null || !windows.isInteracting()) {
			// The thread of another session, which must not touch the display.
			return;
		}
		scheduleLockCheck();
	}

	private void scheduleLockCheck() {
		if (_lockCheckScheduled) {
			return;
		}
		_lockCheckScheduled = true;
		// The edits of the interaction may acquire and release further locks.
		DeliveryScope.afterInteraction(() -> {
			_lockCheckScheduled = false;
			SubSessionContext window = _window;
			if (window == null) {
				checkLocks();
			} else {
				// The lock may have changed in a request of another window: the cells are built in the
				// language of the window displaying them.
				ThreadContextManager.inContext(window, this::checkLocks);
			}
		});
	}

	/**
	 * Checks the locks on the selected rows and on the ones shown read-only.
	 */
	private void checkLocks() {
		RowSetEditSession session = _display == null ? null : _display.session();
		if (session == null || !_lockObservation.isActive()) {
			return;
		}
		Set<TLObject> rows = new LinkedHashSet<>(_display.selectedRows());
		for (TLObject object : _readOnly) {
			TLObject row = object.tValid() ? session.findRow(object) : null;
			if (row != null) {
				rows.add(row);
			}
		}
		for (TLObject row : rows) {
			TLObject stored = storedObject(row);
			if (stored != null && stored.tValid()) {
				checkLock(row, false);
			}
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
				ensureLocked(stored);
			} else if (row == _editedRow) {
				// One that is lost to someone else refuses the save, the input stays.
				_locks.renew();
			}
		} catch (TopLogicException ex) {
			releaseLocks();
			setEditedRow(null, false);
			if (stored != null) {
				_readOnly.add(stored);
			}
			ViewMessages.lockConflict(_context, I18NConstants.CELL_VALUE_NOT_SAVED, ex);
			scheduleRestart();
			dirtyChanged();
			return;
		}
		if (_editedRow != row || _untouched) {
			setEditedRow(row, false);
			dirtyChanged();
		}
	}

	private void setEditedRow(TLObject row, boolean untouched) {
		_editedRow = row;
		_untouched = untouched;
	}

	/**
	 * A value of a row was written or a check of it ran: the commands of the edited row are
	 * checked again.
	 *
	 * @see RowSetOwner#ofTable(Runnable, Runnable, Runnable, RightsRecheck, EditLocks)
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
		TLObject row = _editedRow;
		setEditedRow(null, false);
		releaseLocks();
		dirtyChanged();
		releaseNewRow(row);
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
	 * A new row was added, which is the {@link #editedRow() edited row} until it is saved or
	 * discarded.
	 *
	 * @param input
	 *        Whether the row holds values the user wants to keep, as the copy of a row does. A row
	 *        with nothing but its initial values holds no unsaved changes before the user enters
	 *        something in it.
	 */
	public void added(TLObject row, boolean input) {
		setEditedRow(row, !input);
		dirtyChanged();
	}

	/**
	 * Locks the stored objects whose values the save of the given new row changes along with creating
	 * it, see {@link RowSetEditSession#changedWith(TLObject)}, until the row is saved or discarded. An
	 * object the row is merely entered into is not among them.
	 *
	 * @return Whether the locks are held. Otherwise, the user was told who holds one of them, and the
	 *         row must not be added.
	 */
	public boolean lockChangedWith(TLObject newRow) {
		releaseLocks();
		return lockChangedWith(newRow, I18NConstants.ROW_NOT_ADDED);
	}

	/**
	 * Locks those stored objects in addition that code running while the given new row is edited has
	 * changed, see {@link RowSetEditSession.Listener#onChangedWithRow(RowSetEditSession, TLObject)}.
	 *
	 * @return Whether the locks are held. Otherwise, the user was told who holds one of them, the locks
	 *         held before are kept, and the change must be taken back.
	 */
	public boolean lockFurtherChangedWith(TLObject newRow) {
		return lockChangedWith(newRow, I18NConstants.CELL_VALUE_NOT_SAVED);
	}

	/**
	 * Locks the objects changed with the given new row that are not locked with it yet.
	 *
	 * @param refusal
	 *        Tells the user what does not happen when someone else holds a lock.
	 */
	private boolean lockChangedWith(TLObject newRow, ResKey refusal) {
		Map<TLObject, Object> acquired = new LinkedHashMap<>();
		try {
			for (TLObject changed : _display.session().changedWith(newRow)) {
				if (_changedWithNewRow.containsKey(changed)) {
					continue;
				}
				Object holder = new Object();
				try {
					_locks.acquire(holder, changed);
				} catch (TopLogicException ex) {
					// Not the row the user works on.
					throw ViewMessages.namingObject(ex, changed);
				}
				acquired.put(changed, holder);
			}
		} catch (TopLogicException ex) {
			acquired.values().forEach(_locks::release);
			ViewMessages.lockConflict(_context, refusal, ex);
			return false;
		}
		_changedWithNewRow.putAll(acquired);
		return true;
	}

	/**
	 * Releases the locks of the {@link #editedRow() edited row}. What its dialogs have locked is
	 * released when the last of them is closed, if one is open.
	 */
	private void releaseLocks() {
		if (_locks.hasOpenDialog()) {
			_locks.release(this);
			_changedWithNewRow.values().forEach(_locks::release);
		} else {
			_locks.releaseAll();
		}
		_changedWithNewRow.clear();
	}

	/** Without unsaved changes from its dialogs, no row needs what they have locked. */
	private void dialogsClosed() {
		if (_editedRow == null) {
			releaseLocks();
			if (_restartPending) {
				scheduleRestart();
			}
		}
	}

	/**
	 * Locks the given object of the edited row, and makes sure that the locks held already are still
	 * valid, acquiring those again that expired.
	 *
	 * @throws TopLogicException
	 *         If someone else holds one of them.
	 */
	private void ensureLocked(TLObject stored) {
		_locks.ensureLocked(stored);
		_locks.acquire(this, stored);
	}

	/**
	 * The locks of the {@link #editedRow() edited row}, which the dialogs opened from its cells lock
	 * further objects with.
	 */
	EditLocks locks() {
		return _locks;
	}

	/**
	 * The user leaves the given row: saves it, if it holds unsaved changes.
	 *
	 * @throws TopLogicException
	 *         If the row cannot be saved, see {@link #saveEditedRow()}; the row is not left then.
	 */
	public void leave(TLObject row) {
		if (row == _editedRow) {
			saveOrShowError();
			// The user went on to another row, which takes the focus.
			_focus = Focus.SELECTION;
		}
	}

	/**
	 * Saves the {@link #editedRow() edited row} as {@link #saveEditedRow()} does, on behalf of a user
	 * working in the table: when the save is refused, the focus goes to the first cell with an error.
	 */
	public void saveOrShowError() {
		TLObject row = _editedRow;
		try {
			saveEditedRow();
		} catch (TopLogicException ex) {
			if (row == _editedRow) {
				_display.focusError(row);
			}
			throw ex;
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
			ensureLocked(stored);
		} else {
			_locks.ensureLocked(null);
		}
		_display.session().saveRow(row, _commitMessage);
		setEditedRow(null, false);
		_focus = null;
		releaseLocks();
		dirtyChanged();
		scheduleRestart();
		releaseNewRow(row);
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
		saveOrShowError();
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
		TLObject row = _editedRow;
		if (row == null) {
			return;
		}
		if (storedObject(row) == null) {
			_display.newRowDropped(row);
		}
		setEditedRow(null, false);
		_focus = null;
		releaseLocks();
		dirtyChanged();
		scheduleRestart();
		releaseNewRow(row);
	}

	/**
	 * Takes the given row, if it is a new one, out of the buffers of the objects it was put into, see
	 * {@link RowSetEditSession#releaseNewRow(TLObject)}: called after the rows are scheduled to be read
	 * anew, which finds the row where it is selected.
	 */
	private void releaseNewRow(TLObject row) {
		RowSetEditSession session = _display.session();
		if (session != null && storedObject(row) == null) {
			session.releaseNewRow(row);
		}
	}

	/**
	 * Whether there is an {@link #editedRow() edited row}: also one whose object was deleted, so that
	 * saving it tells the user that the input is lost.
	 */
	private boolean isRowEdited() {
		return _editedRow != null;
	}

	/**
	 * The state of the commands saving and discarding the {@link #editedRow() edited row}.
	 */
	private ExecutableState editedRowState() {
		if (!offersEditing()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return isRowEdited() ? ExecutableState.EXECUTABLE
			: ExecutableState.createDisabledState(I18NConstants.ERROR_NO_ROW_EDITED);
	}

	private boolean offersEditing() {
		return isRowEdited() || (_display != null && _display.offersEditing());
	}

	/**
	 * Whether the object of the {@link #editedRow() edited row}, or the one a new row is to be created
	 * in, was deleted, so that the input in the row cannot be saved any more.
	 */
	private boolean isEditedRowDeleted() {
		if (_editedRow == null) {
			return false;
		}
		RowSetEditSession session = _display.session();
		return !_editedRow.tValid() || (session != null && session.isPlaceDeleted(_editedRow));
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
	 * afterwards. A new row among them is dropped; one the user has entered nothing in is dropped
	 * without asking. The edited row is saved first, unless it is deleted.
	 * </p>
	 *
	 * <p>
	 * A row someone else has locked, and one whose object {@link #deleteVeto(Object) refuses} its
	 * deletion, is refused before the user is asked.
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
		checkDeleteVeto(toDelete);
		checkDeleteLocks(toDelete);
		DialogManager dialogs = _context.getDialogManager();
		boolean nothingToLose = _untouched && toDelete.equals(List.of(_editedRow));
		if (dialogs == null || nothingToLose) {
			// No dialog possible (e.g. headless) or necessary.
			deleteNow(toDelete);
			return;
		}
		Resources resources = Resources.getInstance();
		ConfirmDialogControl.openDialog(_context, dialogs,
			resources.getString(com.top_logic.layout.view.command.I18NConstants.CONFIRM_TITLE),
			resources.getString(deleteQuestion(toDelete)),
			null, null, () -> deleteNow(toDelete), null, ButtonTone.DANGER);
	}

	/**
	 * Checks that no one else holds a lock on the object of a row to delete.
	 *
	 * @throws TopLogicException
	 *         If a row is locked, naming the holder of the lock, and the object of the row if there are
	 *         several rows.
	 */
	private void checkDeleteLocks(List<TLObject> rows) {
		for (TLObject row : rows) {
			TLObject stored = storedObject(row);
			if (row == _editedRow || stored == null || !stored.tValid()) {
				// The lock of the edited row is the one of this edit.
				continue;
			}
			LockInfo conflict =
				TokenService.getInstance().getConflictingLock(_locks.missingTokens(stored));
			if (conflict != null) {
				throw lockedAmong(rows, stored, TokenService.getInstance().createLockConflictError(conflict));
			}
		}
	}

	/** The given conflict on the object of one of the given rows, naming it if there are several. */
	private static TopLogicException lockedAmong(List<? extends TLObject> rows, TLObject stored,
			TopLogicException conflict) {
		return rows.size() == 1 ? conflict : ViewMessages.namingObject(conflict, stored);
	}

	private static ResKey deleteQuestion(List<TLObject> rows) {
		if (rows.size() == 1) {
			TLObject row = rows.get(0);
			String name = rowName(row);
			if (!StringServices.isEmpty(name)) {
				return I18NConstants.TABLE_DELETE_ROW__ROW.fill(name);
			}
			return storedObject(row) == null ? I18NConstants.TABLE_DELETE_NEW_ROW
				: I18NConstants.TABLE_DELETE_UNNAMED_ROW;
		}
		List<String> labels = new ArrayList<>();
		for (TLObject row : rows) {
			labels.add(rowLabel(row));
		}
		return I18NConstants.TABLE_DELETE_ROWS__ROWS.fill(StringServices.join(labels, ", "));
	}

	/**
	 * The label of the given row, the one of its stored object where the edit has emptied it.
	 */
	private static String rowName(TLObject row) {
		String label = MetaLabelProvider.INSTANCE.getLabel(row);
		TLObject stored = storedObject(row);
		if (StringServices.isEmpty(label) && stored != null && stored.tValid()) {
			return MetaLabelProvider.INSTANCE.getLabel(stored);
		}
		return label;
	}

	/**
	 * The text naming the given row to the user on its own, also where its object has no label.
	 */
	private static String rowLabel(TLObject row) {
		String label = rowName(row);
		if (!StringServices.isEmpty(label)) {
			return label;
		}
		return Resources.getInstance().getString(
			storedObject(row) == null ? I18NConstants.TABLE_NEW_ROW : I18NConstants.TABLE_UNNAMED_ROW);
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
	 * Why the stored object of the given row must not be deleted, independent of the rights of the
	 * user: it refuses its deletion itself, or a delete constraint of the model forbids it.
	 *
	 * <p>
	 * The stored values decide, since a deletion discards the changes of the row.
	 * </p>
	 *
	 * @return The reason, {@code null} if the object can be deleted, or if the row is new.
	 *
	 * @see DeleteVetoCheck#deletability(Object)
	 */
	public ResKey deleteVeto(Object row) {
		if (!(row instanceof TLObject rowObject)) {
			return null;
		}
		TLObject object = storedObject(rowObject);
		if (object == null) {
			return null;
		}
		ExecutableState state = _deleteVeto.deletability(object);
		return state.isExecutable() ? null : state.getI18NReasonKey();
	}

	/**
	 * Lets the next {@link #deleteVeto(Object)} see changes of the model made meanwhile.
	 */
	void modelChanged() {
		_deleteVeto.modelChanged();
	}

	/**
	 * Checks that the objects of the given rows do not {@link #deleteVeto(Object) refuse} their
	 * deletion.
	 *
	 * @throws TopLogicException
	 *         If one is refused, see {@link #rowRefusal(TLObject, ResKey, int)}.
	 */
	private void checkDeleteVeto(List<? extends TLObject> rows) {
		for (TLObject row : rows) {
			ResKey veto = deleteVeto(row);
			if (veto != null) {
				throw new TopLogicException(rowRefusal(row, veto, rows.size()));
			}
		}
	}

	/**
	 * The reason telling the user why the given row cannot be deleted together with other ones: among
	 * several rows, it names the row.
	 *
	 * @param row
	 *        The row that is refused.
	 * @param refusal
	 *        Why it is refused, {@code null} if there is no reason to tell.
	 * @param rowCount
	 *        The number of rows to delete.
	 */
	static ResKey rowRefusal(TLObject row, ResKey refusal, int rowCount) {
		if (refusal == null || rowCount == 1 || StoreRights.isDeleteDenied(refusal)) {
			return refusal;
		}
		return com.top_logic.tool.execution.I18NConstants.ERROR_DELETE_REFUSED__OBJECT_REASON.fill(rowLabel(row),
			refusal);
	}

	/**
	 * Deletes the given rows without asking, see {@link #delete(Collection)}.
	 *
	 * <p>
	 * Before anything changes, it is checked that the user may delete the stored object of each
	 * row, see {@link StoreRights#checkDelete(TLObject)}, and that no object
	 * {@link #deleteVeto(Object) refuses} its deletion: if one is refused, no row is deleted.
	 * </p>
	 */
	public void deleteNow(List<? extends TLObject> rows) {
		for (TLObject row : rows) {
			TLObject object = storedObject(row);
			if (object != null && object.tValid()) {
				StoreRights.checkDelete(object);
			}
		}
		checkDeleteVeto(rows);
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
				try {
					lock.lock();
				} catch (TopLogicException ex) {
					throw lockedAmong(rows, object, ex);
				}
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
	 * Reads the rows anew if this was asked for, no row holds unsaved changes, and no dialog edits one.
	 *
	 * <p>
	 * This happens by itself when the interaction has completed. A command going on with a row it has
	 * saved calls it before, so that it finds the stored object: the child of a new row is added to the
	 * object the row was stored as.
	 * </p>
	 */
	public void restartIfPending() {
		if (!_restartPending || _display == null || _display.session() == null) {
			return;
		}
		dropDeletedRow();
		if (_editedRow != null || !_restartPending || _locks.hasOpenDialog()) {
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
		ignoreLocks();
		_inputRegistrations.forEach(Registration::dispose);
		_inputRegistrations.clear();
		_inputs.clear();
		setEditedRow(null, false);
		_locks.releaseAll();
		if (_dirtyChannel != null) {
			_dirtyChannel.removeHandler(this);
		}
	}

	// -- StateHandler --

	/**
	 * Whether a row holds changes that can still be saved: the input in a row whose object was
	 * deleted cannot be kept, and a new row the user has entered nothing in holds nothing to keep.
	 */
	@Override
	public boolean isDirty() {
		return _editedRow != null && !_untouched && !isEditedRowDeleted();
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

	/**
	 * The title of the enclosing window or panel, followed by the name of the edited row.
	 */
	@Override
	public String getDescription() {
		String title = _title != null ? Resources.getInstance().getString(_title)
			: _display == null ? null : _display.description();
		if (_editedRow == null || !_editedRow.tValid()) {
			return StringServices.nonNull(title);
		}
		String row = rowLabel(_editedRow);
		return StringServices.isEmpty(title) ? row : title + ": " + row;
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
