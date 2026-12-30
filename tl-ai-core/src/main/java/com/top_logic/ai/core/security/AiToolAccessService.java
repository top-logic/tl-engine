/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.annotate.security.AccessRevoke;
import com.top_logic.model.annotate.security.AccessRule;
import com.top_logic.model.annotate.security.RoleConfig;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.agent.AgentDefinition;
import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.agent.NameRef;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.mcp.McpServerRegistry;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.RoleAccessPolicy.Dimension;
import com.top_logic.ai.core.security.ToolAccessPolicy.AgentRoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.GroupMembership;
import com.top_logic.ai.core.security.ToolAccessPolicy.McpRoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.ModelRoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.PolicyAgentRef;
import com.top_logic.ai.core.security.ToolAccessPolicy.PolicyToolRef;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.ToolGroupRef;
import com.top_logic.ai.core.security.ToolAccessPolicy.ToolPermissions;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.autoconf.ServiceConfigurationCheck;

/*
 * The JavaDoc of this class is exported to META-INF/messages_en.properties by the build's doclet and
 * shown as the tooltip of this service in the service editor, so it is written for an administrator.
 * The design is documented here instead.
 *
 * Deliberately shaped like the engine's SecurityConfigurationService (ticket #29088) so that an
 * administrator meets one idiom rather than two: static application configuration, role names resolved
 * and validated at boot, deny-by-default semantics. See the developer article
 * ai/security/tool-access-configuration for the five-line version an administrator starts from, and
 * ai/security/administration for the precise semantics.
 *
 * Enforcement is unconditional: there is no mode, no opt-in and no way to switch this layer off. An
 * application that authors no <tool-access> matrix has not opted out - its users hold
 * RoleToolAccess.DEFAULT_BASELINE, the read-only default of #293, and nothing else. Every decision
 * inside a policy fails closed too, including the <background-allowlist>, whose absence in a policy
 * that names roles is a boot error rather than a permissive default.
 */

/**
 * Decides which security roles may use which agent tools.
 *
 * <p>
 * Always applied. A role that is not configured here may use no tool; an application that configures
 * nothing leaves its agents able to read the model and the data, and to change nothing.
 * </p>
 *
 * @see RoleToolAccess
 * @see ToolAuthorization
 */
@ServiceDependencies({
	PersistencyLayer.Module.class,
	// The refusals of a policy are resources, also where the start logs them.
	ResourcesModule.Module.class,
	// Roles must exist before the policy naming them is validated - the same dependency
	// SecurityConfigurationService declares, and for the same reason.
	InitialRolesManager.Module.class,
	// The roles a person holds on the security root are read through these two.
	AccessManager.Module.class,
	BoundHelper.Module.class,
	// Tool group declarations are read from the registry.
	ToolRegistryService.Module.class,
	// The model-access grants the boot warning of #289 compares the tool grants against.
	SecurityConfigurationService.Module.class,
	// The three name spaces the agent, model and MCP sections are validated against. Declared so
	// that "is this agent name known" has the same answer on every start; without the ordering the
	// check would silently be skipped on some of them. None of the three is switched on by this -
	// all three are active by default and none depends on this service, so there is no cycle.
	// The agent records of the initial data import are the exception: the import runs after all
	// services, so AgentNameCheck judges those names after it (#663).
	TopLogicAgentDefinitions.Module.class,
	LLMProviderService.Module.class,
	McpServerRegistry.Module.class,
})
@ServiceCategory.Of(AICategory.class)
public class AiToolAccessService extends ConfiguredManagedClass<AiToolAccessService.Config<?>> {

	/**
	 * The tool access policy of this application.
	 *
	 * <p>
	 * Every setting of it is described on {@link ToolAccessPolicy}.
	 * </p>
	 */
	/*
	 * This interface adds nothing but the service plumbing, so that the XML an administrator writes is
	 * the policy and nothing else.
	 */
	public interface Config<I extends AiToolAccessService>
			extends ConfiguredManagedClass.Config<I>, ToolAccessPolicy {
		// Sum of the service configuration and the policy.
	}

	private final InstantiationContext _context;

	private RoleToolAccess _access;

	private RoleAccessPolicy _agentAccess;

	private RoleAccessPolicy _modelAccess;

	private RoleAccessPolicy _mcpAccess;

	/**
	 * Creates a new {@link AiToolAccessService} from configuration.
	 */
	public AiToolAccessService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_context = context;
	}

	@Override
	protected void startUp() {
		super.startUp();

		Config<?> policy = getConfig();
		_access = new RoleToolAccess(policy, AiToolAccessService::declaredGroupOf);
		_agentAccess = RoleAccessPolicy.agents(policy);
		_modelAccess = RoleAccessPolicy.models(policy);
		_mcpAccess = RoleAccessPolicy.mcpServers(policy);

		List<String> refusals = logTexts(
			refusals(policy, AiToolAccessService::roleExists, AiToolAccessService::namesKnownAtStart));
		if (needsBackgroundAllowlist(policy)) {
			refusals.add(BACKGROUND_ALLOWLIST_HINT);
		}
		for (String refusal : refusals) {
			_context.error("Agent tool access policy: " + refusal);
		}
		warnAboutUnknownGroups(policy);
		for (String warning : logTexts(ambiguousAssignments(policy))) {
			Logger.warn("Agent tool access policy: " + warning, AiToolAccessService.class);
		}
		warnAboutRolesNobodyHoldsOnTheRoot(policy);
		warnAboutDataRolesWithoutModelRights(policy);

		Logger.info("Agent tool access:"
			+ " roles=" + policy.getToolAccess().size()
			+ " baseline=" + describeBaseline() + "(+" + describeImplicitBaseline() + ")"
			+ " backgroundAllowlist=" + describeBackgroundAllowlist(policy)
			+ " agents=" + describeSection(policy.getAgentAccess().getDefault().getExternalName(),
				_agentAccess)
			+ " models=" + describeSection(policy.getModelAccess().getDefault().getExternalName(),
				_modelAccess)
			+ " mcpServers=" + describeSection(policy.getMcpAccess().getDefault().getExternalName(),
				_mcpAccess), AiToolAccessService.class);

		if (!refusals.isEmpty()) {
			// Reported to the instantiation context above so that a full application boot still lists
			// every problem at once, and thrown so that this start fails whoever asked for it. The
			// context alone is not enough: TypedRuntimeModule tests it for errors *before* running this
			// method, so at boot the refusal only surfaces as the next service's failure, and an in-app
			// restart of this service alone - which has no next service - would report nothing at all
			// and leave the invalid policy running. See the developer article
			// ai/security/tool-access-configuration.
			throw new ConfigurationError(ResKey.text("The agent tool access policy is invalid and was"
				+ " refused, so this service is not running: " + String.join(" ", refusals)));
		}
	}

	/**
	 * Everything about the given policy that would stop the service of this application from
	 * starting.
	 *
	 * <p>
	 * The policy is judged against what the running application has. A check whose answer needs a
	 * service that is not running is skipped.
	 * </p>
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @return One sentence per problem, in a stable order; empty for a sound policy.
	 *
	 * @see #refusals(ToolAccessPolicy, Predicate, Function)
	 */
	public static List<ResKey> refusals(ToolAccessPolicy policy) {
		return refusals(policy, AiToolAccessService::roleExists, AiToolAccessService::knownNames);
	}

	/**
	 * Everything about the given policy that must stop the service from starting.
	 *
	 * <p>
	 * The one list of hard checks, in the order an administrator would fix them. The start of the
	 * service logs it, and everything that stores a policy in the application refuses one with a
	 * non-empty list - a policy that can be saved and then fails to boot is the failure mode this
	 * layer refuses to have.
	 * </p>
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @param roleExists
	 *        Whether a role of the given name exists.
	 * @param knownNames
	 *        The agents, models and MCP servers the application has, per dimension, or
	 *        <code>null</code> for a dimension whose name space cannot be enumerated right now - the
	 *        check is then skipped rather than answered wrongly.
	 * @return One sentence per problem, in a stable order; empty for a sound policy.
	 */
	public static List<ResKey> refusals(ToolAccessPolicy policy, Predicate<String> roleExists,
			Function<Dimension, Set<String>> knownNames) {
		List<ResKey> result = new ArrayList<>();
		for (String roleName : unknownRoles(policy, roleExists)) {
			result.add(I18NConstants.REFUSE_UNKNOWN_ROLE__ROLE.fill(roleName));
		}
		result.addAll(malformedEntries(policy));
		for (Dimension dimension : Dimension.values()) {
			for (String name : unknownNames(policy, dimension, knownNames.apply(dimension))) {
				result.add(unknownNameRefusal(dimension, name));
			}
		}
		if (needsBackgroundAllowlist(policy)) {
			result.add(I18NConstants.REFUSE_BACKGROUND_ALLOWLIST_UNDECLARED);
		}
		return result;
	}

	private static ResKey unknownNameRefusal(Dimension dimension, String name) {
		switch (dimension) {
			case MODEL:
				return I18NConstants.REFUSE_UNKNOWN_MODEL__MODEL.fill(name);
			case MCP_SERVER:
				return I18NConstants.REFUSE_UNKNOWN_MCP_SERVER__SERVER.fill(name);
			default:
				return I18NConstants.REFUSE_UNKNOWN_AGENT__AGENT.fill(name);
		}
	}

	/**
	 * Whether a role of the given name exists; also <code>true</code>, if the roles cannot be looked
	 * up right now.
	 */
	private static boolean roleExists(String roleName) {
		return !PersistencyLayer.Module.INSTANCE.isActive()
			|| BoundedRole.getRoleByName(PersistencyLayer.getKnowledgeBase(), roleName) != null;
	}

	/** The given messages in the language of the application log. */
	private static List<String> logTexts(List<ResKey> messages) {
		List<String> result = new ArrayList<>();
		for (ResKey message : messages) {
			result.add(ResKeyUtil.getTranslation(message, ResourcesModule.getLogLocale()));
		}
		return result;
	}

	/**
	 * The names of one dimension that the policy mentions and the application does not have.
	 *
	 * <p>
	 * A refusal rather than a warning, unlike an unknown tool group: an agent, a model and an MCP
	 * server are each a closed set the application can enumerate, so a name outside it is a typo and
	 * nothing else. A misspelled permission reaches nothing, and - worse - a misspelled refusal
	 * refuses nothing while reading as a prohibition.
	 * </p>
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @param dimension
	 *        Which of the three sections to inspect.
	 * @param known
	 *        The names the application has, or <code>null</code> if they cannot be enumerated right
	 *        now, in which case nothing is reported.
	 * @return The unknown names, in a stable order.
	 */
	public static Set<String> unknownNames(ToolAccessPolicy policy, Dimension dimension,
			Set<String> known) {
		if (known == null || known.isEmpty()) {
			// An application with no agent, no model or no MCP server at all is not one whose policy
			// can be judged - the name space is missing, not the names.
			return Set.of();
		}
		Set<String> unknown = new TreeSet<>(sectionOf(policy, dimension).mentionedNames());
		unknown.removeAll(known);
		return unknown;
	}

	/** The evaluation of one of the three sections of the given policy. */
	private static RoleAccessPolicy sectionOf(ToolAccessPolicy policy, Dimension dimension) {
		switch (dimension) {
			case MODEL:
				return RoleAccessPolicy.models(policy);
			case MCP_SERVER:
				return RoleAccessPolicy.mcpServers(policy);
			default:
				return RoleAccessPolicy.agents(policy);
		}
	}

	/**
	 * The names of one dimension this application has, or <code>null</code> if they cannot be
	 * enumerated right now.
	 *
	 * <p>
	 * Reading an <em>empty</em> answer as "cannot tell" is deliberate: a knowledge base whose model is
	 * not loaded answers "no agents" rather than failing, and refusing the boot of an application over
	 * that would turn a check into an outage.
	 * </p>
	 */
	public static Set<String> knownNames(Dimension dimension) {
		switch (dimension) {
			case MODEL:
				if (!LLMProviderService.Module.INSTANCE.isActive()) {
					return null;
				}
				LLMProviderService providers = LLMProviderService.getInstance();
				if (providers.offersDiscoveredModels()) {
					// The models a provider discovers are not known before it is asked, and may be
					// another set when it is asked again.
					return null;
				}
				return new TreeSet<>(providers.getConfiguredModelNames());
			case MCP_SERVER:
				if (!McpServerRegistry.Module.INSTANCE.isActive()) {
					return null;
				}
				return new TreeSet<>(McpServerRegistry.getInstance().getConfiguredServerNames());
			default:
				return knownAgentNames();
		}
	}

	/**
	 * The names {@link #startUp()} judges the policy against.
	 *
	 * <p>
	 * The agents of an application are its configured ones and its {@code tl.ai.core:Agent}
	 * records, and the initial data import creates records ({@code WEB-INF/data/agents.objects.xml},
	 * which the agent editor's "Apply to development environment" writes). The import is a startup
	 * hook that runs after all services are started, so the agent names are never judged here -
	 * {@link AgentNameCheck} judges them after the import (#663).
	 * </p>
	 */
	private static Set<String> namesKnownAtStart(Dimension dimension) {
		if (dimension == Dimension.AGENT) {
			return null;
		}
		return knownNames(dimension);
	}

	/**
	 * Refuses the agent names of this policy that the application does not have.
	 *
	 * <p>
	 * The check {@link #startUp()} leaves out, since the initial data import has not run yet. Called
	 * by {@link AgentNameCheck}, which runs after the import.
	 * </p>
	 *
	 * @throws ConfigurationError
	 *         If the policy names an agent that is neither configured nor a record.
	 */
	void refuseUnknownAgents() {
		Set<String> unknown = unknownNames(getConfig(), Dimension.AGENT, knownNames(Dimension.AGENT));
		if (unknown.isEmpty()) {
			return;
		}
		List<ResKey> refusals = new ArrayList<>();
		for (String name : unknown) {
			refusals.add(unknownNameRefusal(Dimension.AGENT, name));
		}
		throw new ConfigurationError(ResKey.text("The agent tool access policy names agents this"
			+ " application does not have, also after the initial data import: "
			+ String.join(" ", logTexts(refusals))));
	}

	/** The agents this application knows, or <code>null</code> if nothing can answer. */
	private static Set<String> knownAgentNames() {
		Set<String> names = new TreeSet<>();
		try {
			// The policy holds for every account, so every agent is a name it may use.
			for (AgentDefinition agent : AgentDefinitionQuery.getInstance().getAllAgents(ModelSecurity.UNCHECKED)) {
				names.add(agent.name());
			}
		} catch (RuntimeException ex) {
			Logger.warn("The agents of this application cannot be listed, so the agent names in the"
				+ " agent tool access configuration are not checked.", ex, AiToolAccessService.class);
			if (!TopLogicAgentDefinitions.Module.INSTANCE.isActive()) {
				return null;
			}
			names.addAll(TopLogicAgentDefinitions.getInstance().getAllConfigAgents().keySet());
		}
		return names;
	}

	/**
	 * What to write into the configuration file of a policy that names roles and says nothing about
	 * unattended runs, logged next to {@link I18NConstants#REFUSE_BACKGROUND_ALLOWLIST_UNDECLARED}.
	 *
	 * <p>
	 * Unattended runs ({@code aiAgentChatAsync}, schedulers, MCP clients) auto-approve every tool
	 * call because there is no human to ask, and {@code <background-allowlist>} is the only control
	 * that stands in for the approval prompt they lost. An administrator who writes a
	 * {@code <tool-access>} matrix and never learns the allowlist exists must therefore not end up
	 * with unattended runs bounded only by the acting user's grants. Silence is not a decision, so it
	 * is rejected rather than interpreted - in either direction.
	 * </p>
	 */
	private static final String BACKGROUND_ALLOWLIST_HINT = "Write"
		+ " <background-allowlist> with the groups such runs may use, or <background-allowlist/>"
		+ " to forbid them every tool, or <background-allowlist all=\"true\"/> to accept"
		+ " unattended runs bounded only by the acting user's grants.";

	/**
	 * Whether the given policy grants anything to a role without declaring what unattended runs may
	 * reach.
	 *
	 * <p>
	 * Keyed on the presence of a {@code <tool-access>} matrix rather than on enforcement, which is now
	 * unconditional: the rule protects an administrator who authored grants from having forgotten the
	 * one control that bounds runs nobody watches. An application that authored no grants has nothing
	 * to forget, and the read-only default baseline does not change that - an absent
	 * {@code <background-allowlist>} admits nothing beyond {@link RoleToolAccess#IMPLICIT_BASELINE},
	 * so an unattended run in an unconfigured application reaches neither
	 * {@code model.read} nor {@code data.read}.
	 * </p>
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @return Whether the policy is under-specified and must be rejected.
	 */
	public static boolean needsBackgroundAllowlist(ToolAccessPolicy policy) {
		return !policy.getToolAccess().isEmpty() && policy.getBackgroundAllowlist() == null;
	}

	/**
	 * What the baseline grants every user, for the boot log line.
	 *
	 * <p>
	 * Says <em>default</em> rather than a count when the policy declares no {@code <all-users>}, because
	 * "the shipped read-only default" and "an explicitly empty list" are different answers and used to
	 * be spelled the same way.
	 * </p>
	 */
	private String describeBaseline() {
		if (_access.usesDefaultBaseline()) {
			return "default" + RoleToolAccess.DEFAULT_BASELINE;
		}
		return String.valueOf(_access.baselineGroups().size());
	}

	/**
	 * The implicitly granted capabilities, as the boot log names them.
	 *
	 * <p>
	 * Joined with {@code "+"} rather than printed as a collection, so the log line reads
	 * {@code baseline=0(+interaction+introspection)} - "the declared baseline, plus these".
	 * </p>
	 */
	private static String describeImplicitBaseline() {
		return String.join("+", new TreeSet<>(RoleToolAccess.IMPLICIT_BASELINE));
	}

	/** The configured background ceiling, for the boot log line. */
	private static String describeBackgroundAllowlist(ToolAccessPolicy policy) {
		ToolAccessPolicy.BackgroundAllowlist allowlist = policy.getBackgroundAllowlist();
		if (allowlist == null) {
			return "(undeclared)";
		}
		return allowlist.isAll() ? "all"
			: String.valueOf(allowlist.getGroups().size() + allowlist.getTools().size());
	}

	/**
	 * The role names the policy references that {@code exists} does not know.
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @param exists
	 *        Whether a role of the given name exists.
	 * @return The unknown names, in a stable order.
	 */
	public static Set<String> unknownRoles(ToolAccessPolicy policy, Predicate<String> exists) {
		Set<String> unknown = new TreeSet<>();
		for (String roleName : configuredRoles(policy)) {
			if (!exists.test(roleName)) {
				unknown.add(roleName);
			}
		}
		return unknown;
	}

	/**
	 * Every role name the given policy configures, in any of its four sections.
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @return The role names, in a stable order.
	 */
	public static Set<String> configuredRoles(ToolAccessPolicy policy) {
		Set<String> roles = new TreeSet<>(policy.getToolAccess().keySet());
		roles.addAll(policy.getAgentAccess().getRoles().keySet());
		roles.addAll(policy.getModelAccess().getRoles().keySet());
		roles.addAll(policy.getMcpAccess().getRoles().keySet());
		return roles;
	}

	/** One of the three run sections, for the boot log line. */
	private static String describeSection(String defaultValue, RoleAccessPolicy access) {
		int roles = access.configuredRoles().size();
		return roles == 0 ? defaultValue : defaultValue + "(" + roles + " roles)";
	}

	/**
	 * The entries of the policy whose name cannot be the name of anything.
	 *
	 * <p>
	 * An entry without a name, and one that holds a list of names. The latter reads like a permission or
	 * a refusal of all of them and is one of none of them.
	 * </p>
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @return A message about each offending entry, in a stable order; empty if the policy is sound.
	 */
	private static List<ResKey> malformedEntries(ToolAccessPolicy policy) {
		List<ResKey> problems = new ArrayList<>();
		for (GroupMembership group : new TreeMap<>(policy.getToolGroups()).values()) {
			ResKey where = I18NConstants.WHERE_TOOL_GROUP__GROUP.fill(group.getName());
			collectMalformed(group.getTools(), where, problems);
			collectMalformed(group.getServers(), where, problems);
		}
		if (policy.getAllUsers() != null) {
			collectMalformed(policy.getAllUsers(), I18NConstants.WHERE_ALL_USERS, problems);
		}
		if (policy.getBackgroundAllowlist() != null) {
			collectMalformed(policy.getBackgroundAllowlist(), I18NConstants.WHERE_BACKGROUND_ALLOWLIST, problems);
		}
		for (RoleAccess role : new TreeMap<>(policy.getToolAccess()).values()) {
			collectMalformed(role.getGrants(), I18NConstants.WHERE_ROLE_GRANTS__ROLE.fill(role.getName()), problems);
			collectMalformed(role.getDenies(), I18NConstants.WHERE_ROLE_DENIES__ROLE.fill(role.getName()), problems);
		}
		for (AgentRoleAccess role : new TreeMap<>(policy.getAgentAccess().getRoles()).values()) {
			ResKey where = I18NConstants.WHERE_AGENT_ACCESS__ROLE.fill(role.getName());
			collectMalformed(role.getGrants(), where, problems);
			collectMalformed(role.getDenies(), where, problems);
		}
		for (ModelRoleAccess role : new TreeMap<>(policy.getModelAccess().getRoles()).values()) {
			ResKey where = I18NConstants.WHERE_MODEL_ACCESS__ROLE.fill(role.getName());
			collectMalformed(role.getGrants(), where, problems);
			collectMalformed(role.getDenies(), where, problems);
		}
		for (McpRoleAccess role : new TreeMap<>(policy.getMcpAccess().getRoles()).values()) {
			ResKey where = I18NConstants.WHERE_MCP_ACCESS__ROLE.fill(role.getName());
			collectMalformed(role.getGrants(), where, problems);
			collectMalformed(role.getDenies(), where, problems);
		}
		return problems;
	}

	private static void collectMalformed(ToolPermissions permissions, ResKey where, List<ResKey> problems) {
		collectMalformed(permissions.getGroups(), where, problems);
		collectMalformed(permissions.getTools(), where, problems);
	}

	/**
	 * The entries of one list that do not name exactly one thing.
	 *
	 * @param where
	 *        Names the list, so that the message can say which of several the entry is in.
	 */
	private static void collectMalformed(List<? extends NameRef> entries, ResKey where, List<ResKey> problems) {
		for (NameRef entry : entries) {
			String name = entry.getName();
			if (name == null || name.isBlank()) {
				problems.add(I18NConstants.REFUSE_ENTRY_WITHOUT_NAME__WHERE.fill(where));
			} else if (!name.equals(name.strip()) || (name.indexOf(',') >= 0 && !(entry instanceof PolicyAgentRef))) {
				// The name of an agent is free text. A list of agents is refused as an unknown agent.
				problems.add(I18NConstants.REFUSE_ENTRY_NOT_ONE_NAME__WHERE_NAME.fill(where, name));
			}
		}
	}

	/**
	 * One message about each tool and each MCP server the given policy assigns to more than one group,
	 * naming the groups and the one that applies.
	 *
	 * <p>
	 * A warning rather than a refusal: the assignments may come from the files of two modules that do
	 * not know each other, and the decision about the tool is well-defined.
	 * </p>
	 *
	 * @see RoleToolAccess#ambiguousAssignments(java.util.Collection)
	 */
	public static List<ResKey> ambiguousAssignments(ToolAccessPolicy policy) {
		ToolAuthorization.Identities identities = identities();
		List<ToolIdentity> tools = PolicyTools.getTools().stream().map(identities::identify).toList();
		List<ResKey> result = new ArrayList<>();
		for (RoleToolAccess.AmbiguousAssignment assignment : new RoleToolAccess(policy,
			AiToolAccessService::declaredGroupOf).ambiguousAssignments(tools)) {
			String groups = String.join(", ", assignment.groups());
			result.add(assignment.server()
				? I18NConstants.WARN_SERVER_IN_SEVERAL_GROUPS__SERVER_GROUPS_EFFECTIVE.fill(assignment.name(),
					groups, assignment.effectiveGroup())
				: I18NConstants.WARN_TOOL_IN_SEVERAL_GROUPS__TOOL_GROUPS_EFFECTIVE.fill(assignment.name(),
					groups, assignment.effectiveGroup()));
		}
		return result;
	}

	/**
	 * Warns about group names the policy grants that no tool and no group declaration knows.
	 *
	 * <p>
	 * A warning rather than an error, unlike an unknown role: group names are an open string space by
	 * design - applications, MCP servers and TL-Script tools authored in the running application
	 * contribute their own - so a group that no tool claims at boot is not proof of a typo. It is
	 * still worth saying out loud, because a grant of a misspelled group reaches nothing.
	 * </p>
	 */
	private void warnAboutUnknownGroups(ToolAccessPolicy policy) {
		Set<String> known = new HashSet<>(ToolGroups.ALL);
		known.addAll(policy.getToolGroups().keySet());
		for (Tool tool : PolicyTools.getTools()) {
			if (!tool.group().isBlank()) {
				known.add(tool.group());
			}
		}

		Set<String> unknown = unknownGroups(policy, known);
		if (!unknown.isEmpty()) {
			Logger.warn("Agent tool access references tool groups that no tool declares and no"
				+ " <tool-groups> entry defines: " + unknown + ". Grants of these groups reach no tool."
				+ " Known groups: " + new TreeSet<>(known) + ".", AiToolAccessService.class);
		}
	}

	/**
	 * The group names the policy grants or denies that are not in {@code known}.
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @param known
	 *        The groups that exist: the framework's own, the ones the policy defines, and the ones the
	 *        registered tools declare.
	 * @return The unknown names, in a stable order.
	 */
	static Set<String> unknownGroups(ToolAccessPolicy policy, Set<String> known) {
		Set<String> unknown = new TreeSet<>();
		ToolPermissions allUsers = policy.getAllUsers();
		if (allUsers != null) {
			collectGroups(allUsers, known, unknown);
		}
		ToolAccessPolicy.BackgroundAllowlist background = policy.getBackgroundAllowlist();
		if (background != null) {
			collectGroups(background, known, unknown);
		}
		for (RoleAccess role : policy.getToolAccess().values()) {
			collectGroups(role.getGrants(), known, unknown);
			collectGroups(role.getDenies(), known, unknown);
		}
		return unknown;
	}

	private static void collectGroups(ToolPermissions permissions, Set<String> known, Set<String> unknown) {
		for (String group : TopLogicAgentDefinitions.toNames(permissions.getGroups())) {
			if (group != null && !group.isBlank() && !known.contains(group)) {
				unknown.add(group);
			}
		}
	}

	/**
	 * Warns about roles this policy grants tools to that nobody can hold where this policy looks.
	 *
	 * <p>
	 * {@link #unknownRoles(ToolAccessPolicy, Predicate)} answers "does the role exist"; this answers the
	 * question that actually decides whether the grant does anything: "can anybody hold it <b>on the
	 * security root</b>". A grant naming a role that the application's role rules only ever produce on
	 * business objects reaches nobody while reading as a deployment-wide statement - the tier half of the
	 * two assignments the design needs is simply missing, and until now nothing said so.
	 * </p>
	 *
	 * <p>
	 * The oracle is {@link AccessManager#canHaveRole(TLClass, BoundedRole)}, the same one the engine's
	 * roles-profile UI trusts to decide which checkboxes to offer. A warning rather than an error: the
	 * base {@link AccessManager} answers "yes" for everything, so an application not using
	 * {@code ElementAccessManager} is never warned, and a direct runtime role assignment can still arrive
	 * after boot.
	 * </p>
	 */
	private void warnAboutRolesNobodyHoldsOnTheRoot(ToolAccessPolicy policy) {
		TLClass rootType = securityRootType();
		if (rootType == null) {
			// No typed security root - nothing to ask canHaveRole about.
			return;
		}
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		AccessManager access = AccessManager.getInstance();
		Set<String> unreachable = rolesUnreachableOnSecurityRoot(policy, roleName -> {
			BoundedRole role = BoundedRole.getRoleByName(kb, roleName);
			// A role that does not exist is already a configuration error; do not report it twice.
			return role == null || access.canHaveRole(rootType, role);
		});
		for (String roleName : unreachable) {
			Logger.warn("The role '" + roleName + "' in the agent tool access configuration is granted"
				+ " tools, but no role rule of this application can produce it on the security root ("
				+ TLModelUtil.qualifiedName(rootType) + "), which is where tool access reads roles. Its"
				+ " grants therefore reach nobody. Add a <singleton-rule target=\"SecurityStructure#ROOT\""
				+ " role=\"" + roleName + "\"> naming the group whose members should hold it - a rule that"
				+ " assigns the role on business objects governs model access and not tool access.",
				AiToolAccessService.class);
		}
	}

	/**
	 * The type of the security root, or <code>null</code> if this application's root is not a model
	 * object and therefore has no type to ask about.
	 */
	private static TLClass securityRootType() {
		BoundObject root = BoundHelper.getInstance().getDefaultObject();
		// An application whose root is a plain SimpleBoundObject has no model type, and the engine's own
		// oracle is asked about a type.
		return root != null && root.tType() instanceof TLClass rootType ? rootType : null;
	}

	/**
	 * The roles the policy grants something to that {@code reachableOnRoot} says nobody can hold there.
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @param reachableOnRoot
	 *        Whether a role of the given name can be held on the security root.
	 * @return The unreachable names, in a stable order.
	 */
	static Set<String> rolesUnreachableOnSecurityRoot(ToolAccessPolicy policy,
			Predicate<String> reachableOnRoot) {
		Set<String> granting = new TreeSet<>();
		for (RoleAccess role : policy.getToolAccess().values()) {
			// A role present with no grants says "this role reaches nothing" on purpose; whether anybody
			// holds it is then irrelevant, and warning about it would punish saying the emptiness out
			// loud.
			if (!role.getGrants().getGroups().isEmpty() || !role.getGrants().getTools().isEmpty()) {
				granting.add(role.getName());
			}
		}
		for (AgentRoleAccess role : policy.getAgentAccess().getRoles().values()) {
			if (!role.getGrants().isEmpty()) {
				granting.add(role.getName());
			}
		}
		for (ModelRoleAccess role : policy.getModelAccess().getRoles().values()) {
			if (!role.getGrants().isEmpty()) {
				granting.add(role.getName());
			}
		}
		for (McpRoleAccess role : policy.getMcpAccess().getRoles().values()) {
			if (!role.getGrants().isEmpty()) {
				granting.add(role.getName());
			}
		}
		Set<String> unreachable = new TreeSet<>();
		for (String roleName : granting) {
			if (!reachableOnRoot.test(roleName)) {
				unreachable.add(roleName);
			}
		}
		return unreachable;
	}

	/**
	 * Warns about roles granted data tools that no model-access grant lets see or change anything.
	 *
	 * <p>
	 * The two layers never talk to each other, which is the design, and the price is that they can
	 * disagree. A role holding {@code data.read} with no {@code Read} grant in
	 * {@code <security-config>} reaches every read tool and every one of them returns empty - and the
	 * engine's read semantics make that look like "there is no data" rather than "you may not see it".
	 * A role holding {@code data.write} with no {@code Write} or {@code Create} grant has write tools
	 * and nothing to write. This is the "Dora" case of
	 * the developer article {@code ai/security/role-model-worked-example}, and it argues for exactly
	 * this warning rather than for a different architecture.
	 * </p>
	 *
	 * <p>
	 * A warning, not an error: the combination is legitimate in an application whose model rights arrive
	 * from somewhere else - a {@code <part>} or {@code <singleton>} grant, an annotation on the model, a
	 * role assigned rights at runtime - and this check only reads the {@code <security-config>} written
	 * in the application configuration.
	 * </p>
	 */
	private void warnAboutDataRolesWithoutModelRights(ToolAccessPolicy policy) {
		if (!SecurityConfigurationService.Module.INSTANCE.isActive()) {
			// Nothing to compare against. The service is registered active by default, so this is a
			// deliberate deactivation, and ModelAccessRightsSecurity already refuses every run in that
			// state - saying it again here would add noise, not information.
			return;
		}
		SecurityConfigurationService.Config securityConfig =
			SecurityConfigurationService.Module.INSTANCE.getImplementationInstance().getConfig();
		Set<String> withModelRights = rolesWithModelRights(securityConfig);
		Set<String> withoutSecurity = partsWithoutSecurity(securityConfig);
		String reach = withoutSecurity.isEmpty()
			? "its data tools will see nothing and change nothing."
			: "its data tools reach only what is marked without-security ("
				+ String.join(", ", withoutSecurity) + ") and see nothing and change nothing elsewhere.";
		for (Map.Entry<String, Set<String>> entry :
				dataRolesWithoutModelRights(policy, _access::groupOf, withModelRights).entrySet()) {
			Logger.warn("The role '" + entry.getKey() + "' in the agent tool access configuration holds "
				+ entry.getValue() + ", but appears in no Read, Write or Create grant of the model"
				+ " security configuration, so " + reach
				+ " Either add a <grant> for it to <security-config>, or drop the data capabilities from"
				+ " its <tool-access> entry so the policy stops promising something the model rights"
				+ " deny.", AiToolAccessService.class);
		}
	}

	/**
	 * The names of the types and modules the given model security configuration marks
	 * {@code without-security}, sorted.
	 *
	 * <p>
	 * The engine lets every account read, write and create the objects of such a type, of its
	 * specializations and of every type of such a module, whatever roles the account holds. A role no
	 * grant names therefore still reaches those objects, and the warning about it has to say so
	 * instead of claiming it reaches nothing (#609). It cannot say more: which types a role's data
	 * tools are meant for is written in neither configuration, and the bypass does not tell one role
	 * from another.
	 * </p>
	 */
	public static Set<String> partsWithoutSecurity(SecurityConfigurationService.Config config) {
		Set<String> result = new TreeSet<>();
		for (SecurityConfigurationService.ModelAccessRights rights : config.getSecurityConfig().values()) {
			if (rights instanceof SecurityConfigurationService.TypeBasedAccessRights typeBased
				&& typeBased.isWithoutSecurity()) {
				result.add(rights.getName());
			}
		}
		return result;
	}

	/**
	 * Every role name that some Read, Write or Create grant of the given model security configuration
	 * names, and that no later revoke of the same entry takes back.
	 *
	 * <p>
	 * The rules of an entry form a sequence that the engine applies in order, the rules of all
	 * configuration layers appended (#29564): a {@code <grant>} adds roles to an operation, a
	 * {@code <revoke>} removes them again, a {@code <revoke>} without roles removes every role. The
	 * sequence is replayed here per entry, so that a role the application revokes from what the
	 * framework granted on the same element does not count.
	 * </p>
	 *
	 * <p>
	 * A revoke only cancels a grant of its own entry. The engine also lets a type's revoke remove what
	 * the type's module and generalizations granted, but which types those are is a question about the
	 * model, not about this configuration - and the module's grant still reaches the module's other
	 * types. Counting the role in that case errs on the side of no warning, which is the side a
	 * warning that can be wrong must err on. For the same reason a grant passed on to the
	 * specializations keeps counting when a revoke takes it back from the type alone.
	 * </p>
	 */
	public static Set<String> rolesWithModelRights(SecurityConfigurationService.Config config) {
		Set<String> result = new TreeSet<>();
		for (SecurityConfigurationService.ModelAccessRights rights : config.getSecurityConfig().values()) {
			Map<String, Set<String>> effective = new HashMap<>();
			Map<String, Set<String>> passedOn = new HashMap<>();
			for (AccessRule rule : rights.getGrants()) {
				String operation = rule.getOperation().id();
				if (!MODEL_RIGHTS_THAT_MATTER.contains(operation)) {
					continue;
				}
				applyRule(rule, operation, effective);
				if (rule.isInherit()) {
					applyRule(rule, operation, passedOn);
				}
			}
			effective.values().forEach(result::addAll);
			passedOn.values().forEach(result::addAll);
		}
		return result;
	}

	/**
	 * Applies one model access rule to the role names allowed per operation, as the engine's
	 * {@code SecurityConfigurationService} does with the resolved roles.
	 */
	private static void applyRule(AccessRule rule, String operation, Map<String, Set<String>> rights) {
		if (!(rule instanceof AccessRevoke)) {
			Set<String> allowed = rights.computeIfAbsent(operation, unused -> new HashSet<>());
			for (RoleConfig role : rule.getRoles()) {
				allowed.add(role.getName());
			}
			return;
		}
		if (rule.getRoles().isEmpty()) {
			rights.remove(operation);
			return;
		}
		Set<String> allowed = rights.get(operation);
		if (allowed != null) {
			for (RoleConfig role : rule.getRoles()) {
				allowed.remove(role.getName());
			}
		}
	}

	/**
	 * The operations that make a data tool useful. {@code Delete} is deliberately absent: a role with
	 * read and write rights and no Delete grant is the normal, intended shape.
	 */
	private static final Set<String> MODEL_RIGHTS_THAT_MATTER = Set.of(
		SimpleBoundCommandGroup.READ_NAME,
		SimpleBoundCommandGroup.WRITE_NAME,
		SimpleBoundCommandGroup.CREATE_NAME);

	/**
	 * The data capabilities that are worthless without a model-access grant.
	 */
	private static final Set<String> DATA_GROUPS = Set.of(ToolGroups.DATA_READ, ToolGroups.DATA_WRITE);

	/**
	 * The roles the policy grants data capabilities to that hold no model rights, and which capabilities
	 * those are.
	 *
	 * <p>
	 * Reads the role's own {@code <grants>} rather than its effective capabilities: what the baseline
	 * hands every role is not this role's entry, and blaming a role for the baseline would send an
	 * administrator to the wrong line.
	 * </p>
	 *
	 * @param policy
	 *        The policy to inspect.
	 * @param groupOfTool
	 *        The capability group a tool named by its qualified name belongs to, or <code>null</code>.
	 * @param rolesWithModelRights
	 *        The roles some Read, Write or Create grant names.
	 * @return The offending roles with the data capabilities they hold, in a stable order; empty if the
	 *         two configurations agree.
	 */
	static Map<String, Set<String>> dataRolesWithoutModelRights(ToolAccessPolicy policy,
			java.util.function.Function<String, String> groupOfTool, Set<String> rolesWithModelRights) {
		Map<String, Set<String>> result = new TreeMap<>();
		for (RoleAccess role : policy.getToolAccess().values()) {
			if (rolesWithModelRights.contains(role.getName())) {
				continue;
			}
			Set<String> dataGroups = new TreeSet<>();
			for (ToolGroupRef granted : role.getGrants().getGroups()) {
				if (granted.getName() != null && DATA_GROUPS.contains(granted.getName())) {
					dataGroups.add(granted.getName());
				}
			}
			for (PolicyToolRef granted : role.getGrants().getTools()) {
				String group = groupOfTool.apply(granted.getName());
				if (group != null && DATA_GROUPS.contains(group)) {
					dataGroups.add(group);
				}
			}
			if (!dataGroups.isEmpty()) {
				result.put(role.getName(), dataGroups);
			}
		}
		return result;
	}

	/** The group the tool a policy means with the given name declares for itself. */
	private static String declaredGroupOf(String qualifiedToolName) {
		Tool tool = PolicyTools.getTool(qualifiedToolName);
		return tool == null ? null : tool.group();
	}

	/**
	 * The policy evaluation for this deployment.
	 */
	public RoleToolAccess getAccess() {
		return _access;
	}

	/** Which agents a role may run under the policy of this deployment. */
	public RoleAccessPolicy getAgentAccess() {
		return _agentAccess;
	}

	/** Which models a role may choose under the policy of this deployment. */
	public RoleAccessPolicy getModelAccess() {
		return _modelAccess;
	}

	/** Which MCP servers a role may attach under the policy of this deployment. */
	public RoleAccessPolicy getMcpAccess() {
		return _mcpAccess;
	}

	/**
	 * The names of the roles the given user holds on the security root.
	 *
	 * <p>
	 * Tool access is a <em>global</em> capability - "may this person use the model editor at all" -
	 * so the roles are read on the security root rather than on a business object. Instance-level
	 * nuance is the model-access layer's job ({@link ModelSecurity}).
	 * </p>
	 *
	 * @param person
	 *        The user, may be <code>null</code>.
	 * @return The role names, never <code>null</code>; empty for a <code>null</code> user, who then
	 *         gets nothing beyond the policy's baseline.
	 */
	public static Set<String> heldRoleNames(Person person) {
		if (person == null) {
			return Set.of();
		}
		BoundObject securityRoot = BoundHelper.getInstance().getDefaultObject();
		Set<String> names = new HashSet<>();
		for (BoundRole role : AccessManager.getInstance().getRoles(person, securityRoot)) {
			names.add(role.getName());
		}
		return names;
	}

	/**
	 * A {@link ToolAuthorization.Identities} resolver for one agent run.
	 *
	 * <p>
	 * Builds its index of the tool registry lazily, on first use, and keeps it for the life of the
	 * returned instance. Per-run rather than per-service on purpose: a tool that authors agents can
	 * make the registry reload mid-application, and a run must not see a half-changed catalog - while
	 * a run-scoped snapshot going stale after the run has ended is irrelevant.
	 * </p>
	 */
	public static ToolAuthorization.Identities identities() {
		return new RegistryIdentities();
	}

	/**
	 * Resolves the qualified registry name of a tool object.
	 *
	 * <p>
	 * By object identity, not by name: two factories may contribute tools of the same simple name, and
	 * the identity is the only thing that distinguishes them.
	 * </p>
	 */
	private static final class RegistryIdentities implements ToolAuthorization.Identities {

		private Map<Tool, String> _qualifiedNames;

		@Override
		public ToolIdentity identify(Tool tool) {
			return ToolIdentity.of(tool, index().get(tool));
		}

		private Map<Tool, String> index() {
			if (_qualifiedNames == null) {
				_qualifiedNames = buildIndex();
			}
			return _qualifiedNames;
		}

		private static Map<Tool, String> buildIndex() {
			Map<Tool, String> result = new IdentityHashMap<>();
			if (!ToolRegistryService.Module.INSTANCE.isActive()) {
				return result;
			}
			ToolRegistryService registry = ToolRegistryService.getInstance();
			for (String providerName : registry.getToolNames()) {
				Tool tool = registry.getTool(providerName);
				if (tool != null) {
					// The dot-notation name, not the provider-safe registry key: it is what an
					// administrator writes in the policy and what a denial message should show.
					String configName = registry.getConfigName(providerName);
					result.put(tool, configName != null ? configName : providerName);
				}
			}
			return result;
		}
	}

	/**
	 * The tool-authorization decision for one agent run.
	 *
	 * @param principal
	 *        The user the run acts as. Never <code>null</code> in production - a run without a
	 *        principal is refused where its context is built.
	 * @param background
	 *        Whether the run has no human to answer approval prompts, in which case the policy's
	 *        background allowlist applies as an additional ceiling.
	 * @return The authorization to carry on the run's security context, never <code>null</code>.
	 * @throws IllegalStateException
	 *         If this service is not running. Failing here is deliberate, and mirrors
	 *         {@code ModelAccessRightsSecurity}: tool authorization is unconditional, so a missing
	 *         service must stop the run rather than silently grant everything. This service is
	 *         registered active by default, so its absence is a deliberate deactivation.
	 */
	public static ToolAuthorization authorizationFor(Person principal, boolean background) {
		return authorizationFor(principal, background, null);
	}

	/**
	 * The tool-authorization decision for one agent run started by a client with a credential.
	 *
	 * @param principal
	 *        The user the run acts as.
	 * @param background
	 *        Whether the run has no human to answer approval prompts.
	 * @param credential
	 *        The scope of the credential; for a background run the ceiling in place of the policy's
	 *        background allowlist, see {@link ToolAuthorization}. <code>null</code> for a run without
	 *        a credential, which {@link #authorizationFor(Person, boolean)} describes.
	 * @return The authorization to carry on the run's security context, never <code>null</code>.
	 * @throws IllegalStateException
	 *         If this service is not running, see {@link #authorizationFor(Person, boolean)}.
	 */
	public static ToolAuthorization authorizationFor(Person principal, boolean background,
			CredentialScope credential) {
		if (!Module.INSTANCE.isActive()) {
			throw new IllegalStateException("Agent tool access is checked for every run, but the "
				+ AiToolAccessService.class.getSimpleName() + " is not running. Re-activate it; there"
				+ " is no unchecked mode to fall back to.");
		}
		AiToolAccessService service = getInstance();
		return new ToolAuthorization(service.getAccess(), principal, heldRoleNames(principal),
			background, identities(), credential);
	}

	/**
	 * What one run may be, decided against the roles of the account it acts as.
	 *
	 * <p>
	 * The sibling of {@link #authorizationFor(Person, boolean)} for the agent, the model and the MCP
	 * servers of a run. There is no background variant: which agent a run is and what it runs on is
	 * settled before it starts, and the {@code <background-allowlist>} is about tool calls nobody is
	 * there to approve.
	 * </p>
	 *
	 * @param principal
	 *        The user the run acts as. May be <code>null</code>, who then holds no role.
	 * @return The authorization to carry on the run's security context, never <code>null</code>.
	 * @throws IllegalStateException
	 *         If this service is not running - see {@link #authorizationFor(Person, boolean)}.
	 */
	public static RunAuthorization runAuthorizationFor(Person principal) {
		if (!Module.INSTANCE.isActive()) {
			throw new IllegalStateException("Which agent a run may be is checked for every run, but the "
				+ AiToolAccessService.class.getSimpleName() + " is not running. Re-activate it; there"
				+ " is no unchecked mode to fall back to.");
		}
		AiToolAccessService service = getInstance();
		return new RunAuthorization(service.getAgentAccess(), service.getModelAccess(),
			service.getMcpAccess(), principal, heldRoleNames(principal));
	}

	/**
	 * What the given account may run, and on what, under the policy in effect.
	 *
	 * <p>
	 * The read-only query behind the effective-access view, and the one tl-chat filters its capability
	 * list with. Same rules as {@link #runAuthorizationFor(Person)}, asked about any account at any
	 * time.
	 * </p>
	 *
	 * @param account
	 *        The account to ask about, may be <code>null</code> - who then holds no role.
	 * @return The evaluation, never <code>null</code>.
	 */
	public static RunAuthorization effectiveRunAccessFor(Person account) {
		AiToolAccessService service = getInstance();
		return new RunAuthorization(service.getAgentAccess(), service.getModelAccess(),
			service.getMcpAccess(), account, heldRoleNames(account));
	}

	/**
	 * What a holder of exactly the given roles may run, and on what, under the policy in effect.
	 *
	 * <p>
	 * The hypothetical case, like {@link #effectiveAccessForRoles(Collection, boolean)}: no account is
	 * involved, so nobody is an administrator here.
	 * </p>
	 *
	 * @param roleNames
	 *        The roles to assume are held on the security root.
	 * @return The evaluation, never <code>null</code>.
	 */
	public static RunAuthorization effectiveRunAccessForRoles(Collection<String> roleNames) {
		AiToolAccessService service = getInstance();
		return new RunAuthorization(service.getAgentAccess(), service.getModelAccess(),
			service.getMcpAccess(), null, roleNames);
	}

	/**
	 * What the given account may reach under the policy in effect, and why.
	 *
	 * <p>
	 * The read-only query behind the effective-permissions view. Same rules and same order as
	 * {@link #authorizationFor(Person, boolean)}, but without the audit log and without a run: it may
	 * be asked about any account at any time.
	 * </p>
	 *
	 * @param account
	 *        The account to ask about, may be <code>null</code> - which then holds no role and gets
	 *        the baseline only, the same as a run with no principal.
	 * @param background
	 *        Whether to answer for a run that has nobody to answer an approval prompt.
	 * @return The evaluation, never <code>null</code>.
	 */
	public static EffectiveToolAccess effectiveAccessFor(Person account, boolean background) {
		return new EffectiveToolAccess(getInstance().getAccess(), heldRoleNames(account),
			account != null && account.isAdmin(), background, identities());
	}

	/**
	 * What a holder of exactly the given roles would reach under the policy in effect, and why.
	 *
	 * <p>
	 * The hypothetical case: an administrator asking "what would this role get" before there is an
	 * account holding it. No account is involved, so nobody is an administrator here - the bypass is a
	 * property of the account, not of a role.
	 * </p>
	 *
	 * @param roleNames
	 *        The roles to assume are held on the security root.
	 * @param background
	 *        Whether to answer for a run that has nobody to answer an approval prompt.
	 * @return The evaluation, never <code>null</code>.
	 */
	public static EffectiveToolAccess effectiveAccessForRoles(Collection<String> roleNames,
			boolean background) {
		return new EffectiveToolAccess(getInstance().getAccess(), roleNames, false, background,
			identities());
	}

	/**
	 * Which of the policy's roles reach the given tool, whatever run mode.
	 *
	 * <p>
	 * The "reachable for" column of the tool catalog. Reads the roles the policy <em>mentions</em>,
	 * not the roles the application has: a role nothing is configured for reaches exactly the
	 * baseline, and listing every such role on every baseline-covered tool would say nothing.
	 * Administrators reach everything and are deliberately not listed per row - one footnote says so
	 * once.
	 * </p>
	 *
	 * @param tool
	 *        The tool to ask about.
	 * @return The role names that reach it, in a stable order; empty when only the baseline or nothing
	 *         at all reaches it - which {@link #baselineReaches(ToolIdentity)} tells apart.
	 */
	public Set<String> rolesReaching(ToolIdentity tool) {
		return rolesReaching(getConfig(), _access, tool);
	}

	/**
	 * Which of the given policy's roles reach the given tool, whatever run mode.
	 *
	 * <p>
	 * Asked about a policy rather than about the running service, because the catalog reports the
	 * <em>saved</em> policy: an administrator who has just applied a change has to see what they
	 * saved, and the effective-permissions view is the one that answers for the running service.
	 * </p>
	 *
	 * @param policy
	 *        The policy whose roles to ask about.
	 * @param access
	 *        The evaluation of that same policy.
	 * @param tool
	 *        The tool to ask about.
	 * @return The role names that reach it, in a stable order.
	 */
	public static Set<String> rolesReaching(ToolAccessPolicy policy, RoleToolAccess access,
			ToolIdentity tool) {
		Set<String> result = new TreeSet<>();
		for (String roleName : new TreeSet<>(policy.getToolAccess().keySet())) {
			if (access.explain(Set.of(roleName), tool).allowed()) {
				result.add(roleName);
			}
		}
		return result;
	}

	/**
	 * Whether the given tool is reachable without holding any role at all.
	 *
	 * <p>
	 * True for the implicit baseline and for whatever the policy's {@code <all-users>} - or, if it
	 * declares none, {@link RoleToolAccess#DEFAULT_BASELINE} - grants. The catalog needs it to tell
	 * "everyone" from "the two roles that happen to be configured".
	 * </p>
	 *
	 * @param tool
	 *        The tool to ask about.
	 */
	public boolean baselineReaches(ToolIdentity tool) {
		return _access.explain(Set.of(), tool).allowed();
	}

	/**
	 * How the given policy evaluates in this application.
	 *
	 * <p>
	 * The evaluation of a policy that is not (or not yet) the running one: the saved policy the
	 * catalog reports, or a draft the policy editor is about to check. Resolves the group a tool
	 * declares for itself through the tool registry, exactly as the running service does, so the two
	 * differ only in the policy they read.
	 * </p>
	 *
	 * @param policy
	 *        The policy to evaluate. Never <code>null</code>.
	 * @return The evaluation, never <code>null</code>.
	 */
	public static RoleToolAccess evaluate(ToolAccessPolicy policy) {
		return new RoleToolAccess(policy, AiToolAccessService::declaredGroupOf);
	}

	/**
	 * The cross-layer warning of {@link #warnAboutDataRolesWithoutModelRights(ToolAccessPolicy)}, for a
	 * view that can show it where an administrator is looking.
	 *
	 * <p>
	 * The same computation the boot log writes once and nobody reads again. Recomputed on request
	 * rather than cached at boot, because the {@code <security-config>} it compares against can be
	 * edited in the running application.
	 * </p>
	 *
	 * @return The offending roles with the data capabilities they hold, in a stable order; empty if the
	 *         two configurations agree or if there is nothing to compare against.
	 */
	public Map<String, Set<String>> dataRolesWithoutModelRights() {
		if (!SecurityConfigurationService.Module.INSTANCE.isActive()) {
			return Map.of();
		}
		Set<String> withModelRights = rolesWithModelRights(
			SecurityConfigurationService.Module.INSTANCE.getImplementationInstance().getConfig());
		return dataRolesWithoutModelRights(getConfig(), _access::groupOf, withModelRights);
	}

	/**
	 * {@link #partsWithoutSecurity(SecurityConfigurationService.Config)} for the running model
	 * security configuration, for a view that words the warning of
	 * {@link #dataRolesWithoutModelRights()}.
	 *
	 * @return The names in a stable order; empty if there is nothing to compare against.
	 */
	public static Set<String> partsWithoutSecurity() {
		if (!SecurityConfigurationService.Module.INSTANCE.isActive()) {
			return Set.of();
		}
		return partsWithoutSecurity(
			SecurityConfigurationService.Module.INSTANCE.getImplementationInstance().getConfig());
	}

	/**
	 * The warning of {@link #warnAboutRolesNobodyHoldsOnTheRoot(ToolAccessPolicy)}, for a view that can
	 * show it where an administrator is looking.
	 *
	 * @return The roles the policy grants tools to that no role rule can produce on the security root,
	 *         in a stable order; empty when the application has no typed security root to ask about.
	 */
	public Set<String> rolesUnreachableOnSecurityRoot() {
		TLClass rootType = securityRootType();
		if (rootType == null) {
			return Set.of();
		}
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		AccessManager access = AccessManager.getInstance();
		return rolesUnreachableOnSecurityRoot(getConfig(), roleName -> {
			BoundedRole role = BoundedRole.getRoleByName(kb, roleName);
			return role == null || access.canHaveRole(rootType, role);
		});
	}

	/**
	 * The configured policy, or <code>null</code> if this service is not running.
	 *
	 * <p>
	 * For the editor's option providers, which have to offer what the policy mentions and must stay
	 * usable while the service is down. A run never asks this - see
	 * {@link #authorizationFor(Person, boolean)}, which refuses instead.
	 * </p>
	 */
	public static ToolAccessPolicy policy() {
		return Module.INSTANCE.isActive() ? getInstance().getConfig() : null;
	}

	/**
	 * The policy as the configuration files currently say it, which is what the next start will read.
	 *
	 * <p>
	 * The same item as {@link #policy()} until something writes the configuration in the running
	 * application. After that the two differ, and the difference is exactly the "saved but not yet in
	 * effect" state an administrator has to be told about: this one is what was saved,
	 * {@link #policy()} is what the running service still applies.
	 * </p>
	 *
	 * @return The saved policy, or <code>null</code> if the application configuration cannot be read -
	 *         which is the state a caller has to render as "unknown" rather than as "empty policy".
	 */
	public static Config<?> savedPolicy() {
		try {
			// The service configuration of this class is the policy plus the service plumbing - the
			// editor needs both halves, because what it writes back is a service configuration.
			return (Config<?>) ApplicationConfig.getInstance()
				.getServiceConfiguration(AiToolAccessService.class);
		} catch (ConfigurationException ex) {
			Logger.error("The saved agent tool access configuration cannot be read.", ex,
				AiToolAccessService.class);
			return null;
		}
	}

	/**
	 * Whether the given policy differs from the one the running service applies.
	 *
	 * <p>
	 * Asked about the {@link #savedPolicy()}: that it is saved but not yet in effect. Computed rather
	 * than remembered, so that the answer is right after a page reload, in a second session, and after
	 * somebody restarted the service elsewhere.
	 * </p>
	 *
	 * @param saved
	 *        The policy to compare, may be <code>null</code> - in which case nothing can be said and
	 *        <code>false</code> is the honest answer.
	 */
	public static boolean differsFromRunningPolicy(ToolAccessPolicy saved) {
		if (saved == null || !Module.INSTANCE.isActive()) {
			return false;
		}
		return !ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(policy(), saved);
	}

	/**
	 * The singleton {@link AiToolAccessService} instance.
	 */
	public static AiToolAccessService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Module for {@link AiToolAccessService}.
	 *
	 * <p>
	 * Refuses to store a policy that would stop the next start of the service, see
	 * {@link AiToolAccessService#refusals(ToolAccessPolicy)}.
	 * </p>
	 */
	public static final class Module extends TypedRuntimeModule<AiToolAccessService>
			implements ServiceConfigurationCheck {

		/** Singleton. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<AiToolAccessService> getImplementation() {
			return AiToolAccessService.class;
		}

		@Override
		public List<ResKey> getConfigurationProblems(ServiceConfiguration<?> config) {
			return config instanceof ToolAccessPolicy policy ? refusals(policy) : List.of();
		}
	}
}
