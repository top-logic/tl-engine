/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.EffectiveToolAccess;
import com.top_logic.ai.core.security.EffectiveToolAccess.CapabilityAccess;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.RoleAccessPolicy;
import com.top_logic.ai.core.security.RoleAccessPolicy.Decision;
import com.top_logic.ai.core.security.RoleAccessPolicy.Dimension;
import com.top_logic.ai.core.security.RunAuthorization;
import com.top_logic.ai.core.security.ToolAccessExplanation;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.TLCollator;

/**
 * What the agents of one account or role may use in one run mode, and which rule of the policy decided.
 *
 * <p>
 * Answers for the <em>running</em> service: what is saved but not yet in effect is not reported. Every
 * verdict comes from {@link EffectiveToolAccess} and {@link RunAuthorization}, the enforcement path of
 * the runs, so the report cannot claim an access a real run would be refused.
 * </p>
 *
 * @implNote The rows, the roles and the notes of one report come from a single evaluation, so they
 *           never describe two different accounts.
 *
 * @see ToolCatalogReport
 */
public class EffectiveAccessReport {

	private final AccessSubject _subject;

	private final RunMode _mode;

	private final EffectiveToolAccess _access;

	private final List<EffectiveAccessRow> _rows;

	private final List<AccessNote> _notes;

	private EffectiveAccessReport(AccessSubject subject, RunMode mode) {
		_subject = subject;
		_mode = mode;
		_access = subject.toolAccess(mode);
		_rows = createRows();
		_notes = createNotes();
	}

	/**
	 * Evaluates the running policy.
	 *
	 * @param subject
	 *        The account or role to ask about, <code>null</code> if none is selected.
	 * @param mode
	 *        The run mode, {@link RunMode#INTERACTIVE} if <code>null</code>.
	 * @return The report, or <code>null</code> without a subject or while the service is not running.
	 */
	public static EffectiveAccessReport of(AccessSubject subject, RunMode mode) {
		if (subject == null || !AiToolAccessService.Module.INSTANCE.isActive()) {
			return null;
		}
		return new EffectiveAccessReport(subject, mode == null ? RunMode.INTERACTIVE : mode);
	}

	/** The names of the roles the subject holds, sorted in the language of the user. */
	public Set<String> roleNames() {
		Set<String> result = new TreeSet<>(new TLCollator());
		result.addAll(_access.roleNames());
		return result;
	}

	/**
	 * The sentences belonging to the rows: what they do not answer, what the run mode means, and the
	 * findings about the roles of the subject that the service otherwise only logs at its start.
	 */
	public List<AccessNote> notes() {
		return _notes;
	}

	private List<AccessNote> createNotes() {
		List<AccessNote> result = new ArrayList<>();
		if (_subject.isAdministrator()) {
			result.add(AccessNote.warning(I18NConstants.ADMIN_BANNER__ACCOUNT.fill(_subject.account().getName())));
		}
		result.add(AccessNote.info(I18NConstants.LAYER_ONE_ONLY_NOTE));
		result.add(AccessNote.info(I18NConstants.RUN_SECTIONS_NOTE));
		if (_mode == RunMode.BACKGROUND) {
			result.add(AccessNote.info(I18NConstants.BACKGROUND_MODE_NOTE));
		}
		for (ResKey warning : crossLayerWarnings()) {
			result.add(AccessNote.warning(warning));
		}
		return result;
	}

	/**
	 * The boot-log warnings of {@link AiToolAccessService}, restricted to the roles of the subject.
	 *
	 * <p>
	 * Restricted on purpose: a warning about a role the reader is not looking at is noise, and the two
	 * checks are about a role rather than about an account, so the roles of the chosen subject are
	 * exactly the ones worth reporting here.
	 * </p>
	 */
	private List<ResKey> crossLayerWarnings() {
		AiToolAccessService service = AiToolAccessService.getInstance();
		Set<String> shownRoles = _access.roleNames();
		List<ResKey> result = new ArrayList<>();
		Set<String> withoutSecurity = AiToolAccessService.partsWithoutSecurity();
		for (Map.Entry<String, Set<String>> entry : service.dataRolesWithoutModelRights().entrySet()) {
			if (shownRoles.contains(entry.getKey())) {
				result.add(ToolAccessLabels.dataRoleWithoutModelRights(entry.getKey(), entry.getValue(),
					withoutSecurity));
			}
		}
		for (String roleName : service.rolesUnreachableOnSecurityRoot()) {
			if (shownRoles.contains(roleName)) {
				result.add(I18NConstants.WARN_ROLE_UNREACHABLE_ON_ROOT__ROLE.fill(roleName));
			}
		}
		return result;
	}

	/**
	 * The top-level rows: the sections about agents, models and MCP servers, the capability groups with
	 * their tools, and the tools without a capability group.
	 */
	public List<EffectiveAccessRow> rows() {
		return _rows;
	}

	private List<EffectiveAccessRow> createRows() {
		List<EffectiveAccessRow> result = new ArrayList<>();
		addRunSections(result);
		for (CapabilityAccess capability : _access.capabilities()) {
			result.add(new EffectiveAccessRow.Capability(capability.group(), capability.explanation(),
				toolRows(capability.tools()), scriptCommitNote(capability.group(), _access)));
		}
		// The tools nobody classified. Denied to everyone by a mechanism no capability grant can
		// change, which is why they cannot sit under a group and get rows of their own.
		result.addAll(toolRows(_access.unclassifiedTools()));
		return result;
	}

	private List<EffectiveAccessRow> toolRows(Iterable<? extends Tool> tools) {
		List<EffectiveAccessRow> result = new ArrayList<>();
		for (Tool tool : tools) {
			result.add(new EffectiveAccessRow.ToolRow(_access.qualifiedName(tool), _access.explain(tool)));
		}
		return result;
	}

	/**
	 * The three sections that decide what a run may <em>be</em>, above the capabilities that decide
	 * what it may do.
	 *
	 * <p>
	 * Asked with the same two inputs the chat's menu is filtered with: the candidates the application
	 * has, and what the agents this account may run use themselves. A model an agent is assigned is
	 * not a choice, and a row that called it one would report a restriction that does not exist.
	 * </p>
	 */
	private void addRunSections(List<EffectiveAccessRow> rows) {
		RunAuthorization access = _subject.runAccess();
		Person account = _subject.account();

		// For an account, what it knows: a stored agent it may not read is not its agent, and a
		// configured agent of the same name is what it runs.
		ModelSecurity reader = account != null ? ModelSecurity.forAccount(account) : null;
		AgentFacts facts = reader != null ? AgentFacts.liveFor(reader) : AgentFacts.live();
		List<String> agents = names(Dimension.AGENT);
		// The agent section is not the only one that can stop an agent: one whose own model, or one of
		// whose own servers, a role forbids cannot run at all - the chat's menu, the fallback agent and
		// the delegate catalog all drop it, and a view that counted it as reachable would be the one
		// place in the product that disagrees with the gate. Its row says why instead of vanishing.
		// An infrastructure agent is stopped for a third reason that no role decides: the application
		// runs it for the user and nobody converses with it. Its row says so rather than
		// reporting a grant that the gate would refuse.
		// A stored agent the account may not read does not exist for it: no run, menu or list of the
		// account knows it. Only an account has model rights, so a role is not asked this.
		Map<String, EffectiveAccessRow.RunName> stopped = new LinkedHashMap<>();
		List<String> allowedAgents = new ArrayList<>();
		for (String agentName : access.allowedAgents(agents)) {
			if (reader != null && !knownTo(reader, agentName)) {
				// The row has its own sentence, so its decision only marks it as refused. The causes of
				// RoleAccessPolicy name the rules of <agent-access>, which do not refuse here, and they
				// are part of the API that applications read, so there is no cause of its own.
				stopped.put(agentName, new EffectiveAccessRow.RunName(Dimension.AGENT, agentName,
					new Decision.Denied(Dimension.AGENT, agentName, null, RoleAccessPolicy.Cause.NOT_GRANTED),
					I18NConstants.AGENT_NOT_READABLE__AGENT_NAME.fill(agentName)));
				continue;
			}
			if (facts.isInfrastructure(agentName)) {
				stopped.put(agentName, stoppedRow(agentName, new Decision.Denied(Dimension.AGENT, agentName, null,
					RoleAccessPolicy.Cause.INFRASTRUCTURE_AGENT)));
				continue;
			}
			Decision.Denied own =
				access.agentsOwnRefusal(facts.assignedModel(agentName), facts.declaredServers(agentName));
			if (own == null) {
				allowedAgents.add(agentName);
			} else {
				stopped.put(agentName, stoppedRow(agentName, own));
			}
		}
		addSection(rows, Dimension.AGENT, agents, allowedAgents, Set.of(), stopped);

		Set<String> assignedModels = new TreeSet<>();
		Set<String> declaredServers = new TreeSet<>();
		for (String agentName : allowedAgents) {
			declaredServers.addAll(facts.declaredServers(agentName));
			String model = facts.assignedModel(agentName);
			if (model != null) {
				assignedModels.add(model);
			}
		}
		List<String> models = names(Dimension.MODEL);
		addSection(rows, Dimension.MODEL, models, access.allowedModels(models, assignedModels),
			assignedModels, Map.of());
		List<String> servers = names(Dimension.MCP_SERVER);
		addSection(rows, Dimension.MCP_SERVER, servers,
			access.allowedMcpServers(servers, declaredServers), declaredServers, Map.of());
	}

	/**
	 * One heading row and one row per candidate, with the rule that decided each.
	 *
	 * @param stopped
	 *        The candidates its own section permits and something else stops, with the row that says
	 *        why; empty for every dimension but {@link Dimension#AGENT}.
	 */
	private void addSection(List<EffectiveAccessRow> rows, Dimension dimension, List<String> candidates,
			List<String> allowed, Set<String> agentsOwn, Map<String, EffectiveAccessRow.RunName> stopped) {
		RoleAccessPolicy policy = sectionOf(dimension);
		Set<String> roleNames = _subject.heldRoleNames();
		List<EffectiveAccessRow> names = new ArrayList<>();
		for (String candidate : candidates) {
			EffectiveAccessRow.RunName stoppedRow = stopped.get(candidate);
			names.add(stoppedRow == null
				? new EffectiveAccessRow.RunName(dimension, candidate,
					policy.check(roleNames, candidate, agentsOwn))
				: stoppedRow);
		}
		rows.add(new EffectiveAccessRow.RunSection(dimension, allowed.size(), candidates.size(), names));
	}

	/**
	 * Whether the account of the given model rights knows the agent of that name.
	 *
	 * <p>
	 * Asked the way every run and menu of the account asks: a stored agent that the account may not
	 * read is unknown, and a configured agent of the same name takes its place.
	 * </p>
	 */
	private static boolean knownTo(ModelSecurity reader, String agentName) {
		return AgentDefinitionQuery.getInstance().findAgentByName(agentName, reader) != null;
	}

	/** The row of an agent that something other than the agent section stops. */
	private static EffectiveAccessRow.RunName stoppedRow(String agentName, Decision.Denied own) {
		return new EffectiveAccessRow.RunName(Dimension.AGENT, agentName, own, stoppedBecause(agentName, own));
	}

	/** What the row of an agent says that something other than the agent section stops. */
	private static ResKey stoppedBecause(String agentName, Decision.Denied own) {
		if (own.cause() == RoleAccessPolicy.Cause.INFRASTRUCTURE_AGENT) {
			// No role is involved, so the user-facing sentence is the whole explanation.
			return own.reason();
		}
		return I18NConstants.AGENT_USES_DENIED__AGENT_NAME_ROLE.fill(agentName, own.name(), own.byRole());
	}

	/** The evaluation of one of the three sections of the running policy. */
	private static RoleAccessPolicy sectionOf(Dimension dimension) {
		AiToolAccessService service = AiToolAccessService.getInstance();
		switch (dimension) {
			case MODEL:
				return service.getModelAccess();
			case MCP_SERVER:
				return service.getMcpAccess();
			default:
				return service.getAgentAccess();
		}
	}

	/** The names of one dimension the application has, sorted in the language of the user. */
	private static List<String> names(Dimension dimension) {
		Set<String> known = AiToolAccessService.knownNames(dimension);
		if (known == null) {
			return List.of();
		}
		List<String> result = new ArrayList<>(known);
		result.sort(new TLCollator());
		return result;
	}

	/**
	 * The sentence the {@code script} group needs and no other group does.
	 *
	 * <p>
	 * A change with {@code changeData} - every call but a dry run - costs
	 * {@link ToolGroups#DATA_WRITE} on top of the {@link ToolGroups#SCRIPT} the tool is classified as. That price is paid through a tool
	 * <em>argument</em>, so no row of a capability table can carry it and it has to be said in words -
	 * wherever the script capability appears.
	 * </p>
	 *
	 * @return The note, or <code>null</code> for every group but {@link ToolGroups#SCRIPT}.
	 */
	private static ResKey scriptCommitNote(String group, EffectiveToolAccess access) {
		if (!ToolGroups.SCRIPT.equals(group)) {
			return null;
		}
		ToolAccessExplanation commit = access.explainCapability(ToolGroups.DATA_WRITE);
		return commit.allowed() ? I18NConstants.SCRIPT_COMMIT_ALLOWED : I18NConstants.SCRIPT_COMMIT_DENIED;
	}

}
