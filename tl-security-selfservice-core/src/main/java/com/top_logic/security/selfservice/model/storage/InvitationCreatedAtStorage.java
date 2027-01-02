/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;
import com.top_logic.security.selfservice.model.Invitation;

/**
 * Computes {@link Invitation#CREATED_AT_ATTR}, when an {@link Invitation} was created.
 */
public class InvitationCreatedAtStorage extends TypedDerivedStorage<Invitation> {

	/**
	 * Creates a {@link InvitationCreatedAtStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public InvitationCreatedAtStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, Invitation.class);
	}

	@Override
	protected Object getValue(Invitation object) {
		return object.calculateCreatedAt();
	}

}
