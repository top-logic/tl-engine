/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.upload;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;

/**
 * A text an upload transmits besides its files.
 *
 * @see UploadArguments#getParameters()
 */
public interface UploadParameter extends ConfigurationItem {

	/** @see #getName() */
	String NAME = "name";

	/** @see #getValue() */
	String VALUE = "value";

	/**
	 * The name of the multipart part.
	 */
	@Name(NAME)
	@Mandatory
	String getName();

	/** @see #getName() */
	void setName(String value);

	/**
	 * The text the part transmits.
	 */
	@Name(VALUE)
	String getValue();

	/** @see #getValue() */
	void setValue(String value);

}
