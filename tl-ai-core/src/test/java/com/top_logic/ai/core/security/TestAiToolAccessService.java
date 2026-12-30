/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.security.AccessGrant;
import com.top_logic.model.annotate.security.AccessRevoke;
import com.top_logic.model.annotate.security.AccessRule;
import com.top_logic.model.annotate.security.RoleConfig;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.ai.core.security.RoleAccessPolicy.Dimension;
import com.top_logic.ai.core.security.ToolAccessPolicy.BackgroundAllowlist;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.ToolPermissions;
import com.top_logic.tool.boundsec.CommandGroupReference;

/**
 * Tests what {@link AiToolAccessService} refuses to accept in a policy.
 *
 * <p>
 * There is nothing to turn on: the policy is applied to every run. What is left to check at boot is
 * that the policy an administrator wrote says what it looks like it says.
 * </p>
 */
public class TestAiToolAccessService extends TestCase {

	/** Instantiating a {@link ToolAccessPolicy} resolves nested config types through the TypeIndex. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestAiToolAccessService.class)));
	}

	/**
	 * A policy that names roles and says nothing about unattended runs is rejected.
	 *
	 * <p>
	 * Unattended runs approve every tool call themselves, and {@code <background-allowlist>} is the
	 * only thing that bounds them once approval is gone. Its absence must therefore not be read as
	 * "unrestricted" - so it is not read as anything, it is refused. This asserts which policies the
	 * service considers under-specified; that an {@code InstantiationContext} error aborts the boot is
	 * the engine's behaviour.
	 * </p>
	 */
	public void testPolicyWithRolesMustDeclareBackgroundAllowlist() {
		ToolAccessPolicy granting = policy(role("Clerk", grants(group(ToolGroups.DATA_READ)), grants()));

		assertTrue("A policy that grants something without an allowlist is under-specified.",
			AiToolAccessService.needsBackgroundAllowlist(granting));

		allow(granting);
		assertFalse("An empty declaration is a decision: no tool without a human.",
			AiToolAccessService.needsBackgroundAllowlist(granting));
	}

	/** The explicit opt-out satisfies the requirement - the administrator said it out loud. */
	public void testExplicitOptOutSatisfiesTheRequirement() {
		ToolAccessPolicy granting = policy(role("Clerk", grants(group(ToolGroups.DATA_READ)), grants()));
		allow(granting).setAll(true);

		assertFalse(AiToolAccessService.needsBackgroundAllowlist(granting));
	}

	/**
	 * A policy that grants no role anything needs no allowlist.
	 *
	 * <p>
	 * There is nothing for the administrator to have forgotten: every run of such an application,
	 * attended or not, already reaches only {@link RoleToolAccess#IMPLICIT_BASELINE}. Refusing to boot
	 * would refuse every application that has not written a policy yet.
	 * </p>
	 */
	public void testPolicyWithoutRolesNeedsNoAllowlist() {
		assertFalse(AiToolAccessService.needsBackgroundAllowlist(policy()));

		ToolAccessPolicy baselineOnly = policy();
		baseline(baselineOnly, group(ToolGroups.MODEL_READ));
		assertFalse("A baseline is not a grant table either.",
			AiToolAccessService.needsBackgroundAllowlist(baselineOnly));
	}

	/**
	 * Every role the policy names must exist - the row of the section 4.1 table that says a typo must
	 * fail at boot rather than silently widen or narrow access.
	 *
	 * <p>
	 * The service reports each unknown name through {@code context.error(...)}, the way
	 * {@code SecurityConfigurationService.processRights} does. What is asserted here is which names it
	 * checks; that an {@code InstantiationContext} error aborts the boot is the engine's behaviour.
	 * </p>
	 */
	public void testUnknownRolesAreReported() {
		ToolAccessPolicy policy = policy(
			role("ticketReader", grants(group(ToolGroups.DATA_READ)), grants()),
			role("ticektReader", grants(group(ToolGroups.SCRIPT)), grants()));

		Set<String> unknown =
			AiToolAccessService.unknownRoles(policy, name -> Set.of("ticketReader", "projectPartner").contains(name));

		assertEquals("The misspelled role is named, the correct one is not.",
			Set.of("ticektReader"), unknown);
	}

	/**
	 * A role named in one of the three run sections is checked as a tool grant's role would be.
	 *
	 * <p>
	 * The four sections keep one role vocabulary, so a typo in any of them is the same mistake and has
	 * to fail at the same moment.
	 * </p>
	 */
	public void testUnknownRolesOfTheRunSectionsAreReported() {
		ToolAccessPolicy policy = TypedConfiguration.newConfigItem(ToolAccessPolicy.class);
		ToolAccessPolicy.AgentRoleAccess agentRole =
			TypedConfiguration.newConfigItem(ToolAccessPolicy.AgentRoleAccess.class);
		agentRole.setName("ticektReader");
		policy.getAgentAccess().getRoles().put(agentRole.getName(), agentRole);

		assertEquals(Set.of("ticektReader"),
			AiToolAccessService.unknownRoles(policy, name -> Set.of("ticketReader").contains(name)));
	}

	/**
	 * An agent, model or server name the application does not have refuses the boot.
	 *
	 * <p>
	 * A refusal rather than the warning an unknown tool group gets: those three are closed sets the
	 * application can enumerate, so a name outside one of them is a typo. A misspelled permission
	 * reaches nothing and a misspelled refusal refuses nothing, and the second is the dangerous half.
	 * </p>
	 */
	public void testUnknownAgentRefusesTheBoot() {
		ToolAccessPolicy policy = TypedConfiguration.newConfigItem(ToolAccessPolicy.class);
		ToolAccessPolicy.AgentRoleAccess role =
			TypedConfiguration.newConfigItem(ToolAccessPolicy.AgentRoleAccess.class);
		role.setName("ticketReader");
		role.getGrants().addAll(PolicyItems.refs(ToolAccessPolicy.PolicyAgentRef.class,
			List.of("TL_ModelExplorer", "TL_ModelExplorerr")));
		policy.getAgentAccess().getRoles().put(role.getName(), role);

		assertEquals("The misspelled agent is named, the existing one is not.",
			Set.of("TL_ModelExplorerr"),
			AiToolAccessService.unknownNames(policy, Dimension.AGENT,
				Set.of("TL_ModelExplorer", "TL_SingleAgent")));

		assertEquals(List.of(I18NConstants.REFUSE_UNKNOWN_AGENT__AGENT.fill("TL_ModelExplorerr")),
			AiToolAccessService.refusals(policy, name -> true,
				dimension -> dimension == Dimension.AGENT ? Set.of("TL_ModelExplorer") : null));
	}

	/**
	 * A name space that cannot be enumerated right now is not judged at all.
	 *
	 * <p>
	 * An empty answer means "nothing could answer", not "the application has no agents": a knowledge
	 * base whose model is not loaded answers exactly that, and refusing a boot over it would turn a
	 * check into an outage.
	 * </p>
	 */
	public void testUnknownNamesAreNotJudgedWithoutANameSpace() {
		ToolAccessPolicy policy = TypedConfiguration.newConfigItem(ToolAccessPolicy.class);
		ToolAccessPolicy.McpRoleAccess role =
			TypedConfiguration.newConfigItem(ToolAccessPolicy.McpRoleAccess.class);
		role.setName("ticketReader");
		role.getGrants().addAll(PolicyItems.refs(ToolAccessPolicy.PolicyServerRef.class,
			List.of("internal-docs")));
		policy.getMcpAccess().getRoles().put(role.getName(), role);

		assertEquals(Set.of(), AiToolAccessService.unknownNames(policy, Dimension.MCP_SERVER, null));
		assertEquals(Set.of(), AiToolAccessService.unknownNames(policy, Dimension.MCP_SERVER, Set.of()));
	}

	/** A policy naming only existing roles reports nothing. */
	public void testKnownRolesAreAccepted() {
		ToolAccessPolicy policy = policy(role("ticketReader", grants(group(ToolGroups.DATA_READ)), grants()));

		assertEquals(Set.of(),
			AiToolAccessService.unknownRoles(policy, name -> Set.of("ticketReader").contains(name)));
	}

	/**
	 * A group name no tool declares is reported, because a grant of it reaches nothing.
	 *
	 * <p>
	 * A warning rather than a boot error: group names are an open string space by design, and a tool
	 * authored in the running application can introduce one after boot.
	 * </p>
	 */
	public void testUnknownGroupsAreReported() {
		ToolAccessPolicy policy = policy(
			role("Clerk", grants(group("data.reed"), group(ToolGroups.DATA_READ)), grants()),
			role("Developer", grants(), grants(group("modle.structure"))));
		baseline(policy, group(ToolGroups.INTERACTION));

		Set<String> unknown = AiToolAccessService.unknownGroups(policy, ToolGroups.ALL);

		assertEquals(Set.of("data.reed", "modle.structure"), unknown);
	}

	/** A group the policy itself defines counts as known, which is how MCP tools are classified. */
	public void testPolicyDefinedGroupIsKnown() {
		ToolAccessPolicy policy = policy(role("Clerk", grants(group("jira")), grants()));
		Set<String> known = new java.util.HashSet<>(ToolGroups.ALL);
		known.add("jira");

		assertEquals(Set.of(), AiToolAccessService.unknownGroups(policy, known));
	}

	/** An entry without a name is refused: it reaches nothing and admits it nowhere. */
	public void testEntryWithoutNameIsRefused() {
		ToolAccessPolicy policy = policy();
		baseline(policy, group(""));
		allow(policy, tools(" "));

		assertEquals(
			List.of(
				I18NConstants.REFUSE_ENTRY_WITHOUT_NAME__WHERE.fill(I18NConstants.WHERE_ALL_USERS),
				I18NConstants.REFUSE_ENTRY_WITHOUT_NAME__WHERE.fill(I18NConstants.WHERE_BACKGROUND_ALLOWLIST)),
			refusals(policy));
	}

	/**
	 * An entry holding a list of names is refused.
	 *
	 * <p>
	 * As a refusal it would look like it forbids both tools, and would forbid neither.
	 * </p>
	 */
	public void testListOfNamesInOneEntryIsRefused() {
		ToolAccessPolicy policy =
			policy(role("Clerk", grants(group(ToolGroups.SCRIPT)), grants(tools("a.one, a.two"))));
		allow(policy);

		assertEquals(
			List.of(I18NConstants.REFUSE_ENTRY_NOT_ONE_NAME__WHERE_NAME
				.fill(I18NConstants.WHERE_ROLE_DENIES__ROLE.fill("Clerk"), "a.one, a.two")),
			refusals(policy));
	}

	/** A name with a space at its end matches nothing, and is refused. */
	public void testNameWithSurroundingSpaceIsRefused() {
		ToolAccessPolicy policy = policy(role("Clerk", grants(), grants(group("script "))));
		allow(policy);

		assertEquals(
			List.of(I18NConstants.REFUSE_ENTRY_NOT_ONE_NAME__WHERE_NAME
				.fill(I18NConstants.WHERE_ROLE_DENIES__ROLE.fill("Clerk"), "script ")),
			refusals(policy));
	}

	/** The entries of tool groups, agents, models and MCP servers are checked the same way. */
	public void testNamesOutsideOfToolGrantsAreChecked() {
		ToolAccessPolicy policy = policy();
		allow(policy);
		ToolAccessPolicy.GroupMembership membership =
			TypedConfiguration.newConfigItem(ToolAccessPolicy.GroupMembership.class);
		membership.setName(ToolGroups.EGRESS);
		membership.getTools().addAll(PolicyItems.refs(ToolAccessPolicy.PolicyToolRef.class, List.of("a, b")));
		membership.getServers().addAll(PolicyItems.refs(ToolAccessPolicy.PolicyServerRef.class, List.of("")));
		policy.getToolGroups().put(membership.getName(), membership);
		ToolAccessPolicy.AgentRoleAccess agents =
			TypedConfiguration.newConfigItem(ToolAccessPolicy.AgentRoleAccess.class);
		agents.setName("Clerk");
		agents.getDenies().addAll(PolicyItems.refs(ToolAccessPolicy.PolicyAgentRef.class,
			List.of("", "Sales, North")));
		policy.getAgentAccess().getRoles().put(agents.getName(), agents);
		ToolAccessPolicy.ModelRoleAccess models =
			TypedConfiguration.newConfigItem(ToolAccessPolicy.ModelRoleAccess.class);
		models.setName("Clerk");
		models.getDenies().addAll(PolicyItems.refs(ToolAccessPolicy.PolicyModelRef.class, List.of("m1,m2")));
		policy.getModelAccess().getRoles().put(models.getName(), models);
		ToolAccessPolicy.McpRoleAccess servers =
			TypedConfiguration.newConfigItem(ToolAccessPolicy.McpRoleAccess.class);
		servers.setName("Clerk");
		servers.getGrants().addAll(PolicyItems.refs(ToolAccessPolicy.PolicyServerRef.class, List.of(" docs")));
		policy.getMcpAccess().getRoles().put(servers.getName(), servers);

		ResKey group = I18NConstants.WHERE_TOOL_GROUP__GROUP.fill(ToolGroups.EGRESS);
		assertEquals(
			List.of(
				I18NConstants.REFUSE_ENTRY_NOT_ONE_NAME__WHERE_NAME.fill(group, "a, b"),
				I18NConstants.REFUSE_ENTRY_WITHOUT_NAME__WHERE.fill(group),
				I18NConstants.REFUSE_ENTRY_WITHOUT_NAME__WHERE
					.fill(I18NConstants.WHERE_AGENT_ACCESS__ROLE.fill("Clerk")),
				I18NConstants.REFUSE_ENTRY_NOT_ONE_NAME__WHERE_NAME
					.fill(I18NConstants.WHERE_MODEL_ACCESS__ROLE.fill("Clerk"), "m1,m2"),
				I18NConstants.REFUSE_ENTRY_NOT_ONE_NAME__WHERE_NAME
					.fill(I18NConstants.WHERE_MCP_ACCESS__ROLE.fill("Clerk"), " docs")),
			refusals(policy));
	}

	/** A policy whose entries each say one thing reports nothing. */
	public void testWellFormedEntriesAreAccepted() {
		ToolPermissions byName = tools("mcp__jira__createIssue", "mcp__jira__addComment");
		ToolAccessPolicy policy = policy(
			role("Clerk", grants(group(ToolGroups.DATA_READ), byName), grants(group(ToolGroups.EGRESS))));
		baseline(policy, group(ToolGroups.MODEL_READ));
		allow(policy, group(ToolGroups.DATA_READ));

		assertEquals(List.of(), refusals(policy));
	}

	/** Every problem is told at once, in the order in which they are fixed. */
	public void testEveryProblemIsToldAtOnce() {
		ToolAccessPolicy policy =
			policy(role("Clerk", grants(), grants(group(""))));

		assertEquals(
			List.of(
				I18NConstants.REFUSE_UNKNOWN_ROLE__ROLE.fill("Clerk"),
				I18NConstants.REFUSE_ENTRY_WITHOUT_NAME__WHERE
					.fill(I18NConstants.WHERE_ROLE_DENIES__ROLE.fill("Clerk")),
				I18NConstants.REFUSE_BACKGROUND_ALLOWLIST_UNDECLARED),
			AiToolAccessService.refusals(policy, name -> false, dimension -> null));
	}

	/** The refusals of a policy whose roles exist and whose other names cannot be judged. */
	private static List<ResKey> refusals(ToolAccessPolicy policy) {
		return AiToolAccessService.refusals(policy, name -> true, dimension -> null);
	}

	/**
	 * A grant naming a role nobody can hold on the security root is reported.
	 *
	 * <p>
	 * The failure it catches is the one the tier/scope split makes possible: a role that the
	 * application's rules only ever produce on business objects governs model access and reaches the
	 * tool layer never, because tool access reads roles on the root. Existing is not the same as
	 * reachable, and {@link AiToolAccessService#unknownRoles} only answers the first question.
	 * </p>
	 */
	public void testRolesNobodyCanHoldOnTheRootAreReported() {
		ToolAccessPolicy policy = policy(
			role("projectPartner", grants(group(ToolGroups.DATA_WRITE)), grants()),
			role("ticketReader", grants(group(ToolGroups.DATA_READ)), grants()));

		Set<String> unreachable = AiToolAccessService.rolesUnreachableOnSecurityRoot(policy,
			name -> "projectPartner".equals(name));

		assertEquals("Only the role no rule puts on the root is named.",
			Set.of("ticketReader"), unreachable);
	}

	/**
	 * A role written with an empty grant list is not reported.
	 *
	 * <p>
	 * "This role reaches nothing" is a statement the fixture of the test bed makes on purpose. Whether
	 * anybody holds such a role changes nothing, and warning about it would punish saying the emptiness
	 * out loud.
	 * </p>
	 */
	public void testDeliberatelyEmptyRoleIsNotReportedAsUnreachable() {
		ToolAccessPolicy policy = policy(role("bare", grants(), grants()));

		assertEquals(Set.of(),
			AiToolAccessService.rolesUnreachableOnSecurityRoot(policy, name -> false));
	}

	/**
	 * A role granted data tools that no model-access grant names is reported - the "Dora" case.
	 *
	 * <p>
	 * She holds the tier and scopes nothing, so every read comes back empty and every write is refused,
	 * and the engine's read semantics make the first look like "there is no data" rather than "you may
	 * not see it". The two grant tables never talk to each other by design; this is the boot-time
	 * warning that pays for the design.
	 * </p>
	 */
	public void testDataRolesWithoutModelRightsAreReported() {
		ToolAccessPolicy policy = policy(
			role("projectPartner", grants(group(ToolGroups.DATA_READ), group(ToolGroups.DATA_WRITE)),
				grants()),
			role("dora", grants(group(ToolGroups.DATA_WRITE), group(ToolGroups.MODEL_READ)), grants()));

		Map<String, Set<String>> reported = AiToolAccessService.dataRolesWithoutModelRights(policy,
			name -> null, Set.of("projectPartner"));

		assertEquals("Only the role with no model rights is named.", Set.of("dora"), reported.keySet());
		assertEquals("The message names the capability that is worthless, not the harmless one.",
			Set.of(ToolGroups.DATA_WRITE), reported.get("dora"));
	}

	/** A role holding no data capability at all is not reported: it promises nothing about data. */
	public void testRoleWithoutDataCapabilitiesIsNotReported() {
		ToolAccessPolicy policy = policy(
			role("author", grants(group(ToolGroups.AGENT_AUTHORING)), grants()));

		assertEquals(Map.of(),
			AiToolAccessService.dataRolesWithoutModelRights(policy, name -> null, Set.of()));
	}

	/** A data capability reached by naming a single tool counts the same as naming its group. */
	public void testDataCapabilityReachedByToolNameCounts() {
		ToolPermissions byName = tools("secdemo-editing.addTicket");
		ToolAccessPolicy policy = policy(role("dora", grants(byName), grants()));

		Map<String, Set<String>> reported = AiToolAccessService.dataRolesWithoutModelRights(policy,
			name -> "secdemo-editing.addTicket".equals(name) ? ToolGroups.DATA_WRITE : null, Set.of());

		assertEquals(Set.of(ToolGroups.DATA_WRITE), reported.get("dora"));
	}

	/** Only Read, Write and Create make a data tool useful, so only those count as model rights. */
	public void testDeleteAloneIsNotAModelRight() {
		assertEquals(Set.of("projectPartner", "ticketReader"),
			AiToolAccessService.rolesWithModelRights(securityConfig(
				classRights("pm:Project", "Read", "projectPartner"),
				classRights("pm:Ticket", "Create", "projectPartner, ticketReader"),
				classRights("pm:Note", "Delete", "janitor"))));
	}

	/**
	 * A revoke in the same entry takes back what a grant before it gave - the application revoking
	 * what the framework granted, both layers appended to one rule sequence.
	 */
	public void testRevokeTakesBackAnEarlierGrant() {
		assertEquals(Set.of("ticketReader"),
			AiToolAccessService.rolesWithModelRights(securityConfig(
				classRights("pm:Ticket",
					grant("Read", "projectPartner, ticketReader", false),
					revoke("Read", "projectPartner", false)))));
	}

	/** A revoke without roles takes back every role of the operation, and only of that operation. */
	public void testRevokeWithoutRolesClearsTheOperation() {
		assertEquals(Set.of("ticketWriter"),
			AiToolAccessService.rolesWithModelRights(securityConfig(
				classRights("pm:Ticket",
					grant("Read", "projectPartner", false),
					grant("Write", "ticketWriter", false),
					revoke("Read", "", false)))));
	}

	/** The sequence is applied in order: a grant after a revoke allows the operation again. */
	public void testGrantAfterRevokeCounts() {
		assertEquals(Set.of("projectPartner"),
			AiToolAccessService.rolesWithModelRights(securityConfig(
				classRights("pm:Ticket",
					grant("Read", "projectPartner", false),
					revoke("Read", "projectPartner", false),
					grant("Read", "projectPartner", false)))));
	}

	/**
	 * A grant passed on to the specializations still reaches them when a revoke takes it back from
	 * the type alone, so the role keeps counting.
	 */
	public void testInheritedGrantSurvivesARevokeOfTheTypeAlone() {
		assertEquals(Set.of("projectPartner"),
			AiToolAccessService.rolesWithModelRights(securityConfig(
				classRights("pm:Ticket",
					grant("Read", "projectPartner", true),
					revoke("Read", "projectPartner", false)))));
	}

	/** A revoke takes back nothing another entry granted: the role is readable there. */
	public void testRevokeDoesNotReachOtherEntries() {
		assertEquals(Set.of("projectPartner"),
			AiToolAccessService.rolesWithModelRights(securityConfig(
				classRights("pm:Project", grant("Read", "projectPartner", false)),
				classRights("pm:Ticket", revoke("Read", "projectPartner", false)))));
	}

	/**
	 * The types and modules marked {@code without-security} are what a role no grant names still
	 * reaches - the engine lets every account at their objects, whatever its roles (#609).
	 */
	public void testPartsWithoutSecurityAreCollected() {
		SecurityConfigurationService.TLModuleAccessRights lookups =
			TypedConfiguration.newConfigItem(SecurityConfigurationService.TLModuleAccessRights.class);
		lookups.setName("pm.lookup");
		lookups.setWithoutSecurity(true);
		SecurityConfigurationService.ModelAccessRights notes = classRights("pm:Note");
		((SecurityConfigurationService.TLClassAccessRights) notes).setWithoutSecurity(true);

		assertEquals("Only the entries marked, module and type alike, not the one that grants.",
			Set.of("pm.lookup", "pm:Note"),
			AiToolAccessService.partsWithoutSecurity(securityConfig(lookups, notes,
				classRights("pm:Project", "Read", "projectPartner"))));
		assertEquals(Set.of(), AiToolAccessService.partsWithoutSecurity(securityConfig(
			classRights("pm:Project", "Read", "projectPartner"))));
	}

	private static SecurityConfigurationService.Config securityConfig(
			SecurityConfigurationService.ModelAccessRights... rights) {
		SecurityConfigurationService.Config config =
			TypedConfiguration.newConfigItem(SecurityConfigurationService.Config.class);
		for (SecurityConfigurationService.ModelAccessRights entry : rights) {
			config.getSecurityConfig().put(entry.getName(), entry);
		}
		return config;
	}

	private static SecurityConfigurationService.ModelAccessRights classRights(String typeName,
			String operation, String roles) {
		return classRights(typeName, grant(operation, roles, false));
	}

	private static SecurityConfigurationService.ModelAccessRights classRights(String typeName,
			AccessRule... rules) {
		SecurityConfigurationService.TLClassAccessRights rights =
			TypedConfiguration.newConfigItem(SecurityConfigurationService.TLClassAccessRights.class);
		rights.setName(typeName);
		rights.getGrants().addAll(List.of(rules));
		return rights;
	}

	private static AccessRule grant(String operation, String roles, boolean inherit) {
		return rule(AccessGrant.class, operation, roles, inherit);
	}

	private static AccessRule revoke(String operation, String roles, boolean inherit) {
		return rule(AccessRevoke.class, operation, roles, inherit);
	}

	private static AccessRule rule(Class<? extends AccessRule> kind, String operation, String roles,
			boolean inherit) {
		AccessRule rule = TypedConfiguration.newConfigItem(kind);
		// AccessRule declares no setters, so its properties are updated generically.
		rule.update(rule.descriptor().getProperty(AccessRule.OPERATION), new CommandGroupReference(operation));
		rule.update(rule.descriptor().getProperty(AccessRule.INHERIT), inherit);
		for (String roleName : roles.split(",")) {
			if (roleName.isBlank()) {
				continue;
			}
			RoleConfig role = TypedConfiguration.newConfigItem(RoleConfig.class);
			role.setName(roleName.trim());
			rule.getRoles().add(role);
		}
		return rule;
	}

	private static ToolAccessPolicy policy(RoleAccess... roles) {
		ToolAccessPolicy policy = TypedConfiguration.newConfigItem(ToolAccessPolicy.class);
		for (RoleAccess role : roles) {
			policy.getToolAccess().put(role.getName(), role);
		}
		baseline(policy);
		return policy;
	}

	/**
	 * Declares the policy's baseline with the given entries.
	 *
	 * <p>
	 * Called with no entries by {@link #policy(RoleAccess...)}, so that these tests assert role grants
	 * against an explicitly empty baseline rather than against
	 * {@link RoleToolAccess#DEFAULT_BASELINE}. The default is what an <em>absent</em> element means, and
	 * it is tested where it belongs - see {@code TestDefaultBaseline}.
	 * </p>
	 */
	private static void baseline(ToolAccessPolicy policy, ToolPermissions... entries) {
		policy.setAllUsers(PolicyItems.union(entries));
	}


	/** Declares the policy's background allowlist with the given entries. */
	private static BackgroundAllowlist allow(ToolAccessPolicy policy, ToolPermissions... entries) {
		BackgroundAllowlist allowlist = TypedConfiguration.newConfigItem(BackgroundAllowlist.class);
		PolicyItems.add(allowlist, entries);
		policy.setBackgroundAllowlist(allowlist);
		return allowlist;
	}

	private static RoleAccess role(String name, ToolPermissions granted, ToolPermissions denied) {
		RoleAccess role = TypedConfiguration.newConfigItem(RoleAccess.class);
		role.setName(name);
		PolicyItems.add(role.getGrants(), granted);
		PolicyItems.add(role.getDenies(), denied);
		return role;
	}

	private static ToolPermissions grants(ToolPermissions... entries) {
		return PolicyItems.union(entries);
	}

	private static ToolPermissions group(String name) {
		return PolicyItems.groups(name);
	}

	private static ToolPermissions tools(String... names) {
		return PolicyItems.tools(names);
	}
}
