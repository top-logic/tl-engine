/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec;

import java.util.Collection;

import com.top_logic.basic.func.Function0;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;

/**
 * Option provider function returning all registered {@link BoundCommandGroup}s.
 * 
 * @see CommandGroupRegistry#getAllCommandGroups()
 */
public class AllCommandGroups extends Function0<Collection<BoundCommandGroup>> {
	@Override
	public Collection<BoundCommandGroup> apply() {
		return CommandGroupRegistry.getInstance().getAllCommandGroups();
	}
}
