/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.skills;

import com.top_logic.ai.core.agent.SkillRef;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.values.edit.annotation.MultiLine;
import com.top_logic.layout.form.values.edit.annotation.Options;

/**
 * One skill of the application the MCP server publishes.
 *
 * @see McpSkillExposure
 */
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
	 * The skill to publish, by its name in the application.
	 *
	 * <p>
	 * A configured skill or one stored in the application. The skill is read anew for every request,
	 * so a change to it reaches the MCP clients without a restart.
	 * </p>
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
	 * The name an MCP client knows the skill by.
	 *
	 * <p>
	 * At most 64 characters out of lower-case letters, digits and single hyphens, neither first nor
	 * last, as the Agent Skills specification requires. Empty derives the name from the skill's name
	 * in the application: {@code TL_queryingData} becomes {@code tl-querying-data}.
	 * </p>
	 */
	@Name(NAME)
	@Nullable
	String getName();

	/**
	 * Setter for {@link #getName()}.
	 */
	void setName(String value);

	/**
	 * What the skill does and when to use it, written for an external model; at most 1024
	 * characters.
	 *
	 * <p>
	 * Empty means the skill's own description, which is written for the application's own agents and
	 * may refer to things an external model does not have, such as other skills or tools by their
	 * internal names.
	 * </p>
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
