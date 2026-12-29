/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.index.tools;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.query.SearchSecurity;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.util.model.ModelService;

/**
 * The {@link ModelSecurity} of a test run that reads what the given {@link SearchSecurity} reads and
 * changes nothing.
 */
public final class RunRights implements ModelSecurity {

	private final SearchSecurity _reads;

	/**
	 * Creates {@link RunRights}.
	 *
	 * @param reads
	 *        What the run may read.
	 */
	public RunRights(SearchSecurity reads) {
		_reads = reads;
	}

	/**
	 * The run discovers exactly the objects it may read.
	 */
	@Override
	public boolean canDiscover(TLObject obj) {
		return canRead(obj);
	}

	@Override
	public boolean canRead(TLObject obj) {
		return _reads.canRead(obj);
	}

	@Override
	public boolean canRead(TLObject obj, TLStructuredTypePart attribute) {
		return _reads.canRead(obj, attribute);
	}

	@Override
	public boolean canWrite(TLObject obj) {
		return false;
	}

	@Override
	public boolean canWrite(TLObject obj, TLStructuredTypePart attribute) {
		return false;
	}

	@Override
	public boolean canDelete(TLObject obj) {
		return false;
	}

	@Override
	public boolean canCreate(TLClass type, TLObject context) {
		return false;
	}

	@Override
	public boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type) {
		return false;
	}

	@Override
	public boolean canSetInitial(TLObject draft, TLStructuredTypePart attribute) {
		return false;
	}

	@Override
	public boolean canPerform(TLObject obj, BoundCommandGroup operation) {
		return false;
	}

	@Override
	public <T extends TLObject> List<T> filterReadable(Collection<T> objects) {
		return _reads.filterReadable(objects);
	}

	@Override
	public Set<TLClass> accessibleTypes(BoundCommandGroup operation) {
		return TLModelUtil.getAllGlobalClasses(ModelService.getApplicationModel());
	}

}
