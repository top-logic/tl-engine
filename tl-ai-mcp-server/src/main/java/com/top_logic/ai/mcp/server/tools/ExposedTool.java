/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.tools;

import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.values.edit.annotation.MultiLine;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.annotation.TitleProperty;
import com.top_logic.ai.core.security.AllToolGroups;
import com.top_logic.ai.core.security.AllToolNames;
import com.top_logic.ai.core.security.ToolGroupResources;
import com.top_logic.ai.core.security.ToolNameResources;

/**
 * A tool that the MCP server publishes, or all tools of a tool group.
 *
 * @implNote An entry names either a {@link #getTool() tool} or a {@link #getGroup() group}, never
 *           both. Only a tool entry may say how the tool is published - its {@link #getName() name},
 *           {@link #getTitle() title} and {@link #getDescription() description} - because these
 *           describe one tool and a group has many. A tool that is named by its own entry and is
 *           also a member of a listed group is published once, as its own entry says.
 *
 *           <p>
 *           The form titles an entry by its {@link #getTool() tool}, because a
 *           {@link TitleProperty} names one property: an entry of a group has no title of its own.
 *           </p>
 *
 * @see McpExposure
 */
@Label("Published tool")
@TitleProperty(name = ExposedTool.TOOL)
@DisplayOrder({
	ExposedTool.TOOL,
	ExposedTool.GROUP,
	ExposedTool.NAME,
	ExposedTool.TITLE,
	ExposedTool.DESCRIPTION,
})
public interface ExposedTool extends ConfigurationItem {

	/**
	 * Configuration property name for {@link #getTool()}.
	 *
	 * @see #getTool()
	 */
	String TOOL = "tool";

	/**
	 * Configuration property name for {@link #getGroup()}.
	 *
	 * @see #getGroup()
	 */
	String GROUP = "group";

	/**
	 * Configuration property name for {@link #getName()}.
	 *
	 * @see #getName()
	 */
	String NAME = "name";

	/**
	 * Configuration property name for {@link #getTitle()}.
	 *
	 * @see #getTitle()
	 */
	String TITLE = "title";

	/**
	 * Configuration property name for {@link #getDescription()}.
	 *
	 * @see #getDescription()
	 */
	String DESCRIPTION = "description";

	/**
	 * The tool to publish. Fill exactly one of the two fields: this field for a single tool, or
	 * {@link #getGroup()} for all tools of a group.
	 *
	 * @implNote The value is the qualified name of the tool ({@code factory.tool}).
	 */
	@Name(TOOL)
	@Nullable
	@Options(fun = AllToolNames.class)
	@OptionLabels(ToolNameResources.class)
	String getTool();

	/**
	 * Setter for {@link #getTool()}.
	 */
	void setTool(String value);

	/**
	 * The tool group whose tools are all published, each under its own name, title and description.
	 * Fill exactly one of the two fields: this field, or {@link #getTool()} for a single tool.
	 *
	 * @implNote A tool belongs to the group the agent tool access policy assigns it to, or else to
	 *           the group it declares itself - the same group a role is granted.
	 *
	 * @see ToolGroups
	 */
	@Name(GROUP)
	@Nullable
	@Options(fun = AllToolGroups.class)
	@OptionLabels(ToolGroupResources.class)
	String getGroup();

	/**
	 * Setter for {@link #getGroup()}.
	 */
	void setGroup(String value);

	/**
	 * The name by which a client calls the tool: at most 64 characters of letters, digits,
	 * <code>_</code> and <code>-</code>, for example <code>search_projects</code>. Empty uses the
	 * technical name of the tool. Only for a single tool, not for a group.
	 *
	 * @implNote Empty means the registry name of the tool, {@code factory__tool}. Prefer a short,
	 *           verb-first name that is unique within the application: an MCP client puts its own
	 *           server prefix in front of it.
	 */
	@Name(NAME)
	@Nullable
	String getName();

	/**
	 * Setter for {@link #getName()}.
	 */
	void setName(String value);

	/**
	 * The title of the tool that a person reads in the client. Empty derives the title from the name
	 * of the tool. Only for a single tool, not for a group.
	 *
	 * @implNote The derived title of the tool {@code listModules} is "List modules".
	 */
	@Name(TITLE)
	@Nullable
	String getTitle();

	/**
	 * Setter for {@link #getTitle()}.
	 */
	void setTitle(String value);

	/**
	 * What the tool does, written for the AI model of the client. Empty uses the own description of
	 * the tool, which is written for the agents of the application. Only for a single tool, not for a
	 * group.
	 *
	 * @implNote The own description of a tool may refer to things an external model does not have,
	 *           such as the selection of the conversation or other tools by their internal names.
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
