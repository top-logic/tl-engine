/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.model.TLObject;

/**
 * The object holding a row set edited in a {@link RowSetEditSession}, together with what the edit
 * of the rows takes part in: the validation of the values, the listeners of the attributes, and
 * the announcement of unsaved changes and of errors.
 *
 * <p>
 * The owner is the object of a form ({@link #ofForm(FormModel)}) - a composition table within a
 * form, or within the fields of an object a reference of the form's object points to, whose rows
 * are saved with the form -, a table that edits its rows itself
 * ({@link #ofTable(Runnable, Runnable, Runnable, RightsRecheck, EditLocks)}) - a row-editing table without a form,
 * which saves each row
 * on its own -, or a row of a row set edited by one of these ({@link #ofRow(RowSetOwner, TLObject)})
 * - the parts of a composition of a table row, edited in a dialog on a level of its own, see
 * {@link RowSetEditSession#isNested()}.
 * </p>
 */
public interface RowSetOwner {

	/**
	 * The form the row set is edited in, {@code null} for the rows of a table that edits them
	 * without a form.
	 *
	 * <p>
	 * A form validates, saves, and cancels the row set of its own object together with everything
	 * else it edits.
	 * </p>
	 */
	FormControl form();

	/**
	 * The editing buffer of the owner: the object the row set is read from and written to while
	 * the edit session runs, or {@code null} if the owner is not being edited or is no object.
	 *
	 * <p>
	 * A {@link TLObjectOverlay} for a persistent owner, the owner itself for a transient one.
	 * </p>
	 */
	TLObject object();

	/**
	 * The object the {@link #object() editing buffer} stands for: the object new rows are created
	 * within, and which receives the row set when it is saved. {@code null} if the owner is not
	 * being edited or is no object.
	 */
	default TLObject base() {
		TLObject object = object();
		return object instanceof TLObjectOverlay overlay ? overlay.getBase() : object;
	}

	/**
	 * Whether the owner is a transient object, so its rows stay transient as well and become
	 * persistent together with the owner.
	 */
	default boolean isTransient() {
		TLObject base = base();
		return base != null && base.tTransient();
	}

	/**
	 * The level that buffers the rows of the sessions taking part in the edit of the owner, shared
	 * by all of them, see {@link FormControl#rowLevel()}.
	 *
	 * <p>
	 * For a form editing on top of the level of a row, in a dialog opened from the cell of the row,
	 * see {@link FormControl#setParentLevel(EditLevel)}, this is the level of the form: confirming
	 * the form transfers the rows of its composition tables together with the buffer of its
	 * object. For a form storing its object itself, it is a root level of the edit session, whose
	 * buffers the sessions store with the owner.
	 * </p>
	 *
	 * @return {@code null} for an owner whose sessions buffer their rows on a root level of their
	 *         own.
	 */
	default EditLevel level() {
		return null;
	}

	/**
	 * The validation of the values edited, which the buffers of the rows join; {@code null} while
	 * the owner is not edited.
	 */
	FormValidationModel validationModel();

	/**
	 * Calls the listeners of the attributes whose values are changed in the buffers of the rows.
	 */
	ValueListenerDispatch valueListenerDispatch();

	/**
	 * The checks of the rights the edit of the rows depends on, run after each commit while the rows
	 * are displayed.
	 */
	RightsRecheck rights();

	/**
	 * The locks of the edit of the rows. A dialog opened from a cell of a row locks the further objects
	 * it edits with them, see {@link FormControl#setParentLevel(EditLevel, RowSetOwner)}.
	 *
	 * @return {@code null} for an owner that locks nothing.
	 */
	default EditLocks locks() {
		return null;
	}

	/**
	 * Lets the given participant take part in the validation and the save of the owner.
	 *
	 * @see #leave(FormParticipant)
	 */
	void join(FormParticipant participant);

	/**
	 * Withdraws a participant added by {@link #join(FormParticipant)}.
	 */
	void leave(FormParticipant participant);

	/**
	 * Announces that the unsaved changes of the rows may have changed.
	 */
	void updateDirtyState();

	/**
	 * Announces that the errors shown in the rows may have changed.
	 */
	void fireValidityChanged();

	/**
	 * Tells the user that input in the rows is lost, because an object it was entered for was
	 * deleted.
	 */
	void inputLost();

	/**
	 * The owner of a row set held by the object of the given form model.
	 *
	 * @param model
	 *        The model of the object holding the rows: a {@link FormControl}, whose
	 *        {@link FormControl#getOverlay() overlay} is the editing buffer of the owner, or a model
	 *        nested into a form, such as an {@link ObjectFieldsControl}, whose
	 *        {@link FormModel#getCurrentObject() current object} is the editing buffer while it is
	 *        {@link FormModel#isEditMode() edited}, and stays it until the edit session of the form
	 *        ends, also while the model displays the object only. The rows take part in the edit session of the
	 *        {@link FormModel#getFormControl() form} of the model.
	 */
	static RowSetOwner ofForm(FormModel model) {
		FormControl form = model.getFormControl();
		return new RowSetOwner() {

			/** The object the nested model edited last. */
			private TLObject _edited;

			/** The edit session of the form {@link #_edited} is edited in. */
			private FormValidationModel _editSession;

			@Override
			public FormControl form() {
				return form;
			}

			@Override
			public TLObject object() {
				if (model == form) {
					return form.getOverlay();
				}
				FormValidationModel editSession = form.getValidationModel();
				if (model.isEditMode()) {
					_edited = model.getCurrentObject();
					_editSession = editSession;
				}
				return editSession != null && editSession == _editSession ? _edited : null;
			}

			@Override
			public EditLevel level() {
				return form.rowLevel();
			}

			@Override
			public FormValidationModel validationModel() {
				return form.getValidationModel();
			}

			@Override
			public ValueListenerDispatch valueListenerDispatch() {
				return form.getValueListenerDispatch();
			}

			@Override
			public RightsRecheck rights() {
				return form.rights();
			}

			@Override
			public EditLocks locks() {
				return form.locks();
			}

			@Override
			public void join(FormParticipant participant) {
				form.registerParticipant(participant);
			}

			@Override
			public void leave(FormParticipant participant) {
				form.unregisterParticipant(participant);
			}

			@Override
			public void updateDirtyState() {
				form.updateDirtyState();
			}

			@Override
			public void fireValidityChanged() {
				form.fireValidityChanged();
			}

			@Override
			public void inputLost() {
				form.inputLost();
			}
		};
	}

	/**
	 * The owner of the rows of a table that edits them itself, without a form.
	 *
	 * <p>
	 * The owner is no object: the table computes its rows. It has a validation and listener
	 * dispatch of its own, which the rows join, and it takes no participants - the table saves its
	 * rows itself.
	 * </p>
	 *
	 * @param dirtyChanged
	 *        Called when the unsaved changes of the rows may have changed.
	 * @param validityChanged
	 *        Called when the errors shown in the rows may have changed.
	 * @param inputLost
	 *        Called when input is lost, because an object it was entered for was deleted.
	 * @param rights
	 *        The checks of the rights the edit of the rows depends on, which the table runs after each
	 *        commit.
	 * @param locks
	 *        The locks of the edited row.
	 */
	static RowSetOwner ofTable(Runnable dirtyChanged, Runnable validityChanged, Runnable inputLost,
			RightsRecheck rights, EditLocks locks) {
		FormValidationModel validation = new FormValidationModel(AttributeModeTracker::isInputPermitted);
		ValueListenerDispatch dispatch = new ValueListenerDispatch();
		return new RowSetOwner() {
			@Override
			public FormControl form() {
				return null;
			}

			@Override
			public TLObject object() {
				return null;
			}

			@Override
			public FormValidationModel validationModel() {
				return validation;
			}

			@Override
			public ValueListenerDispatch valueListenerDispatch() {
				return dispatch;
			}

			@Override
			public RightsRecheck rights() {
				return rights;
			}

			@Override
			public EditLocks locks() {
				return locks;
			}

			@Override
			public void join(FormParticipant participant) {
				// The table saves its rows itself.
			}

			@Override
			public void leave(FormParticipant participant) {
				// See join().
			}

			@Override
			public void updateDirtyState() {
				dirtyChanged.run();
			}

			@Override
			public void fireValidityChanged() {
				validityChanged.run();
			}

			@Override
			public void inputLost() {
				inputLost.run();
			}
		};
	}

	/**
	 * The owner of a row set held by a row of a row set another owner edits, the row of a
	 * composition table for instance.
	 *
	 * @param rowsOwner
	 *        The owner of the row set the row belongs to, whose validation and announcements the
	 *        rows of the row take part in.
	 * @param row
	 *        The editing buffer of the row: its {@link TLObjectOverlay}, or the row itself if it is
	 *        a new object.
	 */
	static RowSetOwner ofRow(RowSetOwner rowsOwner, TLObject row) {
		return new RowSetOwner() {
			@Override
			public FormControl form() {
				return rowsOwner.form();
			}

			@Override
			public TLObject object() {
				return row;
			}

			@Override
			public FormValidationModel validationModel() {
				return rowsOwner.validationModel();
			}

			@Override
			public ValueListenerDispatch valueListenerDispatch() {
				return rowsOwner.valueListenerDispatch();
			}

			@Override
			public RightsRecheck rights() {
				return rowsOwner.rights();
			}

			@Override
			public EditLocks locks() {
				return rowsOwner.locks();
			}

			@Override
			public void join(FormParticipant participant) {
				rowsOwner.join(participant);
			}

			@Override
			public void leave(FormParticipant participant) {
				rowsOwner.leave(participant);
			}

			@Override
			public void updateDirtyState() {
				rowsOwner.updateDirtyState();
			}

			@Override
			public void fireValidityChanged() {
				rowsOwner.fireValidityChanged();
			}

			@Override
			public void inputLost() {
				rowsOwner.inputLost();
			}
		};
	}

}