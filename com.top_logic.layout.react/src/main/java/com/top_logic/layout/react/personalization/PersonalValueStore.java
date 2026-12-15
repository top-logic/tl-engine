/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.personalization;

import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.util.TLContext;

/**
 * Storage of JSON values by key, in which a control remembers what a user did to it.
 *
 * @see #PERSONAL_CONFIGURATION
 */
public interface PersonalValueStore {

	/**
	 * {@link PersonalValueStore} keeping the values in the {@link PersonalConfiguration} of the
	 * current user.
	 *
	 * <p>
	 * Without a user context (a thread outside of a session) there is no user to remember anything
	 * for: nothing is loaded and nothing is stored.
	 * </p>
	 */
	PersonalValueStore PERSONAL_CONFIGURATION = new PersonalValueStore() {
		@Override
		public Object load(String key) {
			PersonalConfiguration pc = personalConfiguration();
			return pc == null ? null : pc.getJSONValue(key);
		}

		@Override
		public void save(String key, Object value) {
			PersonalConfiguration pc = personalConfiguration();
			if (pc != null) {
				pc.setJSONValue(key, value);
			}
		}

		private PersonalConfiguration personalConfiguration() {
			if (TLContext.getContext() == null) {
				return null;
			}
			return PersonalConfiguration.getPersonalConfiguration();
		}
	};

	/**
	 * The value stored under the given key, or {@code null} if there is none.
	 */
	Object load(String key);

	/**
	 * Stores the given value under the given key; {@code null} removes the key.
	 */
	void save(String key, Object value);

}
