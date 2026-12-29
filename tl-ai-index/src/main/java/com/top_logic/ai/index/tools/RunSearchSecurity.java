/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.index.tools;

import java.util.Collection;
import java.util.List;

import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.search.query.SearchSecurity;

/**
 * The {@link SearchSecurity} of an agent run: the index answers what the run's {@link ModelSecurity}
 * lets the run read.
 */
public final class RunSearchSecurity implements SearchSecurity {

	private final ModelSecurity _security;

	/**
	 * Creates a {@link RunSearchSecurity}.
	 *
	 * @param security
	 *        The rights of the run.
	 */
	public RunSearchSecurity(ModelSecurity security) {
		_security = security;
	}

	@Override
	public boolean canRead(TLObject object) {
		return _security.canRead(object);
	}

	@Override
	public boolean canRead(TLObject object, TLStructuredTypePart attribute) {
		return _security.canRead(object, attribute);
	}

	@Override
	public <T extends TLObject> List<T> filterReadable(Collection<T> objects) {
		return _security.filterReadable(objects);
	}

}
