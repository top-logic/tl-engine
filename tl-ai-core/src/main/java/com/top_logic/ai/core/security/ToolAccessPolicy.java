/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;

import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.annotation.DisplayMinimized;
import com.top_logic.layout.form.values.edit.annotation.EntriesAsSelection;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.annotation.PropertyGroup;

/*
 * Every JavaDoc comment in this file - the class comments included - is exported to
 * META-INF/messages_en.properties by the build's doclet and shown as the label and tooltip of the
 * corresponding field in the service editor. Its audience is therefore an administrator configuring
 * the application in that form, not a developer reading the source: short sentences saying what a
 * setting does and what applies when it is not set, no Java identifiers, no words of the XML format,
 * no design rationale. That rationale is valuable, so it lives in comments like this one, which the
 * doclet does not export.
 *
 * The form does not follow the stored format one to one: the properties stand in the order of the
 * DisplayOrder annotation, the three properties that decide about tools form the group "Tools", the
 * lists of grants and denies are edited as selections (EntriesAsSelection), and the tool groups are
 * closed when the form is opened (DisplayMinimized). None of this changes what is written.
 *
 * The policy an administrator writes, in full:
 *
 * <config service-class="com.top_logic.ai.core.security.AiToolAccessService">
 *     <instance>
 *         <tool-groups>
 *             <group name="egress"
 *                 tools="mcp__jira__createIssue, mcp__jira__addComment"
 *             />
 *         </tool-groups>
 *         <tool-access>
 *             <role name="SalesAssistantUser">
 *                 <grants>
 *                     <grant group="model.read"/>
 *                     <grant group="data.read"/>
 *                 </grants>
 *                 <denies>
 *                     <deny group="script"/>
 *                 </denies>
 *             </role>
 *         </tool-access>
 *         <baseline>
 *             <grant group="model.read"/>
 *         </baseline>
 *         <background-allowlist>
 *             <grant group="data.read"/>
 *         </background-allowlist>
 *     </instance>
 * </config>
 *
 * Deny-by-default: a role with no entry, and a tool in no granted group, are both denied - the one
 * exception being RoleToolAccess.IMPLICIT_BASELINE. Grants of all roles a user holds are unioned; an
 * explicit deny from any held role wins over every grant, so an administrator can carve a privileged
 * group out of an otherwise broad grant without re-enumerating.
 *
 * There is no switch that turns this off. An application that writes no policy at all does not get an
 * unchecked agent; it gets one whose principal holds RoleToolAccess.DEFAULT_BASELINE - the read-only
 * default of #293 - and nothing else. See the developer article ai/security/tool-access-configuration.
 *
 * This is static application configuration, deliberately shaped like the engine's <security-config>
 * (ticket #29088) so administrators meet one idiom rather than two.
 */

/**
 * The access rights for the AI agents of the application: the tools an agent may use for a user, and
 * the agents, models and MCP servers a user may choose.
 *
 * <p>
 * A tool that is allowed nowhere cannot be used. These rights always apply. If nothing is set, an
 * agent may read the model and the data of the application and change nothing.
 * </p>
 *
 * @see RoleToolAccess
 * @see ToolGroups
 */
@DisplayOrder({
	ToolAccessPolicy.BASELINE,
	ToolAccessPolicy.TOOL_ACCESS,
	ToolAccessPolicy.BACKGROUND_ALLOWLIST,
	ToolAccessPolicy.AGENT_ACCESS,
	ToolAccessPolicy.MODEL_ACCESS,
	ToolAccessPolicy.MCP_ACCESS,
	ToolAccessPolicy.TOOL_GROUPS,
})
public interface ToolAccessPolicy extends ConfigurationItem {

	/**
	 * Configuration property name for {@link #getToolGroups()}.
	 *
	 * @see #getToolGroups()
	 */
	String TOOL_GROUPS = "tool-groups";

	/**
	 * Configuration property name for {@link #getToolAccess()}.
	 *
	 * @see #getToolAccess()
	 */
	String TOOL_ACCESS = "tool-access";

	/**
	 * Configuration property name for {@link #getBaseline()}.
	 *
	 * @see #getBaseline()
	 */
	String BASELINE = "baseline";

	/**
	 * Configuration property name for {@link #getBackgroundAllowlist()}.
	 *
	 * @see #getBackgroundAllowlist()
	 */
	String BACKGROUND_ALLOWLIST = "background-allowlist";

	/**
	 * Configuration property name for {@link #getAgentAccess()}.
	 *
	 * @see #getAgentAccess()
	 */
	String AGENT_ACCESS = "agent-access";

	/**
	 * Configuration property name for {@link #getModelAccess()}.
	 *
	 * @see #getModelAccess()
	 */
	String MODEL_ACCESS = "model-access";

	/**
	 * Configuration property name for {@link #getMcpAccess()}.
	 *
	 * @see #getMcpAccess()
	 */
	String MCP_ACCESS = "mcp-access";

	/**
	 * The tools that an agent may use when it works for a user.
	 *
	 * <p>
	 * A user gets what is allowed for all users, and in addition what each role of the user allows. A
	 * tool that is allowed nowhere cannot be used. Every agent may talk to the user and list its own
	 * tools, unless a role forbids it.
	 * </p>
	 *
	 * <p>
	 * An administrator may use every tool. Which data a tool reads and changes is decided by the
	 * rights of the user on the data.
	 * </p>
	 */
	/*
	 * What every agent may do without a grant is RoleToolAccess.IMPLICIT_BASELINE, the tool groups
	 * "interaction" and "introspection". The limit for runs without a user binds an administrator too,
	 * which the help text of that section says.
	 */
	@PropertyGroup
	@Label("Tools")
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	@interface ToolsGroup {
		// Pure marker.
	}

	/**
	 * A tool group collects tools that are allowed or forbidden together.
	 *
	 * <p>
	 * Most tools name their group themselves. Add or change a group only to put a tool into it that
	 * names no group itself (a tool of an MCP server, a TL-Script tool), to put all tools of an MCP
	 * server into it, to move a tool into another group, or to name and describe a group.
	 * </p>
	 *
	 * <p>
	 * A tool without group can be used by nobody, unless it is allowed as a single tool.
	 * </p>
	 */
	@Name(TOOL_GROUPS)
	@Key(GroupMembership.NAME_ATTRIBUTE)
	@EntryTag("group")
	@DisplayMinimized
	Map<String, GroupMembership> getToolGroups();

	/**
	 * What the users with a role may use in addition to what is allowed for all users, and what they
	 * may not use.
	 *
	 * <p>
	 * A user with several roles may use what one of them allows. What one of them forbids, the user
	 * may not use, also if it is allowed elsewhere. A role that is not named here adds nothing.
	 * </p>
	 *
	 * <p>
	 * If a role is named here, the section {@link #getBackgroundAllowlist()} must exist. Without it,
	 * this service does not start.
	 * </p>
	 */
	@Name(TOOL_ACCESS)
	@Key(RoleAccess.NAME_ATTRIBUTE)
	@EntryTag("role")
	@ToolsGroup
	@Label("Per role")
	Map<String, RoleAccess> getToolAccess();

	/**
	 * What every user may use, whatever the roles of the user are.
	 *
	 * <p>
	 * As long as this section is not created, every user may read the model and the data of the
	 * application (the tool groups "Read the model" and "Read data"). If the section is created,
	 * exactly what is chosen in it applies. A section in which nothing is chosen allows no tool for
	 * all users.
	 * </p>
	 *
	 * @see RoleToolAccess#DEFAULT_BASELINE
	 */
	/*
	 * The two capabilities that need no entry are RoleToolAccess.IMPLICIT_BASELINE: "interaction" -
	 * asking a question, loading a skill, delegating - and "introspection" - listTools, the agent
	 * saying which tools and skills it carries. Both reach every role and every run, unattended ones
	 * included; an explicit <deny> still wins over either.
	 *
	 * An item rather than a plain list, and nullable, for the same reason getBackgroundAllowlist() is:
	 * three states have to stay distinguishable.
	 *
	 *   absent  -> RoleToolAccess.DEFAULT_BASELINE, the read-only default an unconfigured application
	 *              gets so that it looks unconfigured rather than broken (#293).
	 *   <baseline/>  -> nothing beyond RoleToolAccess.IMPLICIT_BASELINE. An explicit "no extra grants",
	 *              which the secdemo fixture depends on to keep demonstrating deny-by-default.
	 *   <baseline>..</baseline> -> exactly what is listed, replacing the default entirely.
	 *
	 * Reading an *empty* list as "absent" would make the middle state unsayable, and the default would
	 * then silently widen a policy that had explicitly asked for nothing - the failure mode this layer
	 * refuses to have. A list property cannot express it either way: the engine rejects a nullable
	 * LIST/MAP/ARRAY property outright ("Properties of kind 'LIST', 'MAP', and 'ARRAY' cannot be
	 * nullable"), which is exactly why the background allowlist wraps its grants in an item. This does
	 * the same, and @DefaultContainer keeps the XML an administrator writes unchanged - the <grant>
	 * elements still sit directly inside <baseline>.
	 *
	 * The default is deliberately NOT shipped as XML in tl-ai-core.conf.config.xml. A keyless
	 * configuration list composes additively across configuration files (the engine's
	 * SimpleListStorage seeds itself from the base value and appends), so a shipped <baseline> would be
	 * unioned with an application's own instead of replaced by it - and an application asking for one
	 * capability would silently also get these two. Resolving the default in Java keeps
	 * "an application that writes this element replaces it" exactly true.
	 */
	@Name(BASELINE)
	@Nullable
	@ToolsGroup
	@Label("For all users")
	Baseline getBaseline();

	/**
	 * Setter for {@link #getBaseline()}.
	 */
	void setBaseline(Baseline value);

	/**
	 * What every user may use, whatever the roles of the user are.
	 *
	 * <p>
	 * If nothing is chosen, no tool is allowed for all users.
	 * </p>
	 */
	interface Baseline extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getGrants()}.
		 *
		 * @see #getGrants()
		 */
		String GRANTS = "grants";

		/**
		 * The tool groups and single tools that every user may use.
		 */
		@Name(GRANTS)
		@EntryTag("grant")
		@DefaultContainer
		@EntriesAsSelection
		@Label("Allowed")
		List<Grant> getGrants();
	}

	/**
	 * The limit for a run that no person watches: a scheduled run, a run in the background, or a
	 * subagent that works on its own.
	 *
	 * <p>
	 * Nobody can confirm a tool call of such a run. Therefore the run may use a tool only if this
	 * section allows it and the user for whom the run works may use it. Administrators are limited
	 * too.
	 * </p>
	 *
	 * <p>
	 * Without this section, such a run may only talk to the user and list its tools.
	 * </p>
	 *
	 * @see BackgroundAllowlist
	 */
	/*
	 * Nullable so that "the administrator wrote nothing" stays distinguishable from every declaration
	 * that means something. The allowlist is the whole compensating control for the approval prompt an
	 * unattended run cannot show, so its absent state must not be the permissive one - see
	 * AiToolAccessService.checkBackgroundAllowlistDeclared and RoleToolAccess.allowedInBackground,
	 * which are the boot-time and decision-time halves of that rule.
	 */
	@Name(BACKGROUND_ALLOWLIST)
	@Nullable
	@ToolsGroup
	@Label("For runs without a user")
	BackgroundAllowlist getBackgroundAllowlist();

	/**
	 * Setter for {@link #getBackgroundAllowlist()}.
	 */
	void setBackgroundAllowlist(BackgroundAllowlist value);

	/**
	 * Which agents a user may use.
	 *
	 * <p>
	 * As long as no role is named, every user may use every agent. The users with a named role may
	 * use exactly the agents that their named roles allow. Administrators may always use every agent.
	 * </p>
	 *
	 * @see AgentAccess
	 */
	@Name(AGENT_ACCESS)
	@ItemDefault
	@Label("Agents")
	AgentAccess getAgentAccess();

	/**
	 * Which language models a user may choose for a single request.
	 *
	 * <p>
	 * A request runs on the model of its agent. This section decides which other models a user may
	 * choose instead. As long as nothing is set here, no user can choose another model.
	 * Administrators may always choose every model.
	 * </p>
	 *
	 * @see ModelAccess
	 */
	@Name(MODEL_ACCESS)
	@ItemDefault
	@Label("Models")
	ModelAccess getModelAccess();

	/**
	 * Which MCP servers a user may add to a single request.
	 *
	 * <p>
	 * A request reaches the MCP servers of its agent. This section decides which other servers a
	 * user may add. As long as nothing is set here, no user can add another server. Administrators
	 * may always add every server.
	 * </p>
	 *
	 * @see McpAccess
	 */
	@Name(MCP_ACCESS)
	@ItemDefault
	@Label("MCP servers")
	McpAccess getMcpAccess();

	/**
	 * What a run without a user may use at most.
	 *
	 * <p>
	 * If nothing is chosen and the switch is off, such a run may only talk to the user and list its
	 * tools. This is the strictest setting. A client that connects over MCP or A2A is not limited by
	 * this section, but by its access token.
	 * </p>
	 */
	interface BackgroundAllowlist extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #isAll()}.
		 *
		 * @see #isAll()
		 */
		String ALL = "all";

		/**
		 * Configuration property name for {@link #getGrants()}.
		 *
		 * @see #getGrants()
		 */
		String GRANTS = "grants";

		/**
		 * A run without a user may use everything that the user may use for whom it works. The
		 * selection under {@link #getGrants()} is then ignored.
		 *
		 * <p>
		 * Switch this on only if such runs must have no limit of their own. Nobody confirms the tool
		 * calls of such a run, and this limit is the only protection that replaces the confirmation.
		 * </p>
		 */
		@Name(ALL)
		@Label("Everything the user may use")
		boolean isAll();

		/**
		 * Setter for {@link #isAll()}.
		 */
		void setAll(boolean value);

		/**
		 * The tool groups and single tools that a run without a user may use, if the user for whom it
		 * works may use them too.
		 *
		 * <p>
		 * Ignored if {@link #isAll()} is switched on.
		 * </p>
		 */
		@Name(GRANTS)
		@EntryTag("grant")
		@DefaultContainer
		@EntriesAsSelection
		@Label("Allowed")
		List<Grant> getGrants();
	}

	/**
	 * A tool group: its name and description for people, and the tools that are put into it in
	 * addition.
	 *
	 * <p>
	 * An administrator reads the name and the description when allowing the group. A person reads
	 * them when choosing what a connected application may use.
	 * </p>
	 */
	/*
	 * An entry without tools is legal: a group whose tools assign themselves through
	 * @ToolMethod(group = ...) gets only its presentation here. tl-ai-core declares an entry of this
	 * kind for every group of ToolGroups.ALL; an application overrides single properties of such an
	 * entry by writing an entry with the same name, or adds entries for groups of its own.
	 */
	@DisplayOrder({
		GroupMembership.NAME_ATTRIBUTE,
		GroupMembership.LABEL,
		GroupMembership.DESCRIPTION,
		GroupMembership.TOOLS,
		GroupMembership.SERVERS,
		GroupMembership.PRESELECTED,
	})
	interface GroupMembership extends NamedConfigMandatory {

		/**
		 * Configuration property name for {@link #getTools()}.
		 *
		 * @see #getTools()
		 */
		String TOOLS = "tools";

		/**
		 * Configuration property name for {@link #getServers()}.
		 *
		 * @see #getServers()
		 */
		String SERVERS = "servers";

		/**
		 * Configuration property name for {@link #getLabel()}.
		 *
		 * @see #getLabel()
		 */
		String LABEL = "label";

		/**
		 * Configuration property name for {@link #getDescription()}.
		 *
		 * @see #getDescription()
		 */
		String DESCRIPTION = "description";

		/**
		 * Configuration property name for {@link #isPreselected()}.
		 *
		 * @see #isPreselected()
		 */
		String PRESELECTED = "preselected";

		/**
		 * The tool group that these settings apply to.
		 *
		 * @implNote Redeclared from {@link NamedConfigMandatory} only to carry the option
		 *           annotations; the property itself is inherited. The editor then offers the known
		 *           groups and explains each of them, while the stored value stays the technical
		 *           group name, so a hand-written policy parses unchanged.
		 *
		 * @see AllToolGroups
		 */
		@Override
		@Options(fun = AllToolGroups.class)
		@OptionLabels(ToolGroupResources.class)
		String getName();

		/**
		 * The tools that are put into this group in addition to the tools that name this group
		 * themselves.
		 *
		 * <p>
		 * Choose a tool here only if it names no group itself (a tool of a connected MCP server, a
		 * TL-Script tool), or to move it from the group it names itself into this group. A tool that
		 * is not chosen keeps the group that it names itself. The name of a tool in the list is
		 * followed by the group it is in at present.
		 * </p>
		 *
		 * @see AllToolNames
		 */
		@Name(TOOLS)
		@Format(CommaSeparatedStrings.class)
		@Options(fun = AllToolNames.class)
		@OptionLabels(ToolNameResources.class)
		List<String> getTools();

		/**
		 * Setter for {@link #getTools()}.
		 */
		void setTools(List<String> value);

		/**
		 * The MCP servers whose tools all belong to this group, by name.
		 *
		 * <p>
		 * This includes the tools a server offers only after a person signed in. A tool that a group
		 * lists by its own name belongs to that group instead.
		 * </p>
		 *
		 * @see AllMcpServerNames
		 */
		@Name(SERVERS)
		@Format(CommaSeparatedStrings.class)
		@Options(fun = AllMcpServerNames.class)
		List<String> getServers();

		/**
		 * Setter for {@link #getServers()}.
		 */
		void setServers(List<String> value);

		/**
		 * The name of this group for people, in the language of the user.
		 *
		 * <p>
		 * Without it, the group is displayed with its technical name.
		 * </p>
		 */
		@Name(LABEL)
		@Nullable
		ResKey getLabel();

		/**
		 * Setter for {@link #getLabel()}.
		 */
		void setLabel(ResKey value);

		/**
		 * One sentence that says what an agent or a connected application can do if this group is
		 * allowed.
		 *
		 * <p>
		 * Say what the group allows, not how it is built. Start with "Privileged" if the group gives
		 * far-reaching rights.
		 * </p>
		 */
		@Name(DESCRIPTION)
		@Nullable
		ResKey getDescription();

		/**
		 * Setter for {@link #getDescription()}.
		 */
		void setDescription(ResKey value);

		/**
		 * Whether this group is selected already when a person chooses what a connected application
		 * may use.
		 *
		 * <p>
		 * Switch this on only for groups that read nothing and change nothing outside the application.
		 * </p>
		 */
		@Name(PRESELECTED)
		boolean isPreselected();

		/**
		 * Setter for {@link #isPreselected()}.
		 */
		void setPreselected(boolean value);
	}

	/**
	 * What the users with one role may use in addition to what is allowed for all users, and what
	 * they may not use.
	 */
	@DisplayOrder({
		RoleAccess.NAME_ATTRIBUTE,
		RoleAccess.GRANTS,
		RoleAccess.DENIES,
	})
	interface RoleAccess extends NamedConfigMandatory {

		/**
		 * Configuration property name for {@link #getGrants()}.
		 *
		 * @see #getGrants()
		 */
		String GRANTS = "grants";

		/**
		 * Configuration property name for {@link #getDenies()}.
		 *
		 * @see #getDenies()
		 */
		String DENIES = "denies";

		/**
		 * The role that these settings apply to.
		 *
		 * @implNote Redeclared from {@link NamedConfigMandatory} only to carry the option
		 *           annotation; the property itself is inherited. The editor then offers the roles
		 *           of the application instead of a text field, while the stored value stays the
		 *           role name, so a hand-written policy parses unchanged.
		 *
		 * @see AllSecurityRoles
		 */
		@Override
		@Options(fun = AllSecurityRoles.class)
		String getName();

		/**
		 * The tool groups and single tools that the users with this role may use, in addition to what
		 * is allowed for all users.
		 */
		@Name(GRANTS)
		@EntryTag("grant")
		@EntriesAsSelection
		@Label("Allowed")
		List<Grant> getGrants();

		/**
		 * The tool groups and single tools that the users with this role may not use.
		 *
		 * <p>
		 * This always wins: over what this role allows, over what another role of the same user
		 * allows, and over what is allowed for all users.
		 * </p>
		 */
		@Name(DENIES)
		@EntryTag("deny")
		@EntriesAsSelection
		@Label("Forbidden")
		List<Grant> getDenies();
	}

	/**
	 * A choice of tools: whole tool groups, or single tools.
	 *
	 * @implNote One stored entry names either one tool group or single tools, never both and never
	 *           nothing, see {@link AiToolAccessService#underspecifiedEntries(ToolAccessPolicy)}.
	 */
	interface Grant extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getGroup()}.
		 *
		 * @see #getGroup()
		 */
		String GROUP = "group";

		/**
		 * Configuration property name for {@link #getTools()}.
		 *
		 * @see #getTools()
		 */
		String TOOLS = "tools";

		/**
		 * Whole tool groups. A group stands for all tools that are in it, also for a tool that is put
		 * into the group later.
		 *
		 * @see ToolGroups
		 * @see AllToolGroups
		 */
		/*
		 * The editor offers the known groups and explains each of them, while the stored value stays
		 * the technical group name, so a hand-written policy parses unchanged. One entry holds one
		 * group; the label is in the plural because the form edits the list of entries as one selection
		 * of groups (EntriesAsSelection).
		 */
		@Name(GROUP)
		@Label("Groups")
		@Options(fun = AllToolGroups.class)
		@OptionLabels(ToolGroupResources.class)
		String getGroup();

		/**
		 * Setter for {@link #getGroup()}.
		 */
		void setGroup(String value);

		/**
		 * Single tools, where a whole tool group is too much. The name of a tool in the list is
		 * followed by the group it is in.
		 *
		 * @see AllToolNames
		 */
		@Name(TOOLS)
		@Format(CommaSeparatedStrings.class)
		@Options(fun = AllToolNames.class)
		@OptionLabels(ToolNameResources.class)
		@Label("Single tools")
		List<String> getTools();

		/**
		 * Setter for {@link #getTools()}.
		 */
		void setTools(List<String> value);
	}

	/*
	 * The three sections below - agents, models, MCP servers - answer the same shape of question as
	 * <tool-access> and are deliberately written in the same idiom: a role entry with <grants> and
	 * <denies>, a deny that wins over every grant, and nothing granted that is not named.
	 *
	 * What an administrator writes:
	 *
	 *     <agent-access default="all">
	 *         <role name="SalesUser">
	 *             <grants><grant agents="sales-assistant, planner"/></grants>
	 *             <denies><deny agents="framework-wiring-agent"/></denies>
	 *         </role>
	 *     </agent-access>
	 *     <model-access default="assigned">
	 *         <role name="SalesUser"><grants><grant models="claude-haiku-4-5"/></grants></role>
	 *     </model-access>
	 *     <mcp-access default="agent">
	 *         <role name="SalesUser"><grants><grant servers="internal-docs"/></grants></role>
	 *     </mcp-access>
	 *
	 * Two rules decide, and they are the same in all three sections:
	 *
	 *   * A deny from any held role wins, always - over every grant of every other held role, and over
	 *     the section default.
	 *   * A user one of whose roles this section names is bounded by what their named roles grant. The
	 *     default no longer applies to them; it is what everybody else gets.
	 *
	 * That second rule is why "default" and role entries can sit in the same section without
	 * contradicting each other: naming a role restricts the holders of that role and nobody else, which
	 * is what an administrator adding one restricted role to a running application means. A role entry
	 * with no grants is therefore how "this role may use none of them" is said.
	 *
	 * The defaults differ per dimension, and each is the least surprising safe answer for its own
	 * question rather than a uniform one:
	 *
	 *   agents: "all"       - an agent is a persona, and an application that configured nothing has
	 *                         always offered all of them.
	 *   models: "assigned"  - a model choice is a cost and a capability decision, so the request runs on
	 *                         what the agent is assigned until an administrator hands the choice out.
	 *   MCP servers: "agent"- attaching a server is egress the administrator did not plan for that turn,
	 *                         so a request reaches the agent's own servers and no others.
	 *
	 * Unlike <tool-access> there is no group vocabulary and no baseline here: an agent, a model and an
	 * MCP server are each named individually, because there is no classification of them that anybody
	 * has agreed on. See the developer article ai/security/run-access.
	 */

	/**
	 * Which agents a user may use.
	 *
	 * <p>
	 * As long as no role is named, every user may use every agent. The users with a named role may
	 * use exactly the agents that their named roles allow. Administrators may always use every agent.
	 * </p>
	 */
	interface AgentAccess extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getDefault()}.
		 *
		 * @see #getDefault()
		 */
		String DEFAULT = "default";

		/**
		 * Configuration property name for {@link #getRoles()}.
		 *
		 * @see #getRoles()
		 */
		String ROLES = "roles";

		/**
		 * Which agents a user may use who has none of the roles named under {@link #getRoles()}.
		 */
		@Name(DEFAULT)
		@FormattedDefault("all")
		@Label("Without a named role")
		AgentDefault getDefault();

		/**
		 * Setter for {@link #getDefault()}.
		 */
		void setDefault(AgentDefault value);

		/**
		 * The roles with a rule of their own.
		 *
		 * <p>
		 * A user with a role that is named here may use exactly the agents that the named roles of
		 * the user allow. {@link #getDefault()} does not apply to this user. A user with several
		 * named roles may use everything that one of them allows. What one of them forbids, the user
		 * may not use.
		 * </p>
		 */
		@Name(ROLES)
		@Key(AgentRoleAccess.NAME_ATTRIBUTE)
		@EntryTag("role")
		@DefaultContainer
		@Label("Per role")
		Map<String, AgentRoleAccess> getRoles();
	}

	/**
	 * Which agents a user may use who has no role with a rule of its own.
	 */
	enum AgentDefault implements ExternallyNamed {

		/** Every agent of the application. */
		ALL("all"),

		/** No agent. Only the users with a named role may use an agent. */
		NONE("none");

		private final String _externalName;

		private AgentDefault(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/**
	 * Which agents the users with one role may use, and which they may not use.
	 */
	@DisplayOrder({
		AgentRoleAccess.NAME_ATTRIBUTE,
		AgentRoleAccess.GRANTS,
		AgentRoleAccess.DENIES,
	})
	interface AgentRoleAccess extends NamedConfigMandatory {

		/**
		 * Configuration property name for {@link #getGrants()}.
		 *
		 * @see #getGrants()
		 */
		String GRANTS = "grants";

		/**
		 * Configuration property name for {@link #getDenies()}.
		 *
		 * @see #getDenies()
		 */
		String DENIES = "denies";

		/**
		 * The role that these settings apply to.
		 *
		 * @implNote Redeclared from {@link NamedConfigMandatory} only to carry the option
		 *           annotation; the property itself is inherited.
		 *
		 * @see AllSecurityRoles
		 */
		@Override
		@Options(fun = AllSecurityRoles.class)
		String getName();

		/**
		 * The agents that the users with this role may use.
		 *
		 * <p>
		 * If nothing is chosen, this role allows no agent.
		 * </p>
		 */
		@Name(GRANTS)
		@EntryTag("grant")
		@EntriesAsSelection
		@Label("Allowed")
		List<AgentGrant> getGrants();

		/**
		 * The agents that the users with this role may not use.
		 *
		 * <p>
		 * This always wins, also over what another role of the same user allows.
		 * </p>
		 */
		@Name(DENIES)
		@EntryTag("deny")
		@EntriesAsSelection
		@Label("Forbidden")
		List<AgentGrant> getDenies();
	}

	/**
	 * A choice of agents.
	 */
	interface AgentGrant extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getAgents()}.
		 *
		 * @see #getAgents()
		 */
		String AGENTS = "agents";

		/**
		 * The agents, by name.
		 *
		 * @see AllAgentNames
		 */
		@Name(AGENTS)
		@Format(CommaSeparatedStrings.class)
		@Options(fun = AllAgentNames.class)
		List<String> getAgents();

		/**
		 * Setter for {@link #getAgents()}.
		 */
		void setAgents(List<String> value);
	}

	/**
	 * Which language models a user may choose for a single request.
	 *
	 * <p>
	 * A request runs on the model of its agent. This section decides which other models a user may
	 * choose instead. Administrators may always choose every model.
	 * </p>
	 */
	interface ModelAccess extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getDefault()}.
		 *
		 * @see #getDefault()
		 */
		String DEFAULT = "default";

		/**
		 * Configuration property name for {@link #getRoles()}.
		 *
		 * @see #getRoles()
		 */
		String ROLES = "roles";

		/**
		 * Which models a user may choose who has none of the roles named under {@link #getRoles()}.
		 */
		@Name(DEFAULT)
		@FormattedDefault("assigned")
		@Label("Without a named role")
		ModelDefault getDefault();

		/**
		 * Setter for {@link #getDefault()}.
		 */
		void setDefault(ModelDefault value);

		/**
		 * The roles with a rule of their own.
		 *
		 * <p>
		 * A user with a role that is named here may choose the models that the named roles of the
		 * user allow, in addition to the model of the agent. {@link #getDefault()} does not apply to
		 * this user. A user with several named roles may choose everything that one of them allows.
		 * What one of them forbids, the user may not use.
		 * </p>
		 */
		@Name(ROLES)
		@Key(ModelRoleAccess.NAME_ATTRIBUTE)
		@EntryTag("role")
		@DefaultContainer
		@Label("Per role")
		Map<String, ModelRoleAccess> getRoles();
	}

	/**
	 * Which models a user may choose who has no role with a rule of its own.
	 */
	/*
	 * NONE and ASSIGNED accept the same requests: the model an agent is assigned is not a choice and is
	 * accepted under every setting (rule 3 of RoleAccessPolicy). They differ in what a client is
	 * offered, see RoleAccessPolicy.offersAgentChoice().
	 */
	enum ModelDefault implements ExternallyNamed {

		/** A request runs on the model of its agent. The user is offered this model and no other. */
		@Label("Only the model of the agent")
		ASSIGNED("assigned"),

		/** Every model that is configured in the application. */
		ALL("all"),

		/** No model is offered to the user. A request still runs on the model of its agent. */
		NONE("none");

		private final String _externalName;

		private ModelDefault(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/**
	 * Which models the users with one role may choose, and which they may not use.
	 */
	@DisplayOrder({
		ModelRoleAccess.NAME_ATTRIBUTE,
		ModelRoleAccess.GRANTS,
		ModelRoleAccess.DENIES,
	})
	interface ModelRoleAccess extends NamedConfigMandatory {

		/**
		 * Configuration property name for {@link #getGrants()}.
		 *
		 * @see #getGrants()
		 */
		String GRANTS = "grants";

		/**
		 * Configuration property name for {@link #getDenies()}.
		 *
		 * @see #getDenies()
		 */
		String DENIES = "denies";

		/**
		 * The role that these settings apply to.
		 *
		 * @implNote Redeclared from {@link NamedConfigMandatory} only to carry the option
		 *           annotation; the property itself is inherited.
		 *
		 * @see AllSecurityRoles
		 */
		@Override
		@Options(fun = AllSecurityRoles.class)
		String getName();

		/**
		 * The models that the users with this role may choose, in addition to the model of the agent.
		 *
		 * <p>
		 * If nothing is chosen, this role allows no other model.
		 * </p>
		 */
		@Name(GRANTS)
		@EntryTag("grant")
		@EntriesAsSelection
		@Label("Allowed")
		List<ModelGrant> getGrants();

		/**
		 * The models that the users with this role may not use.
		 *
		 * <p>
		 * This always wins, also over what another role of the same user allows. If the model of an
		 * agent is forbidden, the users with this role cannot use this agent.
		 * </p>
		 */
		@Name(DENIES)
		@EntryTag("deny")
		@EntriesAsSelection
		@Label("Forbidden")
		List<ModelGrant> getDenies();
	}

	/**
	 * A choice of models.
	 */
	interface ModelGrant extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getModels()}.
		 *
		 * @see #getModels()
		 */
		String MODELS = "models";

		/**
		 * The models, by name.
		 *
		 * @see AllModelNames
		 */
		@Name(MODELS)
		@Format(CommaSeparatedStrings.class)
		@Options(fun = AllModelNames.class)
		List<String> getModels();

		/**
		 * Setter for {@link #getModels()}.
		 */
		void setModels(List<String> value);
	}

	/**
	 * Which MCP servers a user may add to a single request.
	 *
	 * <p>
	 * A request reaches the MCP servers of its agent. This section decides which other servers a
	 * user may add. Administrators may always add every server.
	 * </p>
	 */
	interface McpAccess extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getDefault()}.
		 *
		 * @see #getDefault()
		 */
		String DEFAULT = "default";

		/**
		 * Configuration property name for {@link #getRoles()}.
		 *
		 * @see #getRoles()
		 */
		String ROLES = "roles";

		/**
		 * Which MCP servers a user may add who has none of the roles named under {@link #getRoles()}.
		 */
		@Name(DEFAULT)
		@FormattedDefault("agent")
		@Label("Without a named role")
		McpDefault getDefault();

		/**
		 * Setter for {@link #getDefault()}.
		 */
		void setDefault(McpDefault value);

		/**
		 * The roles with a rule of their own.
		 *
		 * <p>
		 * A user with a role that is named here may add the MCP servers that the named roles of the
		 * user allow, in addition to the servers of the agent. {@link #getDefault()} does not apply to
		 * this user. A user with several named roles may add everything that one of them allows. What
		 * one of them forbids, the user may not use.
		 * </p>
		 */
		@Name(ROLES)
		@Key(McpRoleAccess.NAME_ATTRIBUTE)
		@EntryTag("role")
		@DefaultContainer
		@Label("Per role")
		Map<String, McpRoleAccess> getRoles();
	}

	/**
	 * Which MCP servers a user may add who has no role with a rule of its own.
	 */
	/*
	 * NONE and AGENT accept the same requests: a server an agent declares is not a choice and is
	 * reached under every setting (rule 3 of RoleAccessPolicy). They differ in what a client is
	 * offered, see RoleAccessPolicy.offersAgentChoice().
	 */
	enum McpDefault implements ExternallyNamed {

		/** A request reaches the MCP servers of its agent. The user is offered these and no others. */
		@Label("Only the servers of the agent")
		AGENT("agent"),

		/** Every MCP server that is configured in the application. */
		ALL("all"),

		/** No server is offered to the user. A request still reaches the MCP servers of its agent. */
		NONE("none");

		private final String _externalName;

		private McpDefault(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/**
	 * Which MCP servers the users with one role may add, and which they may not use.
	 */
	@DisplayOrder({
		McpRoleAccess.NAME_ATTRIBUTE,
		McpRoleAccess.GRANTS,
		McpRoleAccess.DENIES,
	})
	interface McpRoleAccess extends NamedConfigMandatory {

		/**
		 * Configuration property name for {@link #getGrants()}.
		 *
		 * @see #getGrants()
		 */
		String GRANTS = "grants";

		/**
		 * Configuration property name for {@link #getDenies()}.
		 *
		 * @see #getDenies()
		 */
		String DENIES = "denies";

		/**
		 * The role that these settings apply to.
		 *
		 * @implNote Redeclared from {@link NamedConfigMandatory} only to carry the option
		 *           annotation; the property itself is inherited.
		 *
		 * @see AllSecurityRoles
		 */
		@Override
		@Options(fun = AllSecurityRoles.class)
		String getName();

		/**
		 * The MCP servers that the users with this role may add, in addition to the servers of the
		 * agent.
		 *
		 * <p>
		 * If nothing is chosen, this role allows no other server.
		 * </p>
		 */
		@Name(GRANTS)
		@EntryTag("grant")
		@EntriesAsSelection
		@Label("Allowed")
		List<McpGrant> getGrants();

		/**
		 * The MCP servers that the users with this role may not use.
		 *
		 * <p>
		 * This always wins, also over what another role of the same user allows. If a server of an
		 * agent is forbidden, the users with this role cannot use this agent.
		 * </p>
		 */
		@Name(DENIES)
		@EntryTag("deny")
		@EntriesAsSelection
		@Label("Forbidden")
		List<McpGrant> getDenies();
	}

	/**
	 * A choice of MCP servers.
	 */
	interface McpGrant extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getServers()}.
		 *
		 * @see #getServers()
		 */
		String SERVERS = "servers";

		/**
		 * The MCP servers, by name.
		 *
		 * @see AllMcpServerNames
		 */
		@Name(SERVERS)
		@Format(CommaSeparatedStrings.class)
		@Options(fun = AllMcpServerNames.class)
		List<String> getServers();

		/**
		 * Setter for {@link #getServers()}.
		 */
		void setServers(List<String> value);
	}
}
