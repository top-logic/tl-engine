/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.upload;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.io.binary.BinaryData;

/**
 * One of the {@link UploadArguments#getFiles() files} of an upload.
 */
@Label("{content}")
public interface UploadedFile extends ConfigurationItem {

	/** @see #getPart() */
	String PART = "part";

	/** @see #getContent() */
	String CONTENT = "content";

	/**
	 * The name of the multipart part transmitting the file.
	 */
	@Name(PART)
	@StringDefault(UploadSupport.FILE_PART)
	String getPart();

	/** @see #getPart() */
	void setPart(String value);

	/**
	 * The file: its name, its content type and its content.
	 */
	@Name(CONTENT)
	@Mandatory
	BinaryData getContent();

	/** @see #getContent() */
	void setContent(BinaryData value);

}
