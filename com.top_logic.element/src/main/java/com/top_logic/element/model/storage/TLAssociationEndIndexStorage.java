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
import com.top_logic.model.TLAssociationEnd;

/**
 * Computes {@link TLAssociationEnd#END_INDEX_ATTR}, the position of an end in its {@link
 * TLAssociationEnd#getOwner() association}.
 */
public class TLAssociationEndIndexStorage extends TypedDerivedStorage<TLAssociationEnd> {

	/**
	 * Creates a {@link TLAssociationEndIndexStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLAssociationEndIndexStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, TLAssociationEnd.class);
	}

	@Override
	protected Object getValue(TLAssociationEnd object) {
		return object.getEndIndex();
	}

}
