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
import com.top_logic.tool.boundsec.wrap.Group;

/**
 * Computes whether a {@link Group} is the one that accounts are put into when they are created.
 */
public class GroupDefaultStorage extends TypedDerivedStorage<Group> {

	/**
	 * Creates a {@link GroupDefaultStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public GroupDefaultStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, Group.class);
	}

	@Override
	protected Object getValue(Group object) {
		return object.isDefaultGroup();
	}

}
