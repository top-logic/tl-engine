/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;

/**
 * Computes {@link ChangeSet#IS_REDO_ATTR}, whether a {@link ChangeSet} applies the undone changes
 * of another one again.
 */
public class ChangeSetRedoStorage extends TypedDerivedStorage<ChangeSet> {

	/**
	 * Creates a {@link ChangeSetRedoStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ChangeSetRedoStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, ChangeSet.class);
	}

	@Override
	protected Object getValue(ChangeSet object) {
		return object.isRedo();
	}

}
