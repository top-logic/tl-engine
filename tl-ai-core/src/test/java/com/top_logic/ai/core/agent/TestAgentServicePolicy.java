/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.io.File;
import java.io.IOException;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.ai.core.agent.environment.EnvironmentSettings;
import com.top_logic.ai.core.agent.environment.UserMemoryConfig;
import com.top_logic.ai.core.limits.BudgetConfig;
import com.top_logic.util.autoconf.InAppServiceConfigStore;

/**
 * Tests that {@link AgentService} holds what a run may cost and what an agent may keep about a
 * person - read from the XML an application writes (Gitea #691).
 */
public class TestAgentServicePolicy extends TestCase {

	/** Reading a configuration needs the module system. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestAgentServicePolicy.class));
	}

	private static final String POLICY = ServiceConfigFixture.file(AgentService.class.getName(), """
					<instance class="com.top_logic.ai.core.agent.AgentService"
						user-preferences="false"
						max-preferences-length="300"
					>
						<budget token-budget="2000000" budget-window-hours="12"
							money-budget="15"
						>
							<role-budgets>
								<role-budget name="tl.admin" tokens="0"/>
								<role-budget name="analyst" money="40"/>
							</role-budgets>
						</budget>
						<user-memory enabled="false" max-loaded="5"/>
					</instance>""");

	private AgentService _service;

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			_service.shutDown();
			_service = null;
		}
		super.tearDown();
	}

	/** Every section reaches the running service. */
	public void testTheConfigurationApplies() throws Exception {
		start(POLICY);

		assertEquals(2000000L, _service.getBudget().getTokenBudget());
		assertEquals(12, _service.getBudget().getBudgetWindowHours());
		assertEquals(Long.valueOf(0), _service.getBudget().getRoleBudgets().get("tl.admin").getTokens());
		assertNull("A role that names no money figure says nothing about money.",
			_service.getBudget().getRoleBudgets().get("tl.admin").getMoney());
		assertEquals(15.0, _service.getBudget().getMoneyBudget());
		assertEquals(Double.valueOf(40), _service.getBudget().getRoleBudgets().get("analyst").getMoney());
		assertNull(_service.getBudget().getRoleBudgets().get("analyst").getTokens());
		assertFalse(_service.getUserMemory().getEnabled());
		assertEquals(5, _service.getUserMemory().getMaxLoaded());
		assertFalse(_service.getUserPreferences());
		assertEquals(300, _service.getMaxPreferencesLength());
	}

	/** Nothing configured: the shipped budget, and the shipped preference switches. */
	public void testDefaults() throws Exception {
		start(ServiceConfigFixture.file(AgentService.class.getName(),
			"<instance class=\"com.top_logic.ai.core.agent.AgentService\"/>"));

		assertTrue("Without a budget section, the shipped budget applies.",
			ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(TypedConfiguration.newConfigItem(BudgetConfig.class),
				_service.getBudget()));
		assertTrue(_service.getUserPreferences());
		assertEquals(EnvironmentSettings.DEFAULT_MAX_PREFERENCES_LENGTH, _service.getMaxPreferencesLength());
	}

	/**
	 * A section that is not configured is there with the shipped values without being stored: the
	 * stored configuration of a form that nobody changed holds no section, and a change in a section
	 * stores the changed value alone.
	 */
	public void testASectionThatIsNotConfiguredIsNotStored() throws IOException, ConfigurationException {
		File file = BasicTestCase.createNamedTestFile(getName() + InAppServiceConfigStore.FILE_SUFFIX);
		try {
			AgentService.Config<?> untouched = effective(file);
			assertNotNull(untouched.getCapacity());
			assertNotNull(untouched.getBudget());
			assertNotNull(untouched.getUserMemory());
			assertNotNull(untouched.getEnvironment());
			assertNotNull(untouched.getObjectIds());
			InAppServiceConfigStore.store(file, AgentService.class, untouched);

			String stored = FileUtilities.readFileToString(file);
			for (String section : List.of(AgentService.Config.CAPACITY, AgentService.Config.BUDGET,
				AgentService.Config.USER_MEMORY, AgentService.Config.ENVIRONMENT, AgentService.Config.OBJECT_IDS)) {
				assertFalse("A section that was not changed is not stored: " + stored,
					stored.contains("<" + section));
			}

			AgentService.Config<?> edited = effective(file);
			UserMemoryConfig memory = edited.getUserMemory();
			memory.update(memory.descriptor().getProperty(UserMemoryConfig.ENABLED), Boolean.FALSE);
			InAppServiceConfigStore.store(file, AgentService.class, edited);

			stored = FileUtilities.readFileToString(file);
			assertTrue(stored, stored.contains("<user-memory enabled=\"false\"/>"));
			assertFalse(effective(file).getUserMemory().getEnabled());
		} finally {
			file.delete();
		}
	}

	/** The configuration of the service in effect with the given stored file. */
	private static AgentService.Config<?> effective(File stored) throws ConfigurationException {
		ApplicationConfig.Config config =
			InAppServiceConfigStore.readOnto(InAppServiceConfigStore.readBase(stored), stored);
		return (AgentService.Config<?>) config.getServices().get(AgentService.class).getInstance();
	}

	/**
	 * A role budget that names neither figure stops the start (#825): it used to exempt the role from
	 * the token budget, and now it would say nothing, so the message says what to write instead.
	 */
	public void testAnEmptyRoleBudgetStopsTheStart() throws Exception {
		try {
			start(ServiceConfigFixture.file(AgentService.class.getName(), """
				<instance class="com.top_logic.ai.core.agent.AgentService">
					<budget token-budget="1000">
						<role-budgets>
							<role-budget name="tl.admin"/>
						</role-budgets>
					</budget>
				</instance>"""));
			fail("A role budget without tokens and money must stop the start.");
		} catch (RuntimeException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains("\"tl.admin\""));
			assertTrue(expected.getMessage(), expected.getMessage().contains("tokens=\"0\""));
		}
		assertNull("A service that refused to start is not the running one.", AgentService.getInstance());
	}

	private void start(String file) throws ConfigurationException {
		AgentService service = new AgentService(
			new DefaultInstantiationContext(TestAgentServicePolicy.class),
			ServiceConfigFixture.read(AgentService.class, file));
		service.startUp();
		_service = service;
	}
}
