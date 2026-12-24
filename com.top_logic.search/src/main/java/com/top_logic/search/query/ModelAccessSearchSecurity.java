/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import java.util.Objects;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.ModelAccessRights;

/**
 * {@link SearchSecurity} of an account, decided by the {@link ModelAccessRights} of the application.
 *
 * <p>
 * The account is bound at construction, so a search checks the same reader on whatever thread it
 * runs.
 * </p>
 */
public class ModelAccessSearchSecurity implements SearchSecurity {

	private final Person _account;

	private final ModelAccessRights _rights;

	/**
	 * Creates a {@link ModelAccessSearchSecurity}.
	 *
	 * @param account
	 *        The reader; <code>null</code> reads nothing.
	 * @param rights
	 *        The rights to ask.
	 */
	public ModelAccessSearchSecurity(Person account, ModelAccessRights rights) {
		_account = account;
		_rights = Objects.requireNonNull(rights);
	}

	@Override
	public boolean canRead(TLObject object) {
		return _account != null && _rights.isReadAllowed(_account, object);
	}

	@Override
	public boolean canRead(TLObject object, TLStructuredTypePart attribute) {
		return _account != null && _rights.isReadAllowed(_account, object, attribute);
	}

}
