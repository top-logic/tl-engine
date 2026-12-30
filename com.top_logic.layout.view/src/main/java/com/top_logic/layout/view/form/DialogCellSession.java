/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl.EditorSession;

/**
 * The edit in the dialog of a {@link DialogCellModel cell} of a row edited in a table, on a level
 * of its own on top of the {@link DialogCellModel#getLevel() level} of the row.
 *
 * <p>
 * OK {@link #confirm() confirms} the edit into the buffer of the row, as long as it is valid; the
 * cell then shows the value the buffer of the row holds, and the owner of the rows announces its
 * unsaved changes - a table editing its rows one by one starts the edit of the row. Cancel
 * {@link #discard() discards} the edit, so the row is left as it was. When the edit of the row
 * ends while the dialog is open - the field of the cell is disposed, because the form leaves edit
 * mode or a dialog below is closed - the edit is discarded and the dialog closes.
 * </p>
 *
 * <p>
 * A session that may not change the value displays it only: OK and Close discard.
 * </p>
 */
public abstract class DialogCellSession implements EditorSession {

	private final DialogCellModel _model;

	private final boolean _editable;

	/** Closes the dialog when the edit of the row ends, {@code null} while not registered. */
	private Runnable _onDispose;

	/** Tells the locks of the row that the dialog is closed, {@code null} while it is not open. */
	private Runnable _onClose;

	/**
	 * Creates a {@link DialogCellSession}.
	 *
	 * @param model
	 *        The field of the cell.
	 * @param editable
	 *        Whether the value may be changed; otherwise the dialog displays it only.
	 */
	protected DialogCellSession(DialogCellModel model, boolean editable) {
		_model = model;
		_editable = editable;
	}

	/**
	 * The field of the cell.
	 */
	protected final DialogCellModel model() {
		return _model;
	}

	/**
	 * Whether the value may be changed in the dialog.
	 */
	protected final boolean isEditable() {
		return _editable;
	}

	@Override
	public final ReactControl createEditor(ReactContext context, Runnable closeDialog) {
		_onDispose = () -> {
			discard();
			closed();
			closeDialog.run();
		};
		_model.addDisposeAction(_onDispose);
		if (_editable) {
			RowSetOwner owner = _model.getOwner();
			EditLocks locks = owner == null ? null : owner.locks();
			_onClose = locks == null ? null : locks.openDialog();
		}
		boolean created = false;
		try {
			ReactControl result = createContent(context);
			created = true;
			return result;
		} finally {
			if (!created) {
				detach();
				closed();
			}
		}
	}

	@Override
	public final boolean apply() {
		if (!_editable) {
			revert();
			return true;
		}
		confirm();
		detach();
		// The edit reached the row: the field of the cell and the owner of the rows show the change.
		_model.refreshFromObject();
		_model.getOwner().updateDirtyState();
		// At last: the edit of the row has begun, which keeps what the dialog has locked.
		closed();
		return true;
	}

	@Override
	public final void revert() {
		discard();
		detach();
		closed();
	}

	/**
	 * Creates the content of the dialog.
	 *
	 * @param context
	 *        The context to create the content in.
	 */
	protected abstract ReactControl createContent(ReactContext context);

	/**
	 * Writes the edit into the buffer of the row and ends it.
	 *
	 * @throws com.top_logic.util.error.TopLogicException
	 *         If the edit is not valid, naming what is wrong. Nothing is written, and the edit goes
	 *         on.
	 */
	protected abstract void confirm();

	/**
	 * Ends the edit without writing anything.
	 */
	protected abstract void discard();

	private void detach() {
		if (_onDispose != null) {
			_model.removeDisposeAction(_onDispose);
			_onDispose = null;
		}
	}

	private void closed() {
		if (_onClose != null) {
			_onClose.run();
			_onClose = null;
		}
	}

}
