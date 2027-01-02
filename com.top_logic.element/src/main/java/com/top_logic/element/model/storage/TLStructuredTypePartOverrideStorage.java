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
 * Computes {@link TLStructuredTypePart#OVERRIDE_ATTR}, whether a type part overrides a part of a
 * generalization.
 */
public class TLStructuredTypePartOverrideStorage extends TypedDerivedStorage<TLStructuredTypePart> {

	/**
	 * Creates a {@link TLStructuredTypePartOverrideStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLStructuredTypePartOverrideStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, TLStructuredTypePart.class);
	}

	@Override
	protected Object getValue(TLStructuredTypePart object) {
		return object.isOverride();
	}

}
