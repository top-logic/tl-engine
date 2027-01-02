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
 * Computes {@link Invitation#CREATED_BY_ATTR}, the account that created an {@link Invitation}.
 */
public class InvitationCreatedByStorage extends TypedDerivedStorage<Invitation> {

	/**
	 * Creates a {@link InvitationCreatedByStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public InvitationCreatedByStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, Invitation.class);
	}

	@Override
	protected Object getValue(Invitation object) {
		return object.calculateCreatedBy();
	}

}
