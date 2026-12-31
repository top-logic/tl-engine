/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.view.job.AbstractJobTest;

import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.WaitUntilCancelled;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.provider.ScriptedProviderOverride;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.view.job.JobStatus;
import com.top_logic.layout.view.job.ScriptJobBody;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Cancelling a job whose script waits for {@code aiChat} ends the job without waiting for the model.
 */
public class TestAIScriptInCancelledJob extends AbstractJobTest {

	private static final String MODEL = "test-job-model";

	private ScriptedProviderOverride _providers;

	private Set<Object> _runsBefore;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_providers = ScriptedProviderOverride.install(MODEL, List.of(MODEL));
		_runsBefore = new HashSet<>(runs());
	}

	@Override
	protected void tearDown() throws Exception {
		if (_providers != null) {
			_providers.restore();
			_providers = null;
		}
		super.tearDown();
	}

	/** The job ends as cancelled while the model has not answered, and so does the run. */
	public void testCancelEndsAiChat() throws Exception {
		WaitUntilCancelled model = new WaitUntilCancelled();
		ScriptedProvider.install(model.asModel());

		Person account =
			ThreadContext.inSystemContext(TestAIScriptInCancelledJob.class, () -> PersonManager.getManager().getRoot());
		TLContextManager.inPersonContext(account,
			() -> start(new ScriptJobBody(compile("x -> job -> aiChat(['Hello'])")), true, List.of()));
		model.awaitEntered();
		assertEquals(JobStatus.RUNNING, current().status());
		current().control().cancel();

		assertEquals(JobStatus.CANCELLED, awaitFinished().status());
		assertEquals("A cancelled job shows no error.", List.of(), _shownErrors);
		List<AgentExecution> recorded =
			runs().stream().filter(run -> !_runsBefore.contains(run)).toList();
		assertEquals(1, recorded.size());
		ThreadContext.inSystemContext(TestAIScriptInCancelledJob.class, () -> {
			assertEquals(ExecutionStatus.CANCELLED.name(), recorded.get(0).getStatus().getName());
			assertNull(recorded.get(0).getErrorMessage());
		});
	}

	/** All recorded runs, those the writer thread of the store committed last included. */
	private static Collection<AgentExecution> runs() {
		return ThreadContext.inSystemContext(TestAIScriptInCancelledJob.class, () -> {
			HistoryUtils.updateSessionRevision();
			return MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getAgentExecutionType(), AgentExecution.class);
		});
	}

	/** The services that a job and a call of {@code aiChat} pass through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAIScriptInCancelledJob.class),
				ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE));
	}
}
