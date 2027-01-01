/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;

/**
 * {@link AbstractDerivedStorage} that passes on the value a referenced object has for the attribute
 * of the same name.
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

		/**
		 * Name of the single-valued reference to the object that has the value.
		 *
		 * <p>
		 * The attribute is empty, if the reference is.
		 * </p>
		 */
		@Name(REFERENCE)
		@Mandatory
		String getReference();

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
		TLObject target = (TLObject) object.tValueByName(getConfig().getReference());
		return target == null ? null : target.tValueByName(attribute.getName());
	}

}
