/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.upload;

import java.util.List;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommand;

/**
 * An upload to an {@link UploadHandler}, as a step of a recorded script and as an action of the
 * headless interface.
 *
 * <p>
 * The step holds the complete content of the {@link #getFiles() files}, as the Base64 encoded data of
 * a {@link com.top_logic.basic.io.binary.BinaryData}. There is no limit of its own: a script grows by
 * four thirds of the size of each recorded file, and the files are kept in memory as long as the
 * recorder keeps the step.
 * </p>
 *
 * @implNote Besides the files, an upload may transmit text parts. A handler reading some declares them
 *           as properties of a sub-interface, see {@link UploadHandler#uploadArgumentsType()}: the
 *           value of a property is transmitted in the text part of the same name. A property naming
 *           an object the handler displays is marked
 *           {@link com.top_logic.layout.react.control.identity.DisplayedObjectId}, as in the
 *           arguments of a command. Text parts that are not declared are kept as they are in the
 *           {@link #getParameters() parameters}.
 *
 * @see UploadParts
 */
@Label("Upload {foreach(files, ', ')} to '{target}'")
public interface UploadArguments extends ReactCommand {

	/** The {@link ReactCommand#getName() command name} of an upload. */
	String COMMAND_NAME = "upload";

	/** @see #getFiles() */
	String FILES = "files";

	/** @see #getParameters() */
	String PARAMETERS = "parameters";

	/**
	 * The uploaded files, in the order they are transmitted.
	 */
	@Name(FILES)
	List<UploadedFile> getFiles();

	/**
	 * The transmitted text parts the arguments declare no property for.
	 */
	@Name(PARAMETERS)
	List<UploadParameter> getParameters();

}
