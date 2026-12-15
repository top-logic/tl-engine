/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.server;

import static junit.framework.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.a2a.A2AService;
import com.top_logic.ai.a2a.A2ASubjectResolver;
import com.top_logic.ai.a2a.model.ServedContext;
import com.top_logic.ai.a2a.model.TlAiA2aFactory;
import com.top_logic.ai.a2a.protocol.A2AJson;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * Runs tasks of an exposed agent through an {@link AgentRunBackend}, for the tests of the served
 * side.
 *
 * <p>
 * With the services of {@link #suite(Class, BasicRuntimeModule...)} alone, no language model is
 * involved: a run is refused before its first request, because no agent service runs. What the
 * backend records before that point - the session, the context, the task - is there all the same.
 * </p>
 */
final class ServedRuns {

	/** How long a run of a task may take to end. */
	private static final long TIMEOUT_MILLIS = 30_000;

	/** The path of the exposed agent of {@link #service(TLObject)}. */
	static final String AGENT = "alpha";

	private ServedRuns() {
		// Static helpers only.
	}

	/** A task and the backend that ran it. */
	record Run(A2ATask task, AgentRunBackend backend) {
		// Plain data.
	}

	/**
	 * Runs one task of the exposed agent as the given account, until its run ends.
	 *
	 * <p>
	 * Each call has a backend of its own, as an application after a restart has.
	 * </p>
	 *
	 * @param found
	 *        What the resolver of the service finds, <code>null</code> for nothing.
	 */
	static Run runTask(Person caller, String contextId, String taskId, TLObject found) throws Exception {
		AgentRunBackend backend = new AgentRunBackend(service(found));
		A2ATask task;
		try {
			task = runTask(backend, caller, contextId, taskId);
		} finally {
			stop(backend);
		}
		return new Run(task, backend);
	}

	/** Runs one task on a backend that goes on running, until the run ends. */
	static A2ATask runTask(AgentRunBackend backend, Person caller, String contextId, String taskId) throws Exception {
		A2ATask task = new A2ATask(taskId, contextId, AGENT, caller.getName());
		backend.start(task,
			A2AJson.textMessage(A2AJson.ROLE_USER, contextId, task.id(), "Which tickets are still open here?"),
			Map.of());
		long end = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (!task.state().isTerminal()) {
			assertTrue("The run did not end in time.", System.currentTimeMillis() < end);
			Thread.sleep(50);
		}
		return task;
	}

	/** Stops the backend, as the application does when it ends, and waits for what it records. */
	static void stop(AgentRunBackend backend) throws InterruptedException {
		backend.shutDown();
		assertTrue("The run did not end in time.", backend.awaitTermination(TIMEOUT_MILLIS));
		HistoryUtils.updateSessionRevision();
	}

	/** The service the backend serves: one exposed agent, and a resolver that finds the given object. */
	static A2AService service(TLObject found) throws Exception {
		return service(found, "TL_ModelExplorer");
	}

	/** {@link #service(TLObject)} that exposes the agent with the given name. */
	static A2AService service(TLObject found, String agent) throws Exception {
		A2AService.Config<?> config = (A2AService.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(
			"<service xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + A2AService.Config.class.getName() + "'"
				+ " class='" + A2AService.class.getName() + "' app='alpha-app'>"
				+ "<agents><agent path='" + AGENT + "' agent='" + agent + "'/></agents>"
				+ "</service>"));
		return new A2AService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config) {
			@Override
			public List<A2ASubjectResolver> subjectResolvers() {
				return List.of(request -> found);
			}
		};
	}

	/** The context the backend recorded for the given caller and context identifier. */
	static ServedContext contextOf(Person caller, String contextId) {
		for (ServedContext context : MetaElementUtil.getAllInstancesOf(TlAiA2aFactory.getServedContextType(),
			ServedContext.class)) {
			if (contextId.equals(context.getContextId()) && context.getSession() != null
				&& caller.equals(context.getSession().getOwner())) {
				return context;
			}
		}
		fail("No context was recorded for " + contextId + ".");
		return null;
	}

	/**
	 * The services of the conversations and of their access policy, and the tool access the context
	 * of a run is built with.
	 *
	 * @param further
	 *        The services the test needs besides these.
	 */
	static Test suite(Class<?> testClass, BasicRuntimeModule<?>... further) {
		List<BasicRuntimeModule<?>> modules = new ArrayList<>(List.of(
			ModelService.Module.INSTANCE,
			AccessManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			AgentExecutionStore.Module.INSTANCE,
			AiToolAccessService.Module.INSTANCE));
		modules.addAll(List.of(further));
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(new TestSuite(testClass),
			modules.toArray(new BasicRuntimeModule<?>[0])));
	}
}
