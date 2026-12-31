/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.security;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.tool.boundsec.BoundCommandGroup;

/**
 * On which of the stored objects of a type a person may perform an operation.
 *
 * <p>
 * The scope is known without looking at the single objects. It is only {@link #ALL} or {@link #NONE},
 * if the decision is provably the same for every object of the type, and {@link #DIFFERS} in doubt.
 * </p>
 *
 * @see ModelAccessRights#getAccessScope(Person, TLClass, BoundCommandGroup, ReferenceContext)
 */
public enum AccessScope {

	/** The operation is allowed on every object of the type. */
	ALL,

	/** The operation is allowed on no object of the type. */
	NONE,

	/**
	 * The decision may differ from object to object, or it is not known in advance. Each object must be
	 * checked.
	 */
	DIFFERS;

	/**
	 * The scope of a decision that allows the operation, if one of two sources allows it.
	 */
	public AccessScope or(AccessScope other) {
		if (this == ALL || other == ALL) {
			return ALL;
		}
		return this == NONE && other == NONE ? NONE : DIFFERS;
	}

	/**
	 * The scope of a decision that is the same for every object.
	 */
	public static AccessScope of(boolean allowed) {
		return allowed ? ALL : NONE;
	}

}
