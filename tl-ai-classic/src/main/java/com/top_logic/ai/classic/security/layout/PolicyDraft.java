/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.security.layout;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.RoleAccessPolicy.Dimension;
import com.top_logic.ai.core.security.RoleToolAccess;
import com.top_logic.ai.core.security.ToolAccessExplanation;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.ai.core.security.ToolAccessPolicy.AgentDefault;
import com.top_logic.ai.core.security.ToolAccessPolicy.AgentGrant;
import com.top_logic.ai.core.security.ToolAccessPolicy.AgentRoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.BackgroundAllowlist;
import com.top_logic.ai.core.security.ToolAccessPolicy.Baseline;
import com.top_logic.ai.core.security.ToolAccessPolicy.Grant;
import com.top_logic.ai.core.security.ToolAccessPolicy.GroupMembership;
import com.top_logic.ai.core.security.ToolAccessPolicy.McpDefault;
import com.top_logic.ai.core.security.ToolAccessPolicy.McpGrant;
import com.top_logic.ai.core.security.ToolAccessPolicy.McpRoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.ModelDefault;
import com.top_logic.ai.core.security.ToolAccessPolicy.ModelGrant;
import com.top_logic.ai.core.security.ToolAccessPolicy.ModelRoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.ai.core.security.ToolAccessRule;

/**
 * The policy an administrator is editing, and the states the editor shows instead of raw entries.
 *
 * <p>
 * Every state below is a projection of the stored policy, never a second model of it: reading one
 * inspects the entries, setting one rewrites them. What is saved is therefore exactly what a policy
 * written by hand looks like, and opening the editor and saving it again changes nothing.
 * </p>
 */
/*
 * The draft is a copy of the service configuration itself rather than a parallel object graph, and that
 * is the load-bearing decision of this editor. The controls do not resemble the stored format at all -
 * a tri-state per capability, three named baseline states - and the honest way to build that without a
 * second format is to make every control a *question about* and an *edit of* the real configuration
 * item. A parallel model would need a converter in each direction, and the round-trip test would then
 * be testing the converter rather than the policy.
 *
 * Grants and denies are two stored lists and one control: a capability is a tri-state, empty for "this
 * role says nothing", ticked for granted, and the third state for forbidden. The mutual exclusion the
 * two lists need is therefore structural rather than a listener correcting a second checkbox, and the
 * empty state keeps its natural reading, "this role does not grant it", instead of being a middle value
 * on a scale. The three states are exactly what the storage can say about one capability, so nothing is
 * projected away.
 *
 * Setting a state that is already there is a no-op everywhere, deliberately: the editor is opened on a
 * hand-written policy, and re-saving it must not reorder its lists.
 */
public class PolicyDraft {

	/**
	 * What every account gets in addition to what its roles grant.
	 */
	/*
	 * The three states of the <baseline> element, which the raw editor renders as "an empty box" and "a
	 * box with entries" and cannot distinguish "absent" from "empty" at all.
	 *
	 * The choice is held here rather than derived from the element on every read, because CUSTOM with
	 * nothing chosen yet and NOTHING are the same element. Deriving it made the "own list" button
	 * unclickable: it wrote an empty element, the next read called that NOTHING, and the form came back
	 * in the state the user had just left.
	 */
	public enum BaselineChoice {

		/** The shipped read-only default: every account may read the model and the data. */
		DEFAULT,

		/** Nothing. Only what a role grants, plus the two capabilities no policy can withhold. */
		NOTHING,

		/** Exactly the chosen capabilities, replacing the default entirely. */
		CUSTOM;
	}

	/**
	 * The upper limit for runs that have nobody to confirm a tool call.
	 */
	/*
	 * The same three states, plus the difference that the absent one is invalid here rather than a
	 * default: the allowlist is the compensating control for the approval prompt an unattended run cannot
	 * show, so silence must not be the permissive answer.
	 */
	public enum BackgroundChoice {

		/** Not stated. Invalid as soon as the policy names a role, and refused when applied. */
		UNDECLARED,

		/** No limit of their own: such runs reach whatever the acting account's roles grant. */
		ALL,

		/** Only the chosen capabilities and tools. */
		CUSTOM;
	}

	private final AiToolAccessService.Config<?> _config;

	private final AiToolAccessService.Config<?> _saved;

	private BaselineChoice _baselineChoice;

	private BackgroundChoice _backgroundChoice;

	/**
	 * Creates a draft of the given policy.
	 *
	 * @param saved
	 *        The policy as the configuration files say it. Copied, so that editing the draft leaves the
	 *        application's own configuration item untouched until it is written.
	 */
	public PolicyDraft(AiToolAccessService.Config<?> saved) {
		_saved = saved;
		_config = TypedConfiguration.copy(saved);
		_baselineChoice = readBaselineChoice();
		_backgroundChoice = readBackgroundChoice();
	}

	private PolicyDraft(PolicyDraft original) {
		_saved = original._saved;
		_config = TypedConfiguration.copy(original._config);
		_baselineChoice = original._baselineChoice;
		_backgroundChoice = original._backgroundChoice;
	}

	/**
	 * An independent copy of this draft, compared against the same saved policy.
	 *
	 * <p>
	 * What an undo step goes back to: editing either draft afterwards leaves the other one alone.
	 * </p>
	 */
	public PolicyDraft copy() {
		return new PolicyDraft(this);
	}

	/** The policy being edited, ready to be written as a service configuration. */
	public AiToolAccessService.Config<?> config() {
		return _config;
	}

	/**
	 * Whether this draft says exactly what the given one says.
	 *
	 * <p>
	 * An edit that changes nothing - setting a cell to the state it has - is not a step an administrator
	 * would want to undo.
	 * </p>
	 */
	public boolean sameAs(PolicyDraft other) {
		return _baselineChoice == other._baselineChoice && _backgroundChoice == other._backgroundChoice
			&& ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(_config, other._config);
	}

	/** Whether the draft differs from the policy it was created from. */
	public boolean isModified() {
		return !ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(_saved, _config);
	}

	/** The roles the policy configures, in the order they are shown. */
	public List<String> roleNames() {
		return new ArrayList<>(new TreeSet<>(_config.getToolAccess().keySet()));
	}

	/**
	 * The roles any of the four sections configures, in the order they are shown.
	 *
	 * <p>
	 * The union, unlike {@link #roleNames()}: a role may be restricted in which agents it runs without
	 * being restricted in which tools it uses, and the section that shows it has to see it.
	 * </p>
	 */
	public List<String> runRoleNames() {
		return new ArrayList<>(AiToolAccessService.configuredRoles(_config));
	}

	/** What the given section admits from a user none of whose roles it names. */
	public Object sectionDefault(Dimension dimension) {
		switch (dimension) {
			case MODEL:
				return _config.getModelAccess().getDefault();
			case MCP_SERVER:
				return _config.getMcpAccess().getDefault();
			default:
				return _config.getAgentAccess().getDefault();
		}
	}

	/**
	 * Puts the given section's default into the given state.
	 *
	 * @param dimension
	 *        Which section to change.
	 * @param value
	 *        One of that section's own choices. Anything else is ignored.
	 */
	public void setSectionDefault(Dimension dimension, Object value) {
		if (value instanceof AgentDefault agentDefault) {
			_config.getAgentAccess().setDefault(agentDefault);
		} else if (value instanceof ModelDefault modelDefault) {
			_config.getModelAccess().setDefault(modelDefault);
		} else if (value instanceof McpDefault mcpDefault) {
			_config.getMcpAccess().setDefault(mcpDefault);
		}
	}

	/** The choices the given section's default can take, in the order they are offered. */
	public static List<?> sectionDefaults(Dimension dimension) {
		switch (dimension) {
			case MODEL:
				return List.of(ModelDefault.values());
			case MCP_SERVER:
				return List.of(McpDefault.values());
			default:
				return List.of(AgentDefault.values());
		}
	}

	/**
	 * What the named role may use in the given section.
	 *
	 * @param dimension
	 *        Which section to read.
	 * @param roleName
	 *        The role to ask about.
	 * @param denies
	 *        Whether to read the refusals rather than the permissions.
	 * @return The names, in a stable order; empty for a role the section does not configure.
	 */
	public List<String> runNames(Dimension dimension, String roleName, boolean denies) {
		return new ArrayList<>(entryNames(dimension, roleName, denies));
	}

	/**
	 * Puts what the named role may use in the given section.
	 *
	 * <p>
	 * Writing the names that are already there is a no-op, so opening the editor on a hand-written
	 * policy and saving it again leaves its entries as they were. Writing a different set replaces
	 * them with one entry holding all of them, which is the shape this editor produces.
	 * </p>
	 *
	 * @param dimension
	 *        Which section to change.
	 * @param roleName
	 *        The role to change. An entry is created for it if the section has none.
	 * @param denies
	 *        Whether to write the refusals rather than the permissions.
	 * @param names
	 *        The names the role may - or may never - use.
	 */
	public void setRunNames(Dimension dimension, String roleName, boolean denies, List<String> names) {
		Set<String> wanted = new LinkedHashSet<>(names);
		if (wanted.equals(entryNames(dimension, roleName, denies))
			&& (!wanted.isEmpty() || isRunRestricted(dimension, roleName))) {
			// Writing what is already stored is a no-op, so that opening the editor on a hand-written
			// policy and saving it again leaves its entries alone. The exception is an empty write to
			// a role the section does not name yet: there the entry itself is the decision.
			return;
		}
		switch (dimension) {
			case MODEL: {
				ModelRoleAccess role = _config.getModelAccess().getRoles()
					.computeIfAbsent(roleName, PolicyDraft::newModelRole);
				List<ModelGrant> entries = denies ? role.getDenies() : role.getGrants();
				entries.clear();
				if (!wanted.isEmpty()) {
					ModelGrant entry = TypedConfiguration.newConfigItem(ModelGrant.class);
					entry.setModels(new ArrayList<>(wanted));
					entries.add(entry);
				}
				break;
			}
			case MCP_SERVER: {
				McpRoleAccess role = _config.getMcpAccess().getRoles()
					.computeIfAbsent(roleName, PolicyDraft::newMcpRole);
				List<McpGrant> entries = denies ? role.getDenies() : role.getGrants();
				entries.clear();
				if (!wanted.isEmpty()) {
					McpGrant entry = TypedConfiguration.newConfigItem(McpGrant.class);
					entry.setServers(new ArrayList<>(wanted));
					entries.add(entry);
				}
				break;
			}
			default: {
				AgentRoleAccess role = _config.getAgentAccess().getRoles()
					.computeIfAbsent(roleName, PolicyDraft::newAgentRole);
				List<AgentGrant> entries = denies ? role.getDenies() : role.getGrants();
				entries.clear();
				if (!wanted.isEmpty()) {
					AgentGrant entry = TypedConfiguration.newConfigItem(AgentGrant.class);
					entry.setAgents(new ArrayList<>(wanted));
					entries.add(entry);
				}
				break;
			}
		}
	}

	/**
	 * What the named role says about one name of the given section.
	 *
	 * @param dimension
	 *        Which section to read.
	 * @param roleName
	 *        The role to ask about.
	 * @param name
	 *        The agent, model or server.
	 * @return The state, never <code>null</code>; {@link CellState#ABSENT} for a role the section does
	 *         not name. A name in both lists reads as {@link CellState#DENIED}, because that is what the
	 *         policy enforces.
	 */
	public CellState runCellState(Dimension dimension, String roleName, String name) {
		if (entryNames(dimension, roleName, true).contains(name)) {
			return CellState.DENIED;
		}
		return entryNames(dimension, roleName, false).contains(name) ? CellState.GRANTED : CellState.ABSENT;
	}

	/**
	 * Puts what the named role says about one name of the given section into the given state.
	 *
	 * <p>
	 * Only for a role the section already names. Writing a cell of a role it does not name would
	 * restrict that role to the one name, which is a decision the editor makes the administrator take
	 * explicitly through {@link #setRunRestricted(Dimension, String, boolean)}. Emptying the last cell of
	 * a role leaves its entry in place, which restricts it to nothing - it never widens it back to the
	 * section default.
	 * </p>
	 *
	 * @param dimension
	 *        Which section to change.
	 * @param roleName
	 *        The role to change.
	 * @param name
	 *        The agent, model or server.
	 * @param state
	 *        The state to reach. Never <code>null</code>.
	 * @return Whether the role is named, and the state could therefore be written.
	 */
	public boolean setRunCellState(Dimension dimension, String roleName, String name, CellState state) {
		if (!isRunRestricted(dimension, roleName)) {
			return false;
		}
		if (runCellState(dimension, roleName, name) == state) {
			return true;
		}
		List<String> grants = runNames(dimension, roleName, false);
		List<String> denies = runNames(dimension, roleName, true);
		grants.remove(name);
		denies.remove(name);
		if (state == CellState.GRANTED) {
			grants.add(name);
		} else if (state == CellState.DENIED) {
			denies.add(name);
		}
		setRunNames(dimension, roleName, false, grants);
		setRunNames(dimension, roleName, true, denies);
		return true;
	}

	/**
	 * Every name the given section mentions, granted or denied, in a stable order.
	 *
	 * <p>
	 * A hand-written policy may name something the application does not have. Such a name has to stay
	 * visible, so that it can be seen and removed rather than dropped silently.
	 * </p>
	 */
	public Set<String> mentionedNames(Dimension dimension) {
		Set<String> result = new TreeSet<>();
		for (String roleName : runRoleNames()) {
			result.addAll(entryNames(dimension, roleName, false));
			result.addAll(entryNames(dimension, roleName, true));
		}
		return result;
	}

	/**
	 * Whether the given section names the given role at all.
	 *
	 * <p>
	 * Not the same as "grants or denies something": a role entry with no names is how "this role may
	 * use none of them" is said, and a view that counted names would report such a role as
	 * unrestricted - the opposite of what the policy does with it.
	 * </p>
	 *
	 * @param dimension
	 *        Which section to read.
	 * @param roleName
	 *        The role to ask about.
	 */
	public boolean isRunRestricted(Dimension dimension, String roleName) {
		switch (dimension) {
			case MODEL:
				return _config.getModelAccess().getRoles().containsKey(roleName);
			case MCP_SERVER:
				return _config.getMcpAccess().getRoles().containsKey(roleName);
			default:
				return _config.getAgentAccess().getRoles().containsKey(roleName);
		}
	}

	/**
	 * Takes the given role into the given section, or out of it.
	 *
	 * <p>
	 * Taking it in with nothing named is a decision and not an omission - it is the shape that says
	 * "this role may use none of them" - so it has to be reachable from an editor and not only from a
	 * hand-written file. Taking it out returns its holders to the section default and drops whatever
	 * the entry named.
	 * </p>
	 *
	 * @param dimension
	 *        Which section to change.
	 * @param roleName
	 *        The role to take in or out.
	 * @param restricted
	 *        Whether the section is to name the role.
	 */
	public void setRunRestricted(Dimension dimension, String roleName, boolean restricted) {
		if (restricted == isRunRestricted(dimension, roleName)) {
			return;
		}
		switch (dimension) {
			case MODEL:
				if (restricted) {
					_config.getModelAccess().getRoles().put(roleName, newModelRole(roleName));
				} else {
					_config.getModelAccess().getRoles().remove(roleName);
				}
				break;
			case MCP_SERVER:
				if (restricted) {
					_config.getMcpAccess().getRoles().put(roleName, newMcpRole(roleName));
				} else {
					_config.getMcpAccess().getRoles().remove(roleName);
				}
				break;
			default:
				if (restricted) {
					_config.getAgentAccess().getRoles().put(roleName, newAgentRole(roleName));
				} else {
					_config.getAgentAccess().getRoles().remove(roleName);
				}
				break;
		}
	}

	/** The names one role's entries of the given section hold, in the order they are stored. */
	private Set<String> entryNames(Dimension dimension, String roleName, boolean denies) {
		Set<String> result = new LinkedHashSet<>();
		switch (dimension) {
			case MODEL: {
				ModelRoleAccess role = _config.getModelAccess().getRoles().get(roleName);
				if (role != null) {
					for (ModelGrant entry : denies ? role.getDenies() : role.getGrants()) {
						result.addAll(entry.getModels());
					}
				}
				break;
			}
			case MCP_SERVER: {
				McpRoleAccess role = _config.getMcpAccess().getRoles().get(roleName);
				if (role != null) {
					for (McpGrant entry : denies ? role.getDenies() : role.getGrants()) {
						result.addAll(entry.getServers());
					}
				}
				break;
			}
			default: {
				AgentRoleAccess role = _config.getAgentAccess().getRoles().get(roleName);
				if (role != null) {
					for (AgentGrant entry : denies ? role.getDenies() : role.getGrants()) {
						result.addAll(entry.getAgents());
					}
				}
				break;
			}
		}
		return result;
	}

	private static AgentRoleAccess newAgentRole(String roleName) {
		AgentRoleAccess role = TypedConfiguration.newConfigItem(AgentRoleAccess.class);
		role.setName(roleName);
		return role;
	}

	private static ModelRoleAccess newModelRole(String roleName) {
		ModelRoleAccess role = TypedConfiguration.newConfigItem(ModelRoleAccess.class);
		role.setName(roleName);
		return role;
	}

	private static McpRoleAccess newMcpRole(String roleName) {
		McpRoleAccess role = TypedConfiguration.newConfigItem(McpRoleAccess.class);
		role.setName(roleName);
		return role;
	}

	/** The entry of the named role, or <code>null</code> if the policy has none. */
	public RoleAccess role(String roleName) {
		return _config.getToolAccess().get(roleName);
	}

	/** Whether the tool access section has an entry for the named role. */
	public boolean isToolAccessNamed(String roleName) {
		return _config.getToolAccess().containsKey(roleName);
	}

	/**
	 * Gives the named role an entry of the tool access section, or takes it away.
	 *
	 * <p>
	 * An entry that grants and forbids nothing changes nothing for the role's holders, so creating one
	 * is harmless. Taking one away drops everything it grants and forbids, including the entries naming
	 * single tools: that is what "this role says nothing about tools" means.
	 * </p>
	 *
	 * @param roleName
	 *        The role to change. A blank name is ignored.
	 * @param named
	 *        Whether the section is to have an entry for it.
	 */
	public void setToolAccessNamed(String roleName, boolean named) {
		if (roleName == null || roleName.isBlank() || named == isToolAccessNamed(roleName)) {
			return;
		}
		if (named) {
			RoleAccess role = TypedConfiguration.newConfigItem(RoleAccess.class);
			role.setName(roleName);
			_config.getToolAccess().put(roleName, role);
		} else {
			_config.getToolAccess().remove(roleName);
		}
	}

	/**
	 * What one role says about one capability, agent, model or MCP server: one cell of the matrix.
	 */
	/*
	 * Three states rather than two booleans, because the storage has exactly three answers and the two
	 * booleans could express a fourth that means nothing: a grant next to a deny of the same name is a
	 * permission the deny already beats. A hand-written policy may still contain both, which is why
	 * reading answers DENIED and writing the same state is a no-op - the round-trip guarantee.
	 */
	public enum CellState {

		/** The role says nothing. */
		ABSENT,

		/** The role grants it. */
		GRANTED,

		/** The role forbids it. Beats every grant of every other role. */
		DENIED;
	}

	/**
	 * What the named role says about the given capability group.
	 *
	 * @param roleName
	 *        The role to ask about.
	 * @param group
	 *        The technical group name.
	 * @return The state the editor shows, never <code>null</code>. A policy naming the group in both
	 *         lists reads as {@link CellState#DENIED}, because that is what it enforces.
	 */
	public CellState capabilityState(String roleName, String group) {
		if (isDenied(roleName, group)) {
			return CellState.DENIED;
		}
		return isGranted(roleName, group) ? CellState.GRANTED : CellState.ABSENT;
	}

	/**
	 * Puts what the named role says about the given capability group into the given state.
	 *
	 * <p>
	 * Exactly one of the two lists names the group afterwards, or neither. Setting the state that is
	 * already there changes nothing, so opening the editor on a hand-written policy that names a group
	 * in both lists leaves it alone until somebody clicks that cell. Entries naming single tools are
	 * never touched. A role the section has no entry for gets one, which grants and forbids nothing
	 * else.
	 * </p>
	 *
	 * @param roleName
	 *        The role to change.
	 * @param group
	 *        The technical group name.
	 * @param state
	 *        The state to reach. Never <code>null</code>.
	 */
	public void setCapabilityState(String roleName, String group, CellState state) {
		if (capabilityState(roleName, group) == state) {
			return;
		}
		setToolAccessNamed(roleName, true);
		RoleAccess role = role(roleName);
		removeGroup(role.getGrants(), group);
		removeGroup(role.getDenies(), group);
		switch (state) {
			case GRANTED:
				role.getGrants().add(groupEntry(group));
				break;
			case DENIED:
				role.getDenies().add(groupEntry(group));
				break;
			default:
				break;
		}
	}

	/**
	 * Who grants the given capability besides the named role, which is what the empty state asks.
	 *
	 * <p>
	 * Answered by the enforcement's own provenance rather than by a second reading of the entries: the
	 * decision an account would get is what makes "this role says nothing" harmless or not.
	 * </p>
	 *
	 * @param roleName
	 *        The role whose row is asking, left out of the question.
	 * @param group
	 *        The technical group name.
	 * @return The rule that grants it, or <code>null</code> if nothing in the policy does. The rule's
	 *         kind tells the baseline from another role, and its role name says which one.
	 */
	public ToolAccessRule grantedElsewhere(String roleName, String group) {
		List<String> others = roleNames();
		others.remove(roleName);
		ToolAccessExplanation explanation =
			AiToolAccessService.evaluate(_config).explainCapability(others, group);
		return explanation.allowed() ? explanation.decidedBy() : null;
	}

	/**
	 * Whether the named role grants the given capability group.
	 *
	 * @param roleName
	 *        The role to ask about.
	 * @param group
	 *        The technical group name.
	 */
	public boolean isGranted(String roleName, String group) {
		RoleAccess role = role(roleName);
		return role != null && namesGroup(role.getGrants(), group);
	}

	/**
	 * Whether the named role forbids the given capability group.
	 *
	 * <p>
	 * A prohibition wins over every permission, including the ones of the other roles the account
	 * holds and the basic permissions.
	 * </p>
	 *
	 * @param roleName
	 *        The role to ask about.
	 * @param group
	 *        The technical group name.
	 */
	public boolean isDenied(String roleName, String group) {
		RoleAccess role = role(roleName);
		return role != null && namesGroup(role.getDenies(), group);
	}

	/** The capability groups the named role forbids, in a stable order. */
	public Set<String> deniedGroups(String roleName) {
		RoleAccess role = role(roleName);
		return role == null ? Set.of() : groupsOf(role.getDenies());
	}

	/**
	 * The single tools the named role grants - or forbids - by name rather than through a capability
	 * group.
	 *
	 * @param roleName
	 *        The role to ask about.
	 * @param denies
	 *        Whether to read the refusals rather than the permissions.
	 * @return The tools, in the order they are stored; empty for a role the policy does not configure.
	 */
	public List<String> roleTools(String roleName, boolean denies) {
		RoleAccess role = role(roleName);
		return role == null ? List.of() : new ArrayList<>(toolsOf(denies ? role.getDenies() : role.getGrants()));
	}

	/**
	 * Makes the named role grant - or forbid - exactly the given single tools.
	 *
	 * <p>
	 * A no-op when it already does. Otherwise the entries naming tools are replaced by one, and entries
	 * naming a capability group are left alone. A role the section has no entry for gets one.
	 * </p>
	 *
	 * @param roleName
	 *        The role to change.
	 * @param denies
	 *        Whether to write the refusals rather than the permissions.
	 * @param tools
	 *        The qualified tool names.
	 */
	public void setRoleTools(String roleName, boolean denies, List<String> tools) {
		if (new LinkedHashSet<>(tools).equals(new LinkedHashSet<>(roleTools(roleName, denies)))) {
			return;
		}
		setToolAccessNamed(roleName, true);
		RoleAccess role = role(roleName);
		setTools(denies ? role.getDenies() : role.getGrants(), tools);
	}

	// ------------------------------------------------------- basic permissions

	/** Which of the three baseline states the draft is in. */
	public BaselineChoice baselineChoice() {
		return _baselineChoice;
	}

	/**
	 * Puts the baseline into the given state.
	 *
	 * <p>
	 * {@link BaselineChoice#DEFAULT} removes the element, which is what makes the shipped default apply;
	 * {@link BaselineChoice#NOTHING} writes it empty, which is the explicit "nothing for everyone". An
	 * own list with nothing chosen writes the same empty element and therefore grants nothing either.
	 * </p>
	 *
	 * @param choice
	 *        The state to reach. Never <code>null</code>.
	 */
	public void setBaselineChoice(BaselineChoice choice) {
		_baselineChoice = choice;
		switch (choice) {
			case DEFAULT:
				_config.setBaseline(null);
				break;
			case NOTHING:
				if (_config.getBaseline() == null || !_config.getBaseline().getGrants().isEmpty()) {
					_config.setBaseline(TypedConfiguration.newConfigItem(Baseline.class));
				}
				break;
			default:
				if (_config.getBaseline() == null) {
					_config.setBaseline(TypedConfiguration.newConfigItem(Baseline.class));
				}
				break;
		}
	}

	/** The capability groups the declared baseline grants, empty when it declares none. */
	public Set<String> baselineGroups() {
		Baseline baseline = _config.getBaseline();
		return baseline == null ? Set.of() : groupsOf(baseline.getGrants());
	}

	/** The single tools the declared baseline grants, empty when it names none. */
	public Set<String> baselineTools() {
		Baseline baseline = _config.getBaseline();
		return baseline == null ? Set.of() : toolsOf(baseline.getGrants());
	}

	/** Makes the declared baseline grant exactly the given capability groups. */
	public void setBaselineGroups(List<String> groups) {
		setBaselineChoice(BaselineChoice.CUSTOM);
		setGroups(_config.getBaseline().getGrants(), groups);
	}

	/** Makes the declared baseline grant exactly the given single tools. */
	public void setBaselineTools(List<String> tools) {
		setBaselineChoice(BaselineChoice.CUSTOM);
		setTools(_config.getBaseline().getGrants(), tools);
	}

	// --------------------------------------------------------- unattended runs

	/** Which of the three states the background limit is in. */
	public BackgroundChoice backgroundChoice() {
		return _backgroundChoice;
	}

	/**
	 * Puts the background limit into the given state.
	 *
	 * @param choice
	 *        The state to reach. Never <code>null</code>.
	 */
	public void setBackgroundChoice(BackgroundChoice choice) {
		_backgroundChoice = choice;
		if (choice == BackgroundChoice.UNDECLARED) {
			_config.setBackgroundAllowlist(null);
			return;
		}
		BackgroundAllowlist allowlist = _config.getBackgroundAllowlist();
		if (allowlist == null) {
			allowlist = TypedConfiguration.newConfigItem(BackgroundAllowlist.class);
			_config.setBackgroundAllowlist(allowlist);
		}
		if (allowlist.isAll() != (choice == BackgroundChoice.ALL)) {
			allowlist.setAll(choice == BackgroundChoice.ALL);
		}
	}

	/** The capability groups an unattended run may reach, empty while nothing is declared. */
	public Set<String> backgroundGroups() {
		BackgroundAllowlist allowlist = _config.getBackgroundAllowlist();
		return allowlist == null ? Set.of() : groupsOf(allowlist.getGrants());
	}

	/** The single tools an unattended run may reach, empty while none is named. */
	public Set<String> backgroundTools() {
		BackgroundAllowlist allowlist = _config.getBackgroundAllowlist();
		return allowlist == null ? Set.of() : toolsOf(allowlist.getGrants());
	}

	/** Makes the background limit admit exactly the given capability groups. */
	public void setBackgroundGroups(List<String> groups) {
		setBackgroundChoice(BackgroundChoice.CUSTOM);
		setGroups(_config.getBackgroundAllowlist().getGrants(), groups);
	}

	/** Makes the background limit admit exactly the given single tools. */
	public void setBackgroundTools(List<String> tools) {
		setBackgroundChoice(BackgroundChoice.CUSTOM);
		setTools(_config.getBackgroundAllowlist().getGrants(), tools);
	}

	// ------------------------------------------------------- group assignments

	/**
	 * The capability groups the policy assigns tools to, in the order they are shown.
	 *
	 * <p>
	 * A group assignment says what a tool <em>is</em>. Tools of a connected server and tools authored in
	 * the running application declare no group of their own and are reachable by nobody until one is
	 * assigned here.
	 * </p>
	 */
	public List<String> assignedGroups() {
		Set<String> result = new TreeSet<>();
		for (GroupMembership membership : _config.getToolGroups().values()) {
			if (!membership.getTools().isEmpty()) {
				result.add(membership.getName());
			}
		}
		return new ArrayList<>(result);
	}

	/** Whether the policy assigns at least one tool to the named capability group. */
	private boolean hasAssignment(String group) {
		GroupMembership membership = _config.getToolGroups().get(group);
		return membership != null && !membership.getTools().isEmpty();
	}

	/** The tools the policy assigns to the named capability group, empty when there is no entry. */
	public List<String> assignedTools(String group) {
		GroupMembership membership = _config.getToolGroups().get(group);
		return membership == null ? List.of() : new ArrayList<>(membership.getTools());
	}

	/**
	 * Assigns exactly the given tools to the named capability group.
	 *
	 * @param group
	 *        The technical group name. An empty name is ignored.
	 * @param tools
	 *        The tools to assign. An empty list removes the assignment, see
	 *        {@link #removeAssignment(String)}.
	 */
	public void setAssignedTools(String group, List<String> tools) {
		if (isBlank(group)) {
			return;
		}
		if (tools.isEmpty()) {
			removeAssignment(group);
			return;
		}
		GroupMembership membership = _config.getToolGroups().get(group);
		if (membership == null) {
			membership = TypedConfiguration.newConfigItem(GroupMembership.class);
			membership.setName(group);
			_config.getToolGroups().put(group, membership);
		}
		if (!membership.getTools().equals(tools)) {
			membership.setTools(new ArrayList<>(tools));
		}
	}

	/**
	 * Moves an assignment to another capability group, keeping its tools.
	 *
	 * @param group
	 *        The group the assignment has now.
	 * @param newGroup
	 *        The group it should have. When that group already has an assignment, the two are merged,
	 *        because one group has one entry and losing the other one silently would be worse.
	 */
	public void renameAssignment(String group, String newGroup) {
		if (isBlank(newGroup) || newGroup.equals(group)) {
			return;
		}
		List<String> tools = new ArrayList<>(assignedTools(newGroup));
		for (String tool : assignedTools(group)) {
			if (!tools.contains(tool)) {
				tools.add(tool);
			}
		}
		removeAssignment(group);
		setAssignedTools(newGroup, tools);
	}

	/**
	 * The capability groups an assignment may be moved to: the free ones, plus its own.
	 *
	 * <p>
	 * One group has one entry, so offering a group that already has one would mean offering to merge
	 * two assignments by picking a value in a drop-down.
	 * </p>
	 *
	 * @param group
	 *        The group the assignment has now, always part of the result.
	 */
	public List<String> assignableGroups(String group) {
		List<String> result = new ArrayList<>();
		for (String candidate : grantableGroups()) {
			if (candidate.equals(group) || !hasAssignment(candidate)) {
				result.add(candidate);
			}
		}
		return result;
	}

	/**
	 * Removes the assignment of the named capability group, declassifying the tools in it.
	 *
	 * <p>
	 * An entry that also gives the group its label, description, preselection or MCP servers keeps
	 * those and loses only its tools: the group is still shown the same way, and the tools of its
	 * servers stay in it.
	 * </p>
	 */
	public void removeAssignment(String group) {
		GroupMembership membership = _config.getToolGroups().get(group);
		if (membership == null) {
			return;
		}
		if (membership.getLabel() == null && membership.getDescription() == null
			&& !membership.isPreselected() && membership.getServers().isEmpty()) {
			_config.getToolGroups().remove(group);
		} else if (!membership.getTools().isEmpty()) {
			membership.setTools(new ArrayList<>());
		}
	}

	/**
	 * The capability group an added assignment starts with: one no assignment names yet.
	 *
	 * @return The group name, or <code>null</code> if every known group is already assigned to.
	 */
	public String unassignedGroup() {
		for (String group : grantableGroups()) {
			if (!hasAssignment(group)) {
				return group;
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ groups

	/**
	 * The capability groups the editor offers a decision about.
	 *
	 * <p>
	 * Every group the framework ships and every group the policy itself mentions, minus the two that are
	 * granted implicitly - those are shown as locked rows and have no decision to make. A group an
	 * application contributes appears as soon as the policy mentions it, so that an entry naming it stays
	 * visible and editable.
	 * </p>
	 *
	 * @return The group names, in a stable order.
	 */
	public List<String> grantableGroups() {
		Set<String> groups = new TreeSet<>(ToolGroups.ALL);
		groups.addAll(_config.getToolGroups().keySet());
		for (RoleAccess role : _config.getToolAccess().values()) {
			groups.addAll(groupsOf(role.getGrants()));
			groups.addAll(groupsOf(role.getDenies()));
		}
		groups.addAll(baselineGroups());
		groups.addAll(backgroundGroups());
		groups.removeAll(RoleToolAccess.IMPLICIT_BASELINE);
		return new ArrayList<>(groups);
	}

	/** The capability groups every account holds whatever the policy says, in a stable order. */
	public static List<String> implicitGroups() {
		return new ArrayList<>(new TreeSet<>(RoleToolAccess.IMPLICIT_BASELINE));
	}

	// ----------------------------------------------------------------- helpers

	private BaselineChoice readBaselineChoice() {
		Baseline baseline = _config.getBaseline();
		if (baseline == null) {
			return BaselineChoice.DEFAULT;
		}
		return baseline.getGrants().isEmpty() ? BaselineChoice.NOTHING : BaselineChoice.CUSTOM;
	}

	private BackgroundChoice readBackgroundChoice() {
		BackgroundAllowlist allowlist = _config.getBackgroundAllowlist();
		if (allowlist == null) {
			return BackgroundChoice.UNDECLARED;
		}
		return allowlist.isAll() ? BackgroundChoice.ALL : BackgroundChoice.CUSTOM;
	}

	private static Grant groupEntry(String group) {
		Grant entry = TypedConfiguration.newConfigItem(Grant.class);
		entry.setGroup(group);
		return entry;
	}

	/**
	 * Rewrites the group entries of a list so that it names exactly the given groups.
	 *
	 * <p>
	 * A no-op when it already does, so that reading a list and writing it back leaves the order of a
	 * hand-written policy alone. Entries naming single tools are not touched.
	 * </p>
	 */
	private static void setGroups(List<Grant> entries, List<String> groups) {
		if (groupsOf(entries).equals(new TreeSet<>(groups))) {
			return;
		}
		entries.removeIf(entry -> !isBlank(entry.getGroup()));
		for (String group : new TreeSet<>(groups)) {
			entries.add(groupEntry(group));
		}
	}

	/**
	 * Rewrites the tool entries of a list so that they name exactly the given tools.
	 *
	 * <p>
	 * A no-op when they already do. Several entries naming tools are collapsed into one when the set
	 * changes, which is the same statement in fewer entries.
	 * </p>
	 */
	private static void setTools(List<Grant> entries, List<String> tools) {
		if (toolsOf(entries).equals(new LinkedHashSet<>(tools))) {
			return;
		}
		entries.removeIf(entry -> isBlank(entry.getGroup()));
		if (!tools.isEmpty()) {
			Grant entry = TypedConfiguration.newConfigItem(Grant.class);
			entry.setTools(new ArrayList<>(tools));
			entries.add(entry);
		}
	}

	private static Set<String> groupsOf(List<Grant> entries) {
		Set<String> result = new TreeSet<>();
		for (Grant entry : entries) {
			if (!isBlank(entry.getGroup())) {
				result.add(entry.getGroup());
			}
		}
		return result;
	}

	private static Set<String> toolsOf(List<Grant> entries) {
		Set<String> result = new LinkedHashSet<>();
		for (Grant entry : entries) {
			if (isBlank(entry.getGroup())) {
				result.addAll(entry.getTools());
			}
		}
		return result;
	}

	private static boolean namesGroup(List<Grant> entries, String group) {
		for (Grant entry : entries) {
			if (group.equals(entry.getGroup())) {
				return true;
			}
		}
		return false;
	}

	private static void removeGroup(List<Grant> entries, String group) {
		entries.removeIf(entry -> group.equals(entry.getGroup()));
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	/**
	 * A draft of the policy the configuration files currently say.
	 *
	 * @return The draft, or <code>null</code> if the saved configuration cannot be read.
	 */
	public static PolicyDraft ofSavedPolicy() {
		AiToolAccessService.Config<?> saved = AiToolAccessService.savedPolicy();
		return saved == null ? null : new PolicyDraft(saved);
	}

	/**
	 * Whether the saved policy differs from the one the running service applies.
	 *
	 * <p>
	 * Computed rather than remembered, so that the "saved but not yet in effect" banner is right after a
	 * page reload, in a second session, and after somebody restarted the service elsewhere. A flag set
	 * when this editor saved would be wrong in all three cases.
	 * </p>
	 *
	 * @param saved
	 *        The saved policy, may be <code>null</code> - in which case nothing can be said and
	 *        <code>false</code> is the honest answer.
	 */
	public static boolean differsFromRunningService(ToolAccessPolicy saved) {
		if (saved == null || !AiToolAccessService.Module.INSTANCE.isActive()) {
			return false;
		}
		return !ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(AiToolAccessService.policy(), saved);
	}

}
