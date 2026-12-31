/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Collection;
import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.form.validation.AttributeInputs;
import com.top_logic.knowledge.service.AfterCommitAction;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.control.form.PendingInput;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.util.error.TopLogicException;

/**
 * Participant in a form's editing lifecycle.
 *
 * <p>
 * {@link FormControl} delegates save/cancel/validate/dirty/reveal operations to all registered
 * participants uniformly, without knowing what kind of content they manage (primitive fields,
 * composition tables, sub-forms, etc.).
 * </p>
 */
public interface FormParticipant extends AttributeInputs {

	/**
	 * Whether this participant's content is free of validation errors visible to the user.
	 *
	 * <p>
	 * A pure query, called whenever the form re-evaluates what the user may do. Errors are made
	 * visible by {@link #revealAll()}, which the form runs before validating on a save attempt.
	 * </p>
	 *
	 * @return {@code true} if valid, {@code false} if validation errors exist.
	 */
	boolean validate();

	/**
	 * Shows that a value the user has entered was refused, at the field displaying it.
	 *
	 * <p>
	 * For a verdict that no constraint of the model gives, such as credentials another system does not
	 * accept. The field shows the error and takes the focus. The error counts as a
	 * {@link #validate() validation error} until the user enters another value.
	 * </p>
	 *
	 * @param object
	 *        The object of the edit the value was entered in, an overlay in an edited form.
	 * @param part
	 *        The attribute the value was entered in.
	 * @param error
	 *        Why the value was refused.
	 * @return Whether a field for input of this participant shows the error.
	 */
	default boolean refuseInput(TLObject object, TLStructuredTypePart part, ResKey error) {
		return false;
	}

	/**
	 * The validation errors of this participant's content that are visible to the user, each
	 * naming where it is, e.g. "Name: Value required.".
	 *
	 * <p>
	 * An error counts under the same condition as for {@link #validate()}: an error that is still
	 * hidden, because the user has neither touched its field nor attempted to save, is not listed.
	 * The form lists these messages to say why it cannot be saved, see
	 * {@link FormControl#visibleErrorDetails()}.
	 * </p>
	 *
	 * @return The messages, empty for a participant that names no individual error.
	 */
	default List<ResKey> visibleErrors() {
		return List.of();
	}

	/**
	 * Commits input the user has entered but not yet committed into the participant's value, as if
	 * the user had committed it.
	 *
	 * <p>
	 * Called by {@link FormControl} for all participants whenever the form hands over its state
	 * ({@link FormControl#executeSave()}, {@link FormControl#executeApply()},
	 * {@link FormControl#executeStoreState()}), before it decides whether anything changed and
	 * before validation. Saving means the user has finished editing, so an entry filled in but not
	 * yet confirmed is part of what is saved. Input that cannot be committed stays in place with its
	 * problem shown, and refuses the save.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If some input could not be committed.
	 *
	 * @see PendingInput
	 */
	default void commitPendingInput() {
		// Default no-op for participants without input that is not yet part of their value.
	}

	/**
	 * Whether the user has entered something here, no matter whether it can still be saved.
	 *
	 * <p>
	 * Asked by {@link FormControl} when its object was deleted, to tell the user that the input is
	 * lost. A participant whose own objects can be deleted reports input lost with them to
	 * {@link FormControl#inputLost()} when it drops the input, at the latest in
	 * {@link #commitPendingInput()}, before the form decides whether anything changed.
	 * </p>
	 */
	default boolean holdsInput() {
		return isDirty();
	}

	/**
	 * Ensures that the current user may write all changes {@link #applyState()} would write.
	 *
	 * <p>
	 * Called by {@link FormControl} for all participants before any of them persists or applies its
	 * state, so a refused save leaves the buffered changes of every participant in place.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the current user is not allowed to write one of the changes.
	 *
	 * @see TLObjectOverlay#checkApply()
	 */
	default void checkApplyState() {
		// Default no-op for participants whose state is fully managed by the main overlay.
	}

	/**
	 * Announces the buffers this participant stores in {@link #persist(Transaction)} and
	 * {@link #applyState()} to the given save, see
	 * {@link BufferSave#add(List, TLObject, TLReference)}.
	 *
	 * <p>
	 * Called by {@link FormControl#executeStoreState()} for all participants if the form object is
	 * persistent, within the transaction of the save and before any participant stores anything. A
	 * new object that several participants or the form reach is thereby created as part of the
	 * container that holds it in a composition, whoever stores first: the new row of a table that a
	 * reference of the form's object points to, for instance. A part that one of them takes out of a
	 * composition and another one adds to a composition is moved instead of deleted.
	 * </p>
	 *
	 * <p>
	 * A participant stores every buffer it announces that has changes: a part it adds to a
	 * composition is not deleted, whoever takes it out of another one. The save deletes the parts
	 * taken out of compositions when the last announced buffer is stored.
	 * </p>
	 *
	 * @param save
	 *        The save of the form, through which the buffers are stored.
	 */
	default void announceBuffers(BufferSave save) {
		// Default no-op for participants that store no buffers of their own.
	}

	/**
	 * The buffers this participant holds for the save of the form, as they are now, see
	 * {@link #announceBuffers(BufferSave)}.
	 *
	 * <p>
	 * The form decides by the buffers of all participants what becomes of a part taken out of a
	 * composition: the save moves a part that another buffer adds to a composition, and deletes any
	 * other one, see {@link FormControl#editedBuffers()}.
	 * </p>
	 */
	default Collection<? extends TLObject> storedBuffers() {
		return List.of();
	}

	/**
	 * Applies buffered overlay changes to the underlying base objects.
	 *
	 * <p>
	 * Called by {@link FormControl#executeStoreState()} for all participants after validation, the
	 * write-rights check and, for a persistent form object, {@link #persist(Transaction)}, and before
	 * the main overlay is applied. For a persistent form object, this happens within the KB
	 * transaction opened for {@link #persist(Transaction)}. For example, a composition table applies
	 * its row overlays here.
	 * </p>
	 *
	 * <p>
	 * Storing into a persistent object leaves the editing state of the participant as it is, see
	 * {@link #persist(Transaction)}.
	 * </p>
	 *
	 * <p>
	 * A participant that stores into a persistent object here does so in a transaction of its own,
	 * since a form over a new (transient) object opens none. Within that transaction it stores its
	 * buffers through the {@link FormControl#bufferSave() save of the form}, cleans them up
	 * {@link Transaction#afterCommit(AfterCommitAction) after the commit}, and calls
	 * {@link FormControl#joinStore(Transaction)} before it commits, so that the form goes on with its
	 * edit session and all input until the outermost transaction is committed.
	 * </p>
	 */
	default void applyState() {
		// Default no-op for participants whose state is fully managed by the main overlay.
	}

	/**
	 * The buffers of the {@link FormControl#editLevel() level of the form} this participant edits
	 * along with the object of the form, which no value of the form's object reaches.
	 *
	 * <p>
	 * A form editing on top of the {@link FormControl#setParentLevel(EditLevel) level of its
	 * object} stores nothing itself: it commits its level into that level, and these buffers with
	 * it, see {@link EditLevel#commit(TLObjectOverlay, Collection)}. The fields of the object a
	 * reference of the form's object points to are an example.
	 * </p>
	 */
	default Collection<TLObjectOverlay> levelBuffers() {
		return List.of();
	}

	/**
	 * Performs KB-specific operations within the given transaction.
	 *
	 * <p>
	 * Called by {@link FormControl#executeStoreState()} for all participants if the form object is
	 * persistent, after validation and the write-rights check, within an open transaction, and before
	 * {@link #applyState()} and the main overlay application. Participants persist new transient
	 * objects and delete orphaned objects here. For a transient form object, this method is not
	 * called.
	 * </p>
	 *
	 * <p>
	 * The participant leaves its editing state as it is: its buffers keep their values, a new object
	 * stays the new (transient) object, and {@link #isDirty()} keeps reporting the changes. When the
	 * transaction is rolled back or its commit fails, the participant thereby still holds what the
	 * user entered, and the next save stores it again. What has to be cleaned up once the changes
	 * are stored is registered as {@link Transaction#afterCommit(AfterCommitAction) action after the
	 * commit}, which runs when the outermost transaction is committed. Buffers are stored through
	 * the {@link BufferSave} of the save of the form, to which they were
	 * {@link #announceBuffers(BufferSave) announced}, so that a new object that several participants
	 * and the form reach is created once.
	 * </p>
	 *
	 * @param tx
	 *        The current transaction. It may be nested into a transaction of the caller, which then
	 *        decides whether the changes are committed.
	 */
	void persist(Transaction tx);

	/**
	 * Called in edit mode after a change to the edited object was stored by someone else than the
	 * form, e.g. by a command committing a change to the displayed object.
	 *
	 * <p>
	 * A participant shows the stored values where the user has not changed anything, and keeps the
	 * user's changes everywhere else, so that a save still writes them.
	 * </p>
	 */
	default void onObjectChanged() {
		// Default no-op for participants keeping their buffered state until save or cancel.
	}

	/**
	 * Whether this participant displays the given attribute of the given object in a field that
	 * announces the field's value changes to the form itself.
	 *
	 * <p>
	 * The form announces a value written to an attribute no participant displays, see
	 * {@link FormControl}.
	 * </p>
	 *
	 * <p>
	 * An attribute and its overrides share one value, so a field shows the given attribute, if it
	 * shows an attribute with the same {@link TLStructuredTypePart#getDefinition() definition}.
	 * </p>
	 */
	default boolean displays(TLObject object, TLStructuredTypePart part) {
		return false;
	}

	/**
	 * How this participant displays the given attribute of the given object: the form demands no
	 * value for a mandatory attribute that all its participants display read-only.
	 *
	 * <p>
	 * A participant whose answer changes tells the form, see
	 * {@link FormControl#inputsChanged(TLObject, TLStructuredTypePart)}.
	 * </p>
	 */
	@Override
	default Display display(TLObject object, TLStructuredTypePart part) {
		return Display.NONE;
	}

	/**
	 * Cancels this participant's editing state, discarding any uncommitted changes.
	 */
	void cancel();

	/**
	 * Reveals all hidden validation errors managed by this participant.
	 */
	void revealAll();

	/**
	 * Whether this participant has uncommitted changes, be it an input that was rejected: the form
	 * asks before it is left, and a save refuses naming the error instead of dropping the input.
	 *
	 * @return {@code true} if dirty.
	 */
	boolean isDirty();
}
