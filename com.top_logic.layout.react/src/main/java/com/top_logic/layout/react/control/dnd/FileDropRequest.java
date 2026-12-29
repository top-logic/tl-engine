/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import java.util.List;
import java.util.function.Function;

/**
 * Files hovering a {@link DropTarget} from outside the browser, put to the target for its
 * {@link DropTarget#checkFiles(FileDropRequest) check}: what is known of the files, and the
 * {@link DropLocation} each {@link DropMode} would apply them at.
 *
 * @param types
 *        The content types of the files, one entry for each file, the empty string for an unknown
 *        type.
 * @param locations
 *        The location of the drop for a mode, {@code null} where the place yields none for it. Must
 *        not modify anything.
 */
public record FileDropRequest(List<String> types, Function<DropMode, DropLocation> locations) {

	/**
	 * The location of the drop for operations of the given mode, {@code null} if the place yields
	 * none for it.
	 */
	public DropLocation location(DropMode mode) {
		return locations.apply(mode);
	}

}
