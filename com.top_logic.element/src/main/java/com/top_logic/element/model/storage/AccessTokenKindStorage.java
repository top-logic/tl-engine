/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.accesstoken.AccessTokenImpl;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;

/**
 * Computes {@link AccessTokenImpl#CONNECTION_KIND_ATTR}, how an access token connects a client.
 */
public class AccessTokenKindStorage extends TypedDerivedStorage<AccessTokenImpl> {

	/**
	 * Creates a {@link AccessTokenKindStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AccessTokenKindStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, AccessTokenImpl.class);
	}

	@Override
	protected Object getValue(AccessTokenImpl object) {
		return object.connectionKind();
	}

}
