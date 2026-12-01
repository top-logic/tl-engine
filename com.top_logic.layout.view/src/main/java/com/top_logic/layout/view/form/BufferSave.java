/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.copy.I18NConstants;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.provider.DefaultProvider;
import com.top_logic.model.search.expr.Update;
import com.top_logic.model.security.DeleteRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Stores the editing buffers of a root {@link EditLevel}.
 *
 * <p>
 * Starting at the buffers to store, the store follows the compositions the buffers hold values
 * for, and the new (transient) objects in their other references, and nothing else: an overlay
 * writes the attributes whose values it changed into its base object, a new object is created once
 * as persistent object with its values, and a part taken out of a composition is deleted. An
 * object no buffer edits is neither visited nor written, so the cost is that of the touched
 * objects.
 * </p>
 *
 * <p>
 * A new object reached through a composition is created in the context of the object holding it,
 * also when it is reached first as one of the buffers to store or through another reference.
 * A new object reached only through a reference that is no composition is not part of the
 * referencing object: it is created without a context, like a root, and its own compositions and
 * references are followed in turn. An original or an overlay in a reference that is no composition
 * is not stored by this reference; an overlay is stored where it is reached through a composition.
 * </p>
 *
 * <p>
 * Every value written is resolved: an overlay stands for the object it edits, a new object for the
 * persistent object created for it.
 * </p>
 *
 * <p>
 * The current user needs the right to write each changed attribute of an existing object and the
 * right to create each new object in the context it is created in, which for an object without
 * context is the global security root; the values of a new object are not checked attribute by
 * attribute, they were entered through fields following the rights of the attributes. The user
 * also needs the right to delete each part taken out of a composition, which the store deletes. A
 * refusal of a write or a delete is reported before anything is written, a refusal of a creation
 * aborts the store; either way the enclosing transaction is to be rolled back. The store must run
 * within a transaction; the buffers themselves are left as they are.
 * </p>
 */
public class BufferSave {

	/** The overlays reached, in the order they were reached. */
	private final List<TLObjectOverlay> _overlays = new ArrayList<>();

	/** The new objects reached, in the order they were reached. */
	private final List<TLObject> _newObjects = new ArrayList<>();

	/** The persistent object created for each new object reached. */
	private final Map<TLObject, TLObject> _created = new IdentityHashMap<>();

	/** The context each new object reached through a composition is created in. */
	private final Map<TLObject, Context> _contexts = new IdentityHashMap<>();

	private final Set<TLObject> _visited = Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * The context a new object is created in.
	 *
	 * @param container
	 *        The buffer or persistent object holding the new object, {@code null} for none.
	 * @param reference
	 *        The composition holding the new object, {@code null} for none.
	 */
	private record Context(TLObject container, TLReference reference) {
		// Pure data.
	}

	/**
	 * Stores the given buffer and the buffers reachable from it through compositions, and the new
	 * objects these refer to.
	 *
	 * @param buffer
	 *        A buffer of a root level, or an original, which is stored as it is.
	 * @return The persistent object the buffer stands for.
	 */
	public static TLObject save(TLObject buffer) {
		return save(List.of(buffer)).get(0);
	}

	/**
	 * Stores the given buffers and the buffers reachable from them through compositions, and the
	 * new objects these refer to.
	 *
	 * @param buffers
	 *        Buffers of a root level, or originals, which are stored as they are.
	 * @return The persistent objects the buffers stand for, in the same order.
	 */
	public static List<TLObject> save(List<? extends TLObject> buffers) {
		return save(buffers, null, null);
	}

	/**
	 * Stores the given buffers, which a container holds in a reference, and the buffers reachable
	 * from them through compositions, and the new objects these refer to.
	 *
	 * @param buffers
	 *        Buffers of a root level, or originals, which are stored as they are.
	 * @param container
	 *        The persistent object holding the buffers, the context new objects among them are
	 *        created in; {@code null} for none.
	 * @param reference
	 *        The reference of the container holding the buffers, {@code null} for none. The value
	 *        of the reference itself is not written.
	 * @return The persistent objects the buffers stand for, in the same order.
	 */
	public static List<TLObject> save(List<? extends TLObject> buffers, TLObject container, TLReference reference) {
		return save(buffers, container, reference, List.of());
	}

	/**
	 * Stores the given buffers as {@link #save(List, TLObject, TLReference)} does, and makes the
	 * given holders refer to what was stored.
	 *
	 * <p>
	 * A holder is a buffer that is not stored here - the editing buffer of a form, which the form
	 * stores itself - but whose references hold buffers or new objects stored here: the new row of
	 * a table inserted into a composition of the form's object, say. Each such value is replaced in
	 * the holder by the persistent object it is stored as, so that storing the holder afterwards
	 * neither creates a new object a second time nor writes a buffer. Other values of the holder are
	 * left as they are.
	 * </p>
	 *
	 * @param buffers
	 *        Buffers of a root level, or originals, which are stored as they are.
	 * @param container
	 *        The persistent object holding the buffers, see
	 *        {@link #save(List, TLObject, TLReference)}.
	 * @param reference
	 *        The reference of the container holding the buffers, {@code null} for none.
	 * @param holders
	 *        Buffers not stored here whose references are to be updated.
	 * @return The persistent objects the buffers stand for, in the same order.
	 */
	public static List<TLObject> save(List<? extends TLObject> buffers, TLObject container, TLReference reference,
			Collection<? extends TLObjectOverlay> holders) {
		BufferSave save = new BufferSave();
		for (TLObject buffer : buffers) {
			save.visit(buffer, container, reference);
		}
		save.createNewObjects();
		save.checkWrite();
		save.checkDelete();
		save.write();
		List<TLObject> result = new ArrayList<>(buffers.size());
		for (TLObject buffer : buffers) {
			result.add((TLObject) save.resolve(buffer));
		}
		for (TLObjectOverlay holder : holders) {
			save.updateHolder(holder);
		}
		return result;
	}

	/**
	 * Checks every change that a {@link #save(List) save} of the given buffers makes, before
	 * anything is written: {@link TLObjectOverlay#checkApply()} of each overlay that the save
	 * reaches, and the right to delete each part that the save deletes.
	 *
	 * <p>
	 * The save reaches the buffers in the compositions of the given ones: also a buffer that a
	 * confirmed dialog left in a composition of another buffer without making it one of the given
	 * buffers. An overlay over a transient object needs no right to write its attributes and takes
	 * out no stored part; its check makes sure that its references get no object the user may not
	 * discover.
	 * </p>
	 *
	 * @param buffers
	 *        The buffers to save, as given to the save.
	 * @throws TopLogicException
	 *         If the current user may not make one of the changes, see
	 *         {@link TLObjectOverlay#checkApply()}, or may not delete a part that the save deletes,
	 *         see {@link DeleteRight#checkRemovedParts(TLObject, TLStructuredTypePart, Object)}.
	 */
	static void checkApply(List<? extends TLObject> buffers) {
		BufferSave save = new BufferSave();
		for (TLObject buffer : buffers) {
			save.visit(buffer, null, null);
		}
		for (TLObjectOverlay overlay : save._overlays) {
			overlay.checkApply();
		}
		save.checkDelete();
	}

	/**
	 * Ensures that the current user may delete each part that {@link #write()} deletes: each part
	 * that a changed composition of an existing object no longer holds.
	 *
	 * <p>
	 * The save deletes such a part. A remove from a composition in TL-Script keeps the part and
	 * needs no right to delete it; the delete is a decision of the user interface.
	 * </p>
	 */
	private void checkDelete() {
		for (TLObjectOverlay overlay : _overlays) {
			TLObject target = (TLObject) storedObjects(overlay);
			if (target.tTransient()) {
				// A new object holds no stored part.
				continue;
			}
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (overlay.isModified(part)) {
					DeleteRight.checkRemovedParts(target, part, storedObjects(overlay.tValue(part)));
				}
			}
		}
	}

	/**
	 * The given value with each buffer replaced by the object it edits. Other than
	 * {@link #resolve(Object)}, this keeps a new object, which is not created yet.
	 */
	private static Object storedObjects(Object value) {
		if (value instanceof Collection<?> collection) {
			List<Object> result = new ArrayList<>(collection.size());
			for (Object element : collection) {
				result.add(storedObjects(element));
			}
			return result;
		}
		if (value instanceof TLObjectOverlay overlay) {
			return storedObjects(overlay.getBase());
		}
		return value;
	}

	/**
	 * Replaces the buffers and new objects stored here in the references of the given holder by the
	 * persistent objects they are stored as.
	 */
	private void updateHolder(TLObjectOverlay holder) {
		for (TLStructuredTypePart part : holder.getChangedParts()) {
			if (!(part instanceof TLReference)) {
				continue;
			}
			Object value = holder.tValue(part);
			Object stored = resolveStored(value);
			if (stored != value) {
				holder.tUpdate(part, stored);
			}
		}
	}

	/**
	 * The given value with each buffer and new object stored here replaced by its persistent
	 * object; the value itself where it holds none.
	 */
	private Object resolveStored(Object value) {
		if (value instanceof Collection<?> collection) {
			List<Object> result = new ArrayList<>(collection.size());
			boolean changed = false;
			for (Object element : collection) {
				Object resolved = resolveStored(element);
				changed |= resolved != element;
				result.add(resolved);
			}
			if (!changed) {
				return value;
			}
			return collection instanceof Set<?> ? new LinkedHashSet<>(result) : result;
		}
		if (value instanceof TLObjectOverlay overlay && _visited.contains(overlay)) {
			return resolve(overlay);
		}
		if (value instanceof TLObject object && _created.containsKey(object)) {
			return _created.get(object);
		}
		return value;
	}

	private BufferSave() {
		// Created by save().
	}

	/**
	 * Collects the given object, when it is a buffer, the buffers reachable from it through
	 * compositions, and the new objects in its other references.
	 *
	 * @param container
	 *        The buffer holding the object in the given composition, {@code null} for none.
	 * @param reference
	 *        The composition holding the object, {@code null} for none.
	 */
	private void visit(Object object, TLObject container, TLReference reference) {
		if (!(object instanceof TLObject buffer)) {
			return;
		}
		if (buffer instanceof TLObjectOverlay overlay) {
			if (!_visited.add(overlay)) {
				if (reference != null) {
					// The object it buffers may have been reached before through no composition.
					visit(overlay.getBase(), container, reference);
				}
				return;
			}
			// An overlay of a buffer stores into what its base is stored as.
			visit(overlay.getBase(), container, reference);
			_overlays.add(overlay);
		} else if (buffer.tTransient()) {
			if (reference != null) {
				// Reached through a composition, also after having been reached through a reference
				// or as one of the stored buffers: the composition decides the context.
				Context before = _contexts.get(buffer);
				if (before == null || before.reference() == null) {
					_contexts.put(buffer, new Context(container, reference));
				}
			} else if (container != null) {
				_contexts.putIfAbsent(buffer, new Context(container, null));
			}
			if (!_visited.add(buffer)) {
				return;
			}
			_newObjects.add(buffer);
		} else {
			// An original: nothing below it is edited.
			return;
		}
		for (TLStructuredTypePart part : EditLevel.bufferedParts(buffer)) {
			if (!(part instanceof TLReference ref)) {
				continue;
			}
			boolean composite = ref.isComposite();
			for (Object element : asCollection(buffer.tValue(part))) {
				if (composite) {
					visit(element, buffer, ref);
				} else if (isNewObject(element)) {
					// Not a part of the referencing object.
					visit(element, null, null);
				}
			}
		}
	}

	/**
	 * Whether the given value is a new object or the buffer of one, see
	 * {@link EditLevel#isNew(TLObject)}.
	 */
	private static boolean isNewObject(Object value) {
		return value instanceof TLObject object && EditLevel.isNew(object);
	}

	/**
	 * Creates the persistent objects of all new objects reached.
	 */
	private void createNewObjects() {
		for (TLObject newObject : _newObjects) {
			created(newObject);
		}
	}

	/**
	 * The persistent object of the given new object, created in the context it was reached in when
	 * not created before.
	 */
	private TLObject created(TLObject newObject) {
		TLObject result = _created.get(newObject);
		if (result == null) {
			Context context = _contexts.get(newObject);
			result = context == null
				? create(newObject, null, null)
				: create(newObject, stored(context.container()), context.reference());
			_created.put(newObject, result);
		}
		return result;
	}

	/**
	 * The persistent object the given buffer is stored as, created first for a new object.
	 */
	private TLObject stored(TLObject buffer) {
		if (buffer == null) {
			return null;
		}
		if (buffer instanceof TLObjectOverlay overlay) {
			return stored(overlay.getBase());
		}
		if (buffer.tTransient()) {
			return created(buffer);
		}
		return buffer;
	}

	/**
	 * Creates the persistent object of the given new object in the given context.
	 *
	 * @param context
	 *        The persistent object the new object is created in, {@code null} for none.
	 * @param reference
	 *        The composition of the context holding the new object, {@code null} for none.
	 */
	private TLObject create(TLObject newObject, TLObject context, TLReference reference) {
		TLClass type = (TLClass) newObject.tType();
		ModelAccessRights rights = ModelAccessRights.getInstance();
		Person user = TLContext.currentUser();
		boolean allowed = reference == null
			? rights.isAllowedCreate(user, type, context)
			: rights.isAllowedCreate(user, context, reference, type);
		if (!allowed) {
			throw new TopLogicException(I18NConstants.ERROR_PERSIST_PERMISSION_DENIED__TYPE.fill(type));
		}
		return DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type, context);
	}

	/**
	 * Ensures that the current user may write every attribute an overlay modifies.
	 */
	private void checkWrite() {
		for (TLObjectOverlay overlay : _overlays) {
			TLObject target = (TLObject) resolve(overlay);
			if (_created.containsValue(target)) {
				// The values of a new object are not checked attribute by attribute.
				continue;
			}
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (overlay.isModified(part)) {
					Update.checkWritePermission(target, part);
				}
			}
		}
	}

	/**
	 * Writes the values of all collected buffers and deletes the parts taken out of compositions.
	 */
	private void write() {
		for (TLObject newObject : _newObjects) {
			TLObject target = _created.get(newObject);
			for (TLStructuredTypePart part : EditLevel.bufferedParts(newObject)) {
				if (isComputedInTransaction(part)) {
					// The persistent object keeps the default computed when it was created.
					continue;
				}
				Object value = resolve(newObject.tValue(part));
				if (!Objects.equals(target.tValue(part), value)) {
					target.tUpdate(part, value);
				}
			}
		}
		// Overlays of new objects write their changes over the values of the new objects.
		List<TLObject> removed = new ArrayList<>();
		for (TLObjectOverlay overlay : _overlays) {
			TLObject target = (TLObject) resolve(overlay);
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (!overlay.isModified(part)) {
					continue;
				}
				Object value = resolve(overlay.tValue(part));
				if (part instanceof TLReference reference && reference.isComposite()) {
					collectRemoved(target.tValue(part), value, removed);
				}
				target.tUpdate(part, value);
			}
		}
		for (TLObject part : removed) {
			if (part.tValid()) {
				part.tDelete();
			}
		}
	}

	/**
	 * Collects the parts of the old value of a composition that the new value does not hold.
	 */
	private static void collectRemoved(Object oldValue, Object newValue, List<TLObject> removed) {
		Set<Object> kept = Collections.newSetFromMap(new IdentityHashMap<>());
		kept.addAll(asCollection(newValue));
		for (Object part : asCollection(oldValue)) {
			if (part instanceof TLObject object && !kept.contains(object)) {
				removed.add(object);
			}
		}
	}

	private static Collection<?> asCollection(Object value) {
		if (value instanceof Collection<?> collection) {
			return collection;
		}
		return value == null ? List.of() : List.of(value);
	}

	/**
	 * The given value with each buffer replaced by the persistent object it stands for.
	 */
	private Object resolve(Object value) {
		if (value instanceof Collection<?> collection) {
			List<Object> result = new ArrayList<>(collection.size());
			for (Object element : collection) {
				result.add(resolve(element));
			}
			return collection instanceof Set<?> ? new LinkedHashSet<>(result) : result;
		}
		if (value instanceof TLObjectOverlay overlay) {
			return resolve(overlay.getBase());
		}
		if (value instanceof TLObject object && object.tTransient()) {
			TLObject created = _created.get(object);
			if (created == null) {
				throw new IllegalStateException(
					"Reference to a new object not reached from the stored buffers: " + object);
			}
			return created;
		}
		return value;
	}

	private static boolean isComputedInTransaction(TLStructuredTypePart part) {
		DefaultProvider provider = DisplayAnnotations.getDefaultProvider(part);
		return provider != null && provider.isComputedInTransaction();
	}

}
