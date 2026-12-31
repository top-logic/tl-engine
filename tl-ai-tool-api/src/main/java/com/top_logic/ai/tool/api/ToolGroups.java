/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.tool.api;

import java.util.Set;

/**
 * The built-in tool groups.
 *
 * <p>
 * A tool group is the unit an administrator grants: with more than thirty tools in a typical
 * registry, per-tool administration does not scale. Every tool belongs to exactly one primary
 * group, declared on the tool itself ({@code @ToolMethod(group = ...)}) so that a newly added tool
 * cannot end up silently ungrouped - an ungrouped tool is denied to every role.
 * </p>
 *
 * <p>
 * The group names are open strings, not an enum: applications and MCP servers contribute tools that
 * need their own groups. The constants here name the groups the framework itself ships.
 * </p>
 *
 * <p>
 * How a group presents itself - its label, its description and whether a person connecting a client
 * finds it preselected - is configuration, not code: the {@code <tool-groups>} entries of the tool
 * access policy in {@code tl-ai-core}.
 * </p>
 *
 * <p>
 * These constants live in the tool contract module rather than next to the policy that evaluates
 * them, so that a tool defined outside {@code tl-ai-core} can declare its group without depending on
 * the engine that enforces it - which is the whole point of this module.
 * </p>
 *
 * @see ToolMethod#group()
 * @see Tool#group()
 */
public final class ToolGroups {

	/** Read-only inspection of the application model, layouts and configuration schema. */
	public static final String MODEL_READ = "model.read";

	/** Read-only access to business data (instance browsing, search, semantic search). */
	public static final String DATA_READ = "data.read";

	/** Modification of business data. */
	public static final String DATA_WRITE = "data.write";

	/** TL-Script execution and its reference tools. Grant with care: expresses any data operation. */
	public static final String SCRIPT = "script";

	/**
	 * Modification of the application model, annotations and layouts. Grant with care: changes the
	 * shape the security policy is written against.
	 */
	public static final String MODEL_STRUCTURE = "model.structure";

	/**
	 * Creation and rewiring of agents, skills and script tools. Grant with care: an agent that may
	 * edit agents can grant itself any tool.
	 */
	public static final String AGENT_AUTHORING = "agent.authoring";

	/** Read-only inspection of agents, skills and the tool registry. */
	public static final String AGENT_META = "agent.meta";

	/** Conversation primitives: asking the user, loading skills, delegating to sub-agents. */
	public static final String INTERACTION = "interaction";

	/**
	 * Self-inspection: what this agent itself carries, and why one of its entries is unusable for the
	 * acting user.
	 *
	 * <p>
	 * Distinct from {@link #AGENT_META}, which inspects the <em>application</em> - every agent, skill
	 * and registered tool there is. This group covers one agent asking about itself, which is not a
	 * disclosure: the acting user is already talking to that agent, and its answer is filtered for
	 * them.
	 * </p>
	 *
	 * <p>
	 * Granted implicitly, like {@link #INTERACTION} and for the same kind of reason: an agent that
	 * cannot say what it carries answers a question about a named tool by guessing, and a forgotten
	 * {@code <all-users>} must not be able to produce that state. See
	 * {@code RoleToolAccess.IMPLICIT_BASELINE}.
	 * </p>
	 */
	public static final String INTROSPECTION = "introspection";

	/** User-scoped workspace tools: tasks, documents, the memories kept about the user. */
	public static final String WORKSPACE = "workspace";

	/**
	 * Tools that send data outside the application: web fetch/search, remote MCP servers.
	 *
	 * <p>
	 * Egress is a group rather than a {@code ToolMode} because the mode describes what state a tool
	 * changes <em>locally</em> and says nothing about where data goes. {@code webFetch} is a READ
	 * tool and the best exfiltration primitive in the catalog.
	 * </p>
	 */
	public static final String EGRESS = "egress";

	/**
	 * Reporting problems and wishes of the user to the issue tracker of the application: searching
	 * its issues, filing one and commenting on one.
	 *
	 * <p>
	 * A group of its own beside {@link #EGRESS}: the tracker is one place the operator configured, and
	 * a person confirms every issue and comment, so it can be granted where fetching arbitrary pages is
	 * not.
	 * </p>
	 */
	public static final String FEEDBACK = "feedback";

	/**
	 * Using the mailboxes at which the acting user signed in: reading, writing, sending and moving
	 * mails.
	 *
	 * <p>
	 * A group of its own beside {@link #EGRESS}: a mail leaves the application only after the user
	 * confirmed its recipients and its text, so the group can be granted where fetching arbitrary pages
	 * is not. A tool that reads mails discloses nothing the user could not read in the mailbox.
	 * </p>
	 */
	public static final String MAIL = "mail";

	/**
	 * Every group the framework itself ships.
	 *
	 * <p>
	 * Not the set of all legal group names - a group is any string a tool declares or a policy defines
	 * - but the set an administrator can rely on being present in every application.
	 * </p>
	 */
	public static final Set<String> ALL = Set.of(MODEL_READ, DATA_READ, DATA_WRITE, SCRIPT,
		MODEL_STRUCTURE, AGENT_AUTHORING, AGENT_META, INTERACTION, INTROSPECTION, WORKSPACE, EGRESS, FEEDBACK,
		MAIL);

	private ToolGroups() {
		// Constant holder.
	}
}
