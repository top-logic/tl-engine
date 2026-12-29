/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;
import com.top_logic.model.TLType;

/**
 * I18N of this package.
 * 
 * @author <a href="mailto:Dmitry.Ivanizki@top-logic.com">Dmitry Ivanizki</a>
 */
public class I18NConstants extends I18NConstantsBase {

	/** Error key used when a type specification does not represent a {@link TLType}. */
	public static ResKey1 ERROR_NO_TL_TYPE__TYPE_SPEC;

	/**
	 * Error key used when a type specification for a given value does not represent a
	 * {@link TLType}.
	 */
	public static ResKey2 ERROR_NO_TL_TYPE_FOR_VALUE__TYPE_SPEC__VALUE;

	/** Error key used when no type specification is given for some given value. */
	public static ResKey1 ERROR_NO_TL_TYPE_FOUND_FOR__VALUE;

	/** @en Problem setting attribute value ''{0}'' to ''{1}''. */
	public static ResKey2 ERROR_SETTING_VALUE__ATTRIBUTE_VALUE;

	/** @en There is no generator with name ''{0}''. */
	public static ResKey1 NO_SUCH_GENERATOR__NAME;

	/**
	 * @en Started wrapper resolver ({0}).
	 */
	public static ResKey1 START_UP_WRAPPER_RESOLVER__IMPLCLASS;

	/**
	 * @en It is not possible to navigate backwards through the reference ''{0}''. The function
	 *     referersSupported() tells in advance whether this is possible.
	 */
	public static ResKey1 ERROR_NO_REFERERS_AVAILABLE__REFERENCE;

	/**
	 * @en Attribute ''{0}'' is not accessible, because its storage implementation could not be
	 *     instantiated.
	 */
	public static ResKey1 ERROR_ABSTRACT_ATTRIBUTE_ACCESS__ATTR;

	/**
	 * @en Attribute ''{0}'' is declared abstract and has no values of its own. Only the attributes
	 *     overriding it in concrete types hold values.
	 */
	public static ResKey1 ERROR_ACCESS_TO_ABSTRACT_ATTRIBUTE__ATTR;

    static {
        initConstants(I18NConstants.class);
    }

}
