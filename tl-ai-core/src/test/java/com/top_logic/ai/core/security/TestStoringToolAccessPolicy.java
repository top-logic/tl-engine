/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests that a tool access policy that would stop the next start of {@link AiToolAccessService} is
 * refused when it is stored as service configuration.
 */
public class TestStoringToolAccessPolicy extends BasicTestCase {

	private static final String ROLE = "storingPolicyRole";

	private static final String UNKNOWN_ROLE = "storingPolicyRoole";

	private static final String UNKNOWN_MODEL = "storing-policy-model";

	private static final AiToolAccessService.Module MODULE = AiToolAccessService.Module.INSTANCE;

	/**
	 * A knowledge base holding the roles, and the access service with its dependencies.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestStoringToolAccessPolicy.class),
				ModelService.Module.INSTANCE, MODULE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		if (BoundedRole.getRoleByName(kb, ROLE) == null) {
			try (Transaction tx = kb.beginTransaction()) {
				BoundedRole.createBoundedRole(ROLE);
				tx.commit();
			}
		}
	}

	/** A policy whose names all exist has no problem. */
	public void testASoundPolicyIsAccepted() {
		assertEquals(List.of(), MODULE.getConfigurationProblems(policy(ROLE, true)));
	}

	/** The policy delivered with the module has no problem. */
	public void testTheDeliveredPolicyIsAccepted() {
		assertEquals(List.of(), MODULE.getConfigurationProblems(TLServiceUtils.getServiceConfiguration(MODULE)));
	}

	/** A misspelled role is refused with a message naming it, and nothing is stored. */
	public void testAnUnknownRoleIsNotStored() {
		assertNotStored(policy(UNKNOWN_ROLE, true),
			I18NConstants.REFUSE_UNKNOWN_ROLE__ROLE.fill(UNKNOWN_ROLE));
	}

	/** A policy that names a role needs to say what unattended runs may reach. */
	public void testAMissingBackgroundAllowlistIsNotStored() {
		assertNotStored(policy(ROLE, false), I18NConstants.REFUSE_BACKGROUND_ALLOWLIST_UNDECLARED);
	}

	/** A model no provider offers is refused, if the models of the application are known. */
	public void testAnUnknownModelIsNotStored() {
		assertFalse("The test needs an application with models.",
			AiToolAccessService.knownNames(RoleAccessPolicy.Dimension.MODEL).isEmpty());
		AiToolAccessService.Config<?> policy = policy(ROLE, true);
		ToolAccessPolicy.ModelRoleAccess role =
			TypedConfiguration.newConfigItem(ToolAccessPolicy.ModelRoleAccess.class);
		role.setName(ROLE);
		ToolAccessPolicy.ModelGrant grant = TypedConfiguration.newConfigItem(ToolAccessPolicy.ModelGrant.class);
		grant.setModels(List.of(UNKNOWN_MODEL));
		role.getGrants().add(grant);
		policy.getModelAccess().getRoles().put(role.getName(), role);

		assertNotStored(policy, I18NConstants.REFUSE_UNKNOWN_MODEL__MODEL.fill(UNKNOWN_MODEL));
	}

	/** The policy of a stopped service is checked as well. */
	public void testThePolicyOfAStoppedServiceIsChecked() throws Exception {
		ModuleUtil.INSTANCE.shutDown(MODULE);
		try {
			assertFalse(MODULE.isActive());
			assertEquals(List.of(), MODULE.getConfigurationProblems(policy(ROLE, true)));
			assertNotStored(policy(UNKNOWN_ROLE, true),
				I18NConstants.REFUSE_UNKNOWN_ROLE__ROLE.fill(UNKNOWN_ROLE));
		} finally {
			ModuleUtil.INSTANCE.startUp(MODULE);
		}
	}

	private static void assertNotStored(AiToolAccessService.Config<?> policy, ResKey reason) {
		assertEquals(List.of(reason), MODULE.getConfigurationProblems(policy));
		boolean stored = TLServiceUtils.hasInAppConfiguration(MODULE);
		try {
			TLServiceUtils.storeServiceConfiguration(MODULE, policy);
			fail("A policy that stops the next start must not be stored.");
		} catch (TopLogicException expected) {
			for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
				Resources resources = Resources.getInstance(locale);
				String message = resources.getString(expected.getErrorKey());
				assertTrue(message, message.contains(resources.getString(reason)));
			}
		}
		assertEquals(stored, TLServiceUtils.hasInAppConfiguration(MODULE));
		assertFalse(MODULE.isConfigurationChanged());
	}

	/** A policy whose only role may read data. */
	private static AiToolAccessService.Config<?> policy(String roleName, boolean withBackgroundAllowlist) {
		AiToolAccessService.Config<?> policy =
			TypedConfiguration.newConfigItem(AiToolAccessService.Config.class);
		ToolAccessPolicy.RoleAccess role = TypedConfiguration.newConfigItem(ToolAccessPolicy.RoleAccess.class);
		role.setName(roleName);
		ToolAccessPolicy.Grant grant = TypedConfiguration.newConfigItem(ToolAccessPolicy.Grant.class);
		grant.setGroup(ToolGroups.DATA_READ);
		role.getGrants().add(grant);
		policy.getToolAccess().put(role.getName(), role);
		if (withBackgroundAllowlist) {
			policy.setBackgroundAllowlist(
				TypedConfiguration.newConfigItem(ToolAccessPolicy.BackgroundAllowlist.class));
		}
		return policy;
	}

}
