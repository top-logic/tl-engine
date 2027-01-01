/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.contact.business;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;

/**
 * Computes {@link PersonContact#FULLNAME}, the name of a {@link PersonContact} with title and
 * first name.
 */
public class PersonContactFullNameStorage extends TypedDerivedStorage<PersonContact> {

	/**
	 * Creates a {@link PersonContactFullNameStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public PersonContactFullNameStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, PersonContact.class);
	}

	@Override
	protected Object getValue(PersonContact object) {
		return object.getFullname();
	}

}
