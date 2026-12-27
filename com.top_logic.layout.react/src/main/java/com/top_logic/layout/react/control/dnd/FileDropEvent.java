/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.io.binary.BinaryData;

/**
 * Files dropped from outside the browser, announced to a {@link DropTarget} for application.
 *
 * @param files
 *        The dropped files. Never empty.
 * @param locations
 *        The location of the drop by the mode of the operations it is meant for, without an entry
 *        for a mode the place yields no location for. The locations are those of the moment the drop
 *        was made: applying one file may change what the control displays.
 */
public record FileDropEvent(List<BinaryData> files, Map<DropMode, DropLocation> locations) {

	/**
	 * The location of the drop for operations of the given mode, {@code null} if the place yields
	 * none for it.
	 */
	public DropLocation location(DropMode mode) {
		return locations.get(mode);
	}

}
