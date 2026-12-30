/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.AfterCommitAction;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.provider.DefaultProvider;
import com.top_logic.model.search.expr.Update;
import com.top_logic.model.security.DeleteRight;
import com.top_logic.tool.execution.service.CommandApprovalService;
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
 * also needs the right to delete each part taken out of a composition, which the store deletes.
 * Creating and deleting also needs the approval of the {@link CommandApprovalService}, see
 * {@link StoreRights}: a creation on the container of the new object, unless the container is
 * created by the same save, and a deletion on the deleted part. Changing an existing object needs
 * the approval of the write on the object, which {@link #checkApply(List)} asks for in the state
 * the object has before the save. {@link #save(List)} asks for it itself. A save whose parts
 * {@link #store(List, TLObject, TLReference) store} one after the other calls it for all of them
 * before the first one stores: later, a rule would see what the save has written. A refusal of a
 * write or a delete is reported before anything is written, a refusal of a creation aborts the
 * store; either way the enclosing transaction is to be rolled back. The store must run within a
 * transaction.
 * </p>
 *
 * <p>
 * The store leaves every buffer as it is: a buffer keeps its values and a new object stays the new
 * (transient) object, so that the editing state is still the one the user entered when the
 * transaction is rolled back or its commit fails, and a later store writes it again. Whoever holds
 * the buffers cleans them up after the outermost transaction is committed, see
 * {@link CommitActions#afterCommit(AfterCommitAction)}.
 * </p>
 *
 * <p>
 * An instance stands for one save: it remembers the buffers it stored and the persistent object
 * it created for each new object. All parts of a save that store their buffers one after the other
 * - a form and the tables editing the rows of its object - {@link #store(List, TLObject, TLReference)
 * store} through the same instance, so that a buffer is written once and a new object reached by
 * several of them is created once and written everywhere as the same persistent object.
 * </p>
 *
 * <p>
 * Before the first of them stores, each part {@link #add(List, TLObject, TLReference) announces}
 * its buffers. The save thereby knows the composition holding a new object when it creates the
 * object, whichever part reaches it first: a new row of a table that a reference of another buffer
 * points to is created as part of its container, also when the buffer with the reference is stored
 * before the table. A composition announced for a new object that was already created without one
 * is refused.
 * </p>
 */
public class BufferSave {

	/** The persistent object created for each new object reached. */
	private final Map<TLObject, TLObject> _created = new IdentityHashMap<>();

	/** The context each new object reached through a composition is created in. */
	private final Map<TLObject, Context> _contexts = new IdentityHashMap<>();

	/** The overlays and new objects whose values this save has written. */
	private final Set<TLObject> _written = Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * Whether {@link #store(List, TLObject, TLReference)} asks for the approval to modify the changed
	 * objects: only where it is the whole save, so that nothing was written before.
	 */
	private boolean _checksApproval;

	/**
	 * The buffers reached from the buffers of one call.
	 */
	private static final class Reach {

		/** The overlays reached, in the order they were reached. */
		final List<TLObjectOverlay> _overlays = new ArrayList<>();

		/** The new objects reached, in the order they were reached. */
		final List<TLObject> _newObjects = new ArrayList<>();

		final Set<TLObject> _visited = Collections.newSetFromMap(new IdentityHashMap<>());

		Reach() {
			// Nothing reached yet.
		}
	}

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
		BufferSave save = new BufferSave();
		save._checksApproval = true;
		return save.store(buffers, container, reference);
	}

	/**
	 * Creates a {@link BufferSave} for one save, whose parts store their buffers through
	 * {@link #store(List, TLObject, TLReference)}.
	 */
	public BufferSave() {
		// Nothing stored yet.
	}

	/**
	 * Stores the given buffer as part of this save, see {@link #store(List, TLObject, TLReference)}.
	 *
	 * @param buffer
	 *        A buffer of a root level, or an original, which is stored as it is.
	 * @return The persistent object the buffer stands for.
	 */
	public TLObject store(TLObject buffer) {
		return store(List.of(buffer), null, null).get(0);
	}

	/**
	 * Announces buffers that a later {@link #store(List, TLObject, TLReference)} of this save
	 * stores, without storing anything.
	 *
	 * <p>
	 * The save learns the composition holding each new object reachable from the buffers. All parts
	 * of a save announce their buffers before the first of them stores, so that a new object is
	 * created as part of its container, whichever part reaches it first.
	 * </p>
	 *
	 * @param buffers
	 *        Buffers of a root level, or originals.
	 * @param container
	 *        The persistent object holding the buffers, the context new objects among them are
	 *        created in; {@code null} for none.
	 * @param reference
	 *        The reference of the container holding the buffers, {@code null} for none.
	 * @throws IllegalStateException
	 *         If a new object held in a composition was already created without one.
	 */
	public void add(List<? extends TLObject> buffers, TLObject container, TLReference reference) {
		reach(buffers, container, reference);
	}

	/**
	 * Stores the given buffers as part of this save, and the buffers reachable from them through
	 * compositions, and the new objects these refer to.
	 *
	 * <p>
	 * What an earlier call stored is not written again: a buffer stored before is skipped, and a
	 * new object created before is written as the persistent object created for it then.
	 * </p>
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
	 * @throws IllegalStateException
	 *         If a new object held in a composition was already created without one, see
	 *         {@link #add(List, TLObject, TLReference)}.
	 */
	public List<TLObject> store(List<? extends TLObject> buffers, TLObject container, TLReference reference) {
		Reach reach = reach(buffers, container, reference);
		reach._overlays.removeAll(_written);
		reach._newObjects.removeAll(_written);
		for (TLObject newObject : reach._newObjects) {
			created(newObject);
		}
		checkWrite(reach);
		checkDelete(reach);
		write(reach);
		_written.addAll(reach._overlays);
		_written.addAll(reach._newObjects);
		List<TLObject> result = new ArrayList<>(buffers.size());
		for (TLObject buffer : buffers) {
			result.add((TLObject) resolve(buffer));
		}
		return result;
	}

	/**
	 * Makes the following calls write all buffers again, as the persistent objects created for
	 * them so far.
	 *
	 * <p>
	 * A save that stores its buffers once more within the same transaction - after the user changed
	 * them further - calls this before, so that the new objects stored before are not created a
	 * second time.
	 * </p>
	 */
	void storeAgain() {
		_written.clear();
	}

	/**
	 * The new objects a {@link #save(List) save} of the given buffers reaches, and would create.
	 *
	 * @param buffers
	 *        Buffers of a root level, or originals.
	 * @return The new objects themselves, not their buffers, compared by identity.
	 */
	static Set<TLObject> newObjects(List<? extends TLObject> buffers) {
		Set<TLObject> result = Collections.newSetFromMap(new IdentityHashMap<>());
		result.addAll(new BufferSave().reach(buffers, null, null)._newObjects);
		return result;
	}

	/**
	 * The new objects among the given buffers and in their compositions, at any depth: unlike
	 * {@link #newObjects(List)}, without the ones the buffers only refer to.
	 *
	 * @param buffers
	 *        Buffers of a root level, or originals.
	 * @return The new objects themselves, not their buffers, compared by identity.
	 */
	static Set<TLObject> newParts(List<? extends TLObject> buffers) {
		Set<TLObject> visited = Collections.newSetFromMap(new IdentityHashMap<>());
		Deque<TLObject> pending = new ArrayDeque<>(buffers);
		while (!pending.isEmpty()) {
			TLObject buffer = pending.pop();
			boolean overlay = buffer instanceof TLObjectOverlay;
			if (!(overlay || buffer.tTransient()) || !visited.add(buffer)) {
				continue;
			}
			if (overlay) {
				pending.push(((TLObjectOverlay) buffer).getBase());
			}
			for (TLStructuredTypePart part : EditLevel.bufferedParts(buffer)) {
				if (part instanceof TLReference reference && reference.isComposite()) {
					for (Object element : asCollection(buffer.tValue(part))) {
						if (element instanceof TLObject held) {
							pending.push(held);
						}
					}
				}
			}
		}
		visited.removeIf(object -> object instanceof TLObjectOverlay);
		return visited;
	}

	/**
	 * Makes a new object that this save does not store, and its parts, refer to the persistent objects
	 * created by this save in place of the new objects they stand for.
	 *
	 * @param newObject
	 *        The new object, which holds its values itself.
	 * @return Gives the objects their values back, for a transaction that is not committed.
	 */
	Runnable referToCreated(TLObject newObject) {
		List<Runnable> undo = new ArrayList<>();
		if (!_created.isEmpty()) {
			for (TLObject holder : newParts(List.of(newObject))) {
				for (TLStructuredTypePart part : EditLevel.bufferedParts(holder)) {
					if (!(part instanceof TLReference)) {
						continue;
					}
					Object value = holder.tValue(part);
					Object replaced = replaceCreated(value);
					if (replaced != value) {
						holder.tUpdate(part, replaced);
						undo.add(() -> holder.tUpdate(part, value));
					}
				}
			}
		}
		return () -> undo.forEach(Runnable::run);
	}

	/**
	 * The given value with the persistent objects created by this save in place of the new ones, the
	 * value itself if it holds none of them.
	 */
	private Object replaceCreated(Object value) {
		if (value instanceof Collection<?> collection) {
			List<Object> result = new ArrayList<>(collection.size());
			boolean replaced = false;
			for (Object element : collection) {
				Object replacement = replaceCreated(element);
				replaced |= replacement != element;
				result.add(replacement);
			}
			if (!replaced) {
				return value;
			}
			return collection instanceof Set<?> ? new LinkedHashSet<>(result) : result;
		}
		TLObject created = _created.get(value instanceof TLObjectOverlay overlay ? overlay.getBase() : value);
		return created == null ? value : created;
	}

	/**
	 * Collects the buffers reachable from the given ones, and the compositions holding the new
	 * objects among them.
	 */
	private Reach reach(List<? extends TLObject> buffers, TLObject container, TLReference reference) {
		Reach reach = new Reach();
		for (TLObject buffer : buffers) {
			visit(reach, buffer, container, reference);
		}
		return reach;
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
	 *         see {@link StoreRights#checkRemovedParts(TLObject, TLStructuredTypePart, Object)}.
	 */
	static void checkApply(List<? extends TLObject> buffers) {
		BufferSave save = new BufferSave();
		Reach reach = save.reach(buffers, null, null);
		for (TLObjectOverlay overlay : reach._overlays) {
			overlay.checkApply();
		}
		save.checkDelete(reach);
	}

	/**
	 * The overlays a {@link #save(List) save} of the given buffers reaches: the overlays among them
	 * and those in their compositions.
	 */
	static List<TLObjectOverlay> reachedOverlays(List<? extends TLObject> buffers) {
		return new BufferSave().reach(buffers, null, null)._overlays;
	}

	/**
	 * Takes the parts deleted elsewhere out of the compositions a {@link #save(List) save} of the
	 * given buffers writes, so that the save stores the other changes of the buffers.
	 *
	 * <p>
	 * A composition edited in a dialog is a value of the buffer, which holds its parts also when they
	 * do not exist any more; a deleted part cannot be written.
	 * </p>
	 *
	 * @param buffers
	 *        The buffers to save, as given to the save.
	 * @return Whether input is lost, because a deleted part was changed.
	 */
	static boolean dropDeletedParts(List<? extends TLObject> buffers) {
		Reach reach = new BufferSave().reach(buffers, null, null);
		List<TLObject> containers = new ArrayList<>(reach._overlays);
		containers.addAll(reach._newObjects);
		boolean inputLost = false;
		for (TLObject container : containers) {
			for (TLStructuredTypePart part : EditLevel.bufferedParts(container)) {
				if (!(part instanceof TLReference reference) || !reference.isComposite()) {
					continue;
				}
				Object value = container.tValue(part);
				List<Object> kept = new ArrayList<>();
				boolean deleted = false;
				for (Object element : asCollection(value)) {
					if (element instanceof TLObject object && !object.tValid()) {
						deleted = true;
						inputLost |= object instanceof TLObjectOverlay overlay && overlay.holdsInput();
					} else {
						kept.add(element);
					}
				}
				if (deleted) {
					container.tUpdate(part, !(value instanceof Collection<?>) ? null
						: value instanceof Set<?> ? new LinkedHashSet<>(kept) : kept);
				}
			}
		}
		return inputLost;
	}

	/**
	 * Ensures that the current user {@link StoreRights#mayDelete(TLObject) may delete} each part that
	 * {@link #write(Reach)} deletes: each part that a changed composition of an existing object no
	 * longer holds.
	 *
	 * <p>
	 * The save deletes such a part. A remove from a composition in TL-Script keeps the part and
	 * needs no right to delete it; the delete is a decision of the user interface.
	 * </p>
	 */
	private void checkDelete(Reach reach) {
		for (TLObjectOverlay overlay : reach._overlays) {
			TLObject target = (TLObject) storedObjects(overlay);
			if (target.tTransient()) {
				// A new object holds no stored part.
				continue;
			}
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (overlay.isModified(part)) {
					StoreRights.checkRemovedParts(target, part, storedObjects(overlay.tValue(part)));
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
	 * Collects the given object, when it is a buffer, the buffers reachable from it through
	 * compositions, and the new objects in its other references.
	 *
	 * @param container
	 *        The buffer holding the object in the given composition, {@code null} for none.
	 * @param reference
	 *        The composition holding the object, {@code null} for none.
	 */
	private void visit(Reach reach, Object object, TLObject container, TLReference reference) {
		if (!(object instanceof TLObject buffer)) {
			return;
		}
		if (buffer instanceof TLObjectOverlay overlay) {
			if (!reach._visited.add(overlay)) {
				if (reference != null) {
					// The object it buffers may have been reached before through no composition.
					visit(reach, overlay.getBase(), container, reference);
				}
				return;
			}
			// An overlay of a buffer stores into what its base is stored as.
			visit(reach, overlay.getBase(), container, reference);
			reach._overlays.add(overlay);
		} else if (buffer.tTransient()) {
			if (reference != null) {
				// Reached through a composition, also after having been reached through a reference
				// or as one of the stored buffers: the composition decides the context.
				Context before = _contexts.get(buffer);
				if (before == null || before.reference() == null) {
					if (_created.containsKey(buffer)) {
						throw new IllegalStateException("A new object held in the composition '" + reference
							+ "' was created before the composition was announced: " + buffer);
					}
					_contexts.put(buffer, new Context(container, reference));
				}
			} else if (container != null) {
				_contexts.putIfAbsent(buffer, new Context(container, null));
			}
			if (!reach._visited.add(buffer)) {
				return;
			}
			reach._newObjects.add(buffer);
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
					visit(reach, element, buffer, ref);
				} else if (isNewObject(element)) {
					// Not a part of the referencing object.
					visit(reach, element, null, null);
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
		if (_created.containsValue(context)) {
			// The state of an object that is not stored yet does not refuse the creation of its parts.
			StoreRights.checkCreateGranted(type, context, reference);
		} else {
			StoreRights.checkCreate(type, context, reference);
		}
		return DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type, context);
	}

	/**
	 * Ensures that the current user may write every attribute an overlay modifies, and that no
	 * approval rule refuses to modify its object, if the save {@link #_checksApproval asks for that}.
	 */
	private void checkWrite(Reach reach) {
		for (TLObjectOverlay overlay : reach._overlays) {
			TLObject target = (TLObject) resolve(overlay);
			if (_created.containsValue(target)) {
				// The values of a new object are not checked attribute by attribute.
				continue;
			}
			boolean modified = false;
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (overlay.isModified(part)) {
					Update.checkWritePermission(target, part);
					modified = true;
				}
			}
			if (modified && _checksApproval) {
				StoreRights.checkModification(target);
			}
		}
	}

	/**
	 * Writes the values of the collected buffers and deletes the parts taken out of compositions.
	 */
	private void write(Reach reach) {
		for (TLObject newObject : reach._newObjects) {
			TLObject target = _created.get(newObject);
			for (TLStructuredTypePart part : EditLevel.bufferedParts(newObject)) {
				if (isComputedInTransaction(part)) {
					// The persistent object keeps the default computed when it was created.
					continue;
				}
				Object value = resolve(newObject.tValue(part));
				if (TLObjectOverlay.isChange(part, value, target.tValue(part))) {
					target.tUpdate(part, value);
				}
			}
		}
		// Overlays of new objects write their changes over the values of the new objects.
		List<TLObject> removed = new ArrayList<>();
		for (TLObjectOverlay overlay : reach._overlays) {
			TLObject target = (TLObject) resolve(overlay);
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (!overlay.isModified(part)) {
					continue;
				}
				Object value = resolve(overlay.tValue(part));
				removed.addAll(DeleteRight.removedParts(target, part, value));
				target.tUpdate(part, value);
			}
		}
		for (TLObject part : removed) {
			if (part.tValid()) {
				part.tDelete();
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
