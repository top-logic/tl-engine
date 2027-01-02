/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Computes {@link TLStructuredTypePart#DEFINITION_ATTR}, the part that introduces an overridden
 * type part.
 */
public class TLStructuredTypePartDefinitionStorage extends TypedDerivedStorage<TLStructuredTypePart> {

	/**
	 * Creates a {@link TLStructuredTypePartDefinitionStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLStructuredTypePartDefinitionStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, TLStructuredTypePart.class);
	}

	@Override
	protected Object getValue(TLStructuredTypePart object) {
		return object.getDefinition();
	}

}
