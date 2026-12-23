/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import com.top_logic.model.TLObject;

/**
 * {@link ChangeAware} object that additionally adjusts itself after a form editing it was stored.
 */
public interface FormChangeAware extends ChangeAware {

	/**
	 * Set all updates for this attributed contained in the given update at once.
	 * 
	 * This allows for updates of attributes that have dependencies. Such attributes can not always
	 * be set one after the other with the
	 * {@link TLObject#tUpdate(com.top_logic.model.TLStructuredTypePart, Object)} method.
	 * 
	 * @param anAUC
	 *        the updates to be performed
	 */
	void updateValues(AttributeUpdateContainer anAUC);

}
