/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

/**
 * Typed arguments of the command a client sends while a drag hovers a {@link DropTarget}, asking
 * whether a drop right there would be accepted.
 *
 * <p>
 * The drop in question is named exactly like a {@link DropArguments drop}.
 * </p>
 */
public interface DropProbeArguments extends DropArguments, ProbeArguments {

	// Pure combination of the drop and the probe identifying it.

}
