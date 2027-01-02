/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;

/**
 * Computes {@link AccessToken#CONNECTION_CREATED_ATTR}, the time an {@link AccessToken} was
 * created.
 */
public class AccessTokenCreatedStorage extends TypedDerivedStorage<AccessToken> {

	/**
	 * Creates a {@link AccessTokenCreatedStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AccessTokenCreatedStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, AccessToken.class);
	}

	@Override
	protected Object getValue(AccessToken object) {
		return object.getCreatedAt();
	}

}
