/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.knowledge.gui.layout.upload;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;

/**
 * Configuration of accepted file types.
 */
@Abstract
public interface AcceptedFileTypesConfig extends ConfigurationItem {

	/** Configuration name for {@link #getAcceptedTypes()}. */
	String ACCEPTED_TYPES_NAME = "accepted-types";

	/**
	 * Comma separated list of accepted file types.
	 * 
	 * <p>
	 * An accepted file type can either be a MIME type like <code>image/*</code> or
	 * <code>image/jpeg</code>, or a file pattern such as <code>*.xml</code>.
	 * </p>
	 */
	@Name(ACCEPTED_TYPES_NAME)
	@Label("Accepted file types")
	String getAcceptedTypes();
}
