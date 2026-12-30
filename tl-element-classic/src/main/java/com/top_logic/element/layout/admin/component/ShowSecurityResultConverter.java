/*
 * SPDX-FileCopyrightText: 2015 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.admin.component;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.TLID;
import com.top_logic.element.boundsec.manager.ElementAccessManager;
import com.top_logic.element.boundsec.manager.explain.RoleAssignment;
import com.top_logic.element.boundsec.manager.explain.StorageEntryResolver;
import com.top_logic.element.layout.admin.component.SecurityRow.ComplexSecurityRow;
import com.top_logic.element.layout.admin.component.SecurityRow.SimpleSecurityRow;
import com.top_logic.knowledge.security.SecurityStorage.StorageEntry;
import com.top_logic.tool.boundsec.manager.AccessManager;

/**
 * Convert the result from the security storage to a human readable object.
 * 
 * @author <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
public class ShowSecurityResultConverter {

	private final ElementAccessManager _accessManager;

	/** 
	 * Creates a {@link ShowSecurityResultConverter}.
	 */
	public ShowSecurityResultConverter() {
		_accessManager = (ElementAccessManager) AccessManager.getInstance();
	}

	/**
	 * Convert the given search result to a list of security rows to be displayed in the
	 * application.
	 * 
	 * @param    someRows    The rows to be converted, must not be <code>null</code>.
	 * @param    simpleMode    <code>true</code> when no resolving is needed (will only show IDs).
	 * @return   The list of converted security rows, never <code>null</code>.
	 */
	public List<SecurityRow> convert(List<Object[]> someRows, boolean simpleMode) {
		return simpleMode ? this.convertSimpleResult(someRows) : this.convertComplexResult(someRows);
	}

	/**
	 * Just wrap the given rows by some {@link SimpleSecurityRow}s.
	 * 
	 * @param    someRows    The rows to be converted, must not be <code>null</code>.
	 * @return   The list of converted security rows, never <code>null</code>.
	 */
	protected List<SecurityRow> convertSimpleResult(List<Object[]> someRows) {
		List<SecurityRow> theResult = new ArrayList<>(someRows.size());

		for (Object[] theEntry : someRows) {
			theResult.add(new SimpleSecurityRow(theEntry));
		}

		return theResult;
	}

	/**
	 * Convert the given rows to {@link ComplexSecurityRow}s with resolved objects.
	 *
	 * <p>
	 * A row whose group, business object or role no longer exists grants nothing and is left out.
	 * </p>
	 * 
	 * @param    someRows    The rows to be converted, must not be <code>null</code>.
	 * @return   The list of converted security rows, never <code>null</code>.
	 */
	protected List<SecurityRow> convertComplexResult(List<Object[]> someRows) {
		List<StorageEntry> entries = new ArrayList<>(someRows.size());
		for (SecurityRow row : convertSimpleResult(someRows)) {
			entries.add(new StorageEntry((TLID) row.getTarget(), (TLID) row.getBO(), (TLID) row.getRole(),
				((Short) row.getReason()).intValue()));
		}

		StorageEntryResolver resolver = new StorageEntryResolver(_accessManager, entries);
		List<SecurityRow> result = new ArrayList<>(entries.size());
		for (StorageEntry entry : entries) {
			RoleAssignment assignment = resolver.resolve(entry);
			if (assignment != null) {
				result.add(new ComplexSecurityRow(assignment, Short.valueOf((short) entry.reason())));
			}
		}
		return result;
	}

}
