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
import com.top_logic.model.TLReference;

/**
 * Computes {@link TLReference#BACKWARDS_ATTR}, whether a {@link TLReference} navigates its
 * association against its direction.
 */
public class TLReferenceBackwardsStorage extends TypedDerivedStorage<TLReference> {

	/**
	 * Creates a {@link TLReferenceBackwardsStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLReferenceBackwardsStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, TLReference.class);
	}

	@Override
	protected Object getValue(TLReference object) {
		return object.isBackwards();
	}

}
