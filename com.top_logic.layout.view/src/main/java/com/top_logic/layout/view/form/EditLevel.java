/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.Pointer;

/**
 * A level of editing that holds its changes in editing buffers until they are confirmed: the form
 * itself, or a dialog opened from it, editing the parts of a composition for instance.
 *
 * <p>
 * An edited object is held in a buffer, a {@link TLObjectOverlay}: over an existing object
 * created by {@link #buffer(TLObject)}, over a new transient object created by
 * {@link #create(TLClass, TLObject)}. A buffer holds the values of its object only; a composition
 * of a buffered object holds the original parts, or buffers of the parts where they are edited
 * themselves, so editing an object costs nothing for the objects below it.
 * </p>
 *
 * <p>
 * An object has at most one buffer per level: an object a level or one of its parents already
 * buffers - a part that is a row of the same table as its container, say - is read through that
 * buffer, see {@link #current(TLObject)}, and a nested level buffers that buffer.
 * </p>
 *
 * <p>
 * A {@link #nested() nested} level - a dialog - edits on top of its parent level. When the user
 * confirms it, {@link #commit(TLObject, TLStructuredTypePart, Object)} writes the value the
 * nested level edited into a buffer of the parent level, and the buffers it refers to become
 * buffers of the parent level. When the user cancels it, the nested level is simply dropped: it
 * has written nothing anywhere else. Levels nest to any depth; the buffers of the root level are
 * stored by {@link BufferSave}.
 * </p>
 *
 * <p>
 * As {@link OverlayLookup}, a level tells the checks of a form what else is saved with it, see
 * {@link FormValidationModel#addEdits(OverlayLookup)}: the buffers no editor registers with the
 * validation, since the dialog that edited them was confirmed and closed, and the objects
 * {@link #delete(TLObject) deleted} on this level or a parent level.
 * </p>
 */
public class EditLevel implements OverlayLookup {

	/**
	 * Observer of the buffers of an {@link EditLevel}.
	 */
	public interface Listener {

		/**
		 * Called after a nested level was {@link EditLevel#commit(TLObject, TLStructuredTypePart, Object)
		 * committed} and transferred changes into a buffer of the observed level, without the change
		 * passing a field: the parts of a dialog written into the buffer of a part that is edited as
		 * a row as well, for instance, or into the buffer of the object holding them.
		 *
		 * <p>
		 * The call is the input the commit made into the buffer. A listener of the values of the
		 * buffer may have learned nothing: a value holding the same objects as before is no change
		 * of the value, also when the objects in it were changed.
		 * </p>
		 *
		 * @param buffer
		 *        The buffer of the observed level that took the changes.
		 * @param parts
		 *        The attributes whose values were transferred.
		 */
		void onBufferChanged(TLObject buffer, Collection<TLStructuredTypePart> parts);

		/**
		 * Called when a nested level is {@link EditLevel#commit(TLObjectOverlay, Collection)
		 * committed} with a buffer of an object the observed level did not edit before: the
		 * observed level now holds the given buffer, whose changes belong to the edit of the given
		 * object. The values are written into the buffer after this call.
		 *
		 * <p>
		 * The buffer is edited along with the object the nested level committed: the object a
		 * reference of a row points to, whose fields a dialog of the row edited, for instance.
		 * Whoever stores the edit of that object stores the buffer with it.
		 * </p>
		 *
		 * @param buffer
		 *        The new buffer of the observed level.
		 * @param with
		 *        The buffer of the observed level the nested level was committed into.
		 */
		default void onBufferAdded(TLObject buffer, TLObject with) {
			// No reaction by default.
		}

		/**
		 * Whether this listener edits the given buffer of the observed level: holds it as a row or
		 * as an object edited with one, so that the buffer stays registered with the validation
		 * while this listener shows it.
		 *
		 * @see EditLevel#isHeld(TLObject, Listener)
		 */
		default boolean holds(TLObject buffer) {
			return false;
		}

		/**
		 * Called when the edit on the observed level has {@link EditLevel#end() ended}: nobody
		 * stores what is committed into the level from now on.
		 */
		default void onEnded() {
			// No reaction by default.
		}

	}

	private final EditLevel _parent;

	/** The buffers belonging to this level, compared by identity. */
	private final Set<TLObject> _buffers = Collections.newSetFromMap(new IdentityHashMap<>());

	/** The overlays of this level by the object they buffer, compared by identity. */
	private final Map<TLObject, TLObjectOverlay> _overlayByBase = new IdentityHashMap<>();

	private final List<Listener> _listeners = new ArrayList<>();

	/** The buffers of this level taken over from an editor that is closed, see {@link #keep(TLObject)}. */
	private final Set<TLObject> _kept = Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * The original objects saving this level deletes, each with the place it was removed from,
	 * {@code null} if unknown, see {@link #delete(TLObject, BufferSave.Place)}.
	 */
	private final Map<TLObject, BufferSave.Place> _deleted = new HashMap<>();

	/** See {@link #setValidation(FormValidationModel)}. */
	private FormValidationModel _validation;

	/**
	 * Creates a root {@link EditLevel}, whose buffers are stored by {@link BufferSave}.
	 */
	public EditLevel() {
		this(null);
	}

	private EditLevel(EditLevel parent) {
		_parent = parent;
	}

	/**
	 * Creates a level editing on top of this one, whose changes reach this level only when they
	 * are {@link #commit(TLObject, TLStructuredTypePart, Object) committed}.
	 */
	public EditLevel nested() {
		return new EditLevel(this);
	}

	/**
	 * Whether the given object is a buffer of this level.
	 */
	public boolean owns(Object object) {
		return object instanceof TLObject buffer && _buffers.contains(buffer);
	}

	/**
	 * The level the given object is a buffer of: this level or one of its parent levels.
	 *
	 * @return {@code null} for an object that is no buffer of any of them.
	 */
	public EditLevel levelOf(TLObject object) {
		for (EditLevel level = this; level != null; level = level._parent) {
			if (level.owns(object)) {
				return level;
			}
		}
		return null;
	}

	/**
	 * Whether this is the given level, or one on top of it.
	 */
	boolean isWithin(EditLevel other) {
		for (EditLevel level = this; level != null; level = level._parent) {
			if (level == other) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Announces that the edit on this level is over - saved, cancelled or started anew -, so that
	 * whoever still edits on top of it stops.
	 *
	 * @see Listener#onEnded()
	 */
	void end() {
		for (Listener listener : new ArrayList<>(_listeners)) {
			listener.onEnded();
		}
	}

	/**
	 * Adds a {@link Listener} to the buffers of this level.
	 */
	public void addListener(Listener listener) {
		_listeners.add(listener);
	}

	/**
	 * Removes a {@link Listener} added by {@link #addListener(Listener)}.
	 */
	public void removeListener(Listener listener) {
		_listeners.remove(listener);
	}

	/**
	 * Sets the validation of the form editing on this level, so that the checks of a form on a
	 * {@link #nested() nested} level see the values entered in this one.
	 */
	public void setValidation(FormValidationModel validation) {
		_validation = validation;
	}

	/**
	 * Records that saving this level deletes the given object with all its parts, so that the
	 * checks ignore them.
	 *
	 * @param object
	 *        A stored object, a new object, or a buffer standing for one of them.
	 *
	 * @see #isDeleted(TLObject)
	 * @see #undelete(TLObject)
	 */
	public void delete(TLObject object) {
		delete(object, null);
	}

	/**
	 * As {@link #delete(TLObject)}, for an object removed from the given composition.
	 *
	 * @param from
	 *        The composition the object is removed from: a buffer that still adds it there, since a
	 *        nested level writes the removal only when it is committed, does not move it.
	 *        {@code null} if the object is removed from no known composition.
	 */
	void delete(TLObject object, BufferSave.Place from) {
		_deleted.put(TLFormObjectBase.editedObject(object), from);
	}

	/**
	 * Takes back a {@link #delete(TLObject)} on this level.
	 */
	public void undelete(TLObject object) {
		_deleted.remove(TLFormObjectBase.editedObject(object));
	}

	/**
	 * Whether the given object or one of its containers was {@link #delete(TLObject) deleted} on
	 * this level or a parent level. An object moved in the edit has the container it was moved to.
	 */
	@Override
	public boolean isDeleted(TLObject object) {
		return deletesAny() && isDeleted(object, changedBuffers());
	}

	/** Whether anything was {@link #delete(TLObject) deleted} on this level or a parent level. */
	private boolean deletesAny() {
		for (EditLevel level = this; level != null; level = level._parent) {
			if (!level._deleted.isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the given object or one of the objects holding it after the save is deleted.
	 *
	 * @param edits
	 *        The {@link #changedBuffers()}.
	 */
	private boolean isDeleted(TLObject object, BufferSave edits) {
		if (!object.tValid()) {
			return false;
		}
		TLObject edited = TLFormObjectBase.editedObject(object);
		return isDeletedItself(edited, edits)
			|| edits.containers(edited).stream().anyMatch(container -> isDeletedItself(container, edits));
	}

	/**
	 * Whether the given object was {@link #delete(TLObject) deleted}, unless the edit adds it to
	 * another composition than the one it was removed from: then it is moved there.
	 */
	private boolean isDeletedItself(TLObject object, BufferSave edits) {
		for (EditLevel level = this; level != null; level = level._parent) {
			if (level._deleted.containsKey(object)) {
				BufferSave.Place place = edits.place(object);
				BufferSave.Place from = level._deleted.get(object);
				if (place == null || (from != null && place.isAt(from.container(), from.reference()))) {
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public Function<TLObject, Pointer> getPlaces() {
		BufferSave edits = changedBuffers();
		return object -> {
			BufferSave.Place place = edits.place(TLFormObjectBase.editedObject(object));
			return place == null ? null : Pointer.create(place.container(), place.reference());
		};
	}

	/**
	 * A save knowing the {@link #allBuffers() buffers} that may add an object to a composition: the
	 * changed ones and the ones of new objects. It stores nothing.
	 */
	private BufferSave changedBuffers() {
		List<TLObject> buffers = new ArrayList<>();
		for (TLObject buffer : allBuffers()) {
			if (isNew(buffer) || !(buffer instanceof TLObjectOverlay overlay) || !overlay.getChangedParts().isEmpty()) {
				buffers.add(buffer);
			}
		}
		BufferSave result = new BufferSave();
		result.add(buffers, null, null);
		return result;
	}

	/**
	 * Marks the given buffer of this level as edited and saved with it although no editor shows it:
	 * a part created with the copy of its container, for instance.
	 */
	public void keep(TLObject buffer) {
		if (owns(buffer)) {
			_kept.add(buffer);
		}
	}

	@Override
	public TLObject getExistingOverlay(TLObject object) {
		TLObject current = current(object);
		return current != object || owns(object) ? current : null;
	}

	/**
	 * The buffers of this level and its parent levels saved without being shown by an editor, and
	 * the overlays registered with the {@link #setValidation(FormValidationModel) validation} of a
	 * form on one of the levels.
	 *
	 * <p>
	 * An object may be contained with its buffers of several levels.
	 * </p>
	 */
	@Override
	public Iterable<? extends TLObject> getOverlays() {
		Set<TLObject> result = allBuffers();
		if (deletesAny()) {
			BufferSave edits = changedBuffers();
			for (EditLevel level = this; level != null; level = level._parent) {
				for (TLObject buffer : level._kept) {
					if (isDeleted(buffer, edits)) {
						result.remove(buffer);
					}
				}
			}
		}
		return result;
	}

	/**
	 * The {@link #getOverlays() overlays}, also the ones of deleted objects.
	 */
	private Set<TLObject> allBuffers() {
		Set<TLObject> result = Collections.newSetFromMap(new IdentityHashMap<>());
		for (EditLevel level = this; level != null; level = level._parent) {
			result.addAll(level._kept);
			if (level._validation != null) {
				for (TLObject overlay : level._validation.getOverlays()) {
					result.add(overlay);
				}
			}
		}
		return result;
	}

	/**
	 * Whether a {@link Listener} of this level other than the given one {@link Listener#holds(TLObject)
	 * holds} the given buffer.
	 *
	 * <p>
	 * Several editors of one object - a table and the field of the same composition, for
	 * instance - share one level, see {@link FormControl#rowLevel()}. An editor letting go of a
	 * buffer asks whether another one still edits it before it ends the checks of the buffer.
	 * </p>
	 *
	 * @param buffer
	 *        A buffer of this level.
	 * @param except
	 *        The listener asking.
	 */
	public boolean isHeld(TLObject buffer, Listener except) {
		for (Listener listener : _listeners) {
			if (listener != except && listener.holds(buffer)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the given listener is the first one of those that {@link Listener#holds(TLObject) hold}
	 * the given buffer. What a change of the buffer causes once, however many editors show it, is done
	 * for the first one: calling the listeners of the changed attribute, for instance.
	 */
	boolean isFirstHolder(TLObject buffer, Listener listener) {
		for (Listener candidate : _listeners) {
			if (candidate.holds(buffer)) {
				return candidate == listener;
			}
		}
		return false;
	}

	/**
	 * The object the given object is edited through on this level: the innermost buffer of this
	 * level or of a parent level that buffers it, the object itself if none does.
	 *
	 * <p>
	 * A value of a buffer holds the original of an object that is edited itself, as long as the
	 * value was not set: the composition of a container lists its stored parts, also when the
	 * parts are rows of the same table. Reading the value through this method shows the parts as
	 * they are edited.
	 * </p>
	 *
	 * @param object
	 *        An object, an original or a buffer.
	 * @return The buffer through which the object is edited on this level, or the object itself.
	 */
	public TLObject current(TLObject object) {
		TLObject outer = _parent == null ? object : _parent.current(object);
		TLObjectOverlay buffer = _overlayByBase.get(outer);
		return buffer != null ? buffer : outer;
	}

	/**
	 * The given value with each object replaced by {@link #current(TLObject)}.
	 *
	 * @param value
	 *        A value: an object, a collection of objects, or anything else, which is returned as
	 *        it is.
	 * @return The value itself where no object in it is buffered.
	 */
	public Object current(Object value) {
		if (value instanceof TLObject object) {
			return current(object);
		}
		if (!(value instanceof Collection<?> collection)) {
			return value;
		}
		List<Object> elements = new ArrayList<>(collection.size());
		boolean changed = false;
		for (Object element : collection) {
			Object resolved = current(element);
			changed |= resolved != element;
			elements.add(resolved);
		}
		if (!changed) {
			return collection;
		}
		return collection instanceof Set<?> ? new LinkedHashSet<>(elements) : elements;
	}

	/**
	 * The buffer holding the changes this level makes to the given object.
	 *
	 * <p>
	 * A buffer of this level is returned as it is, so is the buffer this level already holds for
	 * the object. Any other object gets a {@link TLObjectOverlay} of this level over the object it
	 * is {@link #current(TLObject) edited through} - an original, or a buffer of an outer level -
	 * so the changes made here do not reach it before they are committed.
	 * </p>
	 *
	 * @param object
	 *        The object to edit.
	 * @return The buffer to read and write the values of the object through.
	 */
	public TLObject buffer(TLObject object) {
		TLObject current = current(object);
		if (owns(current)) {
			return current;
		}
		TLObjectOverlay result = TLObjectOverlay.newOverlay(current);
		add(result);
		return result;
	}

	/**
	 * Makes the given overlay the buffer of this level for the object it edits, for an object that is
	 * edited before the level exists.
	 */
	void adopt(TLObjectOverlay overlay) {
		add(overlay);
	}

	private void add(TLObject buffer) {
		_buffers.add(buffer);
		if (buffer instanceof TLObjectOverlay overlay) {
			_overlayByBase.put(overlay.getBase(), overlay);
		}
	}

	private boolean remove(TLObject buffer) {
		if (!_buffers.remove(buffer)) {
			return false;
		}
		_kept.remove(buffer);
		if (buffer instanceof TLObjectOverlay overlay && _overlayByBase.get(overlay.getBase()) == overlay) {
			_overlayByBase.remove(overlay.getBase());
		}
		return true;
	}

	/**
	 * Creates a new object of this level: a transient object, which becomes persistent when the
	 * root level is stored, edited through a buffer of this level like an existing object.
	 *
	 * <p>
	 * The buffer is an overlay over the new object, so that a change of the new object is
	 * announced like the change of an existing one, see
	 * {@link TLObjectOverlay#addValueChangeListener(TLObjectOverlay.ValueChangeListener)}. Only the
	 * buffer belongs to this level; the new object is reached through it.
	 * </p>
	 *
	 * <p>
	 * The buffer is no {@link TLObjectOverlay#isCreate() create overlay}: like the buffer of an
	 * existing object, it stands for the object it is created over. A check deciding about the
	 * object it is given - an access right, the approval of an operation - therefore sees the new
	 * transient object, see {@link com.top_logic.model.TLFormObjectBase#editedObject(TLObject)}.
	 * </p>
	 *
	 * @param type
	 *        The type of the new object.
	 * @param container
	 *        The object the new object is created within (e.g. the buffer of the object whose
	 *        composition it becomes a part of), deciding its defaults; {@code null} for none.
	 * @return The buffer of the new object, whose {@link TLObjectOverlay#getBase() base} is the
	 *         new object.
	 */
	public TLObjectOverlay create(TLClass type, TLObject container) {
		TLObject newObject = TransientObjectFactory.INSTANCE.createObject(type, container);
		TLObjectOverlay result = TLObjectOverlay.newOverlay(newObject);
		add(result);
		return result;
	}

	/**
	 * Whether the given buffer edits a new object, one that is not stored yet: a transient
	 * object, or an overlay directly over one, see {@link #create(TLClass, TLObject)}.
	 */
	public static boolean isNew(TLObject buffer) {
		TLObject object = buffer instanceof TLObjectOverlay overlay ? overlay.getBase() : buffer;
		return isNewObject(object);
	}

	private static boolean isNewObject(TLObject object) {
		return object != null && !(object instanceof TLObjectOverlay) && object.tTransient();
	}

	/**
	 * Confirms this level: writes the given value into a buffer of the parent level.
	 *
	 * <p>
	 * The value is the one this level edited, a list of parts of a composition for instance, which
	 * holds originals and buffers of this level. Each buffer of this level that edits a buffer of
	 * the parent level is transferred into that buffer, which then stands in the value; every other
	 * buffer of this level reachable from the value becomes a buffer of the parent level. Nothing
	 * else is visited, so the cost is that of the objects this level touched. The
	 * {@link #addListener(Listener) listeners} of the parent level learn about the buffers of the
	 * parent level that took changes, the target included: its value may stand for the same
	 * objects as before - the parts a dialog changed without adding or removing one - so that no
	 * listener of the target learns about a change of its value, although the target holds one.
	 * </p>
	 *
	 * @param target
	 *        The buffer of the parent level receiving the value.
	 * @param part
	 *        The attribute of the target receiving the value.
	 * @param value
	 *        The edited value.
	 */
	public void commit(TLObject target, TLStructuredTypePart part, Object value) {
		if (_parent == null) {
			throw new IllegalStateException("A root level has no parent to commit to.");
		}
		_parent._deleted.putAll(_deleted);
		Map<TLObject, Collection<TLStructuredTypePart>> changed = new IdentityHashMap<>();
		target.tUpdate(part, transfer(value, new IdentityHashMap<>(), changed));
		changed.computeIfAbsent(target, x -> new LinkedHashSet<>()).add(part);
		for (Map.Entry<TLObject, Collection<TLStructuredTypePart>> entry : changed.entrySet()) {
			for (Listener listener : new ArrayList<>(_parent._listeners)) {
				listener.onBufferChanged(entry.getKey(), entry.getValue());
			}
		}
	}

	/**
	 * Confirms the edit of an object on this level: transfers the given buffer of this level into
	 * the buffer of the parent level it edits, together with the buffers of the objects edited
	 * along with it.
	 *
	 * <p>
	 * All values the buffer changed are written into the buffer of the parent level, as
	 * {@link #commit(TLObject, TLStructuredTypePart, Object)} writes a single one: the buffers of
	 * this level reachable from them are transferred along. The {@link #addListener(Listener)
	 * listeners} of the parent level learn about every buffer of the parent level that took
	 * changes, the one the given buffer edits included, since its values were written without
	 * passing a field.
	 * </p>
	 *
	 * <p>
	 * The buffers edited along are buffers of this level that no value of the given buffer
	 * reaches: the object a reference points to, whose fields are edited together with the object
	 * holding the reference. Each one holding changes is transferred as well: into the buffer of
	 * the parent level when the parent level edits its object, otherwise into a new buffer of the
	 * parent level, which the {@link #addListener(Listener) listeners} of the parent level learn
	 * about before it takes the values, see {@link Listener#onBufferAdded(TLObject, TLObject)}.
	 * </p>
	 *
	 * @param buffer
	 *        A buffer of this level over a buffer of the parent level, e.g. the buffer of a row a
	 *        dialog edits on top of the level of the table.
	 * @param along
	 *        Further buffers of this level, edited along with the given buffer.
	 * @return The buffer of the parent level that took the changes.
	 */
	public TLObject commit(TLObjectOverlay buffer, Collection<? extends TLObjectOverlay> along) {
		if (_parent == null) {
			throw new IllegalStateException("A root level has no parent to commit to.");
		}
		if (!owns(buffer) || !_parent.owns(buffer.getBase())) {
			throw new IllegalArgumentException("Not a buffer of this level over a buffer of the parent level: " + buffer);
		}
		_parent._deleted.putAll(_deleted);
		Map<TLObject, Collection<TLStructuredTypePart>> changed = new IdentityHashMap<>();
		Map<TLObject, TLObject> done = new IdentityHashMap<>();
		TLObject result = (TLObject) transfer(buffer, done, changed);
		for (TLObjectOverlay other : along) {
			if (!owns(other) || !other.isDirty()) {
				continue;
			}
			if (_parent.owns(other.getBase())) {
				transfer(other, done, changed);
			} else {
				transferAlong(other, result, done, changed);
			}
		}
		for (Map.Entry<TLObject, Collection<TLStructuredTypePart>> entry : changed.entrySet()) {
			for (Listener listener : new ArrayList<>(_parent._listeners)) {
				listener.onBufferChanged(entry.getKey(), entry.getValue());
			}
		}
		return result;
	}

	/**
	 * Transfers a buffer edited along with the given buffer of the parent level into a new buffer
	 * of the parent level.
	 */
	private void transferAlong(TLObjectOverlay buffer, TLObject with, Map<TLObject, TLObject> done,
			Map<TLObject, Collection<TLStructuredTypePart>> changed) {
		remove(buffer);
		TLObject target = _parent.buffer(buffer.getBase());
		_parent.keep(target);
		done.put(buffer, target);
		for (Listener listener : new ArrayList<>(_parent._listeners)) {
			listener.onBufferAdded(target, with);
		}
		transferValues(buffer, done, changed);
		List<TLStructuredTypePart> parts = buffer.getChangedParts();
		for (TLStructuredTypePart part : parts) {
			target.tUpdate(part, buffer.tValue(part));
		}
		if (!parts.isEmpty()) {
			changed.computeIfAbsent(target, x -> new LinkedHashSet<>()).addAll(parts);
		}
	}

	/**
	 * Drops the given buffer from this level: its object is no longer edited here, and a
	 * {@link #commit(TLObjectOverlay, Collection) commit} does not transfer it.
	 *
	 * @param buffer
	 *        A buffer of this level; any other object is ignored.
	 */
	public void release(TLObject buffer) {
		remove(buffer);
	}

	/**
	 * The given value as it belongs to the parent level, with the buffers of this level reachable
	 * from it transferred to the parent level.
	 *
	 * @param done
	 *        The buffers already transferred, with what stands for them in the parent level.
	 * @param changed
	 *        Collects the buffers of the parent level that took changes, with the attributes
	 *        changed.
	 * @return The value itself where it holds no buffer of this level.
	 */
	private Object transfer(Object value, Map<TLObject, TLObject> done,
			Map<TLObject, Collection<TLStructuredTypePart>> changed) {
		if (value instanceof Collection<?> collection) {
			return transferAll(collection, done, changed);
		}
		if (!(value instanceof TLObject object)) {
			return value;
		}
		TLObject transferred = done.get(object);
		if (transferred != null) {
			return transferred;
		}
		if (!remove(object)) {
			// An original, or a buffer of an outer level: it already belongs there.
			return value;
		}
		done.put(object, object);
		transferValues(object, done, changed);
		if (object instanceof TLObjectOverlay overlay && _parent.owns(overlay.getBase())) {
			// The parent level buffers the object itself: its buffer takes the changes.
			TLObject base = overlay.getBase();
			List<TLStructuredTypePart> parts = overlay.getChangedParts();
			if (!parts.isEmpty()) {
				changed.computeIfAbsent(base, x -> new LinkedHashSet<>()).addAll(parts);
			}
			overlay.applyToBuffer();
			done.put(object, base);
			return base;
		}
		_parent.add(object);
		_parent.keep(object);
		return object;
	}

	private Object transferAll(Collection<?> collection, Map<TLObject, TLObject> done,
			Map<TLObject, Collection<TLStructuredTypePart>> changed) {
		List<Object> elements = new ArrayList<>(collection.size());
		boolean modified = false;
		for (Object element : collection) {
			Object transferred = transfer(element, done, changed);
			modified |= transferred != element;
			elements.add(transferred);
		}
		if (!modified) {
			return collection;
		}
		return collection instanceof Set<?> ? new LinkedHashSet<>(elements) : elements;
	}

	/**
	 * Transfers the buffers of this level held in the values of the given buffer: the values an
	 * overlay buffers, all values of a new object.
	 */
	private void transferValues(TLObject buffer, Map<TLObject, TLObject> done,
			Map<TLObject, Collection<TLStructuredTypePart>> changed) {
		for (TLStructuredTypePart part : bufferedParts(buffer)) {
			Object value = buffer.tValue(part);
			Object transferred = transfer(value, done, changed);
			if (transferred != value) {
				buffer.tUpdate(part, transferred);
			}
		}
	}

	/**
	 * Whether the given value holds a change: a new object, or an overlay that modifies an
	 * attribute of its object or holds such a change in a composition.
	 *
	 * <p>
	 * Only the buffers in the value and in their compositions are visited.
	 * </p>
	 */
	public static boolean isModified(Object value) {
		if (value instanceof Collection<?> collection) {
			for (Object element : collection) {
				if (isModified(element)) {
					return true;
				}
			}
			return false;
		}
		if (value instanceof TLObjectOverlay overlay) {
			if (isNewObject(overlay.getBase())) {
				// The buffer of a new object.
				return true;
			}
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (overlay.isModified(part)) {
					return true;
				}
				if (isComposition(part) && isModified(overlay.tValue(part))) {
					return true;
				}
			}
			return false;
		}
		return value instanceof TLObject object && object.tTransient();
	}

	/**
	 * Transfers the changes of all overlays in the given value into their bases, where the bases
	 * are new (transient) objects: the value then holds the new objects themselves, with all their
	 * changes, as a new object that is made persistent as a whole expects.
	 *
	 * <p>
	 * Only the buffers in the value and in their values are visited. An overlay of a persistent
	 * object stays as it is.
	 * </p>
	 *
	 * @return The value with the overlays of new objects replaced by the new objects.
	 */
	public static Object applyToNewObjects(Object value) {
		if (value instanceof Collection<?> collection) {
			List<Object> elements = new ArrayList<>(collection.size());
			boolean changed = false;
			for (Object element : collection) {
				Object applied = applyToNewObjects(element);
				changed |= applied != element;
				elements.add(applied);
			}
			if (!changed) {
				return collection;
			}
			return collection instanceof Set<?> ? new LinkedHashSet<>(elements) : elements;
		}
		if (!(value instanceof TLObject object) || !object.tTransient()) {
			// No buffer, or an overlay of a persistent object.
			return value;
		}
		for (TLStructuredTypePart part : bufferedParts(object)) {
			Object partValue = object.tValue(part);
			Object applied = applyToNewObjects(partValue);
			if (applied != partValue) {
				object.tUpdate(part, applied);
			}
		}
		if (object instanceof TLObjectOverlay overlay) {
			overlay.applyToBuffer();
			return applyToNewObjects(overlay.getBase());
		}
		return object;
	}

	private static boolean isComposition(TLStructuredTypePart part) {
		return part instanceof TLReference reference && reference.isComposite();
	}

	/**
	 * The attributes holding the values of the given buffer: the ones an overlay holds a value for,
	 * the stored attributes of a new object.
	 *
	 * <p>
	 * An attribute with fallback keeps its explicit value in its storage attribute, which is
	 * contained. Its own value may be inherited and is none the object holds.
	 * </p>
	 */
	static List<TLStructuredTypePart> bufferedParts(TLObject buffer) {
		if (buffer instanceof TLObjectOverlay overlay) {
			return overlay.getChangedParts();
		}
		List<TLStructuredTypePart> result = new ArrayList<>();
		for (TLStructuredTypePart part : buffer.tType().getAllParts()) {
			if (part.isDerived() || part.isAbstract() || StorageWithFallback.hasFallback(part)) {
				continue;
			}
			if (part instanceof TLReference reference && reference.isBackwards()) {
				continue;
			}
			result.add(part);
		}
		return result;
	}

}
