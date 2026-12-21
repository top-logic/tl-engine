/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Test that {@link AgentActivityFunctions} tell nothing computed from an attribute the user may not
 * read, although they may see the run itself.
 *
 * <p>
 * In the configuration next to this class, the owner of a run may not read its cost.
 * </p>
 *
 * @see TestAgentActivityFunctions
 */
@SuppressWarnings("javadoc")
public class TestAgentActivityAttributeRights extends BasicTestCase {

	private Person _owner;

	private AgentSession _session;

	private AgentExecution _run;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_owner = TestPerson.createPerson("agent-activity-part-owner");
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		_session = store.createSession(SessionKind.CHAT, _owner, "Attribute rights");
		_run = store.beginExecution(_session, "agent-activity-part", "agent", null, null, null);
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			_run.setInputTokens(10L);
			_run.setCost(3.0);
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		HistoryUtils.updateSessionRevision();
		AgentExecutionStore.getInstance().deleteSession(_session);
		HistoryUtils.updateSessionRevision();
		super.tearDown();
	}

	/** What needs the cost leaves the run out, everything else counts it. */
	public void testUnreadableCost() {
		ThreadContext.<Void, RuntimeException, RuntimeException> withSecurityChecks(true, () -> {
			TLContextManager.inPersonContext(_owner, this::checkUnreadableCost);
			return null;
		});
	}

	private void checkUnreadableCost() {
		assertEquals(List.of(_run), AgentActivityFunctions.runs(null, true));
		assertEquals(List.of("agent"), labels(AgentActivityFunctions.tokensByAgentChart(null, false, true)));

		assertEquals(List.of(), labels(AgentActivityFunctions.costByAccountChart(null, false, true)));
		Map<String, Object> figures = AgentActivityFunctions.periodFigures(null, true);
		assertNull(figures.get(ActivityFigures.COST));
		assertEquals(0L, figures.get(ActivityFigures.RUNS));

		assertNotNull("The cost is there.",
			AgentActivityFunctions.periodFigures(null, false).get(ActivityFigures.COST));
	}

	private static List<?> labels(Map<String, Object> chart) {
		return List.copyOf(
			(Collection<?>) ((Map<?, ?>) chart.get(ActivityCharts.DATA)).get(ActivityCharts.LABELS));
	}

	/** Creates the test suite with the configuration next to this class. */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(
			new TestSuite(TestAgentActivityAttributeRights.class),
			ModelService.Module.INSTANCE,
			AccessManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			AgentExecutionStore.Module.INSTANCE);
		String config = CustomPropertiesDecorator.createFileName(TestAgentActivityAttributeRights.class);
		return PersonManagerSetup.createPersonManagerSetup(new CustomPropertiesSetup(test, config, true));
	}
}
