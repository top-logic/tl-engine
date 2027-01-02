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
import com.top_logic.model.TLAssociation;

/**
 * Computes {@link TLAssociation#ENDS_ATTR}, the ends of a {@link TLAssociation} in their order.
 */
public class TLAssociationEndsStorage extends TypedDerivedStorage<TLAssociation> {

	/**
	 * Creates a {@link TLAssociationEndsStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLAssociationEndsStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, TLAssociation.class);
	}

	@Override
	protected Object getValue(TLAssociation object) {
		return object.getEnds();
	}

}
