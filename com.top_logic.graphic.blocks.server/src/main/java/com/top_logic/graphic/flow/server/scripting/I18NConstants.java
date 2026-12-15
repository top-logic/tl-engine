/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.scripting;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The diagram "{0}" does not display the element to operate on. Searched element: {1}
	 */
	public static ResKey2 ERROR_ELEMENT_NOT_DISPLAYED__COMPONENT_ELEMENT;

	/**
	 * @en The diagram element for the object "{0}" cannot be recorded, because the object can neither
	 *     be referenced nor described by its attributes.
	 */
	public static ResKey1 ERROR_OBJECT_WITHOUT_NAME__OBJECT;

	/**
	 * @en The diagram element for the object "{0}" cannot be recorded, because it cannot be found in
	 *     the diagram by the recorded reference to its object.
	 */
	public static ResKey1 ERROR_OBJECT_NOT_IDENTIFIABLE__OBJECT;

	/**
	 * @en The diagram element for the object "{0}" cannot be recorded, because the diagram displays
	 *     the different object "{1}" that has the same type and the same attribute values.
	 */
	public static ResKey2 ERROR_AMBIGUOUS_OBJECT__OBJECT_OTHER;

	/**
	 * @en The diagram element for the object "{0}" cannot be recorded, because the diagram displays
	 *     another element for the same object with a different handler and none of the handlers has a
	 *     name.
	 */
	public static ResKey1 ERROR_AMBIGUOUS_HANDLER__OBJECT;

	/**
	 * @en The drop cannot be recorded, because the model "{0}" of the drag source cannot be
	 *     referenced.
	 */
	public static ResKey1 ERROR_DRAG_SOURCE_WITHOUT_NAME__MODEL;

	/**
	 * @en The drop cannot be recorded, because the model "{0}" of the drag source cannot be
	 *     described: {1}
	 */
	public static ResKey2 ERROR_DRAG_SOURCE_NOT_DESCRIBABLE__MODEL_REASON;

	static {
		initConstants(I18NConstants.class);
	}

}
