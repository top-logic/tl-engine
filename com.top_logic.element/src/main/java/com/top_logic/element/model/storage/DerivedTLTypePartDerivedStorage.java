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
import com.top_logic.model.DerivedTLTypePart;

/**
 * Computes {@link DerivedTLTypePart#DERIVED_ATTR}, whether the value of a type part is computed.
 */
public class DerivedTLTypePartDerivedStorage extends TypedDerivedStorage<DerivedTLTypePart> {

	/**
	 * Creates a {@link DerivedTLTypePartDerivedStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DerivedTLTypePartDerivedStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, DerivedTLTypePart.class);
	}

	@Override
	protected Object getValue(DerivedTLTypePart object) {
		return object.isDerived();
	}

}
