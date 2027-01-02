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
import com.top_logic.model.TLPrimitive;

/**
 * Computes {@link TLPrimitive#DB_SIZE_ATTR}, the size of the database column that stores the
 * values of a {@link TLPrimitive}.
 */
public class TLPrimitiveDBSizeStorage extends TypedDerivedStorage<TLPrimitive> {

	/**
	 * Creates a {@link TLPrimitiveDBSizeStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLPrimitiveDBSizeStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, TLPrimitive.class);
	}

	@Override
	protected Object getValue(TLPrimitive object) {
		return object.getDBSize();
	}

}
