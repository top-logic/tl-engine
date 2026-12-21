/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.instance.importer;

import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey4;
import com.top_logic.basic.util.ResKey5;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en No such part "{0}" in type "{1}" at {2}.
	 */
	public static ResKey3 NO_SUCH_PART__ATTR_TYPE_LOC;

	/**
	 * @en "Failed to resolve value "{0}" at {1}: {2}
	 */
	public static ResKey3 FAILED_TO_RESOLVE_VALUE__VAL_LOC_MSG;

	/**
	 * @en Failed to set value "{0}" to attribute "{1}" at {2}: {3}
	 */
	public static ResKey4 FAILED_SETTING_VALUE__VAL_ATTR_LOC_MSG;

	/**
	 * @en Reference attribute "{0}" must not be assigned plain value "{1}" at {2}.
	 */
	public static ResKey3 CANNOT_ASSIGN_PLAIN_VALUE_TO_REF__ATTR_VAL_LOC;

	/**
	 * @en Multiple values cannot be stored into singleton reference "{0}" at {1}.
	 */
	public static ResKey2 ERROR_STORING_COLLECTION_TO_SINGLE_REF__ATTR_LOC;

	/**
	 * @en Unresolved reference "{0}" at {1}.
	 */
	public static ResKey2 UNRESOLVED_REFERENCE__ID_LOC;

	/**
	 * @en Reference "{0}" at {1} cannot be resolved: The object of type "{2}" is described at {3} inside an existing object that is not updated, and has no unique counterpart there.
	 */
	public static ResKey4 NO_COUNTERPART_IN_EXISTING_OBJECT__REF_LOC_TYPE_OBJLOC;

	/**
	 * @en Reference "{0}" at {1} cannot be resolved: The object of type "{2}" with ID "{3}" is described at {4} inside an existing object that is not updated, and has no unique counterpart there.
	 */
	public static ResKey5 NO_COUNTERPART_IN_EXISTING_OBJECT__REF_LOC_TYPE_ID_OBJLOC;

	/**
	 * @en The object of type "{0}" with ID "{1}" described at {2} cannot be created: "{3}" already has a part with the same key, and the database allows this key only once.
	 */
	public static ResKey4 KEY_OF_PART_NOT_UNIQUE__TYPE_ID_LOC_OWNER;

	/**
	 * @en The object "{0}" of type "{1}" referenced at {2} cannot become part of "{3}", because it is already part of "{4}". An object can be part of only one object.
	 */
	public static ResKey5 PART_HAS_OTHER_CONTAINER__OBJ_TYPE_LOC_OWNER_CURRENT;

	/**
	 * @en Failed to import object with ID "{0}" of type "{1}": {2}.
	 */
	public static ResKey3 FAILED_TO_IMPORT__ID_TYPE_MSG;

	/**
	 * @en Failed to resolve object of type "{0}" with ID "{1}".
	 */
	public static ResKey2 FAILED_TO_RESOLVE_OBJECT__TYPE_ID;

	/**
	 * @en Failed to resolve object of type "{0}" with ID "{1}": {2}
	 */
	public static ResKey3 FAILED_TO_RESOLVE_OBJECT__TYPE_ID_MSG;

	/**
	 * @en The ID "{3}" of objects of type "{2}" is not unique in attribute "{1}" of "{0}". The objects with this ID are replaced instead of being updated at {4}.
	 */
	public static ResKey5 AMBIGUOUS_CHILD__OWNER_ATTR_TYPE_ID_LOC;

	/**
	 * @en Primitive type "{0}" cannot have part "{1}" at {2}.
	 */
	public static ResKey3 PRIMITIVE_TYPE_WITH_PART__TYPE_PART_LOC;

	/**
	 * @en Enum "{0}" has no classifier "{1}" at {2}.
	 */
	public static ResKey3 NO_SUCH_CLASSIFIER__TYPE_PART_LOC;

	/**
	 * @en Type "{0}" has no part "{1}" at {2}.
	 */
	public static ResKey3 NO_SUCH_PART__TYPE_PART_LOC;

	/**
	 * @en Unknown type kind "{0}" of type "{1}" at {2}.
	 */
	public static ResKey3 UNKNOWN_TYPE__KIND_TYPE_LOC;

	/**
	 * @en No singleton "{0}" defined in module "{1}" at {2}.
	 */
	public static ResKey3 NO_SUCH_SINGLETON__NAME_MODULE_LOC;

	/**
	 * @en Module "{0}" not found in "{1}" at {2}.
	 */
	public static ResKey3 NO_SUCH_MODULE__NAME_REF_LOC;

	/**
	 * @en Type "{0}" not found in "{1}" at {2}.
	 */
	public static ResKey3 NO_SUCH_TYPE__NAME_REF_LOC;

	/**
	 * @en Invalid binary format in "{0}": {1}
	 */
	public static ResKey2 INVALID_BINARY_FORMAT__VAL_MSG;

	/**
	 * @en Invalid date format in "{0}": {1}
	 */
	public static ResKey2 INVALID_DATE_FORMAT__VAL_MSG;

	/**
	 * @en Invalid number format in "{0}": {1}
	 */
	public static ResKey2 INVALID_NUMBER_FORMAT__VAL_MSG;

	/**
	 * @en Invalid ID format in "{0}": {1}
	 */
	public static ResKey2 INVALID_ID_FORMAT__VAL_MSG;

	/**
	 * @en Invalid value "{0}" for type "{1}": {2}
	 */
	public static ResKey3 INVALID_VALUE_FORMAT__VAL_TYPE_MSG;

	static {
		initConstants(I18NConstants.class);
	}
}
