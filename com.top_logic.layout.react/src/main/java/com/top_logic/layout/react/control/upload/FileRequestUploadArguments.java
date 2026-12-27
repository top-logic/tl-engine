/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.upload;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;

/**
 * An upload serving a {@link FileRequest}.
 *
 * <p>
 * The {@link #getAddress() address} of the step is
 * {@link com.top_logic.layout.react.scripting.ScriptingSession#FILE_REQUEST}. It serves the most
 * recently opened request of the window {@link #getOpenedBy() opened by} the recorded command. A
 * request the user cancelled while recording stays open in the replay and is passed over by this
 * rule, since the request served was opened later or by another command.
 * </p>
 */
@Label("Choose files {foreach(files, ', ')}")
public interface FileRequestUploadArguments extends UploadArguments {

	/** @see #getOpenedBy() */
	String OPENED_BY = "openedBy";

	/**
	 * The semantic address of the control whose command opened the request, absent for the most
	 * recently opened request of the window.
	 *
	 * @see FileRequest#getOpener()
	 */
	@Name(OPENED_BY)
	@Nullable
	String getOpenedBy();

	/** @see #getOpenedBy() */
	void setOpenedBy(String value);

}
