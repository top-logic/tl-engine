/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;

/**
 * {@link AbstractDerivedStorage} that passes on the value a referenced object has for an attribute.
 *
 * <p>
 * A {@link TLReference} e.g. takes its multiplicity from its {@link TLReference#getEnd() end}.
 * </p>
 */
public class DelegatingValueStorage extends AbstractDerivedStorage<DelegatingValueStorage.Config> {

	/**
	 * Configuration options for {@link DelegatingValueStorage}.
	 */
	public interface Config extends AbstractDerivedStorage.Config<DelegatingValueStorage> {

		/** Configuration name for {@link #getReference()}. */
		String REFERENCE = "reference";

		/** Configuration name for {@link #getAttribute()}. */
		String ATTRIBUTE = "attribute";

		/**
		 * Name of the reference to the object that has the value.
		 *
		 * <p>
		 * The value is empty, if the reference is. If the reference has multiple values, the
		 * result consists of the values of all referenced objects.
		 * </p>
		 */
		@Name(REFERENCE)
		@Mandatory
		String getReference();

		/**
		 * Name of the attribute of the referenced object whose value is passed on.
		 */
		@Name(ATTRIBUTE)
		@Mandatory
		String getAttribute();

	}

	/**
	 * Creates a {@link DelegatingValueStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DelegatingValueStorage(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) {
		Object target = object.tValueByName(getConfig().getReference());
		if (!(target instanceof Collection<?> targets)) {
			return valueOf(target);
		}
		Set<Object> result = new LinkedHashSet<>();
		for (Object element : targets) {
			Object value = valueOf(element);
			if (value instanceof Collection<?> values) {
				result.addAll(values);
			} else if (value != null) {
				result.add(value);
			}
		}
		return result;
	}

	private Object valueOf(Object target) {
		return target instanceof TLObject object ? object.tValueByName(getConfig().getAttribute()) : null;
	}

}
