/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.model.Agent;
import com.top_logic.ai.core.model.Skill;
import com.top_logic.ai.core.model.impl.AgentBase;
import com.top_logic.ai.core.model.impl.SkillBase;
import com.top_logic.ai.core.security.ModelAccessRightsSecurity;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.SecurityContextFactory;

/**
 * Unified resolution layer for agent and skill definitions.
 *
 * <p>
 * Queries both service configuration (via {@link TopLogicAgentDefinitions}) and the knowledge base,
 * merging results with the "KB wins by name" rule. All public methods return source-agnostic
 * {@link AgentDefinition} and {@link SkillDefinition} records.
 * </p>
 *
 * <p>
 * Each lookup takes a {@link ModelSecurity reader} and answers for one account: a stored agent or
 * skill that the reader may not read is unknown to it, and a configured definition of the same name
 * answers in its place. Every run and every list that a person sees passes the model rights of that
 * person. A check of the configuration, for example of the agent names of the tool access policy,
 * must see every definition and passes {@link ModelSecurity#UNCHECKED}, so that each lookup without
 * a check is visible at its call. The older methods without a reader are deprecated, because they
 * skip the check and the call does not show it.
 * </p>
 *
 * <p>
 * A run of an agent account knows less: no stored skill, and of the stored agents only those that
 * link its own agent account. Such a run acts with the rights of the agent account, and a person who
 * may write a stored skill or a stored agent would otherwise write the instructions of the run. Only
 * an administrator changes a stored agent that links an agent account
 * ({@link AgentWithAccountAdministratorOnly}), so the agents that remain are those that an
 * administrator controls.
 * </p>
 *
 * <p>
 * A run is a run of an agent account when the account of its principal is an agent account
 * ({@link RunPrincipal#account()}). A run asks with its {@link SecurityContext}, so that its
 * principal decides this and not the class of its model rights: a {@link SecurityContextFactory} of
 * the application may wrap the model rights of a run, and a run of an agent account must not know
 * more for that reason. A lookup with model rights alone decides it from the account of a
 * {@link ModelAccessRightsSecurity}, and a reader of another class is no run of an agent account.
 * </p>
 *
 * <p>
 * A stored record is found by its name for every reader. Names are unique for the whole
 * application ({@link UniqueNameConstraint}), so the name of a record that a reader may not read is
 * not free for that reader either.
 * </p>
 */
public class AgentDefinitionQuery {

	/** Meta table name for agent objects. */
	public static final String AGENT_TABLE = "AIAgent";

	/** Meta table name for skill objects. */
	public static final String SKILL_TABLE = "AISkill";

	private static final AgentDefinitionQuery INSTANCE = new AgentDefinitionQuery();

	/** Singleton accessor. */
	public static AgentDefinitionQuery getInstance() {
		return INSTANCE;
	}

	private AgentDefinitionQuery() {
		// Singleton
	}

	/**
	 * Finds an agent definition by name using layered lookup (KB first, then config), without a
	 * check of the model rights.
	 *
	 * @return the merged {@link AgentDefinition}, or {@code null} if not found in either source
	 * @deprecated Skips the check of the model rights, and the call does not show it. Use
	 *             {@link #findAgentByName(String, ModelSecurity)} with the model rights of the account
	 *             the answer is for, or with {@link ModelSecurity#UNCHECKED} for a check of the
	 *             configuration.
	 */
	@Deprecated
	public AgentDefinition findAgentByName(String name) {
		return findAgentByName(name, ModelSecurity.UNCHECKED);
	}

	/**
	 * Finds an agent definition by name for the given reader, using layered lookup (KB first, then
	 * config).
	 *
	 * @param name
	 *        The agent name.
	 * @param reader
	 *        The model rights of the account the answer is for, usually
	 *        {@link SecurityContext#modelSecurity()} of a run. A stored agent that the reader may not
	 *        read, or does not know as the run of an agent account, is unknown: the configured agent
	 *        of the same name answers in its place, if there is one.
	 * @return The merged {@link AgentDefinition}, or {@code null} if the reader knows no agent of
	 *         this name.
	 */
	public AgentDefinition findAgentByName(String name, ModelSecurity reader) {
		return lookUpAgent(name, reader, accountOf(reader));
	}

	/**
	 * Finds an agent definition by name for the given run, using layered lookup (KB first, then
	 * config).
	 *
	 * @param name
	 *        The agent name.
	 * @param run
	 *        The security context of the run the answer is for. A stored agent that its model rights
	 *        may not read is unknown, and so is a stored agent that a run of an agent account does not
	 *        know: the configured agent of the same name answers in its place, if there is one.
	 * @return The merged {@link AgentDefinition}, or {@code null} if the run knows no agent of this
	 *         name.
	 */
	@FrameworkInternal
	public AgentDefinition findAgentByName(String name, SecurityContext run) {
		return lookUpAgent(name, run.modelSecurity(), runAccount(run));
	}

	private AgentDefinition lookUpAgent(String name, ModelSecurity reader, Person runAccount) {
		Agent kbAgent = findStoredAgent(name, reader);
		if (kbAgent != null && knows(runAccount, kbAgent)) {
			AgentSource source = hasConfigAgent(name) ? AgentSource.KB_OVERRIDE : AgentSource.KB;
			return toAgentDefinition(kbAgent, source);
		}
		if (isConfigServiceActive()) {
			return getConfigService().getConfigAgent(name);
		}
		return null;
	}

	/**
	 * All agent definitions merged from config and KB, with KB overriding config by name, without a
	 * check of the model rights.
	 *
	 * @deprecated Skips the check of the model rights, and the call does not show it. Use
	 *             {@link #getAllAgents(ModelSecurity)} with the model rights of the account the
	 *             answer is for, or with {@link ModelSecurity#UNCHECKED} for a check of the
	 *             configuration.
	 */
	@Deprecated
	public Collection<AgentDefinition> getAllAgents() {
		return getAllAgents(ModelSecurity.UNCHECKED);
	}

	/**
	 * All agent definitions the given reader knows, merged from config and KB, with KB overriding
	 * config by name.
	 *
	 * @param reader
	 *        The model rights of the account the answer is for. A stored agent that the reader may
	 *        not read, or does not know as the run of an agent account, is left out.
	 * @see #findAgentByName(String, ModelSecurity)
	 */
	public Collection<AgentDefinition> getAllAgents(ModelSecurity reader) {
		return allAgents(reader, accountOf(reader));
	}

	/**
	 * All agent definitions the given run knows, merged from config and KB, with KB overriding
	 * config by name.
	 *
	 * @param run
	 *        The security context of the run the answer is for. A stored agent that its model rights
	 *        may not read, or that a run of an agent account does not know, is left out.
	 * @see #findAgentByName(String, SecurityContext)
	 */
	@FrameworkInternal
	public Collection<AgentDefinition> getAllAgents(SecurityContext run) {
		return allAgents(run.modelSecurity(), runAccount(run));
	}

	private Collection<AgentDefinition> allAgents(ModelSecurity reader, Person runAccount) {
		Map<String, AgentDefinition> result = new LinkedHashMap<>();

		if (isConfigServiceActive()) {
			result.putAll(getConfigService().getAllConfigAgents());
		}

		for (Agent kbAgent : reader.filterReadable(getAllKBAgents())) {
			if (!knows(runAccount, kbAgent)) {
				continue;
			}
			String name = kbAgent.getName();
			String overridden = sameName(result.keySet(), name);
			AgentSource source = overridden != null ? AgentSource.KB_OVERRIDE : AgentSource.KB;
			result.put(overridden != null ? overridden : name, toAgentDefinition(kbAgent, source));
		}

		return result.values();
	}

	/**
	 * Finds a skill definition by name using layered lookup (KB first, then config), without a
	 * check of the model rights.
	 *
	 * @return the merged {@link SkillDefinition}, or {@code null} if not found in either source
	 * @deprecated Skips the check of the model rights, and the call does not show it. Use
	 *             {@link #findSkillByName(String, ModelSecurity)} with the model rights of the
	 *             account the answer is for, or with {@link ModelSecurity#UNCHECKED} for a check of
	 *             the configuration.
	 */
	@Deprecated
	public SkillDefinition findSkillByName(String name) {
		return findSkillByName(name, ModelSecurity.UNCHECKED);
	}

	/**
	 * Finds a skill definition by name for the given reader, using layered lookup (KB first, then
	 * config).
	 *
	 * @param name
	 *        The skill name.
	 * @param reader
	 *        The model rights of the account the answer is for. A stored skill that the reader may
	 *        not read is unknown, and the run of an agent account knows no stored skill: the
	 *        configured skill of the same name answers in its place, if there is one.
	 * @return The merged {@link SkillDefinition}, or {@code null} if the reader knows no skill of
	 *         this name.
	 */
	public SkillDefinition findSkillByName(String name, ModelSecurity reader) {
		return lookUpSkill(name, reader, accountOf(reader));
	}

	/**
	 * Finds a skill definition by name for the given run, using layered lookup (KB first, then
	 * config).
	 *
	 * @param name
	 *        The skill name.
	 * @param run
	 *        The security context of the run the answer is for. A stored skill that its model rights
	 *        may not read is unknown, and a run of an agent account knows no stored skill: the
	 *        configured skill of the same name answers in its place, if there is one.
	 * @return The merged {@link SkillDefinition}, or {@code null} if the run knows no skill of this
	 *         name.
	 */
	@FrameworkInternal
	public SkillDefinition findSkillByName(String name, SecurityContext run) {
		return lookUpSkill(name, run.modelSecurity(), runAccount(run));
	}

	private SkillDefinition lookUpSkill(String name, ModelSecurity reader, Person runAccount) {
		Skill kbSkill = findStoredSkill(name, reader);
		if (kbSkill != null && knows(runAccount, kbSkill)) {
			AgentSource source = hasConfigSkill(name) ? AgentSource.KB_OVERRIDE : AgentSource.KB;
			return toSkillDefinition(kbSkill, source);
		}
		if (isConfigServiceActive()) {
			return getConfigService().getConfigSkill(name);
		}
		return null;
	}

	/**
	 * All skill definitions merged from config and KB, with KB overriding config by name, without a
	 * check of the model rights.
	 *
	 * @deprecated Skips the check of the model rights, and the call does not show it. Use
	 *             {@link #getAllSkills(ModelSecurity)} with the model rights of the account the
	 *             answer is for, or with {@link ModelSecurity#UNCHECKED} for a check of the
	 *             configuration.
	 */
	@Deprecated
	public Collection<SkillDefinition> getAllSkills() {
		return getAllSkills(ModelSecurity.UNCHECKED);
	}

	/**
	 * All skill definitions the given reader knows, merged from config and KB, with KB overriding
	 * config by name.
	 *
	 * @param reader
	 *        The model rights of the account the answer is for. A stored skill that the reader may
	 *        not read is left out, and the run of an agent account knows no stored skill.
	 * @see #findSkillByName(String, ModelSecurity)
	 */
	public Collection<SkillDefinition> getAllSkills(ModelSecurity reader) {
		Map<String, SkillDefinition> result = new LinkedHashMap<>();

		if (isConfigServiceActive()) {
			result.putAll(getConfigService().getAllConfigSkills());
		}

		Person runAccount = accountOf(reader);
		for (Skill kbSkill : reader.filterReadable(getAllKBSkills())) {
			if (!knows(runAccount, kbSkill)) {
				continue;
			}
			String name = kbSkill.getName();
			String overridden = sameName(result.keySet(), name);
			AgentSource source = overridden != null ? AgentSource.KB_OVERRIDE : AgentSource.KB;
			result.put(overridden != null ? overridden : name, toSkillDefinition(kbSkill, source));
		}

		return result.values();
	}

	/**
	 * All raw KB agent wrapper objects.
	 *
	 * <p>
	 * Package-private — needed by migration tooling.
	 * </p>
	 */
	Collection<Agent> getAllKBAgents() {
		KnowledgeBase kb = knowledgeBase();
		if (kb == null) {
			return List.of();
		}
		Collection<KnowledgeObject> kos = kb.getAllKnowledgeObjects(AGENT_TABLE);
		return WrapperFactory.getWrappersForKOs(Agent.class, kos);
	}

	/**
	 * All raw KB skill wrapper objects.
	 *
	 * <p>
	 * Package-private — needed by migration tooling.
	 * </p>
	 */
	Collection<Skill> getAllKBSkills() {
		KnowledgeBase kb = knowledgeBase();
		if (kb == null) {
			return List.of();
		}
		Collection<KnowledgeObject> kos = kb.getAllKnowledgeObjects(SKILL_TABLE);
		return WrapperFactory.getWrappersForKOs(Skill.class, kos);
	}

	/**
	 * The stored agent of the given name, if the given reader may read it.
	 *
	 * <p>
	 * The one lookup of a stored agent record by its name. The database compares the name column by
	 * its collation, which can also ignore accents or trailing blanks; the result is therefore
	 * filtered with the comparison of the name rule ({@link UniqueNameConstraint}), which ignores the
	 * case and nothing else. Otherwise a record "chät" could answer for "chat" on one database and not
	 * on another.
	 * </p>
	 *
	 * @param reader
	 *        The model rights of the account the answer is for.
	 * @return The record, or <code>null</code> if no stored agent has this name or the reader may not
	 *         read it.
	 */
	public Agent findStoredAgent(String name, ModelSecurity reader) {
		return readable(findStoredAgent(name), reader);
	}

	/**
	 * The stored skill of the given name, if the given reader may read it.
	 *
	 * @param reader
	 *        The model rights of the account the answer is for.
	 * @return The record, or <code>null</code> if no stored skill has this name or the reader may not
	 *         read it.
	 * @see #findStoredAgent(String, ModelSecurity)
	 */
	public Skill findStoredSkill(String name, ModelSecurity reader) {
		return readable(findStoredSkill(name), reader);
	}

	/** The stored agent of the given name, for every account: the reader decides after this. */
	private Agent findStoredAgent(String name) {
		KnowledgeBase kb = knowledgeBase();
		if (kb == null || name == null) {
			return null;
		}
		return named(WrapperFactory.getWrappersByAttribute(AGENT_TABLE, kb, AgentBase.NAME_ATTR, name), name);
	}

	/** The stored skill of the given name, for every account: the reader decides after this. */
	private Skill findStoredSkill(String name) {
		KnowledgeBase kb = knowledgeBase();
		if (kb == null || name == null) {
			return null;
		}
		return named(WrapperFactory.getWrappersByAttribute(SKILL_TABLE, kb, SkillBase.NAME_ATTR, name), name);
	}

	/**
	 * Whether a run of the given account takes the given stored record into account, which it may
	 * read.
	 *
	 * <p>
	 * The run of an agent account knows no stored skill and, of the stored agents, only those that
	 * link its own agent account. See the class comment. The record lookups
	 * {@link #findStoredAgent(String, ModelSecurity)} and {@link #findStoredSkill(String, ModelSecurity)}
	 * do not ask this: they find the record to change, and the rights to change it decide there.
	 * </p>
	 *
	 * @param runAccount
	 *        The account of the run, or <code>null</code> for an answer that is for no run of an
	 *        account.
	 */
	private static boolean knows(Person runAccount, TLObject record) {
		if (runAccount == null || !runAccount.isAgentAccount()) {
			return true;
		}
		return record instanceof Agent agent && runAccount.equals(agent.getAccount());
	}

	/**
	 * The account of the given run: the account of its principal. A context that names no principal
	 * is a test seam; its model rights name the account.
	 */
	private static Person runAccount(SecurityContext run) {
		RunPrincipal principal = run.principal();
		return principal != null ? principal.account() : accountOf(run.modelSecurity());
	}

	/** The account whose model rights the given reader checks, or <code>null</code> if it names none. */
	private static Person accountOf(ModelSecurity reader) {
		return reader instanceof ModelAccessRightsSecurity rights ? rights.person() : null;
	}

	private static <T extends TLObject> T readable(T record, ModelSecurity reader) {
		return record != null && reader.canRead(record) ? record : null;
	}

	/**
	 * The first of the given records whose name is the given name, with the case ignored.
	 *
	 * <p>
	 * The comparison of the name rule ({@link UniqueNameConstraint}), whatever the database answered.
	 * </p>
	 */
	static <T extends TLNamed> T named(Collection<T> candidates, String name) {
		for (T candidate : candidates) {
			if (name.equalsIgnoreCase(candidate.getName())) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * The one of the given names that is the given name with the case ignored, or <code>null</code>.
	 */
	private static String sameName(Collection<String> names, String name) {
		for (String candidate : names) {
			if (candidate.equalsIgnoreCase(name)) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * The application's {@link KnowledgeBase}, or <code>null</code> if the persistency layer is not
	 * running.
	 *
	 * <p>
	 * A deployment always has one; a unit test that only exercises the configured half of the layered
	 * lookup does not. Answering <code>null</code> rather than throwing makes the KB half behave like
	 * the configuration half, which is already guarded by {@code isConfigServiceActive()}: a source
	 * that is not there contributes no definitions.
	 * </p>
	 */
	private static KnowledgeBase knowledgeBase() {
		return PersistencyLayer.Module.INSTANCE.isActive() ? PersistencyLayer.getKnowledgeBase() : null;
	}

	private AgentDefinition toAgentDefinition(Agent agent, AgentSource source) {
		List<String> skillNames = agent.getSkills() != null
			? new ArrayList<>(agent.getSkills()) : List.of();

		List<String> delegationNames = agent.getDelegations() != null
			? new ArrayList<>(agent.getDelegations()) : List.of();

		return new AgentDefinition(
			agent.getName(),
			literal(agent.getDisplayName()),
			agent.getDescription(),
			summaryOf(agent),
			agent.getSystemPrompt(),
			new ArrayList<>(agent.getTools()),
			new ArrayList<>(agent.getMcpServers()),
			skillNames,
			delegationNames,
			source,
			agent.getInfrastructure(),
			accountName(agent));
	}

	/**
	 * The login name of the agent account the record links, or <code>null</code>.
	 *
	 * <p>
	 * Only the link of the record counts, also where the record overrides a configured agent: a
	 * person who may create a stored agent of the name of a configured one must not write the
	 * prompt for the account an administrator linked to the configured agent.
	 * </p>
	 */
	private static String accountName(Agent agent) {
		Person account = agent.getAccount();
		return account == null ? null : account.getName();
	}

	/**
	 * The one line an agent record says about itself to the person choosing it.
	 *
	 * <p>
	 * Whoever wrote the record wrote it in their own language, so it is carried as literal text rather
	 * than as a key into a bundle nobody maintains for it. An empty attribute says nothing, which is a
	 * different thing from saying an empty sentence.
	 * </p>
	 */
	private static ResKey summaryOf(Agent agent) {
		return literal(agent.getSummary());
	}

	/**
	 * The given attribute value as a resource, or <code>null</code> if it says nothing.
	 *
	 * <p>
	 * Literal text rather than a key into a bundle: whoever typed it into the record typed it in their
	 * own language, and there is no bundle anybody maintains for a record.
	 * </p>
	 */
	private static ResKey literal(String value) {
		return value == null || value.isBlank() ? null : ResKey.text(value);
	}

	private SkillDefinition toSkillDefinition(
			com.top_logic.ai.core.model.Skill skill, AgentSource source) {
		return new SkillDefinition(
			skill.getName(),
			skill.getDescription(),
			skill.getContent(),
			List.copyOf(skill.getTools()),
			source);
	}

	/** Whether a configured agent has the given name, with the case ignored as in the name rule. */
	private boolean hasConfigAgent(String name) {
		return isConfigServiceActive() && sameName(getConfigService().getAllConfigAgents().keySet(), name) != null;
	}

	/** Whether a configured skill has the given name, with the case ignored as in the name rule. */
	private boolean hasConfigSkill(String name) {
		return isConfigServiceActive() && sameName(getConfigService().getAllConfigSkills().keySet(), name) != null;
	}

	private boolean isConfigServiceActive() {
		return TopLogicAgentDefinitions.Module.INSTANCE.isActive();
	}

	private TopLogicAgentDefinitions getConfigService() {
		return TopLogicAgentDefinitions.getInstance();
	}
}
