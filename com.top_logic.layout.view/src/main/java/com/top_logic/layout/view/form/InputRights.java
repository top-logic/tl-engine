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
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.fallback.StorageWithFallback;

/**
 * The rights of the user on the inputs the buffers of a {@link RowSetEditSession} hold: the changed
 * attributes of the rows and of the objects in their compositions, the objects added to a row set
 * and those removed from it.
 *
 * <p>
 * The right is asked for when an input is made, and again by a {@link #recheck(DroppedInputs, BooleanSupplier)}
 * after a commit that may have changed the rights. An input the user was allowed to make and may
 * not save any longer is dropped. An input that was refused from the start - the value a script has
 * written into an attribute the user may not write, say - stays, and the save refuses it.
 * </p>
 *
 * <p>
 * The values of a new object are no inputs with a right of their own: the user needs the right to
 * create the object, see {@link BufferSave}. Only when the object enters another container, the inputs
 * the user may not make there are dropped, see {@link #enter(TLObject, Runnable, DroppedInputs, Collection)}.
 * </p>
 *
 * <p>
 * An approval rule refusing to write, to create or to delete the object takes the right as well, see
 * {@link AttributeModeTracker#isWritable(TLObject, TLStructuredTypePart)} and {@link StoreRights}.
 * </p>
 */
final class InputRights {

	/**
	 * Whether the user may save an input, by the object holding it and by what was changed: the
	 * attribute written, or the object added or removed.
	 */
	private Map<TLObject, Map<Object, Boolean>> _known = new IdentityHashMap<>();

	/** The rights found by the running {@link #recheck(DroppedInputs, BooleanSupplier)}, {@code null} while none runs. */
	private Map<TLObject, Map<Object, Boolean>> _rechecked;

	/** Receives the inputs dropped by the running {@link #recheck(DroppedInputs, BooleanSupplier)}. */
	private DroppedInputs _dropped;

	private final BiPredicate<TLObject, TLStructuredTypePart> _displayed;

	private final Supplier<BufferSave> _buffers;

	/**
	 * Creates a {@link InputRights}.
	 *
	 * @param displayed
	 *        Whether the user sees the given attribute of the given object.
	 * @param buffers
	 *        The buffers the save stores as they are now: an object taken out of a set of objects that
	 *        one of them adds to another composition is moved there and not deleted.
	 */
	InputRights(BiPredicate<TLObject, TLStructuredTypePart> displayed, Supplier<BufferSave> buffers) {
		_displayed = displayed;
		_buffers = buffers;
	}

	/**
	 * Whether a {@link #recheck(DroppedInputs, BooleanSupplier)} is running.
	 */
	boolean isRechecking() {
		return _rechecked != null;
	}

	/**
	 * Runs a check that asks for the right of each input again. Outside, only the rights of inputs
	 * not seen before are asked for.
	 *
	 * @param dropped
	 *        Receives the dropped inputs.
	 * @param check
	 *        Checks all inputs, and tells whether one was dropped.
	 */
	boolean recheck(DroppedInputs dropped, BooleanSupplier check) {
		_rechecked = new IdentityHashMap<>();
		_dropped = dropped;
		try {
			return check.getAsBoolean();
		} finally {
			_known = _rechecked;
			_rechecked = null;
			_dropped = null;
		}
	}

	/**
	 * Forgets all inputs.
	 */
	void clear() {
		_known.clear();
	}

	/**
	 * Checks the inputs in the given buffers and the buffers in their compositions, and drops those
	 * the user may not save any longer.
	 *
	 * @param buffers
	 *        The buffers to check.
	 * @param rejected
	 *        Receives the new objects taken out of a composition.
	 * @return Whether an input was dropped.
	 */
	boolean checkBuffers(List<? extends TLObject> buffers, Collection<? super TLObject> rejected) {
		boolean dropped = false;
		for (TLObjectOverlay overlay : BufferSave.reachedOverlays(buffers)) {
			TLObject stored = TLFormObjectBase.editedObject(overlay);
			if (stored == null || stored.tTransient() || !stored.tValid()) {
				continue;
			}
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (part instanceof TLReference reference && reference.isComposite()) {
					dropped |= checkParts(overlay, stored, reference, rejected);
				} else if (AttributeModeTracker.holdsInput(overlay, part)
					&& isLost(overlay, part, () -> isWritable(overlay, part))) {
					AttributeModeTracker.dropInput(overlay, part, enteredPart(overlay, part), _dropped);
					dropped = true;
				}
			}
		}
		return dropped;
	}

	/**
	 * Lets a new object enter another container, and drops the inputs in its buffer and in those of its
	 * new parts that the user could make before and may not make in that container.
	 *
	 * @param row
	 *        The buffer of the new object.
	 * @param move
	 *        Puts the new object into the container.
	 * @param dropped
	 *        Receives the dropped inputs.
	 * @param rejected
	 *        Receives the new objects taken out of a composition.
	 * @return Whether an input was dropped.
	 */
	boolean enter(TLObject row, Runnable move, DroppedInputs dropped, Collection<? super TLObject> rejected) {
		Map<TLObjectOverlay, List<TLStructuredTypePart>> permitted = new LinkedHashMap<>();
		for (TLObjectOverlay overlay : BufferSave.reachedOverlays(List.of(row))) {
			if (!TLFormObjectBase.editedObject(overlay).tTransient()) {
				continue;
			}
			List<TLStructuredTypePart> inputs = overlay.getChangedParts().stream()
				.filter(part -> AttributeModeTracker.holdsInput(overlay, part) && isWritable(overlay, part))
				.toList();
			permitted.put(overlay, inputs);
		}

		move.run();

		boolean result = false;
		for (Map.Entry<TLObjectOverlay, List<TLStructuredTypePart>> entry : permitted.entrySet()) {
			TLObjectOverlay overlay = entry.getKey();
			for (TLStructuredTypePart part : entry.getValue()) {
				if (isWritable(overlay, part)) {
					continue;
				}
				if (part instanceof TLReference reference && reference.isComposite()) {
					for (TLObject object : objects(overlay.tValue(part))) {
						TLObject edited = TLFormObjectBase.editedObject(object);
						if (edited.tTransient()) {
							rejected.add(edited);
						}
					}
				}
				AttributeModeTracker.dropInput(overlay, part, enteredPart(overlay, part), dropped);
				result = true;
			}
		}
		return result;
	}

	/**
	 * The attribute the user knows the input in the given attribute by.
	 *
	 * <p>
	 * The value entered for an attribute with fallback is held by its storage attribute, see
	 * {@link StorageWithFallback#getStorageAttributes(TLStructuredType, TLStructuredTypePart)}. It is
	 * known by the attribute with fallback, unless the storage attribute is displayed itself. Of
	 * several attributes with the same storage attribute, a displayed one is chosen.
	 * </p>
	 */
	private TLStructuredTypePart enteredPart(TLObjectOverlay overlay, TLStructuredTypePart part) {
		if (_displayed.test(overlay, part)) {
			return part;
		}
		TLStructuredTypePart result = null;
		int depth = 0;
		for (TLStructuredTypePart candidate : overlay.tType().getAllParts()) {
			if (!FallbackPlaceholder.isStorageAttribute(overlay.tType(), part, candidate)) {
				continue;
			}
			if (_displayed.test(overlay, candidate)) {
				return candidate;
			}
			// The other candidates are storage attributes themselves.
			int candidateDepth = StorageWithFallback.getStorageAttributes(overlay.tType(), candidate).size();
			if (candidateDepth > depth) {
				result = candidate;
				depth = candidateDepth;
			}
		}
		return result == null ? part : result;
	}

	private boolean checkParts(TLObjectOverlay overlay, TLObject stored, TLReference composition,
			Collection<? super TLObject> rejected) {
		Object value = overlay.tValue(composition);
		List<TLObject> parts = objects(value);
		List<TLObject> permitted =
			checkMembers(overlay, composition, objects(overlay.getBaseValue(composition)), parts,
				part -> StoreRights.createRefusal((TLClass) part.tType(), stored, composition),
				true);
		if (permitted == null) {
			return false;
		}
		for (TLObject part : parts) {
			TLObject object = TLFormObjectBase.editedObject(part);
			if (object.tTransient() && !permitted.contains(part)) {
				rejected.add(object);
			}
		}
		if (composition.isMultiple()) {
			overlay.tUpdate(composition, value instanceof Set<?> ? new LinkedHashSet<>(permitted) : permitted);
		} else {
			// A part that may not be deleted comes before the one replacing it.
			overlay.tUpdate(composition, permitted.isEmpty() ? null : permitted.get(0));
		}
		return true;
	}

	/**
	 * Checks the objects added to and removed from a set of objects.
	 *
	 * @param holder
	 *        The object holding the set.
	 * @param part
	 *        The attribute holding the set, {@code null} for none.
	 * @param original
	 *        The objects without any input.
	 * @param current
	 *        The objects as they are edited.
	 * @param createRefusal
	 *        Why the user may not create the given new object in the set, {@code null} if the user
	 *        may.
	 * @param deletes
	 *        Whether the save deletes an object removed from the set.
	 * @return The objects without the changes the user may not save any longer, {@code null} if there
	 *         is no such change. A change within an object is kept, and not checked. An object deleted
	 *         meanwhile is no change either: it stays as it is, and does not come back.
	 */
	List<TLObject> checkMembers(TLObject holder, TLStructuredTypePart part, List<TLObject> original,
			List<TLObject> current, Function<TLObject, ResKey> createRefusal, boolean deletes) {
		if (!TLObjectOverlay.isChange(part, existingObjects(original), existingObjects(current))) {
			return null;
		}
		Map<TLObject, TLObject> currentByObject = new HashMap<>();
		for (TLObject member : current) {
			currentByObject.put(TLFormObjectBase.editedObject(member), member);
		}
		if (part != null && isLost(holder, part, () -> isWritable(holder, part))) {
			_dropped.addValue(holder, part);
			List<TLObject> result = new ArrayList<>(original.size());
			for (TLObject member : original) {
				TLObject object = TLFormObjectBase.editedObject(member);
				TLObject present = currentByObject.get(object);
				if (present != null) {
					result.add(present);
				} else if (object.tValid()) {
					result.add(member);
				}
			}
			return result;
		}

		Set<TLObject> notCreatable = Collections.newSetFromMap(new IdentityHashMap<>());
		for (TLObject member : current) {
			TLObject object = TLFormObjectBase.editedObject(member);
			if (!object.tTransient() || !object.tValid()) {
				continue;
			}
			TLClass type = (TLClass) object.tType();
			if (isLost(holder, object, () -> createRefusal.apply(object) == null)) {
				_dropped.addCreation(type, createRefusal.apply(object));
				notCreatable.add(object);
			}
		}
		Set<TLObject> notDeletable = new HashSet<>();
		// Removed on their own, so not coming back with a container that does.
		Set<TLObject> deletable = new HashSet<>();
		if (deletes) {
			Set<TLObject> removed = new HashSet<>();
			for (TLObject member : original) {
				TLObject object = TLFormObjectBase.editedObject(member);
				if (!currentByObject.containsKey(object) && object.tValid() && !object.tTransient()) {
					removed.add(object);
				}
			}
			if (!removed.isEmpty()) {
				BufferSave buffers = _buffers.get();
				TLObject container = holder == null ? null : TLFormObjectBase.editedObject(holder);
				removed.removeIf(object -> {
					BufferSave.Place place = buffers.place(object);
					return place != null && !place.isAt(container, part);
				});
			}
			for (TLObject object : removed) {
				// A part removed together with its container is deleted with it without being checked
				// itself.
				if (isKnown(holder, object) || !isPartOf(object, removed)) {
					if (isLost(holder, object, () -> StoreRights.mayDelete(object))) {
						_dropped.addDeletion(object, StoreRights.deleteRefusal(object));
						notDeletable.add(object);
					} else {
						deletable.add(object);
					}
				}
			}
		}
		if (notCreatable.isEmpty() && notDeletable.isEmpty()) {
			return null;
		}

		List<TLObject> result = new ArrayList<>(current);
		result.removeIf(member -> isIn(TLFormObjectBase.editedObject(member), notCreatable));
		// An object comes back behind the one that originally preceded it.
		int index = 0;
		for (TLObject member : original) {
			TLObject object = TLFormObjectBase.editedObject(member);
			TLObject present = currentByObject.get(object);
			if (present != null) {
				index = result.indexOf(present) + 1;
			} else if (comesBack(object, notDeletable, deletable)) {
				result.add(index++, member);
			}
		}
		return result;
	}

	/**
	 * Whether the user was allowed to make the given input and may not save it any longer.
	 */
	private boolean isLost(TLObject holder, Object input, BooleanSupplier right) {
		Map<Object, Boolean> known = _known.get(holder);
		Boolean before = known == null ? null : known.get(input);
		if (before != null && !isRechecking()) {
			return false;
		}
		boolean granted = right.getAsBoolean();
		(isRechecking() ? _rechecked : _known).computeIfAbsent(holder, x -> new HashMap<>()).put(input,
			Boolean.valueOf(granted));
		return !granted && Boolean.TRUE.equals(before);
	}

	/**
	 * Forgets the right to create the given new object, which is recorded again with the next check: it
	 * was put into the object it is created in only now.
	 */
	void placed(TLObject newObject) {
		_known.values().forEach(known -> known.remove(newObject));
	}

	private boolean isKnown(TLObject holder, Object input) {
		Map<Object, Boolean> known = _known.get(holder);
		return known != null && known.containsKey(input);
	}

	private static boolean isWritable(TLObject object, TLStructuredTypePart part) {
		return AttributeModeTracker.isWritable(object, part);
	}

	/**
	 * Whether the innermost of the given object and its containers whose removal was checked may not
	 * be deleted.
	 */
	private static boolean comesBack(TLObject object, Set<TLObject> notDeletable, Set<TLObject> deletable) {
		if (!object.tValid()) {
			return false;
		}
		for (TLObject ancestor = object; ancestor != null; ancestor = ancestor.tContainer()) {
			TLObject checked = TLFormObjectBase.editedObject(ancestor);
			if (notDeletable.contains(checked)) {
				return true;
			}
			if (deletable.contains(checked)) {
				return false;
			}
		}
		return false;
	}

	private static boolean isIn(TLObject object, Set<TLObject> objects) {
		return objects.contains(object) || isPartOf(object, objects);
	}

	/**
	 * Whether one of the containers of the given object, at any depth, is one of the given objects.
	 */
	private static boolean isPartOf(TLObject object, Set<TLObject> containers) {
		if (containers.isEmpty() || !object.tValid()) {
			// A deleted object has no container any more.
			return false;
		}
		for (TLObject container = object.tContainer(); container != null; container = container.tContainer()) {
			if (containers.contains(TLFormObjectBase.editedObject(container))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The objects the given ones stand for, without those deleted meanwhile.
	 */
	private static List<TLObject> existingObjects(List<TLObject> members) {
		return members.stream().map(TLFormObjectBase::editedObject).filter(TLObject::tValid).toList();
	}

	private static List<TLObject> objects(Object value) {
		List<TLObject> result = new ArrayList<>();
		if (value instanceof Collection<?> collection) {
			for (Object element : collection) {
				result.add((TLObject) element);
			}
		} else if (value != null) {
			result.add((TLObject) value);
		}
		return result;
	}

}
