/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.skills;

import com.top_logic.ai.core.agent.SkillRef;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.values.edit.annotation.MultiLine;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.annotation.TitleProperty;

/**
 * A skill of the application that the MCP server publishes.
 *
 * @see McpSkillExposure
 */
@Label("Published skill")
@TitleProperty(name = ExposedSkill.SKILL)
@DisplayOrder({
	ExposedSkill.SKILL,
	ExposedSkill.NAME,
	ExposedSkill.DESCRIPTION,
})
public interface ExposedSkill extends ConfigurationItem {

	/**
	 * Configuration property name for {@link #getSkill()}.
	 *
	 * @see #getSkill()
	 */
	String SKILL = "skill";

	/**
	 * Configuration property name for {@link #getName()}.
	 *
	 * @see #getName()
	 */
	String NAME = "name";

	/**
	 * Configuration property name for {@link #getDescription()}.
	 *
	 * @see #getDescription()
	 */
	String DESCRIPTION = "description";

	/**
	 * The skill to publish. A change to the skill reaches the clients without a restart.
	 *
	 * @implNote A configured skill or one stored in the application, by its name in the application.
	 *           The skill is read anew for every request.
	 */
	@Name(SKILL)
	@Mandatory
	@Options(fun = SkillRef.AllSkillNameOptions.class)
	String getSkill();

	/**
	 * Setter for {@link #getSkill()}.
	 */
	void setSkill(String value);

	/**
	 * The name by which a client knows the skill: at most 64 characters of lower-case letters, digits
	 * and single hyphens, for example <code>my-report</code>. Empty derives the name from the name of
	 * the skill in the application.
	 *
	 * @implNote A hyphen is neither the first nor the last character, as the Agent Skills
	 *           specification requires. The derived name of the skill {@code myReport} is
	 *           {@code my-report}.
	 */
	@Name(NAME)
	@Nullable
	String getName();

	/**
	 * Setter for {@link #getName()}.
	 */
	void setName(String value);

	/**
	 * What the skill does and when to use it, written for the AI model of the client; at most 1024
	 * characters. Empty uses the own description of the skill, which is written for the agents of the
	 * application.
	 *
	 * @implNote The own description of a skill may refer to things an external model does not have,
	 *           such as other skills or tools by their internal names.
	 */
	@Name(DESCRIPTION)
	@Nullable
	@MultiLine
	String getDescription();

	/**
	 * Setter for {@link #getDescription()}.
	 */
	void setDescription(String value);
}
