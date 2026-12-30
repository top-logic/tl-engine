/*
 * SPDX-FileCopyrightText: 2015 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.admin.component;

import com.top_logic.basic.LongID;
import com.top_logic.element.boundsec.manager.explain.RoleAssignment;
import com.top_logic.util.Utils;

/**
 * Representation of a row from the security storage.
 * 
 * @author    <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
public interface SecurityRow {

	/** 
	 * Return the group (or ID of the group).
	 * 
	 * @return    The requested group.
	 */
	public Object getTarget();

	/** 
	 * Return the business object (or ID of the business object).
	 * 
	 * @return    The requested business object.
	 */
	public Object getBO();

	/** 
	 * Return the affected role (or ID of the role).
	 * 
	 * @return    The requested role.
	 */
	public Object getRole();

	/** 
	 * Return the role provider (or ID of the role provider).
	 * 
	 * @return    The requested role provider.
	 */
	public Object getReason();

	/**
	 * Simple implementation of the interface which is just string based.
	 * 
	 * @author <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
	 */
	public class SimpleSecurityRow implements SecurityRow {

		// Attributes

		/** The represented row. */
		private Object[] row;

		// Constructors

		/**
		 * Creates a {@link SimpleSecurityRow}.
		 */
		public SimpleSecurityRow(Object[] aRow) {
			this.row = aRow;
			for (int i = 0; i < 3; i++) {
				row[i] = LongID.valueOf(Utils.getlongValue(row[i]));
			}
		}

		// Implementation of interface SecurityRow

		@Override
		public Object getTarget() {
			return this.row[0];
		}

		@Override
		public Object getBO() {
			return this.row[1];
		}

		@Override
		public Object getRole() {
			return this.row[2];
		}

		@Override
		public Object getReason() {
			return this.row[3];
		}
	}

	/**
	 * Security row which provides real business objects.
	 * 
	 * @author <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
	 */
	public class ComplexSecurityRow implements SecurityRow {

		private final RoleAssignment _assignment;

		private final Short _reason;

		/**
		 * Creates a {@link ComplexSecurityRow}.
		 *
		 * @param assignment
		 *        The resolved row.
		 * @param reason
		 *        The reason of the row in the security storage.
		 */
		public ComplexSecurityRow(RoleAssignment assignment, Short reason) {
			_assignment = assignment;
			_reason = reason;
		}

		@Override
		public Object getTarget() {
			return _assignment.group();
		}

		@Override
		public Object getBO() {
			return _assignment.object();
		}

		@Override
		public Object getRole() {
			return _assignment.role();
		}

		@Override
		public Object getReason() {
			return _assignment.rule() != null ? _assignment.rule() : _reason;
		}

	}
}
