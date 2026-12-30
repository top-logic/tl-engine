/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.col.IndexedList;
import com.top_logic.basic.col.Mappings;
import com.top_logic.basic.shared.collection.CollectionUtilShared;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOClassImpl;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.layout.component.ComponentUtil;
import com.top_logic.model.ModelKind;
import com.top_logic.model.StorageDetail;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TransientObject;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Transient {@link TLObject} implementation.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TransientTLObjectImpl extends TransientObject {

	private static final MOClass TRANSIENT = new MOClassImpl("transient");

	private final TLStructuredType _type;

	private Map<TLStructuredTypePart, Object> _values = new HashMap<>();

	private Map<TLStructuredTypePart, Set<TLObject>> _referers = new HashMap<>();

	private TLObject _context;

	/**
	 * Creates a {@link TransientTLObjectImpl}.
	 * 
	 * @param type
	 *        The type of this object.
	 * @param context
	 *        The container this object is created in, or <code>null</code>. A given context is
	 *        the {@link #tContainer() container} of this object until it is
	 *        {@link #moveTo(TLObject) moved}.
	 * 
	 * @see TransientObjectFactory
	 */
	protected TransientTLObjectImpl(TLStructuredType type, TLObject context) {
		_type = type;
		_context = context;
	}

	@Override
	public TLStructuredType tType() {
		return _type;
	}

	/**
	 * Makes the given object the {@link #tContainer() container} of this object, in place of the one
	 * it was created in.
	 *
	 * <p>
	 * This is for an edit that puts an object not stored yet into another container: from then on,
	 * this object is {@link #tValid() valid} as long as that one is. No reference is written.
	 * </p>
	 *
	 * @param container
	 *        The object holding this object from now on, must not be a part of this object.
	 */
	public void moveTo(TLObject container) {
		for (TLObject ancestor = container; ancestor != null; ancestor = ancestor.tContainer()) {
			if (ancestor.equals(this)) {
				throw new IllegalArgumentException("An object cannot be moved into itself: " + this);
			}
		}
		_context = container;
	}

	/**
	 * The container this object was created in or {@link #moveTo(TLObject) moved to}, if one was
	 * given; otherwise the object that holds
	 * this object in a {@link TLReference#isComposite() composite} reference, or <code>null</code>
	 * if there is none.
	 * 
	 * <p>
	 * If several objects hold this object in a composite reference, the first one found is
	 * returned.
	 * </p>
	 * 
	 * @see #tContainerReference()
	 */
	@Override
	public TLObject tContainer() {
		if (_context != null) {
			return _context;
		}
		Map.Entry<TLStructuredTypePart, TLObject> composition = compositeReferer();
		return composition == null ? null : composition.getValue();
	}

	/**
	 * The {@link TLReference#isComposite() composite} reference through which the
	 * {@link #tContainer() container} holds this object, or <code>null</code> if this object has
	 * no container or its container is the one it was created in or {@link #moveTo(TLObject) moved to}.
	 */
	@Override
	public TLReference tContainerReference() {
		if (_context != null) {
			return null;
		}
		Map.Entry<TLStructuredTypePart, TLObject> composition = compositeReferer();
		return composition == null ? null : (TLReference) composition.getKey();
	}

	/**
	 * The first object that holds this object in a {@link TLReference#isComposite() composite}
	 * reference, together with that reference, or <code>null</code> if there is none.
	 * 
	 * <p>
	 * An invalid referer is a container as well: this object dies with it.
	 * </p>
	 */
	private Map.Entry<TLStructuredTypePart, TLObject> compositeReferer() {
		for (Map.Entry<TLStructuredTypePart, Set<TLObject>> entry : _referers.entrySet()) {
			TLStructuredTypePart part = entry.getKey();
			if (part.getModelKind() != ModelKind.REFERENCE || !((TLReference) part).isComposite()) {
				continue;
			}
			for (TLObject referer : entry.getValue()) {
				return Map.entry(part, referer);
			}
		}
		return null;
	}

	/**
	 * A transient object is part of its {@link #tContainer() container} - the container it was
	 * created in or the object that holds it in a {@link TLReference#isComposite() composite}
	 * reference - and dies with it: it is valid while that container is valid, or while it has no
	 * container at all.
	 * 
	 * @implNote A transient container that itself was created in a container chains the check up
	 *           to the first object that has none.
	 */
	@Override
	public boolean tValid() {
		TLObject container = tContainer();
		return container == null || container.tValid();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * In a {@link TracingScope}, the read is traced and resolved through the scope's overlays.
	 * </p>
	 */
	@Override
	public Object tValue(TLStructuredTypePart part) {
		TracingScope scope = TracingScope.current();
		if (scope != null) {
			Object overlayValue = scope.read(this, part);
			if (overlayValue != TracingScope.PLAIN) {
				return overlayValue;
			}
		}
		Object directValue = directValue(part);
		if (directValue == null) {
			// Value may not be set yet.
			return TLModelUtil.getEmptyValue(part);
		}
		return directValue;
	}

	private Object directValue(TLStructuredTypePart accessPart) {
		TLStructuredTypePart resolvedPart = resolvePart(accessPart);
		if (resolvedPart == null) {
			// Do not require type check for access.
			return null;
		}
		StorageDetail storageImplementation = resolvedPart.getStorageImplementation();
		if (storageImplementation instanceof StorageWithFallback) {
			return storageImplementation.getAttributeValue(this, resolvedPart);
		}
		if (resolvedPart.isDerived()) {
			if (resolvedPart.getModelKind() == ModelKind.REFERENCE && ((TLReference) resolvedPart).isBackwards()) {
				// Find forwards reference.
				TLReference backwards = (TLReference) resolvedPart;
				TLReference forwards = backwards.getOppositeEnd().getReference();
				Set<? extends TLObject> referers = tReferers(forwards);
				if (backwards.isMultiple()) {
					return referers;
				}
				return referers.isEmpty() ? null : referers.iterator().next();
			} else {
				if (resolvedPart.getName().equals(PersistentObject.T_TYPE_ATTR)) {
					return tType();
				} else {
					return storageImplementation.getAttributeValue(this, resolvedPart);
				}
			}
		}

		TLStructuredTypePart storagePart = resolvedPart.getDefinition();
		Object storedValue = _values.get(storagePart);
		if (storedValue instanceof Collection<?> coll) {
			if (containsInvalid(coll)) {
				storedValue = removeInvalids(coll);
				_values.put(storagePart, storedValue);
			}
		} else {
			if (!ComponentUtil.isValid(storedValue)) {
				storedValue = null;
				_values.put(storagePart, storedValue);
			}
		}

		return storedValue;
	}

	private static <T> Collection<T> removeInvalids(Collection<? extends T> coll) {
		// Filter out invalid entries.
		Collection<T> copy;
		if (coll instanceof Set) {
			copy = new HashSet<>();
		} else if (coll instanceof IndexedList) {
			copy = newIndexedList();
		} else {
			copy = new ArrayList<>();
		}
		for (T entry : coll) {
			if (ComponentUtil.isValid(entry)) {
				copy.add(entry);
			}
		}
		return copy;
	}

	private static boolean containsInvalid(Collection<?> coll) {
		for (Object test : coll) {
			if (!ComponentUtil.isValid(test)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void tUpdate(TLStructuredTypePart accessPart, Object newValue) {
		TLStructuredTypePart resolvedPart = resolvePart(accessPart);
		checkExists(accessPart, resolvedPart);

		StorageDetail storageImplementation = resolvedPart.getStorageImplementation();
		if (storageImplementation instanceof StorageWithFallback) {
			// Symmetric to directValue(): An explicitly set value of a fallback attribute is not
			// stored in the fallback attribute itself but in its underlying storage attribute, from
			// where it is read again as explicit value.
			((StorageWithFallback) storageImplementation).setExplicitValue(this, resolvedPart, newValue);
			return;
		}

		checkDerived(resolvedPart);
		newValue = TLModelUtil.normalizeValue(resolvedPart, ensureMultiplicity(resolvedPart, newValue));
		Object oldValue = directUpdate(resolvedPart, newValue);
		if (resolvedPart.getModelKind() == ModelKind.REFERENCE) {
			TLReference forwards = (TLReference) resolvedPart;
			for (Object oldTarget : collection(oldValue)) {
				// Note: Non-transient objects may have been assigned to transient ones (the
				// other way around is not possible).
				if (oldTarget instanceof TransientTLObjectImpl) {
					((TransientTLObjectImpl) oldTarget).removeReferer(forwards, this);
				}
			}
			for (Object newTarget : collection(newValue)) {
				// Note: Non-transient objects may have been assigned to transient ones (the
				// other way around is not possible).
				if (newTarget instanceof TransientTLObjectImpl) {
					((TransientTLObjectImpl) newTarget).addReferer(forwards, this);
				}
			}
		}
	}

	private void addReferer(TLReference ref, TransientTLObjectImpl referer) {
		_referers.computeIfAbsent(ref.getDefinition(), x -> new HashSet<>()).add(referer);
	}

	private void removeReferer(TLReference ref, TransientTLObjectImpl referer) {
		Set<TLObject> referers = _referers.get(ref.getDefinition());
		if (referers != null) {
			referers.remove(referer);
		}
	}

	@Override
	public Set<? extends TLObject> tReferers(TLReference ref) {
		TLStructuredTypePart definition = ref.getDefinition();
		Set<TLObject> result = _referers.get(definition);
		if (result == null) {
			return Collections.emptySet();
		}

		if (containsInvalid(result)) {
			result = (Set<TLObject>) removeInvalids(result);
			_referers.put(definition, result);
		}

		return Collections.unmodifiableSet(result);
	}

	/**
	 * Converts the give value to the collection-type of this attribute.
	 * 
	 * <p>
	 * Note: A collection passed from the outside must never directly stored, since it may be
	 * modified by the caller later on.
	 * </p>
	 * 
	 * <p>
	 * Note: If the resulting value is a collection, it must be a modifiable one, since this
	 * implementation modifies the internal collections, if values are added or removed.
	 * </p>
	 *
	 * @param part
	 *        The attribute that is updated.
	 * @param newValue
	 *        The value passed to the setter of the given attribute.
	 * @return The value to actually store in this object.
	 */
	private Object ensureMultiplicity(TLStructuredTypePart part, Object newValue) {
		if (part.isMultiple()) {
			Collection<Object> result;
			if (isIndexedReference(part)) {
				// Each value is kept once, the first occurrence determines its position.
				result = newIndexedList();
				if (newValue instanceof Collection<?> values) {
					for (Object value : values) {
						if (!result.contains(value)) {
							result.add(value);
						}
					}
					return result;
				}
			} else if (part.isOrdered() || part.isBag()) {
				// A bag keeps duplicates, also when it is not ordered.
				if (newValue instanceof List<?>) {
					return new ArrayList<Object>((List<?>) newValue);
				}
				// Create mutable collection to be able to support tAdd and tRemove.
				result = new ArrayList<>();
			} else {
				if (newValue instanceof Set<?>) {
					return new HashSet<Object>((Set<?>) newValue);
				}
				// Create mutable collection to be able to support tAdd and tRemove.
				result = new HashSet<>();
			}
			if (newValue instanceof Collection<?>) {
				result.addAll((Collection<?>) newValue);
			} else if (newValue == null) {
				// Nothing to add.
			} else {
				throw new IllegalArgumentException("Multiple attribute '" + part
					+ "' expects a collection, but a single value was given: " + newValue);
			}
			return result;
		} else {
			return CollectionUtilShared.getSingleValueFrom(newValue);
		}
	}

	@Override
	public void tAdd(TLStructuredTypePart accessPart, Object value) {
		TLStructuredTypePart resolvedPart = resolvePart(accessPart);
		checkExists(accessPart, resolvedPart);
		checkDerived(resolvedPart);
		if (resolvedPart.getModelKind() == ModelKind.REFERENCE) {
			checkNonNull(value);
			Collection<Object> values = mkCollection(resolvedPart);
			if (!resolvedPart.isBag() && values.contains(value)) {
				// A reference that is not a bag holds each value at most once.
				return;
			}
			values.add(value);

			// Note: Non-transient objects may have been assigned to transient ones (the
			// other way around is not possible).
			if (value instanceof TransientTLObjectImpl) {
				TLReference forwards = (TLReference) resolvedPart;
				((TransientTLObjectImpl) value).addReferer(forwards, this);
			}
		} else {
			super.tAdd(resolvedPart, value);
		}
	}

	/**
	 * Looks up the value in the stored collection of a reference.
	 *
	 * <p>
	 * An invalid value or <code>null</code> is never contained. Other parts, derived references
	 * and references with fallback, as well as a lookup within a {@link TracingScope}, are
	 * answered from {@link #tValue(TLStructuredTypePart)}.
	 * </p>
	 */
	@Override
	public boolean tContains(TLStructuredTypePart accessPart, Object value) {
		TLStructuredTypePart resolvedPart = resolvePart(accessPart);
		if (resolvedPart == null || resolvedPart.getModelKind() != ModelKind.REFERENCE || resolvedPart.isDerived()
			|| resolvedPart.getStorageImplementation() instanceof StorageWithFallback
			|| TracingScope.current() != null) {
			return super.tContains(accessPart, value);
		}
		if (value == null || !ComponentUtil.isValid(value)) {
			return false;
		}
		return TLModelUtil.containsValue(_values.get(resolvedPart.getDefinition()), value);
	}

	@Override
	public void tRemove(TLStructuredTypePart accessPart, Object value) {
		TLStructuredTypePart resolvedPart = resolvePart(accessPart);
		checkExists(accessPart, resolvedPart);
		checkDerived(resolvedPart);
		if (resolvedPart.getModelKind() == ModelKind.REFERENCE) {
			checkNonNull(value);
			mkCollection(resolvedPart).remove(value);

			// Note: Non-transient objects may have been assigned to transient ones (the
			// other way around is not possible).
			if (value instanceof TransientTLObjectImpl) {
				TLReference forwards = (TLReference) resolvedPart;
				((TransientTLObjectImpl) value).removeReferer(forwards, this);
			}
		} else {
			super.tRemove(resolvedPart, value);
		}
	}

	private void checkNonNull(Object value) {
		if (value == null) {
			throw new IllegalArgumentException("Collection elements cannot be null.");
		}
	}

	/**
	 * The modifiable collection stored for the given reference.
	 *
	 * <p>
	 * The stored collection is accessed without removing invalid elements, which is done when the
	 * value is read through {@link #tValue(TLStructuredTypePart)}.
	 * </p>
	 */
	private Collection<Object> mkCollection(TLStructuredTypePart part) {
		Object value;
		if (part.getStorageImplementation() instanceof StorageWithFallback) {
			value = directValue(part);
		} else {
			value = _values.get(part.getDefinition());
		}
		@SuppressWarnings("unchecked")
		Collection<Object> collection = (Collection<Object>) value;
		if (collection == null) {
			collection = createCollection((TLReference) part);
			directUpdate(part, collection);
		}
		return collection;
	}

	private Object directUpdate(TLStructuredTypePart part, Object newValue) {
		return _values.put(part.getDefinition(), newValue);
	}

	private Collection<Object> createCollection(TLReference ref) {
		Collection<Object> newCollection;
		if (isIndexedReference(ref)) {
			newCollection = newIndexedList();
		} else if (ref.isOrdered() || ref.isBag()) {
			newCollection = new ArrayList<>();
		} else {
			newCollection = new HashSet<>();
		}
		return newCollection;
	}

	/**
	 * Whether the value of the given part is stored in an {@link IndexedList}.
	 *
	 * <p>
	 * This is the case for an ordered reference that is not a bag: it holds each value at most
	 * once and answers {@link Collection#contains(Object)} from the index.
	 * </p>
	 */
	private static boolean isIndexedReference(TLStructuredTypePart part) {
		return part.getModelKind() == ModelKind.REFERENCE && part.isOrdered() && !part.isBag();
	}

	/**
	 * Creates a {@link List} that indexes its elements by themselves.
	 */
	private static <T> List<T> newIndexedList() {
		return new IndexedList<>(new HashMap<>(), Mappings.identity());
	}

	private static Collection<?> collection(Object value) {
		if (value instanceof Collection<?>) {
			return (Collection<?>) value;
		} else {
			return CollectionUtilShared.singletonOrEmptyList(value);
		}
	}
	
	private static void checkDerived(TLStructuredTypePart part) {
		if (part.isDerived()) {
			throw new TopLogicException(
				I18NConstants.ERROR_CANNOT_MODIFY_DERIVED_ATTRIBUTE__ATTR.fill(TLModelUtil.qualifiedName(part)));
		}
	}

	/**
	 * Resolves the given part to this object's concrete type.
	 *
	 * <p>
	 * This is required when a part from a supertype is passed (e.g., an abstract attribute from a
	 * base class), but this object is of a subtype that provides a concrete override.
	 * </p>
	 * 
	 * <p>
	 * Note: Write methods should call
	 * {@link #checkExists(TLStructuredTypePart, TLStructuredTypePart)} with the result of this
	 * methods, while read methods should return <code>null</code>, if no attribute is found.
	 * </p>
	 * 
	 * @return The attribute visible from this type, or <code>null</code>, if the given attribute is
	 *         not part of this type.
	 */
	private TLStructuredTypePart resolvePart(TLStructuredTypePart part) {
		TLStructuredTypePart resolvedPart = tType().getPart(part.getName());
		if (resolvedPart != null && resolvedPart.getDefinition().equals(part.getDefinition())) {
			return resolvedPart;
		}
		return null;
	}

	/**
	 * Check to be called after {@link #resolvePart(TLStructuredTypePart)}
	 *
	 * @param accessPart
	 *        The original part, with which the method was called.
	 * @param resolvedPart
	 *        The result of the resolution.
	 */
	private void checkExists(TLStructuredTypePart accessPart, TLStructuredTypePart resolvedPart) {
		if (resolvedPart == null) {
			throw new TopLogicException(
				I18NConstants.ERROR_HAS_NO_PART__TYPE_PART.fill(TLModelUtil.qualifiedName(tType()),
					TLModelUtil.qualifiedName(accessPart)));
		}
	}

	@Override
	public Object tValueByName(String partName) {
		return tValue(tType().getPartOrFail(partName));
	}

	@Override
	public Revision tRevision() {
		return Revision.CURRENT;
	}

	@Override
	public MOStructure tTable() {
		return TRANSIENT;
	}

	/**
	 * {@link IllegalArgumentException} to throw when for a {@link TLStructuredTypePart#isMultiple()
	 * multiple} neither a {@link Collection} nor <code>null</code> is given.
	 */
	public static IllegalArgumentException errorNoCollection() {
		return new IllegalArgumentException("Value must be a collection.");
	}

}
