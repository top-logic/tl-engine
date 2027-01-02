/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Computes {@link TLClassifier#TYPE_ATTR}: the type of a {@link TLClassifier} is the enumeration
 * {@link TLClassifier#getOwner() owning} it.
 */
public class TLClassifierTypeStorage extends AbstractDerivedStorage<AbstractDerivedStorage.Config<?>> {

	/**
	 * Creates a {@link TLClassifierTypeStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLClassifierTypeStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config);
	}

	@Override
	public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) {
		return object.tValueByName(TLClassifier.OWNER_ATTR);
	}

}
