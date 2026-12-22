/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.copy;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.provider.DefaultProvider;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

abstract class CopyOperationImpl extends CopyOperation implements CopyFilter, CopyConstructor {

	final TLFactory _factory = ModelService.getInstance().getFactory();

	private TLReference _contextRef;

	private TLObject _context;

	CopyFilter _filter = this;

	private CopyConstructor _constructor = this;

	private Boolean _transientCopy;

	private Boolean _useSecurity;

	private Function<? super TLObject, ? extends TLObject> _valueSource = Function.identity();

	private boolean _skipTransactionDefaults;

	/**
	 * Whether a part of a copy has a default computed in the creating transaction, indexed by the
	 * part of the copy's type.
	 */
	private final Map<TLStructuredTypePart, Boolean> _computedInTransaction = new HashMap<>();

	@Override
	public CopyOperationImpl setFilter(CopyFilter filter) {
		_filter = filter;
		return this;
	}

	@Override
	public CopyOperationImpl setTransient(Boolean transientCopy) {
		_transientCopy = transientCopy;
		return this;
	}

	@Override
	public CopyOperation withSecurity(Boolean useSecurity) {
		_useSecurity = useSecurity;
		return this;
	}

	@Override
	public CopyOperation setValueSource(Function<? super TLObject, ? extends TLObject> valueSource) {
		_valueSource = valueSource == null ? Function.identity() : valueSource;
		return this;
	}

	/**
	 * The object the values of the given original are read from, see
	 * {@link #setValueSource(Function)}.
	 */
	protected final TLObject valueSource(TLObject orig) {
		return _valueSource.apply(orig);
	}

	@Override
	public CopyOperation skipTransactionDefaults(boolean skip) {
		_skipTransactionDefaults = skip;
		return this;
	}

	/**
	 * Whether the given part is copied to the given copy.
	 *
	 * <p>
	 * A part is not copied, if the copy keeps the default computed in its creating transaction,
	 * see {@link #skipTransactionDefaults(boolean)}.
	 * </p>
	 *
	 * @param copy
	 *        The copy that defines the given part.
	 * @param part
	 *        The part of the original's type.
	 */
	final boolean isCopied(TLObject copy, TLStructuredTypePart part) {
		if (!_skipTransactionDefaults || copy.tTransient()) {
			return true;
		}
		TLStructuredTypePart targetPart = resolve(copy, part);
		return !_computedInTransaction.computeIfAbsent(targetPart, CopyOperationImpl::isComputedInTransaction);
	}

	private static boolean isComputedInTransaction(TLStructuredTypePart part) {
		DefaultProvider defaultProvider = DisplayAnnotations.getDefaultProvider(part);
		return defaultProvider != null && defaultProvider.isComputedInTransaction();
	}

	/**
	 * Whether read access to copied attributes is checked (see {@link #withSecurity(Boolean)}).
	 */
	protected final boolean useSecurity() {
		return Boolean.TRUE.equals(_useSecurity);
	}

	/**
	 * Reads the value of the given part from the original, applying a read-access check when
	 * {@link #useSecurity() security is enabled}. The value is read from the
	 * {@link #valueSource(TLObject) object the values of the original come from}.
	 *
	 * <p>
	 * This mirrors a TL-Script attribute read ({@code $orig.get(part)}): if the current user must
	 * not read the part on the original, the empty value
	 * ({@link TLModelUtil#getEmptyValue(TLStructuredTypePart)}) is returned, exactly as {@code get}
	 * would. This keeps {@code copy()} a pure
	 * shortcut for {@code new(...).set(part, $orig.get(part))...}.
	 * </p>
	 */
	protected final Object readValue(TLObject orig, TLStructuredTypePart part) {
		TLObject source = valueSource(orig);
		if (useSecurity() && !ModelAccessRights.getInstance().isReadAllowed(source, part)) {
			return TLModelUtil.getEmptyValue(part);
		}
		return source.tValue(part);
	}

	@Override
	public CopyOperation setConstructor(CopyConstructor constructor) {
		_constructor = constructor;
		return this;
	}

	public final TLObject getContext() {
		return _context;
	}

	@Override
	public TLObject setContext(TLObject object, TLReference contextRef) {
		setContextRef(contextRef);

		TLObject before = _context;
		_context = object;
		return before;
	}

	private TLReference getContextRef() {
		return _contextRef;
	}

	private void setContextRef(TLReference contextRef) {
		_contextRef = contextRef;
	}

	protected abstract Set<Entry<TLObject, TLObject>> localCopies();

	@Override
	public Object copyReference(TLObject orig) {
		return createCopy(orig);
	}

	@Override
	public boolean accept(TLStructuredTypePart part, Object value, TLObject context) {
		return true;
	}

	private Object createCopy(TLObject orig) {
		TLObject existing = resolveCopy(orig);
		if (existing != null) {
			return existing;
		}

		TLReference contextRef = getContextRef();
		TLObject context = getContext();
		TLObject copy = _constructor.allocate(orig, contextRef, context);
		if (copy == null && _constructor != this) {
			// Note: Returning null from a constructor function means to invoke the default
			// constructor. Suppressing a copy must be done in a filter expression.
			copy = allocate(orig, contextRef, context);
		}
		enterCopy(orig, copy);
		return copy;
	}

	@Override
	public TLObject allocate(TLObject orig, TLReference reference, TLObject context) {
		TLStructuredType type = orig.tType();
		if (type.getModelKind() != ModelKind.CLASS) {
			// Not an object, no copy.
			return orig;
		}

		TLStructuredType currentType = WrapperHistoryUtils.getCurrent(type);
		if (currentType == null) {
			// Type does no longer exist, keep historic reference.
			return orig;
		}

		TLClass classType = (TLClass) currentType;
		boolean copyTransient = _transientCopy == null ? orig.tTransient() : _transientCopy;
		if (copyTransient) {
			return TransientObjectFactory.INSTANCE.createObject(classType, context);
		} else {
			if (useSecurity()
					&& !ModelAccessRights.getInstance().isAllowedCreate(TLContext.currentUser(), classType, context)) {
				// Mirror new(type): allocating a copy requires the CREATE permission on the copied
				// type. Persisting a transient object is the creation of that object, not a copy of
				// it, so it is refused with the create wording.
				ResKey1 message = orig.tTransient() ? I18NConstants.ERROR_PERSIST_PERMISSION_DENIED__TYPE
					: I18NConstants.ERROR_CREATE_PERMISSION_DENIED__TYPE;
				throw new TopLogicException(message.fill(classType));
			}
			return _factory.createObject(classType, context);
		}
	}

	final void copyComposite(TLObject orig, TLReference reference, TLObject copy) {
		// Note: The target object may be of another type than the source object and not
		// define all properties of the source.
		if (!defines(copy, reference)) {
			return;
		}
		if (!isCopied(copy, reference)) {
			return;
		}

		Object value = readValue(orig, reference);

		if (!_filter.accept(reference, value, orig)) {
			return;
		}

		Object valueCopy = copyValue(orig, reference, value);
		copy.tUpdate(reference, valueCopy);
	}

	private Object copyValue(TLObject orig, TLReference reference, Object value) {
		if (value instanceof Collection) {
			return copyCollection(orig, reference, (Collection<?>) value);
		} else {
			return copyPart(orig, reference, value);
		}
	}

	private Object copyCollection(TLObject orig, TLReference reference, Collection<?> collection) {
		Collection<Object> result = allocateCopy(collection);
		for (Object element : collection) {
			if (isDeleted(element)) {
				continue;
			}
			result.add(copyPart(orig, reference, element));
		}
		return result;
	}

	/**
	 * The copy of the given part of a composition.
	 *
	 * <p>
	 * A model object is copied. A value that is no model object - an image a gallery has not stored
	 * yet, for instance - is passed on as it is: the storage of the composition makes of it what it
	 * stores.
	 * </p>
	 *
	 * @return {@code null} for a part that is deleted.
	 */
	private Object copyPart(TLObject orig, TLReference reference, Object value) {
		if (isDeleted(value)) {
			return null;
		}
		if (!(value instanceof TLObject part)) {
			return value;
		}
		return copyObject(orig, reference, part);
	}

	private Object copyObject(TLObject orig, TLReference reference, TLObject value) {
		TLReference refBefore = getContextRef();
		TLObject before = setContext(orig, reference);
		try {
			return createCopy(value);
		} finally {
			setContext(before, refBefore);
		}
	}

	/**
	 * Whether the given value is an object that does not exist any more.
	 */
	static boolean isDeleted(Object value) {
		return value instanceof TLObject object && !object.tValid();
	}

	static Collection<Object> allocateCopy(Collection<?> value) {
		if (value instanceof Set<?>) {
			return new LinkedHashSet<>();
		}
		return new ArrayList<>();
	}

	static boolean defines(TLObject object, TLStructuredTypePart part) {
		return part.getDefinition() == definition(object, part);
	}

	private static TLStructuredTypePart definition(TLObject object, TLStructuredTypePart part) {
		TLStructuredTypePart resolved = resolve(object, part);
		if (resolved == null) {
			return null;
		}
		return resolved.getDefinition();
	}

	private static TLStructuredTypePart resolve(TLObject object, TLStructuredTypePart part) {
		return object.tType().getPart(part.getName());
	}


}