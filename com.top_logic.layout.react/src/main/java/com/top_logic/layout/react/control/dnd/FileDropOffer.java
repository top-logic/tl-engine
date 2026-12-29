/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import com.top_logic.layout.react.control.upload.UploadSupport;

/**
 * An operation of a {@link DropTarget} taking files dragged from outside the browser, as it is
 * announced to the client.
 *
 * @param mode
 *        The mode of the operation, which decides how the client splits an item into
 *        {@link DropZone zones}.
 * @param accept
 *        The accepted file types in the form
 *        {@link UploadSupport#checkAccepted(String, com.top_logic.basic.io.binary.BinaryData)}
 *        expects.
 * @param multiple
 *        Whether the operation takes several files dropped at once.
 *
 * @see DropTarget#fileDrops()
 */
public record FileDropOffer(DropMode mode, String accept, boolean multiple) {
	// Pure data.
}
