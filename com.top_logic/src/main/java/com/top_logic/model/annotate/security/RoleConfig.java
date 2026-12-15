/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.security;

import java.util.Collection;

import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.constraint.annotation.RegexpConstraint;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.func.GenericFunction;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * Definition of a role.
 * 
 * @see com.top_logic.base.services.InitialRolesManager.Config#getRoles()
 * @see BoundedRole
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface RoleConfig extends NamedConfigMandatory {

	/**
	 * Pattern describing a valid role name.
	 */
	String ROLE_NAME_PATTERN = "[a-zA-z][a-zA-z0-9_\\.]*";

	/** Configuration name of {@link #getDescription()}. */
	String DESCRIPTION = "description";

	/**
	 * The name of the declared role.
	 */
	@Override
	@RegexpConstraint(ROLE_NAME_PATTERN)
	@Options(fun = AllRoles.class, mapping = RoleNameOptionMapping.class)
	String getName();

	/**
	 * What the role is for and where it is held, in the languages of the application.
	 *
	 * <p>
	 * The text is given per language in the declaration of the role:
	 * </p>
	 *
	 * <pre>
	 * &lt;role name="my.app.Operator"&gt;
	 *    &lt;description&gt;
	 *       &lt;en&gt;Operates the application.&lt;/en&gt;
	 *       &lt;de&gt;Betreibt die Anwendung.&lt;/de&gt;
	 *    &lt;/description&gt;
	 * &lt;/role&gt;
	 * </pre>
	 *
	 * <p>
	 * A role created from its declaration gets this text as its
	 * {@link BoundedRole#getDescriptionKey() description}. The administration shows the description
	 * in the tooltip of the role.
	 * </p>
	 *
	 * @see com.top_logic.base.services.InitialRolesManager.Config#getRoles()
	 */
	@Name(DESCRIPTION)
	@Nullable
	ResKey getDescription();

	/**
	 * {@link GenericFunction} retrieving all {@link BoundedRole}s.
	 */
	class AllRoles extends Function0<Collection<BoundedRole>> {

		@Override
		public Collection<BoundedRole> apply() {
			return BoundedRole.getAll();
		}

	}

	/**
	 * {@link OptionMapping} allowing to store {@link BoundRole}s identified by their
	 * {@link BoundedRole#getName() name}.
	 */
	class RoleNameOptionMapping implements OptionMapping {
		@Override
		public Object toSelection(Object option) {
			if (option == null) {
				return null;
			}
			return ((BoundRole) option).getName();
		}
	}

}
