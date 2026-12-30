/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.upload;

import java.util.LinkedHashMap;
import java.util.Map;

import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.UploadCommandModel;
import com.top_logic.layout.react.state.FileChooser;

/**
 * What the file chooser of the browser offers that an element opens whose command uploads files.
 *
 * <p>
 * A browser opens a file chooser only as part of a gesture of the user. An element running arbitrary
 * commands - an entry of a menu, a tile, an item of a sidebar - therefore tells its client component
 * beforehand that its command {@link FileRequest asks for files}: the control sends this description
 * as {@link #toState()}, the state described by the message {@link FileChooser}.
 * </p>
 *
 * @param accept
 *        The value of the {@code accept} attribute of the file input, {@code null} for all files. See
 *        {@link FileChooser#ACCEPT__PROP}.
 * @param multiple
 *        Whether several files can be picked at once. See {@link FileChooser#MULTIPLE__PROP}.
 */
public record FileChooserDisplay(String accept, boolean multiple) {

	/**
	 * The file chooser for the files the given command uploads.
	 *
	 * @return {@code null} for a command that uploads no files.
	 */
	public static FileChooserDisplay of(CommandModel command) {
		if (command instanceof UploadCommandModel upload) {
			return of(upload.getAccept(), upload.isMultiple());
		}
		return null;
	}

	/**
	 * The file chooser for the given accepted types.
	 *
	 * @param acceptedTypes
	 *        See {@link UploadSupport#acceptAttribute(String)}.
	 * @param multiple
	 *        See {@link #multiple()}.
	 */
	public static FileChooserDisplay of(String acceptedTypes, boolean multiple) {
		return new FileChooserDisplay(UploadSupport.acceptAttribute(acceptedTypes), multiple);
	}

	/**
	 * The state of this file chooser as the client receives it, see {@link FileChooser}.
	 */
	public Map<String, Object> toState() {
		Map<String, Object> result = new LinkedHashMap<>();
		if (accept != null) {
			result.put(FileChooser.ACCEPT__PROP, accept);
		}
		if (multiple) {
			result.put(FileChooser.MULTIPLE__PROP, Boolean.TRUE);
		}
		return result;
	}

}
