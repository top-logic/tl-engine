/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Base class for an {@link AbstractDerivedStorage} that computes its value with the Java API of the
 * object.
 *
 * <p>
 * The attribute is empty for an object that is not an instance of the Java type the computation
 * needs, e.g. because its type is bound to another implementation class.
 * </p>
 *
 * @param <T>
 *        The Java type of the objects a value is computed for.
 */
public abstract class TypedDerivedStorage<T> extends AbstractDerivedStorage<AbstractDerivedStorage.Config<?>> {

	private final Class<T> _objectType;

	/**
	 * Creates a {@link TypedDerivedStorage}.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 * @param objectType
	 *        The Java type of the objects a value is computed for.
	 */
	protected TypedDerivedStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config,
			Class<T> objectType) {
		super(context, config);
		_objectType = objectType;
	}

	@Override
	public final Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) {
		return _objectType.isInstance(object) ? getValue(_objectType.cast(object)) : null;
	}

	/**
	 * Computes the value of the attribute for the given object.
	 */
	protected abstract Object getValue(T object);

}
