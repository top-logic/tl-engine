/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.Collection;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.ai.core.security.ToolAccessPolicy.Grant;
import com.top_logic.ai.core.security.ToolAccessPolicy.GroupMembership;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;

/**
 * How the choices of the policy editor present themselves: tool groups, roles and tools.
 *
 * <p>
 * The point of this class is that the presentation cannot fall behind the taxonomy: a group added to
 * {@link ToolGroups#ALL} would have to be offered by the editor, and a policy field that lost its
 * {@link Options} annotation would quietly become a text field again, and nothing but a test says
 * otherwise. The texts of the groups are checked by {@link TestToolGroupConfiguration}.
 * </p>
 */
public class TestToolGroupPresentation extends TestCase {

	/** The editor offers at least the framework's own groups. */
	public void testOptionsCoverTheFrameworkGroups() {
		List<String> options = new AllToolGroups().apply();

		assertTrue(options + " must contain every framework group.",
			options.containsAll(ToolGroups.ALL));
	}

	/** A grant's group is a choice, not free text, and the choice is explained. */
	public void testGrantGroupIsAnExplainedChoice() {
		assertOptionsWithLabels(property(Grant.class, Grant.GROUP));
	}

	/** So is the group a {@code <tool-groups>} entry assigns tools to. */
	public void testToolGroupNameIsAnExplainedChoice() {
		assertOptionsWithLabels(property(GroupMembership.class, GroupMembership.NAME_ATTRIBUTE));
	}

	/** A role is picked from the application's roles, not typed. */
	public void testRoleIsAChoice() {
		Options options = property(RoleAccess.class, RoleAccess.NAME_ATTRIBUTE).getAnnotation(Options.class);

		assertNotNull("A misspelled role name reaches nobody, so it must not be typeable.", options);
		assertEquals(AllSecurityRoles.class, options.fun());
	}

	/**
	 * A role the policy already names stays selectable even when the application has no such role.
	 *
	 * <p>
	 * That is the state an aspect which is currently switched off produces, and the state of a policy
	 * written ahead of the role. Offering the existing roles alone would let an open-and-save of the
	 * editor drop the entry, silently widening or narrowing access - which is what the boot-time check
	 * on unknown role names exists to make loud.
	 * </p>
	 */
	public void testConfiguredRoleStaysAmongTheOptions() {
		ToolAccessPolicy policy = TypedConfiguration.newConfigItem(ToolAccessPolicy.class);
		RoleAccess role = TypedConfiguration.newConfigItem(RoleAccess.class);
		role.setName("RoleCreatedByAnAspectThatIsOff");
		policy.getToolAccess().put(role.getName(), role);

		assertEquals(List.of("Existing", "RoleCreatedByAnAspectThatIsOff"),
			AllSecurityRoles.union(List.of("Existing"), policy));
	}

	/** Without a role store and without a policy there is nothing to offer, and nothing breaks. */
	public void testRoleOptionsSurviveWithoutARoleStore() {
		assertEquals(List.of(), new AllSecurityRoles().apply());
	}

	/** A grant's tools are picked from the registered ones, and each explains itself. */
	public void testGrantToolsAreAnExplainedChoice() {
		assertToolOptions(property(Grant.class, Grant.TOOLS));
	}

	/** So are the tools a {@code <tool-groups>} entry classifies. */
	public void testGroupMembershipToolsAreAnExplainedChoice() {
		assertToolOptions(property(GroupMembership.class, GroupMembership.TOOLS));
	}

	/**
	 * A tool the policy already names stays selectable even when nothing can call it.
	 *
	 * <p>
	 * The state of an MCP server that is offline right now, and of an entry written ahead of its tool.
	 * Both are legal, both keep working, and neither may be dropped by an open-and-save of the editor.
	 * </p>
	 */
	public void testConfiguredToolStaysAmongTheOptions() {
		ToolAccessPolicy policy = TypedConfiguration.newConfigItem(ToolAccessPolicy.class);
		GroupMembership egress = TypedConfiguration.newConfigItem(GroupMembership.class);
		egress.setName(ToolGroups.EGRESS);
		egress.setTools(List.of("mcp__offline__doThing"));
		policy.getToolGroups().put(egress.getName(), egress);

		RoleAccess role = TypedConfiguration.newConfigItem(RoleAccess.class);
		role.setName("Clerk");
		Grant grant = TypedConfiguration.newConfigItem(Grant.class);
		grant.setTools(List.of("not-yet-written.aTool"));
		role.getGrants().add(grant);
		policy.getToolAccess().put(role.getName(), role);

		assertEquals(List.of("mcp__offline__doThing", "not-yet-written.aTool", "registry.aTool"),
			AllToolNames.union(List.of("registry.aTool"), policy));
	}

	/** The MCP servers of a {@code <tool-groups>} entry are a choice of the configured servers, several at once. */
	public void testGroupMembershipServersAreAChoice() {
		PropertyDescriptor property = property(GroupMembership.class, GroupMembership.SERVERS);

		assertTrue(Collection.class.isAssignableFrom(property.getType()));
		Options options = property.getAnnotation(Options.class);
		assertNotNull("The servers of a group must offer options.", options);
		assertEquals(AllMcpServerNames.class, options.fun());
	}

	/**
	 * A server a group already names stays selectable when the application no longer configures
	 * it, so that an open-and-save of the editor does not drop it.
	 */
	public void testServerOfAGroupStaysAmongTheOptions() {
		ToolAccessPolicy policy = TypedConfiguration.newConfigItem(ToolAccessPolicy.class);
		GroupMembership egress = TypedConfiguration.newConfigItem(GroupMembership.class);
		egress.setName(ToolGroups.EGRESS);
		egress.setServers(List.of("removed"));
		policy.getToolGroups().put(egress.getName(), egress);

		assertEquals(List.of("configured", "removed"), AllMcpServerNames.union(List.of("configured"), policy));
	}

	/** A tool nobody registered keeps its name and explains nothing it cannot. */
	public void testUnregisteredToolKeepsItsName() {
		ToolNameResources resources = new ToolNameResources();

		assertEquals("mcp__offline__doThing", resources.getLabel("mcp__offline__doThing"));
		assertNull(resources.getTooltip("mcp__offline__doThing"));
	}

	/**
	 * The label of a tool names the group the policy puts it in, also against the group the tool
	 * declares itself. A tool without group shows its name alone.
	 */
	public void testAToolIsLabelledWithItsGroup() {
		ToolAccessPolicy policy = TypedConfiguration.newConfigItem(ToolAccessPolicy.class);
		GroupMembership egress = TypedConfiguration.newConfigItem(GroupMembership.class);
		egress.setName(ToolGroups.EGRESS);
		egress.setTools(List.of("moved.aTool"));
		policy.getToolGroups().put(egress.getName(), egress);
		RoleToolAccess access =
			new RoleToolAccess(policy, toolName -> toolName.endsWith(".aTool") ? ToolGroups.DATA_READ : null);

		assertEquals("moved.aTool (" + ToolGroups.EGRESS + ")", ToolNameResources.label("moved.aTool", access, policy));
		assertEquals("own.aTool (" + ToolGroups.DATA_READ + ")", ToolNameResources.label("own.aTool", access, policy));
		assertEquals("mcp__offline__doThing", ToolNameResources.label("mcp__offline__doThing", access, policy));
	}

	/**
	 * A tool property offers the registered tools, explains each of them, and takes several at once.
	 *
	 * <p>
	 * A collection type is what makes the editor render a selection popup rather than a single choice
	 * ({@code ValueEditor} asks exactly this question), so it is the thing to assert - the popup itself
	 * is not reachable from a unit test.
	 * </p>
	 */
	private static void assertToolOptions(PropertyDescriptor property) {
		assertTrue("Property '" + property.getPropertyName() + "' must accept several tools, so that the"
			+ " editor offers a selection rather than one choice; its type is " + property.getType(),
			Collection.class.isAssignableFrom(property.getType()));

		Options options = property.getAnnotation(Options.class);
		assertNotNull("Property '" + property.getPropertyName() + "' must offer options.", options);
		assertEquals(AllToolNames.class, options.fun());

		OptionLabels labels = property.getAnnotation(OptionLabels.class);
		assertNotNull("Property '" + property.getPropertyName() + "' must explain its options.", labels);
		assertEquals(ToolNameResources.class, labels.value());
	}

	private static void assertOptionsWithLabels(PropertyDescriptor property) {
		Options options = property.getAnnotation(Options.class);
		assertNotNull("Property '" + property.getPropertyName() + "' must offer options.", options);
		assertEquals(AllToolGroups.class, options.fun());

		OptionLabels labels = property.getAnnotation(OptionLabels.class);
		assertNotNull("Property '" + property.getPropertyName() + "' must explain its options.", labels);
		assertEquals(ToolGroupResources.class, labels.value());
	}

	private static PropertyDescriptor property(Class<?> configType, String name) {
		PropertyDescriptor property =
			TypedConfiguration.getConfigurationDescriptor(configType).getProperty(name);
		assertNotNull("No property '" + name + "' on " + configType.getSimpleName() + ".", property);
		return property;
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestToolGroupPresentation.class)));
	}

}
