/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.access;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.RoleToolAccess;
import com.top_logic.ai.core.security.ToolGroupResources;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionConfig;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The tool groups as access token permissions of the agent endpoints, see
 * {@link AgentEndpointPermissions}.
 */
public class TestAgentEndpointPermissions extends BasicTestCase {

	private static Person _user;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_user == null) {
			_user = TestPerson.createPerson("agent-endpoint-permissions-user");
		}
	}

	/**
	 * Every configured tool group is a permission with the group's label, description and
	 * preselection, under the heading of the agent endpoints - except the groups every run holds
	 * anyway.
	 */
	public void testGroupsArePermissions() {
		Set<String> groups = new TreeSet<>();
		for (PermissionConfig permission : AccessTokenPermissions.getInstance().getPermissions()) {
			String group = AgentEndpointPermissions.groupOf(permission.getName());
			if (group == null) {
				continue;
			}
			groups.add(group);
			assertEquals(I18NConstants.PERMISSION_CATEGORY_AGENT_ENDPOINTS, permission.getCategory());
			assertEquals(ToolGroupResources.labelKey(group), permission.getLabel());
			assertEquals(ToolGroupResources.descriptionKey(group), permission.getDescription());
			assertEquals(AiToolAccessService.policy().getToolGroups().get(group).isPreselected(),
				permission.isPreselected());
		}

		Set<String> expected = new TreeSet<>(ToolGroups.ALL);
		expected.removeAll(RoleToolAccess.IMPLICIT_BASELINE);
		assertEquals(expected, groups);
		assertFalse(groups.contains(ToolGroups.INTERACTION));
		assertFalse(groups.contains(ToolGroups.INTROSPECTION));
	}

	/** The reading groups are preselected, the others not. */
	public void testPreselection() {
		AccessTokenPermissions permissions = AccessTokenPermissions.getInstance();

		assertTrue(permission(ToolGroups.MODEL_READ).isPreselected());
		assertTrue(permission(ToolGroups.DATA_READ).isPreselected());
		assertFalse(permission(ToolGroups.DATA_WRITE).isPreselected());
		assertFalse(permission(ToolGroups.SCRIPT).isPreselected());
		assertSame("The permissions stay the same objects while the policy does not change.",
			permission(ToolGroups.DATA_READ),
			permissions.getPermission(AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ)));
	}

	/**
	 * An account is offered the groups its roles grant - here the shipped baseline, reading the
	 * model and the data - and nothing beyond; an administrator every group.
	 */
	public void testOnlyGroupsOfTheRolesAreOffered() {
		AccessTokenPermissions permissions = AccessTokenPermissions.getInstance();

		assertEquals(Set.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ), offeredGroups(_user));
		assertTrue(permissions.isAvailable(AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ), _user));
		assertFalse(permissions.isAvailable(AgentEndpointPermissions.permissionName(ToolGroups.DATA_WRITE), _user));

		Person root = PersonManager.getManager().getRoot();
		assertTrue(offeredGroups(root).contains(ToolGroups.DATA_WRITE));
		assertTrue(offeredGroups(root).contains(ToolGroups.SCRIPT));
	}

	/** A token cannot grant a group the roles of its owner do not grant. */
	public void testTokenWithGroupBeyondTheRolesIsRefused() {
		String dataWrite = AgentEndpointPermissions.permissionName(ToolGroups.DATA_WRITE);
		try {
			AccessTokens.create(_user, "too much", null, List.of(dataWrite), null);
			fail("A group the roles do not grant must not be granted by a token.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.element.accesstoken.I18NConstants.ERROR_PERMISSION_NOT_AVAILABLE__NAME.fill(dataWrite),
				ex.getErrorKey());
		}
	}

	/** A token admits to the agent endpoints with exactly the groups it was created with. */
	public void testTokenCarriesItsGroups() {
		AccessToken token = AccessTokens.create(_user, "reader", null,
			List.of(AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ)), null).token();
		try {
			assertTrue(AgentEndpointPermissions.admits(token));
			assertEquals(Set.of(ToolGroups.DATA_READ), AgentEndpointPermissions.groups(token));
		} finally {
			revoke(token);
		}
	}

	/** The name of a permission is the group behind a prefix; another name stands for no group. */
	public void testNames() {
		assertEquals("agent-endpoints:data.read", AgentEndpointPermissions.permissionName(ToolGroups.DATA_READ));
		assertEquals(ToolGroups.DATA_READ, AgentEndpointPermissions.groupOf("agent-endpoints:data.read"));
		assertNull(AgentEndpointPermissions.groupOf("agent-endpoints"));
		assertNull(AgentEndpointPermissions.groupOf("agent-endpoints:"));
		assertNull(AgentEndpointPermissions.groupOf("ui-act"));
	}

	private static Set<String> offeredGroups(Person account) {
		Set<String> result = new TreeSet<>();
		for (PermissionConfig permission : AccessTokenPermissions.getInstance().getPermissions(account)) {
			String group = AgentEndpointPermissions.groupOf(permission.getName());
			if (group != null) {
				result.add(group);
			}
		}
		return result;
	}

	private static PermissionConfig permission(String group) {
		List<PermissionConfig> found = new ArrayList<>();
		for (PermissionConfig permission : AccessTokenPermissions.getInstance().getPermissions()) {
			if (AgentEndpointPermissions.permissionName(group).equals(permission.getName())) {
				found.add(permission);
			}
		}
		assertEquals(1, found.size());
		return found.get(0);
	}

	private static void revoke(AccessToken token) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			token.tDelete();
			tx.commit();
		}
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAgentEndpointPermissions.class),
				ModelService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				AccessTokenPermissions.Module.INSTANCE));
	}

}
