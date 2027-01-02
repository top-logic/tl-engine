/*
 * SPDX-FileCopyrightText: 2006 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.filtergen;

/**
 * Algorithm locating a value for an object, e.g. the folder for its documents or the template for its
 * display.
 * 
 * @see com.top_logic.element.meta.kbbased.storage.DocumentStorage.TLFolderLocation
 * @see com.top_logic.element.config.annotation.Template
 * 
 * @author    <a href=mailto:kbu@top-logic.com>kbu</a>
 */
public interface AttributeValueLocator {

	/**
	 * Finds the value that belongs to the given object.
	 * 
	 * @param anObject
	 *        The object to start the search at.
	 * @return The value found, <code>null</code> if there is none.
	 */
	public Object locateAttributeValue(Object anObject);

}
