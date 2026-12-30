/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import java.util.List;

import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.json.JsonBinding;
import com.top_logic.basic.config.json.SimpleJsonListBinding;

/**
 * Typed arguments of the command a client sends while files dragged from outside the browser hover a
 * {@link DropTarget}, asking whether the files would be accepted right there.
 *
 * <p>
 * Of the dragged files, the browser tells only their number and their content types until they are
 * dropped.
 * </p>
 */
public interface FileDropProbeArguments extends DropPlaceArguments, ProbeArguments {

	/** @see #getTypes() */
	String TYPES = "types";

	/**
	 * The content types of the dragged files, one entry for each file, the empty string for a file
	 * whose type the browser does not know.
	 */
	@Name(TYPES)
	@JsonBinding(SimpleJsonListBinding.class)
	List<String> getTypes();

}
