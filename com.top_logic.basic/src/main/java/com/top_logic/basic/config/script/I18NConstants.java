/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey4;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The interface {0} cannot be implemented by a script: Its abstract method ''{1}'' is
	 *     overloaded. Give the overloaded methods different property names with a @Name
	 *     annotation.
	 */
	public static ResKey2 ERROR_OVERLOADED_SCRIPT_METHOD__INTERFACE_METHOD;

	/**
	 * @en The interface {0} cannot be implemented by a script: Its abstract method ''{1}'' declares
	 *     type parameters.
	 */
	public static ResKey2 ERROR_GENERIC_SCRIPT_METHOD__INTERFACE_METHOD;

	/**
	 * @en The interface {0} cannot be implemented by a script: The methods {2} have the same
	 *     property name ''{1}''.
	 */
	public static ResKey3 ERROR_METHOD_PROPERTY_CLASH__INTERFACE_PROPERTY_METHODS;

	/**
	 * @en The interface {0} cannot be implemented by a script: The property name ''{1}'' of the
	 *     method ''{2}'' is reserved for another property of the script configuration.
	 */
	public static ResKey3 ERROR_RESERVED_METHOD_PROPERTY__INTERFACE_PROPERTY_METHOD;

	/**
	 * @en The interface {0} cannot be implemented by a script: Its abstract method ''{1}'' is
	 *     excluded from script implementations (annotation @ScriptHidden), but has no Java
	 *     implementation.
	 */
	public static ResKey2 ERROR_HIDDEN_ABSTRACT_SCRIPT_METHOD__INTERFACE_METHOD;

	/**
	 * @en ''{0}'' is no reference to a static method. Expected is the qualified name of a class and
	 *     the name of a method, separated by ''#'', e.g. ''com.example.Filters#isDone''.
	 */
	public static ResKey1 ERROR_INVALID_METHOD_REFERENCE__REFERENCE;

	/**
	 * @en The class ''{0}'' of the method reference ''{1}'' does not exist.
	 */
	public static ResKey2 ERROR_METHOD_REFERENCE_CLASS_NOT_FOUND__CLASS_REFERENCE;

	/**
	 * @en The class {0} has no method ''{1}''. Expected is a public static method with the
	 *     signature: {2}
	 */
	public static ResKey3 ERROR_NO_SUCH_METHOD__CLASS_METHOD_SIGNATURE;

	/**
	 * @en No method ''{1}'' of the class {0} is a public static method of a public class that matches
	 *     the expected signature: {2}. Methods with this name: {3}
	 */
	public static ResKey4 ERROR_NO_MATCHING_METHOD__CLASS_METHOD_SIGNATURE_METHODS;

	/**
	 * @en The method reference ''{1}'' is ambiguous: The class {0} has several public static
	 *     methods matching the expected signature: {2}. Candidates: {3}
	 */
	public static ResKey4 ERROR_AMBIGUOUS_METHOD__CLASS_METHOD_SIGNATURE_CANDIDATES;

	/**
	 * @en The static method ''{1}'' cannot implement {0}: A static method implements only an
	 *     interface with exactly one abstract method.
	 */
	public static ResKey2 ERROR_NO_FUNCTIONAL_INTERFACE__TYPE_REFERENCE;

	/**
	 * @en The interface that the static method ''{0}'' implements is unknown: The configuration
	 *     neither was read for a configuration property, nor does it give its implemented type.
	 */
	public static ResKey1 ERROR_NO_IMPLEMENTED_TYPE__REFERENCE;

	/**
	 * @en The property ''{0}'' accepts no reference to a static method (''{1}''): Its value must
	 *     be a plain configuration of an interface with exactly one abstract method.
	 */
	public static ResKey2 ERROR_NO_METHOD_REFERENCE_ACCEPTED__PROPERTY_REFERENCE;

	static {
		initConstants(I18NConstants.class);
	}

}
