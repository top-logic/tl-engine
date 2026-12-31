/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.ai.core.agent.NameRef;
import com.top_logic.ai.core.security.ToolAccessPolicy.PolicyToolRef;
import com.top_logic.ai.core.security.ToolAccessPolicy.ToolGroupRef;
import com.top_logic.ai.core.security.ToolAccessPolicy.ToolPermissions;
import com.top_logic.basic.config.TypedConfiguration;

/**
 * Builds the entries of a {@link ToolAccessPolicy} for tests.
 */
public class PolicyItems {

	/** Permissions naming the given capability groups. */
	public static ToolPermissions groups(String... names) {
		ToolPermissions result = none();
		result.getGroups().addAll(refs(ToolGroupRef.class, List.of(names)));
		return result;
	}

	/** Permissions naming the given single tools. */
	public static ToolPermissions tools(String... names) {
		ToolPermissions result = none();
		result.getTools().addAll(refs(PolicyToolRef.class, List.of(names)));
		return result;
	}

	/** Permissions naming nothing. */
	public static ToolPermissions none() {
		return TypedConfiguration.newConfigItem(ToolPermissions.class);
	}

	/** Permissions naming everything the given ones name. */
	public static ToolPermissions union(ToolPermissions... parts) {
		ToolPermissions result = none();
		add(result, parts);
		return result;
	}

	/** Adds what the given parts name to the given permissions. */
	public static void add(ToolPermissions target, ToolPermissions... parts) {
		for (ToolPermissions part : parts) {
			target.getGroups().addAll(new ArrayList<>(part.getGroups()));
			target.getTools().addAll(new ArrayList<>(part.getTools()));
		}
	}

	/** One entry of the given type for each name. */
	public static <R extends NameRef> List<R> refs(Class<R> type, Collection<String> names) {
		List<R> result = new ArrayList<>();
		for (String name : names) {
			R entry = TypedConfiguration.newConfigItem(type);
			entry.setName(name);
			result.add(entry);
		}
		return result;
	}

}
