/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec.config;

import java.util.Collection;

import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.PersBoundComp;

/**
 * Knowledge about the views of the application that an {@link AccessImporter} uses to check and
 * complete the imported rights.
 */
public interface AccessViews {

	/**
	 * {@link AccessViews} without knowledge about any view: All rights are imported as they are.
	 */
	AccessViews UNKNOWN = new AccessViews() {
		@Override
		public Collection<BoundCommandGroup> getCommandGroups(PersBoundComp view) {
			return null;
		}

		@Override
		public void addImplicitReadRights(BoundedRole role, Collection<PersBoundComp> added) {
			// No dependencies between views known.
		}
	};

	/**
	 * The command groups for which rights can be given in the view with the given security object.
	 *
	 * @param view
	 *        The security object of the view.
	 * @return The available command groups, or <code>null</code>, if they are not known. In this
	 *         case, rights for any command group are accepted.
	 */
	Collection<BoundCommandGroup> getCommandGroups(PersBoundComp view);

	/**
	 * Adds the read rights that are implicitly needed by the existing rights of the given role.
	 *
	 * <p>
	 * Existing rights are never removed.
	 * </p>
	 *
	 * @param role
	 *        The role whose read rights are added.
	 * @param added
	 *        Collection to which the security object of each view is added, in which a read right
	 *        was added.
	 */
	void addImplicitReadRights(BoundedRole role, Collection<PersBoundComp> added);

}
