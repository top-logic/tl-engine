/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;


import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.tools.web.WebToolsService;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The research questions of {@code research-scenarios.config.xml}, put to real models on the real web
 * and graded on the answers (#755).
 *
 * <p>
 * Behind {@link ResearchE2e}: without {@code -Dtl.ai.research.e2e=true} the test reports as skipped.
 * The CSV lands in {@code target/eval/research-<timestamp>.csv} ({@code -Dtl.ai.eval.out} puts it
 * elsewhere) and the report is printed.
 * </p>
 *
 * <p>
 * An arm names the shipped agent, {@code TL_SingleAgent}, and a model; which model an agent runs on is
 * the agent runtime service's to say. So before an arm's runs this test makes the arm's model the
 * default model - for the lead and for the workers it spawns - and restarts that service, the way the
 * service editor does.
 * </p>
 */
public class TestResearchEval extends BasicTestCase {

	private final ConfigLayers _layers = new ConfigLayers();

	@Override
	public void runBare() throws Throwable {
		if (!ResearchE2e.enabled()) {
			superRunBare();
			return;
		}
		super.runBare();
	}

	@Override
	protected void tearDown() throws Exception {
		FixtureWeb.clear();
		if (ResearchE2e.enabled()) {
			_layers.clear();
			restartRuntime();
		}
		super.tearDown();
	}

	/**
	 * Runs each test as the root account, the account the runs act for: the tools authorize against
	 * the account bound to the thread and refuse to run where the security checks are bypassed.
	 * While the eval is off, the method runs without a context, see {@link #runBare()}.
	 */
	@Override
	protected void runTest() throws Throwable {
		if (!ResearchE2e.enabled()) {
			super.runTest();
			return;
		}
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(PersonManager.getManager().getRoot(),
			() -> {
				super.runTest();
				return null;
			});
	}

	/** Every question (or the selected ones) on every arm, graded. */
	public void testTheResearchQuestions() throws Exception {
		ResearchE2e.assumeEnabled();
		ResearchFixture.install();

		EvalConfig config = EvalSelection.select(researchScenarios(), ResearchE2e.ARMS_PROPERTY,
			ResearchE2e.SCENARIOS_PROPERTY, ResearchE2e.REPEATS_PROPERTY);
		Judge judge = judge(config);
		List<RunRecord> rows = new ArrayList<>();
		for (String arm : List.copyOf(config.getArms().keySet())) {
			EvalConfig single = EvalConfigs.restrictedTo(config, List.of(arm));
			runOn(single.getArms().get(arm));
			rows.addAll(EvalMatrix.run(single, PersonManager.getManager().getRoot(), () -> {
				// A research question reads the web and changes no data.
			}, judge));
		}

		System.out.println("Judged by " + judge.model());
		EvalSelection.report("research", rows);
	}

	/** The question set, as shipped. */
	static EvalConfig researchScenarios() throws Exception {
		return EvalConfigs.load(
			new ClassRelativeBinaryContent(TestResearchEval.class, "research-scenarios.config.xml"));
	}

	private static Judge judge(EvalConfig config) {
		ModelRef model = ModelRef.parse(System.getProperty(ResearchE2e.JUDGE_PROPERTY));
		if (model == null) {
			return Judge.of(config);
		}
		return new Judge(model);
	}

	/**
	 * Assigns the arm's models - its model as the default one, for the lead and every agent the arm
	 * names no model for, and the models of its agents as agent overrides - and restarts the runtime.
	 * The layer of the arm before is removed first, so that nothing of it carries over.
	 */
	private void runOn(EvalConfig.Arm arm) throws Exception {
		StringBuilder overrides = new StringBuilder();
		for (EvalConfig.AgentModel agentModel : arm.getAgentModels()) {
			overrides.append("<agent name=\"").append(agentModel.getAgent()).append("\" model=\"")
				.append(agentModel.getModel()).append("\"/>");
		}
		String capacity = arm.getSubagentWorkers() > 0
			? "<capacity subagent-workers=\"" + arm.getSubagentWorkers() + "\"/>"
			: "";
		_layers.replace("""
			<config service-class="com.top_logic.ai.core.agent.AgentRuntimeService">
				<instance class="com.top_logic.ai.core.agent.AgentRuntimeService" default-model="%s">
					%s
					<agent-overrides>%s</agent-overrides>
				</instance>
			</config>
			""".formatted(arm.getModel(), capacity, overrides));
		restartRuntime();
		assertEquals(arm.getModel(), AgentRuntimeService.getInstance().getDefaultModel());
		for (EvalConfig.AgentModel agentModel : arm.getAgentModels()) {
			assertEquals(LLMProviderService.getInstance().resolve(agentModel.getModel()),
				AgentRuntimeService.getInstance().resolveModelAssignment(agentModel.getAgent()).model());
		}
	}

	private static void restartRuntime() throws Exception {
		ModuleUtil.INSTANCE.restart(AgentRuntimeService.Module.INSTANCE, null);
	}

	/**
	 * The suite, on the services a research run passes through - or the bare class when the questions
	 * are off, so that the method reaches its assumption without the agent stack being booted.
	 */
	public static Test suite() {
		if (!ResearchE2e.enabled()) {
			return new TestSuite(TestResearchEval.class);
		}
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestResearchEval.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				WebToolsService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE));
	}
}
