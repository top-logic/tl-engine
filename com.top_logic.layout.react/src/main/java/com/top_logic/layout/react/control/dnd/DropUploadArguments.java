/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.layout.react.control.upload.UploadArguments;

/**
 * The upload that drops files from outside the browser on a control, at the place given by the
 * {@link DropPlaceArguments}.
 *
 * @see DropSupport#upload(java.util.Collection, DropPlace.Resolver)
 */
@Label("Drop files {foreach(files, ', ')} on {targetKey | target | address}")
public interface DropUploadArguments extends UploadArguments, DropPlaceArguments {
	// Sum interface.
}
