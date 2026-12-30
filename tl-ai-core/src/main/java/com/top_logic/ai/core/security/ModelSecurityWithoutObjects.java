/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.tool.boundsec.BoundCommandGroup;

/**
 * The rights of another {@link ModelSecurity} without any right on some objects.
 *
 * @param base
 *        Decides for all other objects.
 * @param withheld
 *        The objects without any right.
 *
 * @see ModelSecurity#withoutObjects(ModelSecurity, Set)
 */
record ModelSecurityWithoutObjects(ModelSecurity base, Set<TLObject> withheld) implements ModelSecurity {

	@Override
	public boolean canDiscover(TLObject obj) {
		return !withheld.contains(obj) && base.canDiscover(obj);
	}

	@Override
	public boolean canRead(TLObject obj) {
		return !withheld.contains(obj) && base.canRead(obj);
	}

	@Override
	public boolean canRead(TLObject obj, TLStructuredTypePart attribute) {
		return !withheld.contains(obj) && base.canRead(obj, attribute);
	}

	@Override
	public boolean canWrite(TLObject obj) {
		return !withheld.contains(obj) && base.canWrite(obj);
	}

	@Override
	public boolean canWrite(TLObject obj, TLStructuredTypePart attribute) {
		return !withheld.contains(obj) && base.canWrite(obj, attribute);
	}

	@Override
	public boolean canDelete(TLObject obj) {
		return !withheld.contains(obj) && base.canDelete(obj);
	}

	@Override
	public boolean canCreate(TLClass type, TLObject context) {
		return !withheld.contains(context) && base.canCreate(type, context);
	}

	@Override
	public boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type) {
		return !withheld.contains(parent) && base.canCreate(parent, compositionAttribute, type);
	}

	@Override
	public boolean canSetInitial(TLObject draft, TLStructuredTypePart attribute) {
		return !withheld.contains(draft) && base.canSetInitial(draft, attribute);
	}

	@Override
	public boolean canPerform(TLObject obj, BoundCommandGroup operation) {
		return !withheld.contains(obj) && base.canPerform(obj, operation);
	}

	@Override
	public <T extends TLObject> List<T> filterReadable(Collection<T> objects) {
		return base.filterReadable(objects).stream().filter(object -> !withheld.contains(object)).toList();
	}

	@Override
	public Set<TLClass> accessibleTypes(BoundCommandGroup operation) {
		return base.accessibleTypes(operation);
	}

}
