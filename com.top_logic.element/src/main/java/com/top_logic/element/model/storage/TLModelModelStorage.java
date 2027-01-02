/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Computes {@link TLModel#MODEL_ATTR} of a {@link TLModel}: the model a {@link TLModel} belongs to
 * is itself.
 */
public class TLModelModelStorage extends AbstractDerivedStorage<AbstractDerivedStorage.Config<?>> {

	/**
	 * Creates a {@link TLModelModelStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLModelModelStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config);
	}

	@Override
	public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) {
		return object;
	}

}
