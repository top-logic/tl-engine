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
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Computes {@link Person#LOCALE}, the locale of a {@link Person} derived from its language and
 * country.
 */
public class PersonLocaleStorage extends TypedDerivedStorage<Person> {

	/**
	 * Creates a {@link PersonLocaleStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public PersonLocaleStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, Person.class);
	}

	@Override
	protected Object getValue(Person object) {
		return object.computeLocale();
	}

}
