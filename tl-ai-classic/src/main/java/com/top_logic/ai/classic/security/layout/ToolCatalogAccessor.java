/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.security.layout;

import com.top_logic.ai.core.security.report.ToolAccessLabels;
import com.top_logic.ai.core.security.report.ToolCatalogEntry;
import com.top_logic.layout.ReadOnlyAccessor;

/**
 * The columns of the Tool-Katalog.
 *
 * <p>
 * Every cell is a string, deliberately: the table's own filters then work on what the reader sees, an
 * Excel export says the same thing as the screen, and sorting by group groups the catalog the way the
 * mental model does. The one thing a cell must never be is a technical name the reader cannot look
 * up.
 * </p>
 *
 * @see ToolCatalogModelBuilder
 */
public class ToolCatalogAccessor extends ReadOnlyAccessor<ToolCatalogEntry> {

	/** The tool's qualified name - what the policy stores and what a denial message prints. */
	public static final String TOOL = "tool";

	/** What the tool does, in one sentence written for an administrator. */
	public static final String DESCRIPTION = "description";

	/** The capability group, as display name and technical name. */
	public static final String GROUP = "group";

	/** What makes the group worth looking at twice, if anything. */
	public static final String RISK = "risk";

	/** Whether the tool declared its group or the policy assigned it. */
	public static final String GROUP_SOURCE = "groupSource";

	/** Which roles reach the tool. */
	public static final String REACHABLE_FOR = "reachableFor";

	@Override
	public Object getValue(ToolCatalogEntry row, String property) {
		switch (property) {
			case TOOL:
				return row.qualifiedName();
			case DESCRIPTION:
				return ToolAccessLabels.toolDescription(row);
			case GROUP:
				return ToolAccessLabels.toolGroup(row);
			case RISK:
				return ToolAccessLabels.risk(row.group());
			case GROUP_SOURCE:
				return ToolAccessLabels.groupSource(row.groupSource());
			case REACHABLE_FOR:
				// "Everyone" is not the same as a list of every configured role: what all users are granted reaches
				// accounts that hold no role at all. "Nobody" is the state that needs an administrator.
				return ToolAccessLabels.reachability(row.reachability(), row.reachingRoles());
			default:
				return null;
		}
	}

}
