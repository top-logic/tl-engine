/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.ai.core.agent.environment.EnvironmentSettings;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.limits.BudgetConfig.RoleBudget;
import com.top_logic.ai.core.limits.RunLimitSettings;

/**
 * Tests that {@link AgentPolicyService} holds what a run may cost and what an agent may keep about a
 * person - read from the XML an application writes (Gitea #691).
 */
public class TestAgentPolicyService extends TestCase {

	/** Reading a configuration needs the module system. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestAgentPolicyService.class));
	}

	private static final String POLICY = ServiceConfigFixture.file(AgentPolicyService.class.getName(), """
					<instance class="com.top_logic.ai.core.agent.AgentPolicyService"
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

	private AgentPolicyService _service;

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

	/** Nothing configured: no budget, and the shipped preference switches. */
	public void testDefaults() throws Exception {
		start(ServiceConfigFixture.file(AgentPolicyService.class.getName(),
			"<instance class=\"com.top_logic.ai.core.agent.AgentPolicyService\"/>"));

		assertNull(_service.getBudget());
		assertTrue(_service.getUserPreferences());
		assertEquals(EnvironmentSettings.DEFAULT_MAX_PREFERENCES_LENGTH, _service.getMaxPreferencesLength());
	}

	/**
	 * A role budget that names neither figure says nothing about the role and stops the start (#825). The
	 * message says how to exempt the role.
	 */
	public void testAnEmptyRoleBudgetStopsTheStart() throws Exception {
		try {
			start(ServiceConfigFixture.file(AgentPolicyService.class.getName(), """
				<instance class="com.top_logic.ai.core.agent.AgentPolicyService">
					<budget token-budget="1000">
						<role-budgets>
							<role-budget name="tl.admin"/>
						</role-budgets>
					</budget>
				</instance>"""));
			fail("A role budget without tokens and money must stop the start.");
		} catch (RuntimeException expected) {
			String problem = String.valueOf(expected.getCause());
			assertTrue(problem, problem.contains(RoleBudget.class.getName() + "." + RoleBudget.TOKENS));
			assertTrue(problem, problem.contains("The value 0 exempts the role from the budget."));
		}
		assertNull("A service that refused to start is not the running one.", AgentPolicyService.getInstance());
	}

	/** The limits are created when the service starts, and are gone when it stops. */
	public void testTheLimitsAreInEffectWhileTheServiceRuns() throws Exception {
		start(limit("window=\"month\" money=\"500\""));

		assertEquals("[<usage-limit window=\"month\" money=\"500.0\"/>]", _service.getLimits().toString());
		assertEquals(_service.getLimits(), RunLimitSettings.limits());
		assertTrue(RunLimitSettings.anyBudget());
		assertTrue(RunLimitSettings.anyMoneyBudget());

		_service.shutDown();
		_service = null;
		assertEquals(List.of(), RunLimitSettings.limits());
	}

	/** A limit without a ceiling stops the start. */
	public void testALimitWithoutACeilingStopsTheStart() throws Exception {
		try {
			start(limit("per=\"account\" window=\"day\""));
			fail("A limit without tokens and money must stop the start.");
		} catch (RuntimeException expected) {
			String problem = String.valueOf(expected.getCause());
			assertTrue(problem, problem.contains("A limit needs a ceiling"));
		}
		assertNull(AgentPolicyService.getInstance());
	}

	/** A limit on money misses the rate like the money budget. */
	public void testAMoneyLimitWithoutARateIsLogged() throws Exception {
		start(limit("window=\"month\" money=\"500\""));
		assertEquals(1, rateCheck(OptionalDouble.empty()).size());

		_service.shutDown();
		start(limit("window=\"month\" tokens=\"500\""));
		assertEquals(List.of(), rateCheck(OptionalDouble.empty()));
	}

	private static String limit(String attributes) {
		return ServiceConfigFixture.file(AgentPolicyService.class.getName(), """
			<instance class="com.top_logic.ai.core.agent.AgentPolicyService">
				<budget>
					<limits>
						<usage-limit %s/>
					</limits>
				</budget>
			</instance>""".formatted(attributes));
	}

	/** A money budget without a rate of USD is not checked, which the log says at the start. */
	public void testAMoneyBudgetWithoutARateIsLogged() throws Exception {
		start(POLICY);

		List<LogEntry> entries = rateCheck(OptionalDouble.empty());
		assertEquals(1, entries.size());
		assertEquals(Level.WARN, entries.get(0).getPriority());
		assertTrue(entries.get(0).getMessage(),
			entries.get(0).getMessage().contains("the money budget of AgentPolicyService is not checked"));
	}

	/** A money budget that can be checked is not worth a line. */
	public void testAMoneyBudgetWithARateIsNotLogged() throws Exception {
		start(POLICY);

		assertEquals(List.of(), rateCheck(OptionalDouble.of(0.9)));
	}

	/** Without a money budget, or without the running service, nobody misses the rate. */
	public void testWithoutAMoneyBudgetNothingIsLogged() throws Exception {
		assertEquals(List.of(), rateCheck(OptionalDouble.empty()));

		start(ServiceConfigFixture.file(AgentPolicyService.class.getName(), """
			<instance class="com.top_logic.ai.core.agent.AgentPolicyService">
				<budget token-budget="1000"/>
			</instance>"""));
		assertEquals(List.of(), rateCheck(OptionalDouble.empty()));
	}

	/** The warnings and errors {@link MoneyBudgetRateCheck} logs with the given rate of USD. */
	private static List<LogEntry> rateCheck(OptionalDouble rate) {
		CollectingLogListener log =
			new CollectingLogListener(Set.of(Level.WARN, Level.ERROR, Level.FATAL), true);
		try (var rates = CostConversion.override("EUR", day -> rate)) {
			new MoneyBudgetRateCheck().perform();
		} finally {
			log.deactivate();
		}
		return log.getLogEntries();
	}

	private void start(String file) throws ConfigurationException {
		AgentPolicyService service = new AgentPolicyService(
			new DefaultInstantiationContext(TestAgentPolicyService.class),
			ServiceConfigFixture.read(AgentPolicyService.class, file));
		service.startUp();
		_service = service;
	}
}
