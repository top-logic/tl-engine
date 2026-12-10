/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.security;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 * 
 * @see com.top_logic.layout.ResPrefix
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The value "{1}" of "{0}" names no operation: either list at least one operation, or leave
	 *     the value empty to delegate all operations.
	 */
	public static ResKey2 ERROR_NO_OPERATION_NAMES__PROPERTY_VALUE;

	/**
	 * @en A type with an access parent leaves the access of its objects to that parent, which
	 *     contradicts "{0}": either remove the access parent, or remove the mark.
	 */
	public static ResKey1 ACCESS_PARENT_EXCLUDES_OWN_DEFINITION__PROPERTY;


	/**
	 * @en Referring objects never decide "Create": nothing refers to an object being created.
	 *     Remove "Create" from the operations, the grants of the type decide it.
	 */
	public static ResKey ERROR_CREATE_FOR_REFERER;

	/**
	 * @en The access parent decides the operations {1} alone, so the grants of these operations in
	 *     "{0}" are ignored: either add "Own decision" as a candidate of "Any of", so that they
	 *     decide as well, or remove them.
	 */
	public static ResKey2 ACCESS_PARENT_IGNORES_GRANTED__PROPERTY_OPERATIONS;

	/**
	 * @en container
	 */
	public static ResKey ACCESS_PARENT_CONTAINER;

	/**
	 * @en the object itself
	 */
	public static ResKey ACCESS_PARENT_SELF;

	/**
	 * @en container (through {0}#{1})
	 */
	public static ResKey2 ACCESS_PARENT_CONTAINER_VIA__OWNER_COMPOSITION;

	/**
	 * @en target of {0}#{1}
	 */
	public static ResKey2 ACCESS_PARENT_TARGET__OWNER_REFERENCE;

	/**
	 * @en Objects referencing it via {1} of {0}
	 */
	public static ResKey2 ACCESS_PARENT_REFERER__OWNER_REFERENCE;

	/**
	 * @en One of: {0}
	 */
	public static ResKey1 ACCESS_PARENT_ANY_OF__CANDIDATES;

	/**
	 * @en {0}; {1}
	 */
	public static ResKey2 CANDIDATE_LIST__LIST_CANDIDATE;

	/**
	 * @en {0}, only for {1}
	 */
	public static ResKey2 ACCESS_PARENT_RESTRICTED__RELATION_OPERATIONS;

	/**
	 * @en {0}, only for {1}, Discover only through them
	 */
	public static ResKey2 ACCESS_PARENT_RESTRICTED_DISCOVER_IMPLIED__RELATION_OPERATIONS;

	/**
	 * @en {0}, {1}
	 */
	public static ResKey2 OPERATION_LIST__LIST_OPERATION;

	/**
	 * @en The value of "{1}" of "{0}" cannot be set to an object you may not discover.
	 */
	public static ResKey2 ERROR_TARGET_NOT_DISCOVERABLE__OBJECT_ATTRIBUTE;

	/**
	 * @en *****
	 */
	public static ResKey MASKED_VALUE;

	/**
	 * @en The user is not allowed to delete object {0}.
	 */
	public static ResKey1 DELETE_PERMISSION_DENIED__OBJECT;

	/**
	 * @en The user is not allowed to remove a part from attribute {1} of object {0}.
	 */
	public static ResKey2 REMOVE_PERMISSION_DENIED__OBJECT_ATTRIBUTE;

	/**
	 * @en The attribute rights of "{0}" revoke roles from the operation "{1}", which no preceding
	 *     grant of the attribute restricts, so the revocation would have no effect. To deny the
	 *     operation on the attribute to all roles, write {@literal <grant operation="{1}" roles=""/>};
	 *     to leave it to some roles only, name these roles in a {@literal <grant operation="{1}"/>}
	 *     of the attribute.
	 */
	public static ResKey2 ERROR_REVOKE_WITHOUT_GRANT__ATTRIBUTE_OPERATION;

	static {
		initConstants(I18NConstants.class);
	}
}
