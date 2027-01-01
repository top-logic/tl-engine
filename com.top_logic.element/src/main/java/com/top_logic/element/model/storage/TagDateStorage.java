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
import com.top_logic.element.version.intf.Tag;

/**
 * Computes {@link Tag#DATE_ATTR}, the time a {@link Tag} was created.
 */
public class TagDateStorage extends TypedDerivedStorage<Tag> {

	/**
	 * Creates a {@link TagDateStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TagDateStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, Tag.class);
	}

	@Override
	protected Object getValue(Tag object) {
		return object.getRevisionDate();
	}

}
