/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.util.Collection;
import java.util.Date;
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
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.securityObjectProvider.SecurityRootObjectProvider;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Test that {@link AgentActivityFunctions} tell nothing computed from an attribute the user may not
 * read, although they may see the run itself.
 *
 * <p>
 * In the configuration next to this class, the owner of a run may not read its status, and a role may
 * read the usage records except for their cost.
 * </p>
 *
 * @see TestAgentActivityFunctions
 */
@SuppressWarnings("javadoc")
public class TestAgentActivityAttributeRights extends BasicTestCase {

	/** Makes the account of every test unique, since a test may give it a role. */
	private static int _accounts;

	private Person _owner;

	private AgentSession _session;

	private AgentExecution _run;

	private UsageRecord _usage;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_owner = TestPerson.createPerson("agent-activity-part-owner-" + (++_accounts));
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		_session = store.createSession(SessionKind.CHAT, _owner, "Attribute rights");
		_run = store.beginExecution(_session, "agent-activity-part", "agent", null, null, null);
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			_run.setStatus(TlAiExecutionFactory.getERRORExecutionStatusClassifier());
			_usage = TlAiExecutionFactory.getInstance().createUsageRecord();
			_usage.setStartOfHour(new Date());
			_usage.setAccount(_owner);
			_usage.setAccountName(_owner.getName());
			_usage.setAgent("agent");
			_usage.setPurpose(UsagePurpose.answerClassifier());
			_usage.setInputTokens(10);
			_usage.setOutputTokens(0);
			_usage.setThinkingTokens(0);
			_usage.setCacheReadTokens(0);
			_usage.setCacheWriteTokens(0);
			_usage.setCost(3);
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		HistoryUtils.updateSessionRevision();
		AgentExecutionStore.getInstance().deleteSession(_session);
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			_usage.tDelete();
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		super.tearDown();
	}

	/** What needs the status leaves the run out, everything else counts it. */
	public void testUnreadableStatus() {
		asOwner(() -> {
			assertEquals(List.of(_run), AgentActivityFunctions.runs(null, true));
			assertEquals(List.of("agent"), labels(AgentActivityFunctions.topAgentsChart(null, false, true)));
			assertEquals(List.of(), AgentActivityFunctions.failedRuns(null, true));
			assertEquals(0L, AgentActivityFunctions.periodFigures(null, true).get(ActivityFigures.RUNS));
		});
		assertEquals("The failure is there.", 1L,
			AgentActivityFunctions.periodFigures(null, false).get(ActivityFigures.FAILURES));
	}

	/**
	 * A role on the security root that may read all usage records sees their sums, except those that
	 * need the cost.
	 */
	public void testUnreadableCost() {
		asOwner(() -> assertEquals("The account does not hold the role yet.", List.of(),
			labels(AgentActivityFunctions.tokensByAgentChart(null, false, true))));

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BoundedRole.assignRole(SecurityRootObjectProvider.INSTANCE.getSecurityRoot(), _owner,
				BoundedRole.getRoleByName("TestAgentActivity.UsageReader"));
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		asOwner(() -> {
			assertEquals(List.of("agent"), labels(AgentActivityFunctions.tokensByAgentChart(null, false, true)));
			assertEquals(List.of(), labels(AgentActivityFunctions.costByAgentChart(null, false, true)));
			assertEquals(List.of(), AgentActivityFunctions.usage(null, true));
			assertNull(AgentActivityFunctions.periodFigures(null, true).get(ActivityFigures.COST));
		});
		assertNotNull("The cost is there.",
			AgentActivityFunctions.periodFigures(null, false).get(ActivityFigures.COST));
	}

	private void asOwner(Runnable job) {
		ThreadContext.<Void, RuntimeException, RuntimeException> withSecurityChecks(true, () -> {
			TLContextManager.inPersonContext(_owner, job::run);
			return null;
		});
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
