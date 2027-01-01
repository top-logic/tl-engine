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
import com.top_logic.knowledge.service.Revision;

/**
 * Computes {@link Revision#REVISION_ATTR}, the commit number of a {@link Revision}.
 */
public class RevisionNumberStorage extends TypedDerivedStorage<Revision> {

	/**
	 * Creates a {@link RevisionNumberStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public RevisionNumberStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, Revision.class);
	}

	@Override
	protected Object getValue(Revision object) {
		return object.getCommitNumber();
	}

}
