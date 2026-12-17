/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.ai.core.agent.skills.Skill;
import com.top_logic.ai.core.tools.interaction.SkillTool;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.Tool;

/**
 * Catalogs for tests, shaped the way {@code AgentFactory} shapes the one of an agent with skills: a
 * frozen base of the agent's own tools, then the framework overlay with {@code loadSkill}.
 */
public final class SkillCatalogs {

	private SkillCatalogs() {
		// Static factory only.
	}

	/**
	 * Creates the catalog of an agent.
	 *
	 * @param ownTools
	 *        The tools the agent has without any skill.
	 * @param resolver
	 *        The tools the skills name, <code>null</code> for an unknown one.
	 * @param permitted
	 *        See {@link SkillTool}, may be <code>null</code>.
	 * @param loaded
	 *        The skills an earlier run of the session loaded, may be <code>null</code>.
	 */
	public static DynamicToolCatalog catalog(List<Tool> ownTools, Collection<Skill> skills,
			Function<String, Tool> resolver, Predicate<Tool> permitted, Set<String> loaded) {
		ToolCatalog base = new ToolCatalog();
		ownTools.forEach(base::register);
		DynamicToolCatalog catalog = new DynamicToolCatalog(base.freeze());

		Map<String, Skill> skillsById = new LinkedHashMap<>();
		skills.forEach(skill -> skillsById.put(skill.id(), skill));
		SkillTool skillTool = new SkillTool(skillsById, catalog, resolver, permitted, loaded);
		ToolCatalog framework = new ToolCatalog();
		AnnotatedTools.from(skillTool).forEach(framework::register);
		catalog.addOverlay(framework.freeze());
		catalog.setReachableBySkill(skillTool.declaredToolNames());
		return catalog;
	}
}
